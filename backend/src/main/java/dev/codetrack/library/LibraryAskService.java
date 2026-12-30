package dev.codetrack.library;

import dev.codetrack.common.ApiExceptionHandler.BadRequestException;
import dev.codetrack.common.ApiExceptionHandler.ServiceUnavailableException;
import dev.codetrack.execution.UserRateLimiter;
import dev.codetrack.library.LibraryIndex.Hit;
import dev.codetrack.mentor.AiModel;
import dev.codetrack.mentor.AiQuota;
import dev.codetrack.mentor.MentorProperties;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * "Ask the library": finds the best-matching Study Library chunks (BM25), hands them to Gemini and returns an answer grounded in them, with the
 * source notes. Questions in Hinglish or Hindi are first rewritten to English keywords so they match the English notes, and are answered in the
 * learner's own language. Nothing is stored; only the question, a few earlier turns and public note text reach the model (no name, email or ids).
 */
@Service
public class LibraryAskService {
    public record Turn(String role, String text) {}                       // role: "user" | "assistant"
    public record Request(String question, List<Turn> history, String focus) {}
    public record Source(int n, String title, String href, String subject, String section, String heading) {}
    public record Reply(String answer, List<Source> sources, boolean grounded, int remainingToday, boolean advisory) {}
    public record Status(boolean enabled, String model, int dailyLimit, int usedToday, int maxQuestionChars) {}

    static final int TOP_K = 6, MAX_HISTORY = 6, MAX_CHUNK_CHARS = 1500, MAX_NOTES_CHARS = 9000;
    private static final Pattern NOTE_HREF = Pattern.compile("^/library/[a-z0-9-]+/[a-z0-9-]+/[a-z0-9-]+$");
    private final AiModel model; private final MentorProperties props; private final LibraryIndex index; private final UserRateLimiter limiter; private final AiQuota quota;

    public LibraryAskService(AiModel model, MentorProperties props, LibraryIndex index, UserRateLimiter limiter, AiQuota quota) {
        this.model = model; this.props = props; this.index = index; this.limiter = limiter; this.quota = quota;
    }

    public Status status(long uid) {
        return new Status(props.enabled(), props.enabled() ? props.model() : null, props.dailyLimit(), quota.used(uid), props.maxMessageChars());
    }

    public Reply ask(long uid, Request r) {
        if (!props.enabled()) throw new ServiceUnavailableException("Ask the library is not configured on this server (set GEMINI_API_KEY)");
        String question = r.question() == null ? "" : r.question().strip();
        if (question.isEmpty()) throw new BadRequestException("Write a question first");
        if (question.length() > props.maxMessageChars()) throw new BadRequestException("Question is too long (max " + props.maxMessageChars() + " characters)");
        List<Turn> history = cleanHistory(r.history());
        String focus = r.focus() != null && NOTE_HREF.matcher(r.focus()).matches() ? r.focus() : null;

        limiter.check(uid, "library", props.requestsPerMinute());
        try (var ignored = limiter.acquire(uid + 2_000_000_000L)) {          // one question at a time per learner
            int count = quota.claim(uid);
            try {
                String query = question;
                // a short follow-up ("and its disadvantages?") is searched together with the question before it
                if (question.split("\\s+").length <= 6) for (int i = history.size() - 1; i >= 0; i--) if (history.get(i).role().equals("user")) { query = history.get(i).text() + " " + question; break; }
                if (LibraryIndex.Text.needsTranslation(question)) query += " " + keywords(question);
                List<Hit> hits = index.search(query, focus, TOP_K);

                Map<String, List<Hit>> byNote = new LinkedHashMap<>();
                for (Hit h : hits) byNote.computeIfAbsent(h.note().href(), k -> new ArrayList<>()).add(h);
                List<Source> sources = new ArrayList<>(); String notes = notesBlock(byNote, sources);

                List<AiModel.Turn> turns = new ArrayList<>();
                for (Turn t : history) turns.add(new AiModel.Turn(t.role().equals("assistant") ? "model" : "user", t.text()));
                String d = LibraryPrompts.delimiter();
                turns.add(new AiModel.Turn("user", "<library_notes_" + d + ">\n" + (notes.isEmpty() ? "(no matching notes were found in the library)" : notes) + "</library_notes_" + d + ">\n\n" + languageLine(question) + "\n\nLearner's question:\n" + question));
                String answer = model.generate(LibraryPrompts.SYSTEM, turns).strip();
                boolean noNotes = answer.startsWith(LibraryPrompts.NO_NOTES);   // the model says it declined or the library does not cover the question
                if (noNotes) answer = answer.substring(LibraryPrompts.NO_NOTES.length()).strip();
                List<Source> shown = noNotes ? List.of() : cited(answer, sources);
                return new Reply(answer, shown, !shown.isEmpty(), Math.max(0, props.dailyLimit() - count), true);
            } catch (AiModel.UnavailableException e) { quota.refund(uid); throw new ServiceUnavailableException(e.getMessage()); }
            catch (RuntimeException e) { quota.refund(uid); throw e; }      // a failed question must not use up the allowance
        } catch (RuntimeException e) { throw e; } catch (Exception e) { throw new IllegalStateException(e); }
    }

    private static final Pattern CITATION = Pattern.compile("\\[(\\d+(?:\\s*,\\s*\\d+)*)]");

    /** Only the notes the answer actually cites (by [n]); if it cites none, all retrieved notes stay listed so the learner can still check. */
    static List<Source> cited(String answer, List<Source> sources) {
        java.util.Set<Integer> used = new java.util.HashSet<>();
        var m = CITATION.matcher(answer);
        while (m.find()) for (String n : m.group(1).split("\\s*,\\s*")) used.add(Integer.parseInt(n));
        List<Source> out = sources.stream().filter(s -> used.contains(s.n())).toList();
        return out.isEmpty() ? sources : out;
    }

    /** Stated outright in every request: small models drift into the wrong language when the rules are only in the system prompt. */
    static String languageLine(String question) {
        return switch (LibraryIndex.Text.replyLanguage(question)) {
            case ENGLISH -> "Reply language: ENGLISH. Write the whole answer in English only.";
            case HINGLISH -> "Reply language: HINGLISH. Write the answer in Hinglish (Hindi in Roman letters, technical terms in English). Do not use Devanagari.";
            case HINDI -> "Reply language: HINDI. Write the answer in Hindi using Devanagari script; technical terms may stay in English.";
        };
    }

    /** English search keywords for a Hinglish/Hindi question. If the model is down the plain question is still searched, so this never fails the request. */
    private String keywords(String question) {
        try { return model.generate(LibraryPrompts.REWRITE, List.of(new AiModel.Turn("user", question))).replaceAll("[^\\p{L}\\p{N}+# ]", " "); }
        catch (RuntimeException e) { return ""; }
    }

    private static String notesBlock(Map<String, List<Hit>> byNote, List<Source> sources) {
        StringBuilder sb = new StringBuilder(); int n = 0;
        for (var e : byNote.entrySet()) {
            Hit first = e.getValue().get(0); n++;
            StringBuilder note = new StringBuilder("[" + n + "] " + first.note().title() + " (" + first.note().subject() + " > " + first.note().section() + ")\n");
            for (Hit h : e.getValue()) {
                String t = h.chunk().text(); if (t.length() > MAX_CHUNK_CHARS) t = t.substring(0, MAX_CHUNK_CHARS) + "…";
                note.append(h.chunk().heading().isBlank() ? "" : "Section: " + h.chunk().heading() + "\n").append(t).append("\n\n");
            }
            if (sb.length() + note.length() > MAX_NOTES_CHARS && n > 1) { n--; break; }
            sb.append(note);
            sources.add(new Source(n, first.note().title(), first.note().href(), first.note().subject(), first.note().section(), first.chunk().heading()));
        }
        return sb.toString();
    }

    private List<Turn> cleanHistory(List<Turn> in) {
        List<Turn> out = new ArrayList<>();
        if (in == null) return out;
        for (Turn t : in.subList(Math.max(0, in.size() - MAX_HISTORY), in.size())) {
            if (t == null || t.text() == null || t.text().isBlank() || !("user".equals(t.role()) || "assistant".equals(t.role()))) continue;
            String text = t.text().strip(); int max = t.role().equals("user") ? props.maxMessageChars() : 1500;
            out.add(new Turn(t.role(), text.length() > max ? text.substring(0, max) : text));
        }
        while (!out.isEmpty() && out.get(0).role().equals("assistant")) out.remove(0);   // Gemini needs the first turn to come from the user
        return out;
    }
}

package dev.codetrack.library;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * In-memory BM25 search over the Study Library, cut into heading-sized chunks by frontend/scripts/build-library-chunks.mjs.
 * The data ships inside the jar and is loaded on the first question (not at startup), so a deployment that never uses it pays nothing.
 */
@Component
public class LibraryIndex {
    public record NoteRef(String href, String title, String subject, String section) {}
    public record Chunk(int note, String heading, String text) {}
    public record Hit(NoteRef note, Chunk chunk, double score) {}

    private static final double K1 = 1.2, B = 0.75;
    /** A chunk must contain at least this share of the question's (rarity-weighted) words, or it is not a match: "how do I cook pasta" must not return OS notes because of one common word. */
    static final double MIN_COVERAGE = 0.4;
    private final Resource resource; private volatile State state;

    public LibraryIndex(@Value("classpath:library/chunks.json.gz") Resource resource) { this.resource = resource; }

    /** Test factory: an index over hand-written chunks. */
    public static LibraryIndex of(List<NoteRef> notes, List<Chunk> chunks) { var i = new LibraryIndex(null); i.state = new State(notes, chunks); return i; }

    private State state() {
        State s = state;
        if (s == null) synchronized (this) { if ((s = state) == null) state = s = load(); }
        return s;
    }

    private State load() {
        try (InputStream in = new GZIPInputStream(resource.getInputStream())) {
            JsonNode root = new ObjectMapper().readTree(in);
            List<NoteRef> notes = new ArrayList<>(); List<Chunk> chunks = new ArrayList<>();
            for (JsonNode n : root.get("notes")) notes.add(new NoteRef(n.get(0).asText(), n.get(1).asText(), n.get(2).asText(), n.get(3).asText()));
            for (JsonNode c : root.get("chunks")) chunks.add(new Chunk(c.get(0).asInt(), c.get(1).asText(), c.get(2).asText()));
            return new State(notes, chunks);
        } catch (IOException e) { throw new IllegalStateException("Could not read the library index (library/chunks.json.gz)", e); }
    }

    public int size() { return state().chunks.size(); }

    /** @param focusHref optional note being read: its chunks are preferred (the learner clicked "Ask about this note"). */
    public List<Hit> search(String query, String focusHref, int limit) {
        State s = state();
        Set<String> terms = new LinkedHashSet<>(Text.tokens(query));
        if (terms.isEmpty()) return List.of();
        double[] score = new double[s.chunks.size()], mass = new double[score.length]; int[] matched = new int[score.length];
        double totalMass = 0, unknownIdf = Math.log(1 + (s.chunks.size() + 0.5) / 0.5);   // a word that is nowhere in the library counts as the rarest possible word
        for (String t : terms) {
            int[][] post = s.postings.get(t);   // [docId, weightedTf] pairs stored as two parallel rows
            if (post == null) { totalMass += unknownIdf; continue; }
            int[] docs = post[0], tfs = post[1];
            double idf = Math.log(1 + (s.chunks.size() - docs.length + 0.5) / (docs.length + 0.5));
            totalMass += idf;
            for (int k = 0; k < docs.length; k++) {
                int d = docs[k]; double tf = tfs[k];
                score[d] += idf * (tf * (K1 + 1)) / (tf + K1 * (1 - B + B * s.len[d] / s.avgLen));
                matched[d]++; mass[d] += idf;
            }
        }
        List<Hit> all = new ArrayList<>();
        for (int d = 0; d < score.length; d++) {
            if (matched[d] == 0 || mass[d] / totalMass < MIN_COVERAGE) continue;
            double coverage = 0.55 + 0.45 * matched[d] / terms.size();       // prefer chunks that contain most of the question's words
            double v = score[d] * coverage;
            Chunk c = s.chunks.get(d); NoteRef n = s.notes.get(c.note());
            if (focusHref != null && focusHref.equals(n.href())) v *= 1.6;
            all.add(new Hit(n, c, v));
        }
        all.sort(Comparator.comparingDouble(Hit::score).reversed());
        List<Hit> out = new ArrayList<>(); Map<String, Integer> perNote = new HashMap<>();
        for (Hit h : all) {                                                  // at most 2 chunks per note keeps the answer from quoting one page six times
            if (perNote.merge(h.note().href(), 1, Integer::sum) > 2) continue;
            out.add(h);
            if (out.size() == limit) break;
        }
        return out;
    }

    private static final class State {
        final List<NoteRef> notes; final List<Chunk> chunks; final int[] len; final double avgLen; final Map<String, int[][]> postings;
        State(List<NoteRef> notes, List<Chunk> chunks) {
            this.notes = notes; this.chunks = chunks; this.len = new int[chunks.size()];
            Map<String, List<int[]>> tmp = new HashMap<>(); long total = 0;
            for (int d = 0; d < chunks.size(); d++) {
                Chunk c = chunks.get(d); NoteRef n = notes.get(c.note());
                Map<String, Integer> tf = new HashMap<>(); int length = 0;
                // title words count 3x, heading words 2x, body words 1x
                for (String t : Text.tokens(n.title())) { tf.merge(t, 3, Integer::sum); length += 3; }
                for (String t : Text.tokens(c.heading())) { tf.merge(t, 2, Integer::sum); length += 2; }
                for (String t : Text.tokens(c.text())) { tf.merge(t, 1, Integer::sum); length++; }
                len[d] = Math.max(1, length); total += len[d];
                for (var e : tf.entrySet()) tmp.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(new int[]{d, e.getValue()});
            }
            this.avgLen = chunks.isEmpty() ? 1 : (double) total / chunks.size();
            this.postings = new HashMap<>(tmp.size() * 2);
            for (var e : tmp.entrySet()) {
                int[] docs = new int[e.getValue().size()], tfs = new int[docs.length];
                for (int k = 0; k < docs.length; k++) { docs[k] = e.getValue().get(k)[0]; tfs[k] = e.getValue().get(k)[1]; }
                postings.put(e.getKey(), new int[][]{docs, tfs});
            }
        }
    }

    /** Tokenising shared by indexing and queries, so both sides stem and drop the same words. */
    static final class Text {
        private Text() {}
        private static final Set<String> STOP = new HashSet<>(List.of(
            "a", "an", "the", "is", "are", "was", "were", "be", "been", "of", "in", "on", "at", "to", "for", "and", "or", "as", "by", "with", "from", "that", "this", "it", "its",
            "what", "which", "who", "how", "why", "when", "where", "do", "does", "did", "can", "could", "should", "would", "will", "you", "your", "me", "my", "i", "we", "they", "them",
            "explain", "tell", "give", "show", "about", "between", "difference", "please", "simple", "simply", "example", "examples", "use", "used", "using", "not", "no", "if", "then", "than", "so", "also",
            // Hinglish fillers: they never appear in the (English) notes and would only add noise
            "kya", "hai", "hain", "hota", "hoti", "hote", "kaise", "kyun", "kyu", "kaun", "kab", "kitna", "kahan", "samjhao", "samjha", "samjhaiye", "batao", "bata", "bataiye", "mujhe", "mera", "meri",
            "ko", "ka", "ki", "ke", "se", "me", "mein", "aur", "ya", "nahi", "nhi", "karte", "karta", "karna", "kare", "kaam", "wala", "wali", "iska", "uska", "isme", "isse", "sabse", "bahut", "thoda",
            "sirf", "par", "pe", "toh", "hoga", "tha", "the", "chahiye", "dikhao", "do", "dena", "bhasha", "aasan", "easy", "hindi", "hinglish", "english", "mein", "yeh", "ye", "woh", "wo", "vo", "kuch", "koi"));

        static List<String> tokens(String text) {
            if (text == null) return List.of();
            String t = text.toLowerCase().replace("c++", "cpp").replace("c#", "csharp").replace("i/o", "io").replace("tcp/ip", "tcp ip").replace("o(", " big o ");
            List<String> out = new ArrayList<>(); StringBuilder sb = new StringBuilder();
            for (int i = 0; i <= t.length(); i++) {
                char ch = i < t.length() ? t.charAt(i) : ' ';
                if (ch >= 'a' && ch <= 'z' || ch >= '0' && ch <= '9') { sb.append(ch); continue; }
                if (sb.length() > 1 && !STOP.contains(sb.toString())) out.add(stem(sb.toString()));
                sb.setLength(0);
            }
            return out;
        }

        /** Light suffix stripping: "deadlocks" = "deadlock", "scheduling" = "schedul", "queries" = "query". Good enough for matching, never shown to the learner. */
        static String stem(String w) {
            if (w.length() > 4 && w.endsWith("ies")) return w.substring(0, w.length() - 3) + "y";
            if (w.length() > 5 && w.endsWith("sses")) return w.substring(0, w.length() - 2);
            if (w.length() > 5 && w.endsWith("ing")) return w.substring(0, w.length() - 3);
            if (w.length() > 4 && w.endsWith("ed")) return w.substring(0, w.length() - 2);
            if (w.length() > 3 && w.endsWith("s") && !w.endsWith("ss") && !w.endsWith("us") && !w.endsWith("is")) return w.substring(0, w.length() - 1);
            return w;
        }

        /** Hindi written in Roman letters ("deadlock kya hota hai") or in Devanagari: the question is then rewritten to English keywords before searching. */
        static boolean needsTranslation(String q) {
            for (int i = 0; i < q.length(); i++) if (q.charAt(i) >= 0x0900 && q.charAt(i) <= 0x097F) return true;
            int hits = 0;
            for (String w : q.toLowerCase().split("[^a-z]+")) if (HINGLISH.contains(w)) hits++;
            return hits >= 2;
        }
        enum Lang { ENGLISH, HINGLISH, HINDI }
        private static final Pattern EXPLICIT = Pattern.compile("\\b(?:in|into)\\s+(hinglish|hindi|english|devanagari)\\b|\\b(hinglish|hindi|english)\\s+(?:me|mein)\\b|\\bdevanagari\\b");

        /**
         * The language the answer must be written in. An explicit request ("answer in Hinglish", "English me batao") wins; otherwise it follows the
         * script and words of the question. "Hindi" typed in Roman letters means Roman-letter Hindi (Hinglish); only Devanagari means Devanagari.
         */
        static Lang replyLanguage(String q) {
            String low = q.toLowerCase();
            var m = EXPLICIT.matcher(low);
            String last = null;
            while (m.find()) last = m.group().contains("devanagari") ? "devanagari" : m.group(1) != null ? m.group(1) : m.group(2);
            if (last != null) return switch (last) { case "english" -> Lang.ENGLISH; case "devanagari" -> Lang.HINDI; default -> Lang.HINGLISH; };
            for (int i = 0; i < q.length(); i++) if (q.charAt(i) >= 0x0900 && q.charAt(i) <= 0x097F) return Lang.HINDI;
            return needsTranslation(q) ? Lang.HINGLISH : Lang.ENGLISH;
        }
        private static final Set<String> HINGLISH = new HashSet<>(List.of("kya", "hai", "hain", "hota", "hoti", "hote", "kaise", "kyun", "kyu", "kaun", "kab", "kitna", "kahan", "samjhao", "samjha", "samjhaiye", "batao", "bata", "bataiye",
            "mujhe", "mera", "meri", "nahi", "nhi", "karte", "karta", "karna", "kare", "wala", "wali", "iska", "uska", "isme", "isse", "bahut", "thoda", "sirf", "toh", "hoga", "chahiye", "dikhao", "aur", "ko", "ka", "ki", "ke", "mein", "yeh", "woh", "kuch", "koi", "hindi", "bhasha", "aasan"));
    }
}

package dev.codetrack.library;

import static org.assertj.core.api.Assertions.assertThat;

import dev.codetrack.library.LibraryIndex.Chunk;
import dev.codetrack.library.LibraryIndex.NoteRef;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class LibraryIndexTest {
    private static LibraryIndex small() {
        var notes = List.of(new NoteRef("/library/os/textbook/05-deadlocks", "Deadlocks", "Operating Systems", "Textbook chapters"),
                new NoteRef("/library/os/interview/paging", "Paging", "Operating Systems", "Interview Q&A"),
                new NoteRef("/library/cn/interview/tcp", "TCP", "Computer Networks", "Interview Q&A"));
        var chunks = List.of(
                new Chunk(0, "The Four Conditions", "A deadlock needs mutual exclusion, hold and wait, no preemption and circular wait. Break one condition and deadlock is impossible."),
                new Chunk(0, "Prevention", "Deadlock prevention removes one of the four conditions, for example by ordering the locks."),
                new Chunk(0, "Detection", "Deadlock detection builds a wait-for graph and looks for a cycle."),
                new Chunk(1, "What is paging", "Paging splits memory into fixed-size frames. A page table maps pages to frames."),
                new Chunk(2, "Handshake", "TCP uses a three-way handshake: SYN, SYN-ACK, ACK."));
        return LibraryIndex.of(notes, chunks);
    }

    @Test void ranksTheMatchingNoteFirstAndStemsWords() {
        var hits = small().search("what are the conditions for deadlocks", null, 3);
        assertThat(hits).isNotEmpty();
        assertThat(hits.get(0).note().href()).isEqualTo("/library/os/textbook/05-deadlocks");
        assertThat(hits.get(0).chunk().heading()).isEqualTo("The Four Conditions");
        assertThat(small().search("page table frames", null, 3).get(0).note().title()).isEqualTo("Paging");
    }

    @Test void hinglishFillerWordsAreIgnoredButTheTermIsFound() {
        var hits = small().search("tcp handshake kya hota hai samjhao", null, 3);
        assertThat(hits.get(0).note().href()).isEqualTo("/library/cn/interview/tcp");
    }

    @Test void noMatchAndEmptyQueriesReturnNothing() {
        assertThat(small().search("quantum entanglement", null, 3)).isEmpty();
        assertThat(small().search("what is the", null, 3)).isEmpty();
        assertThat(small().search("   ", null, 3)).isEmpty();
    }

    @Test void atMostTwoChunksPerNoteAndTheFocusNoteIsPreferred() {
        assertThat(small().search("deadlock", null, 6).stream().filter(h -> h.note().title().equals("Deadlocks")).count()).isEqualTo(2);
        var both = small().search("memory deadlock", "/library/os/interview/paging", 1);
        assertThat(both.get(0).note().title()).isEqualTo("Paging");
    }

    @Test void detectsHinglishAndDevanagariButNotPlainEnglish() {
        assertThat(LibraryIndex.Text.needsTranslation("deadlock kya hota hai")).isTrue();
        assertThat(LibraryIndex.Text.needsTranslation("paging ko simple language me samjhao")).isTrue();
        assertThat(LibraryIndex.Text.needsTranslation("explain paging ko")).isFalse();                     // one stray marker is not enough
        assertThat(LibraryIndex.Text.needsTranslation("process aur thread me kya difference hai")).isTrue();
        assertThat(LibraryIndex.Text.needsTranslation("डेडलॉक क्या है")).isTrue();
        assertThat(LibraryIndex.Text.needsTranslation("What is the difference between a process and a thread?")).isFalse();
    }

    @Test void replyLanguageFollowsTheQuestionButExplicitRequestsWin() {
        var T = LibraryIndex.Text.class;
        assertThat(LibraryIndex.Text.replyLanguage("What are the four conditions for a deadlock?")).isEqualTo(LibraryIndex.Text.Lang.ENGLISH);
        assertThat(LibraryIndex.Text.replyLanguage("how can we prevent it?")).isEqualTo(LibraryIndex.Text.Lang.ENGLISH);
        assertThat(LibraryIndex.Text.replyLanguage("deadlock kya hota hai")).isEqualTo(LibraryIndex.Text.Lang.HINGLISH);
        assertThat(LibraryIndex.Text.replyLanguage("Explain paging in Hinglish")).isEqualTo(LibraryIndex.Text.Lang.HINGLISH);
        assertThat(LibraryIndex.Text.replyLanguage("deadlock kya hota hai\n\nPlease answer in English.")).isEqualTo(LibraryIndex.Text.Lang.ENGLISH);
        assertThat(LibraryIndex.Text.replyLanguage("CAP theorem ko Hindi me samjhao")).isEqualTo(LibraryIndex.Text.Lang.HINGLISH);   // Roman letters stay Roman
        assertThat(LibraryIndex.Text.replyLanguage("CAP theorem\n\nPlease answer in Hindi (Devanagari script).")).isEqualTo(LibraryIndex.Text.Lang.HINDI);
        assertThat(LibraryIndex.Text.replyLanguage("डेडलॉक क्या है")).isEqualTo(LibraryIndex.Text.Lang.HINDI);
        assertThat(T).isNotNull();
    }

    @Test void theRealLibraryIndexAnswersCommonQuestions() {
        var real = new LibraryIndex(new ClassPathResource("library/chunks.json.gz"));
        assertThat(real.size()).isGreaterThan(5000);
        assertThat(real.search("what is a deadlock", null, 4)).anyMatch(h -> h.note().href().contains("deadlock"));
        assertThat(real.search("paging vs segmentation", null, 4)).anyMatch(h -> h.note().href().contains("paging") || h.note().href().contains("segmentation"));
        assertThat(real.search("CAP theorem consistency availability", null, 4)).anyMatch(h -> h.note().href().contains("cap"));
        assertThat(real.search("normalization 3NF BCNF", null, 4)).anyMatch(h -> h.note().subject().startsWith("DBMS"));
        assertThat(real.search("TCP three way handshake", null, 4)).anyMatch(h -> h.note().subject().startsWith("Computer Networks"));
        assertThat(real.search("consistent hashing", null, 3).get(0).note().href()).contains("consistent-hashing");
        assertThat(real.search("Paging aur segmentation me kya difference hai", null, 4)).anyMatch(h -> h.note().href().contains("segmentation"));
    }
}

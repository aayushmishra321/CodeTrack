package dev.codetrack.dataset;

import static org.assertj.core.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class SourceFileParserTest {
    private static byte[] b(String s) { return s.getBytes(StandardCharsets.UTF_8); }
    private static final String H6 = "Difficulty,Title,Frequency,Acceptance Rate,Link,Topics\n";
    private static final String H5 = "Difficulty,Title,Frequency,Acceptance Rate,Link\n";

    @Test void parsesQuotedTopicsSpecialCharsAndBom() throws Exception {
        String csv = "\uFEFF" + H6 + "EASY,\"Pow(x, n) – “café”\",100.0,0.0058,https://leetcode.com/problems/powx-n,\"Math, Recursion\"\n";
        var r = SourceFileParser.parse(b(csv));
        assertThat(r.rows()).hasSize(1);
        assertThat(r.rows().get(0).title()).isEqualTo("Pow(x, n) – “café”");
        assertThat(r.rows().get(0).topics()).containsExactly("Math", "Recursion");
        assertThat(r.issues()).isEmpty();
    }

    @Test void fileWithoutTopicsColumnIsValid() throws Exception {
        var r = SourceFileParser.parse(b(H5 + "MEDIUM,Two Sum,50,0.1,https://leetcode.com/problems/two-sum\n"));
        assertThat(r.hasTopicsColumn()).isFalse();
        assertThat(r.rows().get(0).topics()).isEmpty();
    }

    @Test void emptyTopicsCellGivesNoTopics() throws Exception {
        var r = SourceFileParser.parse(b(H6 + "HARD,X,5,0.1,https://leetcode.com/problems/x,\n"));
        assertThat(r.rows()).hasSize(1);
        assertThat(r.rows().get(0).topics()).isEmpty();
    }

    @Test void normalisesLinks() throws Exception {
        String csv = H5 + "EASY,A,5,0.1,https://leetcode.com/problems/Two-Sum/\n"
                + "EASY,B,5,0.1,https://leetcode.com/problems/two-sum/description/?envType=x\n";
        var r = SourceFileParser.parse(b(csv));
        assertThat(r.rows().get(0).urlNormalized()).isEqualTo("https://leetcode.com/problems/two-sum");
        assertThat(r.rows()).hasSize(1);                                    // second is the same problem
        assertThat(r.issues()).extracting(SourceFileParser.Issue::code).containsExactly("DUPLICATE_IN_FILE");
    }

    @Test void rejectsBadRowsButKeepsGoodOnes() throws Exception {
        String csv = H5
                + "EASY,Good,5,0.1,https://leetcode.com/problems/good\n"
                + "TRIVIAL,Bad difficulty,5,0.1,https://leetcode.com/problems/a\n"
                + "EASY,,5,0.1,https://leetcode.com/problems/b\n"
                + "EASY,Bad freq,abc,0.1,https://leetcode.com/problems/c\n"
                + "EASY,Zero freq,0,0.1,https://leetcode.com/problems/d\n"
                + "EASY,Bad link,5,0.1,https://example.com/problems/e\n"
                + "EASY,Not a problem,5,0.1,https://leetcode.com/contest/f\n"
                + "EASY,Too few cols,5\n";
        var r = SourceFileParser.parse(b(csv));
        assertThat(r.rows()).extracting(SourceFileParser.Row::slug).containsExactly("good");
        assertThat(r.rowsRead()).isEqualTo(8);
        assertThat(r.skipped()).isEqualTo(7);
        assertThat(r.issues()).extracting(SourceFileParser.Issue::code)
                .containsExactly("INVALID_DIFFICULTY", "MISSING_TITLE", "INVALID_FREQUENCY", "INVALID_FREQUENCY", "INVALID_LINK", "INVALID_LINK", "COLUMN_COUNT");
    }

    @Test void badAcceptanceIsWarningNotSkip() throws Exception {
        var r = SourceFileParser.parse(b(H5 + "EASY,A,5,n/a,https://leetcode.com/problems/a\n"));
        assertThat(r.rows()).hasSize(1);
        assertThat(r.rows().get(0).acceptanceRaw()).isNull();
        assertThat(r.issues()).extracting(SourceFileParser.Issue::severity).containsExactly("WARNING");
        assertThat(r.skipped()).isZero();
    }

    @Test void rejectsInvalidUtf8AndMissingColumns() {
        assertThatThrownBy(() -> SourceFileParser.parse(new byte[]{'a', ',', (byte) 0xC3, (byte) 0x28}))
                .isInstanceOf(SourceFileParser.FileRejected.class).extracting("code").isEqualTo("INVALID_ENCODING");
        assertThatThrownBy(() -> SourceFileParser.parse(b("Title,Link\nA,b\n")))
                .isInstanceOf(SourceFileParser.FileRejected.class).extracting("code").isEqualTo("MISSING_COLUMNS");
    }

    @Test void headerOnlyFileHasNoRows() throws Exception {
        assertThat(SourceFileParser.parse(b(H6)).rows()).isEmpty();
    }

    @Test void periodsMapFromFileNames() {
        assertThat(Period.fromFileName("4. More Than Six Months.csv")).contains(Period.MORE_THAN_SIX_MONTHS);
        assertThat(Period.fromFileName("notes.txt")).isEmpty();
        assertThat(List.of(Period.values())).hasSize(5);
    }
}

package dev.codetrack.revision;

import static dev.codetrack.revision.RevisionPolicy.Outcome.*;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RevisionPolicyTest {
    @Test void firstReviewIsSoonerWhenHintsOrLowConfidence() {
        assertThat(RevisionPolicy.initialInterval(true, 5)).isEqualTo(1);
        assertThat(RevisionPolicy.initialInterval(false, 1)).isEqualTo(1);
        assertThat(RevisionPolicy.initialInterval(false, 3)).isEqualTo(2);
        assertThat(RevisionPolicy.initialInterval(false, 5)).isEqualTo(3);
        assertThat(RevisionPolicy.initialInterval(false, null)).isEqualTo(3);
        assertThat(RevisionPolicy.initialReason(true, 5)).isEqualTo("USED_HINTS");
        assertThat(RevisionPolicy.initialReason(false, 2)).isEqualTo("LOW_CONFIDENCE");
        assertThat(RevisionPolicy.initialReason(false, 4)).isEqualTo("SOLVED");
    }
    @Test void againAlwaysResetsToOneDay() { assertThat(RevisionPolicy.next(60, AGAIN)).isEqualTo(1); }
    @Test void intervalsGrowAndAreOrderedByOutcome() {
        for (int cur : new int[]{1, 2, 7, 30}) {
            assertThat(RevisionPolicy.next(cur, HARD)).isLessThanOrEqualTo(RevisionPolicy.next(cur, GOOD));
            assertThat(RevisionPolicy.next(cur, GOOD)).isLessThanOrEqualTo(RevisionPolicy.next(cur, EASY));
        }
        assertThat(RevisionPolicy.next(1, GOOD)).isEqualTo(2);
        assertThat(RevisionPolicy.next(10, GOOD)).isEqualTo(22);
        assertThat(RevisionPolicy.next(1, HARD)).isEqualTo(1);
        assertThat(RevisionPolicy.next(0, EASY)).isEqualTo(4);
    }
    @Test void capped() { assertThat(RevisionPolicy.next(170, EASY)).isEqualTo(RevisionPolicy.MAX_DAYS); }
}

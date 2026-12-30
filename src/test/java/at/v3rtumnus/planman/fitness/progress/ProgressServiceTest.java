package at.v3rtumnus.planman.fitness.progress;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ProgressServiceTest {

    private static ProgressService.WeekRow week(String state) {
        return new ProgressService.WeekRow("KW", List.of(), 0, state);
    }

    @Test
    void streakCountsBackAndNeutralWeeksDoNotBreakIt() {
        assertThat(ProgressService.streak(List.of())).isZero();
        assertThat(ProgressService.streak(List.of(week("ok"), week("missed"), week("ok"), week("neutral"),
                week("ok"), week("current")))).isEqualTo(2);
        assertThat(ProgressService.streak(List.of(week("ok"), week("missed")))).isZero();
        assertThat(ProgressService.best(List.of(week("ok"), week("ok"), week("neutral"), week("ok"), week("missed"),
                week("ok")))).isEqualTo(3);
    }
}

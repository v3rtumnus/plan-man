package at.v3rtumnus.planman.fitness.engine;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static at.v3rtumnus.planman.fitness.engine.EngineFixture.CATALOG;
import static at.v3rtumnus.planman.fitness.engine.EngineFixture.GEAR;
import static org.assertj.core.api.Assertions.assertThat;

class LadderTest {

    @Test
    void repsThenTheNextDumbbellStepStartsTheRangeAgain() {
        Catalog.Exercise squat = CATALOG.get("goblet-squat");
        int width = squat.repMax() - squat.repMin() + 1;
        int at10 = Ladder.position(squat, GEAR, Load.dumbbell("10"), squat.repMin(), null);
        assertThat(Ladder.position(squat, GEAR, Load.dumbbell("10"), squat.repMin() + 2, null)).isEqualTo(at10 + 2);
        assertThat(Ladder.position(squat, GEAR, Load.dumbbell("11.5"), squat.repMin(), null)).isEqualTo(at10 + width);
        // top of the range at 10 kg → bottom of the range at 11,5 kg: one step
        assertThat(Ladder.position(squat, GEAR, Load.dumbbell("11.5"), squat.repMin(), null)
                - Ladder.position(squat, GEAR, Load.dumbbell("10"), squat.repMax(), null)).isEqualTo(1);
        // reps outside the range count as its ends
        assertThat(Ladder.position(squat, GEAR, Load.dumbbell("10"), squat.repMax() + 5, null))
                .isEqualTo(at10 + width - 1);
        assertThat(Ladder.top(squat, GEAR)).isEqualTo(Ladder.position(squat, GEAR, Load.dumbbell("24"),
                squat.repMax(), null));
    }

    @Test
    void bandGripsAndLevelsAreSteps() {
        Catalog.Exercise e = CATALOG.exercises().stream().filter(x -> x.loadModel() == ExerciseLoadModel.BAND
                && !x.timed()).findFirst().orElseThrow();
        int width = e.repMax() - e.repMin() + 1;
        Load green = EngineFixture.band("Grün", 1);
        assertThat(Ladder.position(e, GEAR, green, e.repMin(), null)).isZero();
        assertThat(Ladder.position(e, GEAR, EngineFixture.band("Grün", 2), e.repMin(), null)).isEqualTo(width);
        assertThat(Ladder.position(e, GEAR, GEAR.up(EngineFixture.band("Grün", 3)).orElseThrow(), e.repMin(), null))
                .isEqualTo(3 * width);
        assertThat(Ladder.top(e, GEAR)).isEqualTo(GEAR.bandLevels().size() * 3 * width - 1);
    }

    @Test
    void holdsAndBodyweight() {
        Catalog.Exercise hold = CATALOG.exercises().stream().filter(Catalog.Exercise::timed).findFirst().orElseThrow();
        assertThat(Ladder.position(hold, GEAR, Load.NONE, null, 30)).isEqualTo(6);
        assertThat(Ladder.top(hold, GEAR)).isEqualTo(hold.secondsMax() / Ladder.HOLD_STEP);
        Catalog.Exercise pushUp = CATALOG.get("push-up");
        assertThat(Ladder.position(pushUp, GEAR, Load.NONE, pushUp.repMin() + 3, null)).isEqualTo(3);
        assertThat(Ladder.top(pushUp, GEAR)).isEqualTo(pushUp.repMax() - pushUp.repMin());
    }

    @Test
    void strengthIsTheBestSetsE1rm() {
        SessionLog.SetResult light = new SessionLog.SetResult(1, "goblet-squat", 1, 10, 2, null, null,
                Load.dumbbell("10"), null);
        SessionLog.SetResult heavy = new SessionLog.SetResult(1, "goblet-squat", 2, 8, 2, null, null,
                Load.dumbbell("13.5"), null);
        assertThat(Strength.best(GEAR, List.of(light, heavy), Load.NONE)).isSameAs(heavy);
        // 13,5 × (1 + 10/30) = 18
        assertThat(Strength.e1rm(GEAR, List.of(light, heavy), Load.NONE)).isEqualByComparingTo(new BigDecimal("18"));
        assertThat(Strength.e1rm(GEAR, List.of(), Load.NONE)).isNull();
    }
}

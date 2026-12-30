package at.v3rtumnus.planman.fitness.engine;

import org.junit.jupiter.api.Test;

import java.util.List;

import static at.v3rtumnus.planman.fitness.engine.EngineFixture.CATALOG;
import static org.assertj.core.api.Assertions.assertThat;

class NextStepTest {

    private static EngineInput input() {
        return new EngineFixture.In().build();
    }

    private static ExerciseState state(String slug, Load load, Integer reps, Integer seconds) {
        Catalog.Exercise e = CATALOG.get(slug);
        return ExerciseState.start(e, load, reps, seconds, false);
    }

    @Test
    void dumbbellPipsTargetAndTheNextStep() {
        Catalog.Exercise press = CATALOG.get("floor-press");
        NextStep n = NextStep.of(input(), List.of(), press, state("floor-press", Load.dumbbell("11.5"), 9, null))
                .orElseThrow();
        assertThat(n.nowDe()).isEqualTo("2 × 11,5 kg");
        assertThat(n.unit()).isEqualTo("Wdh.");
        assertThat(n.pips()).extracting(NextStep.Pip::value).containsExactly(8, 9, 10, 11, 12);
        assertThat(n.pips()).extracting(NextStep.Pip::state).containsExactly("done", "next", "open", "open", "open");
        assertThat(n.nextDe()).isEqualTo("2 × 13,5 kg");
        // 9 → 10 → 11 → 12 → up: 4 sessions at +1; 9 → 11 → 12 → up: 3 at +2
        assertThat(n.sessions()).isEqualTo(4);
        assertThat(n.sessionsFast()).isEqualTo(3);
        assertThat(n.textDe()).isEqualTo("noch 4 erfolgreiche Einheiten bis 2 × 13,5 kg (3 mit viel Reserve)");
    }

    @Test
    void atTheTopOfTheRangeOneSessionIsLeft() {
        Catalog.Exercise row = CATALOG.get("one-arm-row");
        NextStep n = NextStep.of(input(), List.of(), row, state("one-arm-row", Load.dumbbell("13.5"), row.repMax(),
                null)).orElseThrow();
        assertThat(n.pips().getLast().state()).isEqualTo("next");
        assertThat(n.textDe()).isEqualTo("noch 1 erfolgreiche Einheit bis 16 kg");
    }

    @Test
    void atTheHeaviestDumbbellTheTechniqueComesNext() {
        Catalog.Exercise squat = CATALOG.get("goblet-squat");
        NextStep n = NextStep.of(input(), List.of(), squat, state("goblet-squat", Load.dumbbell("24"), 10, null))
                .orElseThrow();
        assertThat(n.nextDe()).isEqualTo(Technique.SLOW_ECCENTRIC.labelDe());
    }

    @Test
    void bandsStepByGrip() {
        Load green = EngineFixture.band("Grün", 1);
        NextStep n = NextStep.of(input(), List.of(), CATALOG.get("face-pull-seated"),
                state("face-pull-seated", green, 15, null)).orElseThrow();
        assertThat(n.nextDe()).isEqualTo("Grün · Griff kurz");
    }

    @Test
    void holdsStepBy5Seconds() {
        Catalog.Exercise plank = CATALOG.get("copenhagen-plank");
        NextStep n = NextStep.of(input(), List.of(), plank, state("copenhagen-plank", Load.NONE, null, 15))
                .orElseThrow();
        assertThat(n.unit()).isEqualTo("s");
        assertThat(n.pips()).extracting(NextStep.Pip::value).startsWith(plank.secondsMin()).endsWith(plank.secondsMax());
        assertThat(n.pips()).filteredOn(p -> p.state().equals("next")).extracting(NextStep.Pip::value)
                .containsExactly(15);
        assertThat(n.sessions()).isEqualTo((plank.secondsMax() - 15) / 5 + 1);
    }

    @Test
    void calibratingHasNoCount() {
        Catalog.Exercise press = CATALOG.get("floor-press");
        ExerciseState s = ExerciseState.start(press, Load.dumbbell("11.5"), 8, null, true);
        assertThat(NextStep.of(input(), List.of(), press, s).orElseThrow().textDe())
                .isEqualTo("Erste Einheit: das Ziel kommt aus deinem Ergebnis");
    }
}

package at.v3rtumnus.planman.fitness.engine;

import at.v3rtumnus.planman.fitness.engine.EngineEvent.Type;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.PlannedExercise;
import at.v3rtumnus.planman.fitness.engine.SessionLog.SetResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static at.v3rtumnus.planman.fitness.engine.EngineFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class ProgressionTest {

    private static Progression.Result evaluate(ExerciseState state, List<SetResult> sets) {
        return evaluate(new In().state(state).build(), state, sets, 2);
    }

    private static Progression.Result evaluate(EngineInput in, ExerciseState state, List<SetResult> sets, int rir) {
        PlannedExercise planned = planned(state.exercise(), state.load(), rir);
        return Progression.evaluate(in, in.templates().values(), planned, state, sets, WEDNESDAY);
    }

    @Test
    @DisplayName("T1 reps up")
    void repsUp() {
        Progression.Result r = evaluate(db("floor-press", "10", 10), sets("floor-press", Load.dumbbell("10"), 2, 10, 10, 10));

        assertThat(r.state().targetReps()).isEqualTo(11);
        assertThat(r.state().load()).isEqualTo(Load.dumbbell("10"));
        assertThat(r.events()).extracting(EngineEvent::type).containsExactly(Type.PROGRESS_REPS);
        assertThat(r.events().getFirst().messageDe()).isEqualTo("Floor Press: nächstes Mal 11 Wdh.");
        assertThat(r.state().exposures()).isEqualTo(1);
        assertThat(r.state().bestE1rm()).isEqualByComparingTo("14.00");
        assertThat(r.state().lastProgressOn()).isEqualTo(WEDNESDAY);
    }

    @Test
    @DisplayName("Reps +2 with 3 in reserve, never above the range")
    void repsUpByTwo() {
        assertThat(evaluate(db("floor-press", "10", 9), sets("floor-press", Load.dumbbell("10"), 3, 9, 9, 9))
                .state().targetReps()).isEqualTo(11);
        assertThat(evaluate(db("floor-press", "10", 11), sets("floor-press", Load.dumbbell("10"), 3, 11, 11, 11))
                .state().targetReps()).isEqualTo(12);
    }

    @Test
    @DisplayName("T2 load up on a real step, target from e1RM")
    void loadUp() {
        Progression.Result r = evaluate(db("goblet-squat", "16", 15), sets("goblet-squat", Load.dumbbell("16"), 2, 15, 15, 15));

        assertThat(r.state().load()).isEqualTo(Load.dumbbell("18"));
        assertThat(r.state().targetReps()).isEqualTo(9);
        assertThat(r.events()).singleElement().satisfies(e -> {
            assertThat(e.type()).isEqualTo(Type.PROGRESS_LOAD);
            assertThat(e.messageDe()).isEqualTo("Goblet Squat: nächstes Mal 18 kg, 9 Wdh.");
        });
    }

    @Test
    @DisplayName("T3 uneven steps: 11.5 → 13.5, never 12.5")
    void unevenSteps() {
        Progression.Result r = evaluate(db("seated-shoulder-press", "11.5", 12),
                sets("seated-shoulder-press", Load.dumbbell("11.5"), 1, 12, 12, 12));

        assertThat(r.state().load()).isEqualTo(Load.dumbbell("13.5"));
        assertThat(r.events().getFirst().messageDe()).startsWith("Schulterdrücken sitzend: nächstes Mal 2 × 13,5 kg");
    }

    @Test
    @DisplayName("T4 top reached at RIR 0: hold load and target")
    void topAtRirZero() {
        Load load = Load.dumbbell("16");
        List<SetResult> sets = List.of(set("goblet-squat", 15, 1, load), set("goblet-squat", 15, 1, load),
                set("goblet-squat", 15, 0, load));

        Progression.Result r = evaluate(db("goblet-squat", "16", 15), sets);

        assertThat(r.state().load()).isEqualTo(load);
        assertThat(r.state().targetReps()).isEqualTo(15);
        assertThat(r.state().missCount()).isZero();
        assertThat(r.events()).isEmpty();
    }

    @Test
    @DisplayName("Two misses: one step down, target rep_min + 2")
    void loadDown() {
        ExerciseState state = db("floor-press", "10", 10);
        List<SetResult> missed = sets("floor-press", Load.dumbbell("10"), 0, 8, 7, 6);

        Progression.Result first = evaluate(state, missed);
        assertThat(first.state().missCount()).isEqualTo(1);
        assertThat(first.state().load()).isEqualTo(Load.dumbbell("10"));

        Progression.Result second = evaluate(first.state(), missed);
        assertThat(second.state().load()).isEqualTo(Load.dumbbell("9"));
        assertThat(second.state().targetReps()).isEqualTo(10);
        assertThat(second.state().missCount()).isZero();
        assertThat(second.events().getFirst().messageDe()).isEqualTo("Floor Press: nächstes Mal 2 × 9 kg, 10 Wdh.");
        assertThat(second.state().stallCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Misses on the lightest step stay there")
    void loadDownAtBottom() {
        ExerciseState state = db("floor-press", "2.5", 10).withMissCount(1);

        Progression.Result r = evaluate(state, sets("floor-press", Load.dumbbell("2.5"), 0, 5, 5, 5));

        assertThat(r.state().load()).isEqualTo(Load.dumbbell("2.5"));
        assertThat(r.state().targetReps()).isEqualTo(8);
        assertThat(r.events().getFirst().messageDe()).isEqualTo("Floor Press: nächstes Mal 8 Wdh.");
    }

    @Test
    @DisplayName("T7 band progression: grip 2 → 3 → next level at grip 1, reps reset")
    void bands() {
        ExerciseState state = bandState("face-pull-seated", "Grün", 1, 20);

        Progression.Result grip2 = evaluate(state, sets("face-pull-seated", band("Grün", 1), 2, 20, 20));
        assertThat(grip2.state().load()).isEqualTo(band("Grün", 2));
        assertThat(grip2.state().targetReps()).isEqualTo(15);
        assertThat(grip2.events().getFirst().messageDe())
                .isEqualTo("Face Pull sitzend (Band): nächstes Mal Grün · Griff kurz, 15 Wdh.");

        Progression.Result grip3 = evaluate(grip2.state().withTargetReps(20),
                sets("face-pull-seated", band("Grün", 2), 2, 20, 20));
        assertThat(grip3.state().load()).isEqualTo(band("Grün", 3));

        Progression.Result blue = evaluate(grip3.state().withTargetReps(20),
                sets("face-pull-seated", band("Grün", 3), 2, 20, 20));
        assertThat(blue.state().load()).isEqualTo(band("Blau", 1));
        assertThat(blue.state().targetReps()).isEqualTo(15);
    }

    @Test
    @DisplayName("T22 the logged load counts, not the regenerated plan")
    void loggedLoadCounts() {
        ExerciseState state = db("goblet-squat", "18", 15);
        PlannedExercise planVersion2 = planned("goblet-squat", Load.dumbbell("18"), 2);
        EngineInput in = new In().state(state).build();

        Progression.Result r = Progression.evaluate(in, in.templates().values(), planVersion2, state,
                sets("goblet-squat", Load.dumbbell("16"), 2, 15, 15, 15), WEDNESDAY);

        assertThat(r.state().load()).isEqualTo(Load.dumbbell("18"));
        assertThat(r.events().getFirst().messageDe()).startsWith("Goblet Squat: nächstes Mal 18 kg");
    }

    @Test
    @DisplayName("Sets without results and non-progressive sessions leave the state alone")
    void noProgression() {
        ExerciseState state = db("goblet-squat", "16", 12);
        assertThat(evaluate(state, List.of(new SetResult(0, "goblet-squat", 1, null, null, null, null, null, null)))
                .state()).isEqualTo(state);

        PlannedExercise reentry = new PlannedExercise(1, "goblet-squat", "A1", Load.dumbbell("13.5"), "13,5 kg", 1,
                Technique.NORMAL, List.of(), false, null, null);
        EngineInput in = new In().state(state).build();
        Progression.Result r = Progression.evaluate(in, in.templates().values(), reentry, state,
                sets("goblet-squat", Load.dumbbell("13.5"), 3, 12, 12), WEDNESDAY);
        // D20: the lighter re-entry dose does not become the stored load
        assertThat(r.state().load()).isEqualTo(Load.dumbbell("16"));
        assertThat(r.state().targetReps()).isEqualTo(12);
        assertThat(r.state().exposures()).isEqualTo(1);
        assertThat(r.events()).isEmpty();
    }

    @Test
    @DisplayName("Calibration: no miss, the result sets the target")
    void calibration() {
        ExerciseState state = db("bulgarian-split-squat", "10", 8).withCalibrating(true);

        Progression.Result r = evaluate(state, sets("bulgarian-split-squat", Load.dumbbell("10"), 0, 6, 5));

        assertThat(r.state().calibrating()).isFalse();
        assertThat(r.state().missCount()).isZero();
        assertThat(r.state().targetReps()).isEqualTo(8);

        ExerciseState bodyweight = bodyweight("dead-bug", 8).withCalibrating(true);
        assertThat(evaluate(bodyweight, sets("dead-bug", Load.NONE, 2, 11, 10)).state().targetReps()).isEqualTo(10);
    }

    @Test
    @DisplayName("T26 hold progression: +5 s, +10 s, hold, −5 s after two misses, side plank at 60 s")
    void holdProgression() {
        ExerciseState state = hold("plank", 45);

        ExerciseState s50 = evaluate(state, holds("plank", 10, 45, 45)).state();
        assertThat(s50.targetSeconds()).isEqualTo(50);
        Progression.Result r60 = evaluate(s50, holds("plank", 20, 50, 50));
        assertThat(r60.state().targetSeconds()).isEqualTo(60);
        assertThat(r60.events().getFirst().messageDe()).isEqualTo("Unterarmstütz: nächstes Mal 60 s.");
        ExerciseState held = evaluate(r60.state(), holds("plank", 0, 60, 60)).state();
        assertThat(held.targetSeconds()).isEqualTo(60);
        ExerciseState miss = evaluate(held, holds("plank", 0, 40, 38)).state();
        assertThat(miss.targetSeconds()).isEqualTo(60);
        assertThat(miss.missCount()).isEqualTo(1);
        Progression.Result r55 = evaluate(miss, holds("plank", 0, 40, 38));
        assertThat(r55.state().targetSeconds()).isEqualTo(55);
        assertThat(r55.events().getFirst().type()).isEqualTo(Type.LOAD_DOWN);

        Progression.Result side = evaluate(hold("plank", 60), holds("plank", 10, 60, 60));
        assertThat(side.switched().exercise()).isEqualTo("side-plank");
        assertThat(side.switched().targetSeconds()).isEqualTo(20);
        assertThat(side.switched().calibrating()).isTrue();
        assertThat(side.events().getFirst().messageDe())
                .isEqualTo("Unterarmstütz → Seitstütz (20 s), Haltezeit prüfen.");

        ExerciseState calibrated = evaluate(side.switched(), holds("side-plank", 0, 33, 31)).state();
        assertThat(calibrated.targetSeconds()).isEqualTo(30);
        assertThat(calibrated.calibrating()).isFalse();
    }

    @Test
    @DisplayName("T5 ceiling at 24 kg: technique ladder, then Bulgarian split squat at 24 × 0.4 → 10 kg")
    void ceiling() {
        In in = new In();
        in.templates.remove("B");
        in.states.remove("bulgarian-split-squat");
        ExerciseState state = db("goblet-squat", "24", 15);
        List<SetResult> top = sets("goblet-squat", Load.dumbbell("24"), 1, 15, 15, 15);

        Progression.Result slow = evaluate(in.state(state).build(), state, top, 2);
        assertThat(slow.state().technique()).isEqualTo(Technique.SLOW_ECCENTRIC);
        assertThat(slow.state().targetReps()).isEqualTo(8);
        assertThat(slow.events().getFirst().messageDe())
                .isEqualTo("Goblet Squat: oberste Stufe erreicht, jetzt 3 Sekunden absenken.");
        ExerciseState pause = evaluate(in.build(), slow.state().withTargetReps(15), top, 2).state();
        assertThat(pause.technique()).isEqualTo(Technique.PAUSE);
        ExerciseState oneAndHalf = evaluate(in.build(), pause.withTargetReps(15), top, 2).state();
        assertThat(oneAndHalf.technique()).isEqualTo(Technique.ONE_AND_HALF);

        Progression.Result bulgarian = evaluate(in.build(), oneAndHalf.withTargetReps(15), top, 2);
        assertThat(bulgarian.switched().exercise()).isEqualTo("bulgarian-split-squat");
        assertThat(bulgarian.switched().load()).isEqualTo(Load.dumbbell("10"));
        assertThat(bulgarian.switched().calibrating()).isTrue();
        assertThat(bulgarian.events()).extracting(EngineEvent::type).containsExactly(Type.VARIATION_SWITCH);
    }

    @Test
    @DisplayName("Ceiling switch keeps an existing state of the harder variation")
    void ceilingKeepsState() {
        ExerciseState state = db("goblet-squat", "24", 15).withTechnique(Technique.ONE_AND_HALF);

        Progression.Result r = evaluate(state, sets("goblet-squat", Load.dumbbell("24"), 1, 15, 15));

        assertThat(r.switched()).isEqualTo(new In().states.get("bulgarian-split-squat"));
    }

    @Test
    @DisplayName("T31 row at 24 kg: technique ladder, no switch to the two-dumbbell row")
    void rowCeiling() {
        ExerciseState state = db("one-arm-row", "24", 12);
        List<SetResult> top = sets("one-arm-row", Load.dumbbell("24"), 1, 12, 12);

        assertThat(evaluate(state, top).state().technique()).isEqualTo(Technique.SLOW_ECCENTRIC);
        Progression.Result end = evaluate(state.withTechnique(Technique.ONE_AND_HALF), top);
        assertThat(end.switched()).isNull();
        assertThat(end.events()).singleElement().satisfies(e -> {
            assertThat(e.type()).isEqualTo(Type.STALL_NO_OPTION);
            assertThat(e.messageDe()).contains("Block-Review");
        });
    }

    @Test
    @DisplayName("Bodyweight at the top of the range goes up the technique ladder")
    void bodyweightCeiling() {
        Progression.Result r = evaluate(bodyweight("dead-bug", 12), sets("dead-bug", Load.NONE, 2, 12, 12));

        assertThat(r.state().technique()).isEqualTo(Technique.SLOW_ECCENTRIC);
        assertThat(r.state().bestE1rm()).isNull();
    }

    @Test
    @DisplayName("Sliding leg curl: at the top of the range straight to the next rung; never to the switched-off Nordic")
    void hamstringNextRung() {
        Progression.Result r = evaluate(bodyweight("sliding-leg-curl-eccentric", 8),
                sets("sliding-leg-curl-eccentric", Load.NONE, 1, 8, 8, 8));

        assertThat(r.state().technique()).isEqualTo(Technique.NORMAL);
        assertThat(r.switched()).extracting(ExerciseState::exercise, ExerciseState::targetReps,
                ExerciseState::calibrating).containsExactly("sliding-leg-curl", 6, true);
        assertThat(r.events()).extracting(EngineEvent::type).containsExactly(Type.VARIATION_SWITCH);

        Progression.Result below = evaluate(bodyweight("sliding-leg-curl-eccentric", 6),
                sets("sliding-leg-curl-eccentric", Load.NONE, 2, 6, 6, 6));
        assertThat(below.state().targetReps()).isEqualTo(7);
        assertThat(below.switched()).isNull();

        Progression.Result last = evaluate(bodyweight("sliding-leg-curl-single", 8),
                sets("sliding-leg-curl-single", Load.NONE, 1, 8, 8, 8));
        assertThat(last.switched()).isNull();
    }

    @Test
    @DisplayName("Last Nordic rung: technique ladder, then a topic for the block review")
    void nordicLastRung() {
        Progression.Result r = evaluate(bodyweight("nordic-curl-full", 5), sets("nordic-curl-full", Load.NONE, 1, 5, 5));

        assertThat(r.state().technique()).isEqualTo(Technique.SLOW_ECCENTRIC);
        assertThat(r.switched()).isNull();
    }

    @Test
    @DisplayName("Copenhagen: 30 s with reserve → long lever (hold) → dynamic adduction (reps)")
    void copenhagenRungs() {
        Progression.Result toLong = evaluate(hold("copenhagen-plank-short", 30),
                holds("copenhagen-plank-short", 10, 30, 30));
        assertThat(toLong.switched()).extracting(ExerciseState::exercise, ExerciseState::targetSeconds)
                .containsExactly("copenhagen-plank", 15);

        In in = new In().state(hold("copenhagen-plank", 30));
        in.templates.put("A", in.templates.get("A").replacing("copenhagen-plank-short", "copenhagen-plank"));
        Progression.Result toReps = evaluate(in.build(), hold("copenhagen-plank", 30),
                holds("copenhagen-plank", 10, 30, 30), 2);
        assertThat(toReps.switched()).extracting(ExerciseState::exercise, ExerciseState::targetReps,
                ExerciseState::targetSeconds).containsExactly("copenhagen-adduction", 4, null);

        Progression.Result up = evaluate(hold("copenhagen-plank-short", 20),
                holds("copenhagen-plank-short", 10, 20, 20));
        assertThat(up.state().targetSeconds()).isEqualTo(25);
    }

    @Test
    void e1rmAndRepsAt() {
        assertThat(Progression.e1rm(GEAR, sets("x", Load.dumbbell("16"), 2, 12), null)).isEqualByComparingTo("23.47");
        assertThat(Progression.e1rm(GEAR, sets("x", Load.NONE, 2, 12), Load.NONE)).isNull();
        assertThat(Progression.repsAt(new BigDecimal("23.47"), new BigDecimal("18"), 2)).isEqualTo(7);
        assertThat(Progression.rir(new SetResult(0, "x", 1, 10, null, null, null, null, null))).isZero();
    }

    // --- phase 2a: stall ladder below the ceiling (§ 4.6.1)

    /** Three exposures without e1RM progress: the third one triggers the ladder. */
    private static ExerciseState stalled(ExerciseState s) {
        return s.withBestE1rm(new BigDecimal("40")).withStallCount(Progression.STALL_EXPOSURES - 1);
    }

    @Test
    @DisplayName("T6 stall: the rep range switches once per block, load from the e1RM")
    void stallSwitchesTheRange() {
        Progression.Result r = evaluate(stalled(db("floor-press", "10", 10)),
                sets("floor-press", Load.dumbbell("10"), 0, 10, 10, 10));

        assertThat(r.events()).extracting(EngineEvent::type).containsExactly(Type.STALL_RANGE);
        assertThat(r.state().repMin()).isEqualTo(12);
        assertThat(r.state().repMax()).isEqualTo(15);
        assertThat(r.state().targetReps()).isBetween(12, 15);
        assertThat(r.state().load().kg()).isLessThan(new BigDecimal("10"));
        assertThat(r.state().rangeSwitchedBlock()).isEqualTo(1);
        assertThat(r.state().stallCount()).isZero();
        assertThat(r.events().getFirst().messageDe()).startsWith("Floor Press: Stillstand, neuer Bereich 12–15 Wdh., "
                + "nächstes Mal 2 × ");

        // a range above 12 reps goes down to 6–10, the load up
        Progression.Result rdl = evaluate(stalled(db("romanian-deadlift", "10", 15)),
                sets("romanian-deadlift", Load.dumbbell("10"), 0, 15, 15));
        assertThat(rdl.state().repMin()).isEqualTo(6);
        assertThat(rdl.state().repMax()).isEqualTo(10);
        assertThat(rdl.state().load().kg()).isGreaterThan(new BigDecimal("10"));
    }

    @Test
    @DisplayName("T6 next stall in the same block: harder variation that fits the superset, calibrating")
    void secondStallSwitchesTheVariation() {
        ExerciseState rdl = stalled(db("romanian-deadlift", "13.5", 10)).withRangeSwitchedBlock(1);
        Progression.Result r = evaluate(rdl, sets("romanian-deadlift", Load.dumbbell("13.5"), 0, 10, 10));

        assertThat(r.events()).extracting(EngineEvent::type).containsExactly(Type.VARIATION_SWITCH);
        assertThat(r.switched().exercise()).isEqualTo("single-leg-rdl");
        assertThat(r.switched().calibrating()).isTrue();
        assertThat(r.state().stallCount()).isZero();
    }

    @Test
    @DisplayName("T31 stall without a fitting harder variation: technique ladder, then a topic for the review")
    void stallWithoutVariation() {
        ExerciseState row = stalled(db("one-arm-row", "13.5", 10)).withRangeSwitchedBlock(1);
        Progression.Result r = evaluate(row, sets("one-arm-row", Load.dumbbell("13.5"), 0, 10, 10));

        assertThat(r.events()).extracting(EngineEvent::type).containsExactly(Type.STALL_TECHNIQUE);
        assertThat(r.state().technique()).isEqualTo(Technique.SLOW_ECCENTRIC);
        assertThat(r.state().targetReps()).isEqualTo(r.state().repMin());
        assertThat(r.switched()).isNull();

        ExerciseState end = stalled(bandState("band-external-rotation", "Grün", 1, 15))
                .withTechnique(Technique.ONE_AND_HALF);
        Progression.Result none = evaluate(end, sets("band-external-rotation", band("Grün", 1), 0, 15, 15));
        assertThat(none.events()).extracting(EngineEvent::type).containsExactly(Type.STALL_NO_OPTION);
        assertThat(none.state().stallCount()).isZero();
    }

    @Test
    @DisplayName("No stall step in a session that already changed the load")
    void noStallStepWithALoadChange() {
        Progression.Result r = evaluate(stalled(db("floor-press", "10", 12)),
                sets("floor-press", Load.dumbbell("10"), 1, 12, 12, 12));
        assertThat(r.events()).extracting(EngineEvent::type).containsExactly(Type.PROGRESS_LOAD);
        assertThat(r.state().stallCount()).isEqualTo(Progression.STALL_EXPOSURES);
    }

    @Test
    @DisplayName("T15 a deload session records a new best e1RM but changes nothing else")
    void deloadRecordsARecord() {
        ExerciseState state = db("floor-press", "10", 10).withBestE1rm(new BigDecimal("12")).withStallCount(2);
        EngineInput in = new In().state(state).build();
        PlannedExercise planned = planned("floor-press", Load.dumbbell("10"), 4);
        PlannedExercise deload = new PlannedExercise(planned.slotId(), planned.exercise(), planned.labelDe(),
                planned.load(), planned.loadTextDe(), planned.dumbbells(), planned.technique(), planned.sets(), false,
                null, null);
        Progression.Result r = Progression.evaluate(in, in.templates().values(), deload, state,
                sets("floor-press", Load.dumbbell("10"), 4, 8, 8), WEDNESDAY);

        assertThat(r.events()).isEmpty();
        assertThat(r.state().bestE1rm()).isEqualByComparingTo("14.00");
        assertThat(r.state().lastProgressOn()).isEqualTo(WEDNESDAY);
        assertThat(r.state().stallCount()).isEqualTo(2);
        assertThat(r.state().targetReps()).isEqualTo(10);
        assertThat(r.state().load()).isEqualTo(Load.dumbbell("10"));
    }

    @Test
    @DisplayName("Far too easy (5+ in reserve on every set): one dumbbell step, reps from the e1RM")
    void farTooEasy() {
        // 10 kg × 10 with 5+ in reserve: e1RM 15, 11.5 kg allows 7 reps at RIR 2 → bottom of the range
        Progression.Result r = evaluate(db("romanian-deadlift", "10", 10),
                sets("romanian-deadlift", Load.dumbbell("10"), 5, 10, 10));
        assertThat(r.state().load()).isEqualTo(Load.dumbbell("11.5"));
        assertThat(r.state().targetReps()).isEqualTo(8);
        assertThat(r.events()).singleElement().satisfies(e -> {
            assertThat(e.type()).isEqualTo(Type.PROGRESS_LOAD);
            assertThat(e.messageDe()).isEqualTo("Rumänisches Kreuzheben: viel Reserve, nächstes Mal 2 × 11,5 kg, 8 Wdh.");
        });
        // more reps done: more reps at the new load
        assertThat(evaluate(db("romanian-deadlift", "10", 10), sets("romanian-deadlift", Load.dumbbell("10"), 5, 14, 14))
                .state().targetReps()).isEqualTo(10);
    }

    @Test
    @DisplayName("4 in reserve, a band or a missed set: the normal steps")
    void easyButNotFarTooEasy() {
        Progression.Result r = evaluate(db("romanian-deadlift", "10", 10),
                sets("romanian-deadlift", Load.dumbbell("10"), 4, 10, 10));
        assertThat(r.state().load()).isEqualTo(Load.dumbbell("10"));
        assertThat(r.state().targetReps()).isEqualTo(12);
        assertThat(r.events()).extracting(EngineEvent::type).containsExactly(Type.PROGRESS_REPS);

        assertThat(evaluate(bandState("face-pull-seated", "Grün", 1, 15), sets("face-pull-seated", band("Grün", 1), 5, 15, 15))
                .state().load()).isEqualTo(band("Grün", 1));
        assertThat(evaluate(db("romanian-deadlift", "10", 10), sets("romanian-deadlift", Load.dumbbell("10"), 5, 10, 9))
                .state().load()).isEqualTo(Load.dumbbell("10"));
    }
}

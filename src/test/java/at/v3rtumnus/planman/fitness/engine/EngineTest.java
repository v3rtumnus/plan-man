package at.v3rtumnus.planman.fitness.engine;

import at.v3rtumnus.planman.fitness.engine.Engine.LogOutcome;
import at.v3rtumnus.planman.fitness.engine.EngineEvent.Type;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.AssessmentMode;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.PlannedExercise;
import at.v3rtumnus.planman.fitness.engine.SessionLog.FlagAnswer;
import at.v3rtumnus.planman.fitness.engine.SessionLog.NewPainFlag;
import at.v3rtumnus.planman.fitness.engine.SessionLog.SetResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static at.v3rtumnus.planman.fitness.engine.EngineFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class EngineTest {

    private static SetResult ramp(String exercise, Load load, int reps, int rir, int step) {
        return new SetResult(0, exercise, step + 1, reps, rir, null, null, load, step);
    }

    private static PlannedExercise exercise(PlannedSession session, String slug) {
        return session.exercises().stream().filter(e -> e.exercise().equals(slug)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("T27 unlock: rung READY, event, plan unchanged, progress bar full")
    void unlock() {
        In in = new In();
        EngineInput input = in.build();
        PlannedSession served = served(planned("bulgarian-split-squat", Load.dumbbell("11.5"), 2));

        LogOutcome outcome = Engine.applyLog(input, served, log(WEDNESDAY,
                sets("bulgarian-split-squat", Load.dumbbell("11.5"), 1, 12, 12)));

        assertThat(outcome.unlocked()).containsExactly("single-leg-box-squat");
        assertThat(outcome.events()).filteredOn(e -> e.type() == Type.UNLOCKED).singleElement()
                .extracting(EngineEvent::messageDe).isEqualTo("Einbeinige Kniebeuge zum Stuhl: freigeschaltet.");
        assertThat(outcome.templates()).isEqualTo(input.templates());
        in.unlocked.addAll(outcome.unlocked());
        Tracks.TrackView track = Tracks.track(in.build(), "KNEE_UNILATERAL");
        assertThat(track.progress()).isEqualTo(new Tracks.Progress(1, "Einbeinige Kniebeuge zum Stuhl bereit"));

        LogOutcome again = Engine.applyLog(in.build(), served, log(WEDNESDAY,
                sets("bulgarian-split-squat", Load.dumbbell("11.5"), 1, 12, 12)));
        assertThat(again.events()).noneMatch(e -> e.type() == Type.UNLOCKED);
    }

    @Test
    @DisplayName("D19 jump block: its log stores no exercise state, the plan's exercises progress as before")
    void jumpBlockKeepsNoState() {
        In in = new In();
        PlannedSession served = Engine.upcoming(in.build(), WEDNESDAY).getFirst();
        assertThat(served.exercises().getFirst().exercise()).isEqualTo("squat-jump-stick");

        List<SetResult> sets = new java.util.ArrayList<>(sets("squat-jump-stick", Load.NONE, 3, 5, 5));
        sets.addAll(sets("goblet-squat", Load.dumbbell("16"), 1, 10, 10, 10));
        LogOutcome outcome = Engine.applyLog(in.build(), served, log(WEDNESDAY, sets));

        assertThat(outcome.states()).doesNotContainKey("squat-jump-stick");
        assertThat(outcome.states().get("goblet-squat").exposures())
                .isEqualTo(in.build().states().get("goblet-squat").exposures() + 1);
    }

    @Test
    @DisplayName("D21 comparison tests: after the jumps, one block per test; results recorded, no exercise state")
    void comparisonTests() {
        In in = new In();
        in.comparison = new EngineInput.Comparison(null, null);
        PlannedSession served = Engine.upcoming(in.build(), WEDNESDAY).getFirst();

        assertThat(served.blocks()).extracting(PlannedSession.Block::labelDe).startsWith("Sprünge", "Vergleichstest",
                "Vergleichstest", "Supersatz 1");
        PlannedExercise sitToStand = served.blocks().get(2).exercises().getFirst();
        assertThat(sitToStand.exercise()).isEqualTo("sit-to-stand");
        assertThat(sitToStand.assessment().mode()).isEqualTo(PlannedSession.AssessmentMode.MAX_REPS);
        assertThat(sitToStand.sets().getFirst().targetSeconds()).isEqualTo(60);
        assertThat(served.blocks().get(3).exercises().getFirst().labelDe()).isEqualTo("A1");
        assertThat(served.notices()).extracting(PlannedSession.Notice::textDe)
                .contains("Vergleichstest (alle 4 Wochen): Liegestütze, Aufstehen vom Stuhl (1 min).");

        List<SetResult> sets = new java.util.ArrayList<>(sets("push-up", Load.NONE, 0, 22));
        sets.addAll(sets("sit-to-stand", Load.NONE, 0, 41));
        LogOutcome outcome = Engine.applyLog(in.build(), served, log(WEDNESDAY, sets));

        assertThat(outcome.pushUpTested()).isEqualTo(22);
        assertThat(outcome.pushUpMax()).isEqualTo(22);
        assertThat(outcome.sitToStandTested()).isEqualTo(41);
        assertThat(outcome.states()).doesNotContainKey("sit-to-stand");
        assertThat(outcome.states().get("push-up")).isEqualTo(in.build().states().get("push-up"));
        assertThat(outcome.events()).extracting(EngineEvent::messageDe)
                .contains("Liegestütz-Test: 22", "Aufstehen in 1 Minute: 41");
    }

    @Test
    @DisplayName("D21 comparison tests: due after 28 days, a test 21 days old joins; none without profile or on re-entry")
    void comparisonTestsDue() {
        In in = new In();
        assertThat(testsOf(in)).isEmpty();
        in.comparison = new EngineInput.Comparison(WEDNESDAY.minusDays(27), WEDNESDAY.minusDays(27));
        assertThat(testsOf(in)).isEmpty();
        in.comparison = new EngineInput.Comparison(WEDNESDAY.minusDays(28), WEDNESDAY.minusDays(20));
        assertThat(testsOf(in)).containsExactly("push-up");
        in.comparison = new EngineInput.Comparison(WEDNESDAY.minusDays(28), WEDNESDAY.minusDays(21));
        assertThat(testsOf(in)).containsExactly("push-up", "sit-to-stand");
        in.comparison = new EngineInput.Comparison(WEDNESDAY.minusDays(3), null);
        assertThat(testsOf(in)).containsExactly("sit-to-stand");
        in.history = new Scheduler.History(List.of(WEDNESDAY.minusDays(12)), 20, "B", 2);
        assertThat(Engine.upcoming(in.build(), WEDNESDAY).getFirst().kind()).isEqualTo(SessionKind.REENTRY);
        assertThat(testsOf(in)).isEmpty();
    }

    @Test
    @DisplayName("D21 a skipped comparison test is not recorded and stays due")
    void skippedComparisonTest() {
        In in = new In();
        in.comparison = new EngineInput.Comparison(null, null);
        PlannedSession served = Engine.upcoming(in.build(), WEDNESDAY).getFirst();
        LogOutcome outcome = Engine.applyLog(in.build(), served, log(WEDNESDAY, sets("sit-to-stand", Load.NONE, 0, 38)));
        assertThat(outcome.pushUpTested()).isNull();
        assertThat(outcome.pushUpMax()).isEqualTo(15);
        assertThat(outcome.sitToStandTested()).isEqualTo(38);
    }

    private static List<String> testsOf(In in) {
        return Engine.upcoming(in.build(), WEDNESDAY).getFirst().blocks().stream()
                .filter(b -> "Vergleichstest".equals(b.labelDe()))
                .map(b -> b.exercises().getFirst().exercise()).toList();
    }

    @Test
    @DisplayName("T15 planned deload: week 6 sessions lose a round, reps at the bottom, RIR 4, no progression")
    void plannedDeload() {
        In in = new In();
        in.block = new EngineInput.TrainingBlock(1, WEDNESDAY.minusWeeks(5), 6);
        PlannedSession normal = Engine.upcoming(new In().build(), WEDNESDAY).getFirst();
        PlannedSession deload = Engine.upcoming(in.build(), WEDNESDAY).getFirst();

        assertThat(deload.kind()).isEqualTo(SessionKind.DELOAD);
        assertThat(deload.titleDe()).endsWith("· Deload");
        assertThat(deload.notices()).extracting(PlannedSession.Notice::textDe).anyMatch(t -> t.startsWith(
                "Deload-Woche: eine Runde weniger") && t.endsWith("Block 2 beginnt am 17.3."));
        PlannedExercise goblet = deload.exercises().stream().filter(e -> e.exercise().equals("goblet-squat"))
                .findFirst().orElseThrow();
        PlannedExercise gobletBefore = normal.exercises().stream().filter(e -> e.exercise().equals("goblet-squat"))
                .findFirst().orElseThrow();
        assertThat(goblet.sets()).hasSize(gobletBefore.sets().size() - 1);
        assertThat(goblet.sets()).allSatisfy(set -> {
            assertThat(set.targetReps()).isEqualTo(set.repRangeMin());
            assertThat(set.targetRir()).isEqualTo(4);
        });
        assertThat(goblet.load()).isEqualTo(gobletBefore.load());
        assertThat(deload.exercises()).filteredOn(e -> e.assessment() == null).noneMatch(PlannedExercise::progression);
        assertThat(deload.estimatedMinutes()).isLessThan(normal.estimatedMinutes());

        LogOutcome outcome = Engine.applyLog(in.build(), deload, log(WEDNESDAY,
                sets("goblet-squat", Load.dumbbell("16"), 4, 15, 15)));
        assertThat(outcome.events()).isEmpty();
        assertThat(outcome.states().get("goblet-squat").load()).isEqualTo(Load.dumbbell("16"));
        assertThat(outcome.states().get("goblet-squat").targetReps()).isEqualTo(10);
    }

    @Test
    @DisplayName("After the deload week the next block runs by the rules: block 2, normal sessions, no easy start")
    void blockRollsOver() {
        EngineInput.TrainingBlock block = new EngineInput.TrainingBlock(1, WEDNESDAY.minusWeeks(6), 6);
        assertThat(block.at(WEDNESDAY)).isEqualTo(new EngineInput.TrainingBlock(2, WEDNESDAY, 6));
        assertThat(block.at(WEDNESDAY.minusDays(1))).isEqualTo(block);
        assertThat(block.deload(WEDNESDAY.minusDays(1))).isTrue();
        assertThat(block.deload(WEDNESDAY)).isFalse();
        assertThat(block.at(WEDNESDAY.plusWeeks(6))).isEqualTo(new EngineInput.TrainingBlock(3,
                WEDNESDAY.plusWeeks(6), 6));
        assertThat(block.deload(WEDNESDAY.plusWeeks(5))).isTrue();

        In in = new In();
        in.block = block;
        PlannedSession session = Engine.upcoming(in.build(), WEDNESDAY).getFirst();
        assertThat(session.kind()).isEqualTo(SessionKind.REGULAR);
        // block 2, week 1: no easy start (3 rounds, RIR from the plan)
        In early = new In();
        early.block = new EngineInput.TrainingBlock(1, WEDNESDAY, 6);
        PlannedSession easy = Engine.upcoming(early.build(), WEDNESDAY).getFirst();
        assertThat(session.exercises().stream().mapToInt(e -> e.sets().size()).sum())
                .isGreaterThan(easy.exercises().stream().mapToInt(e -> e.sets().size()).sum());
    }

    @Test
    @DisplayName("A variation switch moves every slot of the exercise (Copenhagen short → long lever)")
    void switchUpdatesTemplates() {
        In in = new In().state(hold("copenhagen-plank-short", 30));
        PlannedSession served = served(planned("copenhagen-plank-short", Load.NONE, 2));

        LogOutcome outcome = Engine.applyLog(in.build(), served, log(WEDNESDAY,
                holds("copenhagen-plank-short", 10, 30, 30)));

        assertThat(outcome.templates().get("A").slots()).extracting(Template.Slot::exercise)
                .contains("copenhagen-plank").doesNotContain("copenhagen-plank-short");
        assertThat(outcome.states().get("copenhagen-plank")).extracting(ExerciseState::targetSeconds,
                ExerciseState::calibrating).containsExactly(15, true);
        assertThat(outcome.unlocked()).contains("copenhagen-plank");
        assertThat(outcome.events()).extracting(EngineEvent::type).containsExactly(Type.VARIATION_SWITCH,
                Type.UNLOCKED);
    }

    @Test
    @DisplayName("Exercises without a state get one; unlogged exercises stay as they were")
    void missingState() {
        In in = new In();
        in.states.remove("floor-press");
        PlannedSession served = served(planned("floor-press", Load.dumbbell("5.5"), 2),
                planned("face-pull-seated", band("Grün", 1), 2));

        LogOutcome outcome = Engine.applyLog(in.build(), served, log(WEDNESDAY,
                sets("floor-press", Load.dumbbell("5.5"), 2, 9, 8)));

        assertThat(outcome.states().get("floor-press").calibrating()).isFalse();
        assertThat(outcome.states().get("floor-press").bestE1rm()).isNotNull();
        assertThat(outcome.states().get("face-pull-seated")).isEqualTo(in.states.get("face-pull-seated"));
    }

    @Test
    @DisplayName("T13 two pain-free answers resolve the flag; affected exercises one step below")
    void painResolved() {
        In in = new In();
        PainFlag flag = new PainFlag(7, PainLocation.SHOULDER, PainSide.RIGHT, 2, "seated-shoulder-press",
                WEDNESDAY.minusDays(7), 0, null);
        in.painFlags.add(flag);
        PainFlag other = new PainFlag(9, PainLocation.KNEE, PainSide.LEFT, 1, null, WEDNESDAY.minusDays(7), 0, null);
        in.painFlags.add(other);
        PlannedSession served = served(planned("one-arm-row", Load.dumbbell("13.5"), 2));
        SessionLog noPain = new SessionLog(WEDNESDAY, List.of(), 5, 0, List.of(), List.of(new FlagAnswer(7, false)));

        LogOutcome first = Engine.applyLog(in.build(), served, noPain);
        assertThat(first.painFlags()).containsExactly(flag.withPainFreeSessions(1), other);

        in.painFlags.set(0, first.painFlags().getFirst());
        LogOutcome second = Engine.applyLog(in.build(), served, noPain);
        assertThat(second.painFlags().getFirst().resolvedOn()).isEqualTo(WEDNESDAY);
        assertThat(second.states().get("seated-shoulder-press").load()).isEqualTo(Load.dumbbell("6.5"));
        assertThat(second.states().get("floor-press").load()).isEqualTo(Load.dumbbell("9"));
        assertThat(second.events()).filteredOn(e -> e.type() == Type.PAIN_RESOLVED).singleElement()
                .extracting(EngineEvent::messageDe).isEqualTo(
                        "Schulter rechts: schmerzfrei, wieder Floor Press 2 × 9 kg, Schulterdrücken sitzend 2 × 6,5 kg.");

        SessionLog stillPainful = new SessionLog(WEDNESDAY, List.of(), 5, 0, List.of(),
                List.of(new FlagAnswer(7, true)));
        assertThat(Engine.applyLog(in.build(), served, stillPainful).painFlags().getFirst().painFreeSessions())
                .isZero();
        in.painFlags.set(0, second.painFlags().getFirst());
        assertThat(Engine.applyLog(in.build(), served, noPain).painFlags().getFirst())
                .isEqualTo(second.painFlags().getFirst());
    }

    @Test
    @DisplayName("Resolving a flag that affects nothing in the plan")
    void painResolvedWithoutExercises() {
        In in = new In();
        in.painFlags.add(new PainFlag(2, PainLocation.OTHER, PainSide.NONE, 1, null, WEDNESDAY, 1, null));
        PlannedSession served = served(planned("one-arm-row", Load.dumbbell("13.5"), 2));

        LogOutcome outcome = Engine.applyLog(in.build(), served, new SessionLog(WEDNESDAY, List.of(), 5, 0, List.of(),
                List.of(new FlagAnswer(2, false))));

        assertThat(outcome.events()).extracting(EngineEvent::messageDe).containsExactly("Sonstiges: schmerzfrei.");
        assertThat(outcome.states()).isEqualTo(in.states);
    }

    @Test
    @DisplayName("T14 new pain flags; severity 3 asks for a doctor")
    void newPainFlags() {
        PlannedSession served = served(planned("goblet-squat", Load.dumbbell("16"), 2));
        SessionLog log = new SessionLog(WEDNESDAY, sets("goblet-squat", Load.dumbbell("16"), 2, 10, 10), 7, 2,
                List.of(new NewPainFlag(PainLocation.KNEE, PainSide.LEFT, 3, "goblet-squat"),
                        new NewPainFlag(PainLocation.WRIST, PainSide.NONE, 1, null)), List.of());

        LogOutcome outcome = Engine.applyLog(new In().build(), served, log);

        assertThat(outcome.painFlags()).extracting(PainFlag::id, PainFlag::severity, PainFlag::since)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(0L, 3, WEDNESDAY),
                        org.assertj.core.groups.Tuple.tuple(0L, 1, WEDNESDAY));
        assertThat(outcome.events()).filteredOn(e -> e.type() == Type.PAIN_SEVERE || e.type() == Type.PAIN_FLAG)
                .extracting(EngineEvent::messageDe).containsExactly(
                        "Schmerz gemeldet: Knie links. Im Zweifel ärztlich abklären.",
                        "Schmerz gemeldet: Handgelenk.");
    }

    @Test
    @DisplayName("T20 assessment: floor press ramp → start 10 kg, range 8–12, target 10")
    void assessmentRamp() {
        In in = assessmentInput();
        PlannedSession ea = Engine.upcoming(in.build(), WEDNESDAY).getFirst();

        LogOutcome outcome = Engine.applyLog(in.build(), ea, new SessionLog(WEDNESDAY, List.of(
                ramp("floor-press", Load.dumbbell("6.5"), 12, 6, 0), ramp("floor-press", Load.dumbbell("9"), 12, 4, 2),
                ramp("floor-press", Load.dumbbell("10"), 12, 2, 3)), 6, 0, List.of(), List.of()));

        ExerciseState floor = outcome.states().get("floor-press");
        assertThat(floor.load()).isEqualTo(Load.dumbbell("10"));
        assertThat(floor.targetReps()).isEqualTo(10);
        assertThat(floor.repMin()).isEqualTo(8);
        assertThat(floor.repMax()).isEqualTo(12);
        assertThat(floor.bestE1rm()).isEqualByComparingTo("14.67");
        assertThat(outcome.events()).extracting(EngineEvent::messageDe)
                .containsExactly("Floor Press: Start 2 × 10 kg · 10 Wdh.");
        assertThat(outcome.block()).isNull();
        assertThat(outcome.templates()).isEmpty();
    }

    @Test
    @DisplayName("Assessment sessions: ladders and jump tables decided by the engine")
    void assessmentSessions() {
        In in = assessmentInput();
        List<PlannedSession> upcoming = Engine.upcoming(in.build(), WEDNESDAY);

        assertThat(upcoming).extracting(PlannedSession::titleDe).containsExactly("Einstufung A", "Einstufung B");
        PlannedSession ea = upcoming.getFirst();
        assertThat(ea.blocks()).extracting(b -> b.exercises().stream().map(PlannedExercise::exercise).toList())
                .containsExactly(List.of("goblet-squat", "one-arm-row"), List.of("floor-press", "face-pull-seated"),
                        List.of("copenhagen-plank-short"));
        PlannedSession.AssessmentProtocol goblet = exercise(ea, "goblet-squat").assessment();
        assertThat(goblet.mode()).isEqualTo(AssessmentMode.RAMP);
        assertThat(goblet.ladder()).extracting(Load::kg).extracting(BigDecimal::toPlainString)
                .containsExactly("8", "9", "10", "11.5", "13.5", "16", "18", "20.5", "22.5", "24");
        assertThat(goblet.jump()).containsExactly(new PlannedSession.Jump(6, 3), new PlannedSession.Jump(4, 1),
                new PlannedSession.Jump(0, 0));
        assertThat(goblet.targetReps()).isEqualTo(8);
        assertThat(goblet.maxSets()).isEqualTo(5);
        assertThat(exercise(ea, "goblet-squat").sets()).hasSize(5).allSatisfy(s -> assertThat(s.targetReps()).isEqualTo(8));
        assertThat(exercise(ea, "face-pull-seated").assessment().ladder())
                .hasSize(Math.min(Assessment.LADDER_LENGTH, in.gear.bandLevels().size())).first()
                .isEqualTo(band("Grün", 1));
        assertThat(exercise(ea, "copenhagen-plank-short").assessment().mode()).isEqualTo(AssessmentMode.MAX_HOLD);
        assertThat(ea.notices()).extracting(PlannedSession.Notice::kind)
                .containsExactly(PlannedSession.NoticeKind.ASSESSMENT);
        PlannedSession eb = upcoming.get(1);
        // the push-up test first, before the shoulder press tires the arms
        assertThat(eb.blocks()).extracting(b -> b.exercises().stream().map(PlannedExercise::exercise).toList())
                .containsExactly(List.of("push-up"), List.of("romanian-deadlift"),
                        List.of("seated-shoulder-press", "band-external-rotation"));
        assertThat(exercise(eb, "push-up").assessment().mode()).isEqualTo(AssessmentMode.MAX_REPS);
        assertThat(eb.blocks().getFirst().superset()).isFalse();
        assertThat(exercise(eb, "band-external-rotation").assessment().maxSets()).isEqualTo(1);
        assertThat(exercise(eb, "band-external-rotation").sets()).hasSize(1);

        in.gear = gear(java.util.Set.of("FLOOR"));
        PlannedSession bodyweightOnly = Engine.upcoming(in.build(), WEDNESDAY).getFirst();
        assertThat(bodyweightOnly.exercises()).isEmpty();
        assertThat(Assessment.ladder(new Gear(java.util.Set.of(), List.of(), List.of(), null),
                CATALOG.get("goblet-squat"), "8")).isEmpty();
    }

    @Test
    @DisplayName("Assessment A + B → start values, derived exercises, block 1 and the first plans")
    void assessmentFlow() {
        In in = assessmentInput();
        PlannedSession ea = Engine.upcoming(in.build(), WEDNESDAY).getFirst();
        LogOutcome a = Engine.applyLog(in.build(), ea, new SessionLog(WEDNESDAY, List.of(
                ramp("goblet-squat", Load.dumbbell("8"), 12, 6, 0),
                ramp("goblet-squat", Load.dumbbell("11.5"), 12, 4, 2),
                ramp("goblet-squat", Load.dumbbell("13.5"), 12, 2, 3),
                ramp("one-arm-row", Load.dumbbell("8"), 12, 3, 0),
                ramp("floor-press", Load.dumbbell("8"), 12, 3, 0),
                ramp("face-pull-seated", band("Grün", 1), 20, 6, 0),
                ramp("face-pull-seated", band("Blau", 1), 20, 2, 1),
                new SetResult(0, "copenhagen-plank-short", 1, null, null, 32, 0, Load.NONE, null)), 7, 1, List.of(),
                List.of()));

        assertThat(a.states().get("goblet-squat")).extracting(ExerciseState::load, ExerciseState::targetReps)
                .containsExactly(Load.dumbbell("13.5"), 10);
        assertThat(a.states().get("one-arm-row")).extracting(ExerciseState::load, ExerciseState::targetReps)
                .containsExactly(Load.dumbbell("8"), 10);
        assertThat(a.states().get("face-pull-seated")).extracting(ExerciseState::load, ExerciseState::targetReps)
                .containsExactly(band("Blau", 1), 17);
        assertThat(a.states().get("copenhagen-plank-short").targetSeconds()).isEqualTo(20);

        in.states.putAll(a.states());
        in.history = new Scheduler.History(List.of(WEDNESDAY), 1, "EA", 1);
        PlannedSession eb = Engine.upcoming(in.build(), WEDNESDAY.plusDays(2)).getFirst();
        LocalDate friday = WEDNESDAY.plusDays(2);
        LogOutcome b = Engine.applyLog(in.build(), eb, new SessionLog(friday, List.of(
                ramp("romanian-deadlift", Load.dumbbell("8"), 12, 5, 0),
                ramp("romanian-deadlift", Load.dumbbell("11.5"), 12, 3, 2),
                ramp("seated-shoulder-press", Load.dumbbell("5.5"), 12, 4, 0),
                ramp("seated-shoulder-press", Load.dumbbell("6.5"), 12, 2, 1),
                ramp("band-external-rotation", band("Grün", 1), 20, 3, 0),
                new SetResult(0, "push-up", 1, 18, null, null, null, Load.NONE, null),
                new SetResult(0, "romanian-deadlift", 3, null, null, null, null, null, null)), 7, 1, List.of(),
                List.of()));

        assertThat(b.states().get("romanian-deadlift").load()).isEqualTo(Load.dumbbell("11.5"));
        assertThat(b.states().get("seated-shoulder-press")).extracting(ExerciseState::load, ExerciseState::targetReps)
                .containsExactly(Load.dumbbell("6.5"), 10);
        assertThat(b.states().get("band-external-rotation").load()).isEqualTo(band("Grün", 1));
        assertThat(b.states().get("hip-thrust-sofa")).extracting(ExerciseState::load, ExerciseState::calibrating)
                .containsExactly(Load.dumbbell("13.5"), true);
        assertThat(b.states().get("bulgarian-split-squat").load()).isEqualTo(Load.dumbbell("5.5"));
        assertThat(b.states().get("dead-bug")).extracting(ExerciseState::targetReps, ExerciseState::calibrating)
                .containsExactly(8, true);
        assertThat(b.states().get("push-up").targetReps()).isEqualTo(10);
        assertThat(b.pushUpMax()).isEqualTo(18);
        assertThat(b.trackRungs()).containsEntry("PUSH_UP", "push-up").containsEntry("PULLDOWN",
                "band-overhead-pulldown");
        assertThat(b.unlocked()).containsExactly("push-up");
        assertThat(b.block()).isEqualTo(new EngineInput.TrainingBlock(1, friday.plusDays(1), 6));
        assertThat(b.templates()).containsOnlyKeys("A", "B");
        assertThat(b.events()).extracting(EngineEvent::type).contains(Type.PUSH_UP_TEST, Type.FIRST_BLOCK);

        in.states.clear();
        in.states.putAll(b.states());
        in.templates.putAll(b.templates());
        in.block = b.block();
        in.trackRungs.putAll(b.trackRungs());
        in.history = new Scheduler.History(List.of(WEDNESDAY, friday), 2, "EB", 2);
        List<PlannedSession> first = Engine.upcoming(in.build(), friday.plusDays(1));
        assertThat(first).extracting(PlannedSession::templateCode).containsExactly("A", "B", "A");
        assertThat(first.getFirst().suggestedDate()).isEqualTo(friday.plusDays(2));
        assertThat(first.getFirst().blocks()).extracting(PlannedSession.Block::rounds).containsOnly(2);
        assertThat(first.getFirst().notices()).extracting(PlannedSession.Notice::textDe)
                .containsExactly("Neu: Hip Thrust an der Sofakante · Gewicht prüfen.",
                        "Neu: Reverse Crunch · Wiederholungen prüfen.");
    }

    @Test
    @DisplayName("Push-up test results pick the push-up rung")
    void pushUpRungs() {
        assertThat(Assessment.pushUpRung(5)).isEqualTo("incline-push-up");
        assertThat(Assessment.pushUpRung(20)).isEqualTo("push-up");
        assertThat(Assessment.pushUpRung(26)).isEqualTo("feet-elevated-push-up");
    }

    @Test
    @DisplayName("A re-assessment keeps the existing plans")
    void reassessment() {
        In in = new In();
        PlannedSession eb = Engine.upcoming(assessmentInput().build(), WEDNESDAY).get(1);

        LogOutcome outcome = Engine.applyLog(in.build(), eb, new SessionLog(WEDNESDAY, List.of(
                new SetResult(0, "push-up", 1, 26, null, null, null, Load.NONE, null)), 5, 0, List.of(), List.of()));

        assertThat(outcome.block()).isNull();
        assertThat(outcome.templates()).isEqualTo(in.templates);
        assertThat(outcome.trackRungs()).containsEntry("PUSH_UP", "feet-elevated-push-up");
        assertThat(outcome.unlocked()).contains("feet-elevated-push-up", "pike-push-up");
    }

    @Test
    @DisplayName("D20 re-assessment: B recalibrates the plans' untested exercises one step lighter")
    void reassessmentRecalibrates() {
        In in = new In().state(db("hip-thrust-sofa", "16", 12).withExposures(5));
        in.history = new Scheduler.History(List.of(WEDNESDAY.minusDays(30)), 20, "B", 2);
        PlannedSession ea = Engine.upcoming(in.build(), WEDNESDAY).getFirst();
        assertThat(ea.templateCode()).isEqualTo("EA");
        assertThat(ea.notices()).extracting(PlannedSession.Notice::textDe)
                .startsWith("Nach der Pause: Startgewichte werden neu gemessen.");

        in.history = new Scheduler.History(List.of(WEDNESDAY.minusDays(30), WEDNESDAY), 21, "EA", 2);
        PlannedSession eb = Engine.upcoming(in.build(), WEDNESDAY.plusDays(2)).getFirst();
        assertThat(eb.templateCode()).isEqualTo("EB");
        LogOutcome b = Engine.applyLog(in.build(), eb, new SessionLog(WEDNESDAY.plusDays(2), List.of(
                ramp("romanian-deadlift", Load.dumbbell("8"), 12, 5, 0),
                ramp("romanian-deadlift", Load.dumbbell("11.5"), 12, 3, 2),
                new SetResult(0, "push-up", 1, 15, null, null, null, Load.NONE, null)), 6, 0, List.of(),
                List.of()));

        assertThat(b.block()).isNull();
        assertThat(b.templates()).isEqualTo(in.templates);
        assertThat(b.states().get("romanian-deadlift")).extracting(ExerciseState::load, ExerciseState::calibrating)
                .containsExactly(Load.dumbbell("11.5"), false);
        assertThat(b.states().get("hip-thrust-sofa")).extracting(ExerciseState::load, ExerciseState::calibrating)
                .containsExactly(Load.dumbbell("13.5"), true);
        assertThat(b.states().get("bulgarian-split-squat").load()).isEqualTo(Load.dumbbell("10"));
        // untested in B, tested in A: A's own result counts, B leaves it alone
        assertThat(b.states().get("goblet-squat")).isEqualTo(in.states.get("goblet-squat"));

        in.states.clear();
        in.states.putAll(b.states());
        in.history = new Scheduler.History(List.of(WEDNESDAY.minusDays(30), WEDNESDAY, WEDNESDAY.plusDays(2)), 22,
                "EB", 2);
        PlannedSession a = Engine.upcoming(in.build(), WEDNESDAY.plusDays(3)).getFirst();
        assertThat(a.kind()).isEqualTo(SessionKind.REGULAR);
        assertThat(a.notices()).extracting(PlannedSession.Notice::textDe)
                .contains("Nach der Pause: Hip Thrust an der Sofakante · Gewicht prüfen.");
    }

    @Test
    @DisplayName("D20 a lighter dose under a pain flag or on re-entry keeps the stored load")
    void lighterDoseKeepsLoad() {
        In in = new In();
        in.painFlags.add(new PainFlag(7, PainLocation.KNEE, PainSide.LEFT, 1, "goblet-squat",
                WEDNESDAY.minusDays(3), 0, null));
        PlannedSession served = Engine.upcoming(in.build(), WEDNESDAY).getFirst();
        PlannedExercise goblet = exercise(served, "goblet-squat");
        assertThat(goblet.progression()).isFalse();
        assertThat(goblet.load()).isEqualTo(Load.dumbbell("13.5"));

        LogOutcome outcome = Engine.applyLog(in.build(), served, log(WEDNESDAY,
                sets("goblet-squat", Load.dumbbell("13.5"), 3, 10, 10)));
        assertThat(outcome.states().get("goblet-squat").load()).isEqualTo(Load.dumbbell("16"));
        assertThat(outcome.states().get("goblet-squat").exposures())
                .isEqualTo(in.states.get("goblet-squat").exposures() + 1);
    }

    private static In assessmentInput() {
        In in = new In();
        in.history = Scheduler.History.NONE;
        in.block = null;
        in.templates = new HashMap<>();
        in.states = new HashMap<>();
        in.trackRungs = new HashMap<>();
        in.painFlags = new ArrayList<>();
        in.pushUpMax = null;
        return in;
    }

    @Test
    void currentRung() {
        EngineInput in = new In().build();
        assertThat(in.currentRung("ROW")).isEqualTo("one-arm-row");
        assertThat(in.currentRung("PUSH_UP")).isEqualTo("push-up");
        assertThat(in.currentRung("OHP_BW")).isNull();
        assertThat(new EngineInput.TrainingBlock(1, WEDNESDAY, 6).week(WEDNESDAY.minusDays(3))).isEqualTo(1);
        assertThat(new EngineInput.TrainingBlock(1, WEDNESDAY, 6).week(WEDNESDAY.plusDays(14))).isEqualTo(3);
        assertThat(Map.of()).isEmpty();
    }
}

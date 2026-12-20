package at.v3rtumnus.planman.fitness.engine;

import at.v3rtumnus.planman.fitness.engine.EngineEvent.Type;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.AssessmentMode;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.AssessmentProtocol;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.Jump;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.Notice;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.NoticeKind;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.PlannedExercise;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.PlannedSet;
import at.v3rtumnus.planman.fitness.engine.SessionLog.SetResult;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Assessment (§ 4.9): two sessions of ramp tests paired like the supersets, plus a max test each. The engine decides
 * the ramp (ladder + jump table), the app only plays it; on log the engine derives the start values.
 */
final class Assessment {

    /** Dumbbells from the start weight up to 2–3× of it (8 → 24 kg), so strong lifters reach their level too. */
    static final int LADDER_LENGTH = 10;
    static final int MAX_RAMP_SETS = 5;
    static final int RAMP_REST = 90;
    static final int START_RIR = 3;
    static final List<Jump> JUMPS = List.of(new Jump(6, 3), new Jump(4, 1), new Jump(0, 0));
    static final String PUSH_UP = "push-up";

    private record Test(String exercise, AssessmentMode mode, String startKg, int maxSets) {
        Test(String exercise, AssessmentMode mode, String startKg) {
            this(exercise, mode, startKg, MAX_RAMP_SETS);
        }
    }

    /**
     * Einstufung A and B: supersets of tests; a single test is its own block. The push-up test comes first in B,
     * before the shoulder press tires the arms; the external rotation needs one set only (small band steps).
     */
    private static final Map<String, List<List<Test>>> SESSIONS = Map.of(
            "EA", List.of(
                    List.of(new Test("goblet-squat", AssessmentMode.RAMP, "8"),
                            new Test("one-arm-row", AssessmentMode.RAMP, "8")),
                    List.of(new Test("floor-press", AssessmentMode.RAMP, "6.5"),
                            new Test("face-pull-seated", AssessmentMode.RAMP, null)),
                    List.of(new Test("copenhagen-plank-short", AssessmentMode.MAX_HOLD, null))),
            "EB", List.of(
                    List.of(new Test(PUSH_UP, AssessmentMode.MAX_REPS, null)),
                    List.of(new Test("romanian-deadlift", AssessmentMode.RAMP, "8")),
                    List.of(new Test("seated-shoulder-press", AssessmentMode.RAMP, "5.5"),
                            new Test("band-external-rotation", AssessmentMode.RAMP, null, 1))));

    private Assessment() {
    }

    static PlannedSession session(EngineInput in, Scheduler.Slot slot) {
        List<SessionGenerator.Draft> drafts = new ArrayList<>();
        int group = 1;
        for (List<Test> tests : SESSIONS.get(slot.templateCode())) {
            List<PlannedExercise> exercises = new ArrayList<>();
            for (int i = 0; i < tests.size(); i++) {
                planned(in, tests.get(i), slot.templateCode(), group, i + 1).ifPresent(exercises::add);
            }
            if (!exercises.isEmpty()) {
                drafts.add(new SessionGenerator.Draft(group, Priority.MAIN, exercises));
            }
            group++;
        }
        String title = "Einstufung " + slot.templateCode().substring(1);
        List<Notice> notices = new ArrayList<>();
        if (!in.templates().isEmpty()) {
            notices.add(new Notice(NoticeKind.ASSESSMENT, "Nach der Pause: Startgewichte werden neu gemessen."));
        }
        notices.add(new Notice(NoticeKind.ASSESSMENT,
                "Einstufung: Gewicht steigt, bis noch 2–3 Wiederholungen gingen."));
        return SessionGenerator.assemble(in, slot, title, Set.of(), notices, SessionGenerator.warmup(in, Optional.empty()), drafts,
                true);
    }

    private static Optional<PlannedExercise> planned(EngineInput in, Test test, String code, int group,
                                                     int position) {
        Catalog.Exercise exercise = in.catalog().get(test.exercise());
        if (!Catalog.eligible(exercise, in.gear().capabilities())) {
            return Optional.empty();
        }
        long slotId = ("EA".equals(code) ? 900L : 950L) + group * 10L + position;
        AssessmentProtocol protocol;
        Load load;
        List<PlannedSet> sets = new ArrayList<>();
        switch (test.mode()) {
            case RAMP -> {
                List<Load> ladder = ladder(in.gear(), exercise, test.startKg());
                if (ladder.isEmpty()) {
                    return Optional.empty();
                }
                load = ladder.getFirst();
                // rep_min reps per set: short sets, so the ramp does not tire before it reaches the working weight
                protocol = new AssessmentProtocol(AssessmentMode.RAMP, exercise.repMin()
                        + " saubere Wiederholungen, dann angeben, wie viele noch gegangen wären.", exercise.repMin(),
                        ladder, 0, JUMPS, test.maxSets(), RAMP_REST);
                for (int i = 1; i <= test.maxSets(); i++) {
                    sets.add(new PlannedSet(i, exercise.repMin(), null, null, null, START_RIR, null));
                }
            }
            case MAX_HOLD -> {
                load = Load.NONE;
                protocol = new AssessmentProtocol(AssessmentMode.MAX_HOLD, "So lange halten, wie es sauber geht.",
                        null, List.of(), 0, List.of(), 1, RAMP_REST);
                sets.add(new PlannedSet(1, null, null, null, exercise.secondsMax(), 0, null));
            }
            default -> {
                load = Load.NONE;
                protocol = new AssessmentProtocol(AssessmentMode.MAX_REPS, "So viele saubere Wiederholungen wie möglich.",
                        null, List.of(), 0, List.of(), 1, RAMP_REST);
                sets.add(new PlannedSet(1, null, null, null, null, 0, null));
            }
        }
        return Optional.of(new PlannedExercise(slotId, exercise.slug(), null, load,
                in.gear().loadText(load, exercise.dumbbells()), exercise.dumbbells(), Technique.NORMAL, sets, false,
                null, protocol));
    }

    /** Dumbbells: 10 steps from the start weight; bands: the levels from the lightest, grip 1. */
    static List<Load> ladder(Gear gear, Catalog.Exercise exercise, String startKg) {
        if (exercise.loadModel() == ExerciseLoadModel.BAND) {
            return gear.bandLevels().stream().limit(LADDER_LENGTH).map(l -> Load.band(l.id(), 1)).toList();
        }
        if (gear.dumbbellSteps().isEmpty()) {
            return List.of();
        }
        int start = gear.stepIndex(new BigDecimal(startKg));
        return gear.dumbbellSteps().subList(start, Math.min(start + LADDER_LENGTH, gear.dumbbellSteps().size()))
                .stream().map(Load::dumbbell).toList();
    }

    /** Push-up test → current rung of the push-up track. */
    static String pushUpRung(int reps) {
        if (reps < 8) {
            return "incline-push-up";
        }
        return reps <= 20 ? PUSH_UP : "feet-elevated-push-up";
    }

    /**
     * Start values from the tests: per ramp exercise the e1RM of the best set → the heaviest step with at least
     * {@code rep_min} reps at RIR 3, target up to {@code rep_min + 2}; holds → ⅔ of the max hold; push-ups → rung
     * and the test result. Returns the push-up result, if tested.
     */
    static Integer evaluate(EngineInput in, PlannedSession served, SessionLog log, Map<String, ExerciseState> states,
                            Map<String, String> trackRungs, List<EngineEvent> events) {
        Gear gear = in.gear();
        Integer pushUps = null;
        for (PlannedExercise planned : served.exercises()) {
            Catalog.Exercise exercise = in.catalog().get(planned.exercise());
            List<SetResult> sets = log.setsOf(exercise.slug());
            if (sets.isEmpty() || planned.assessment() == null) {
                continue;
            }
            switch (planned.assessment().mode()) {
                case RAMP -> {
                    List<SetResult> done = sets.stream().filter(s -> s.reps() != null && s.load() != null).toList();
                    BigDecimal e1rm = Progression.e1rm(gear, done, planned.load());
                    if (e1rm == null) {
                        continue;
                    }
                    List<Load> candidates = exercise.loadModel() == ExerciseLoadModel.BAND
                            ? gear.bandLevels().stream().map(l -> Load.band(l.id(), 1)).toList()
                            : gear.dumbbellSteps().stream().map(Load::dumbbell).toList();
                    Load start = candidates.getFirst();
                    for (Load candidate : candidates) {
                        if (Progression.repsAt(e1rm, gear.effectiveKg(candidate), START_RIR) >= exercise.repMin()) {
                            start = candidate;
                        }
                    }
                    int target = Progression.clamp(Progression.repsAt(e1rm, gear.effectiveKg(start), START_RIR),
                            exercise.repMin(), Math.min(exercise.repMin() + 2, exercise.repMax()));
                    states.put(exercise.slug(), ExerciseState.start(exercise, start, target, null, false)
                            .withBestE1rm(e1rm));
                    events.add(new EngineEvent(Type.ASSESSMENT_RESULT, exercise.slug(), exercise.nameDe() + ": Start "
                            + gear.loadText(start, exercise.dumbbells()) + " · " + target + " Wdh."));
                }
                case MAX_HOLD -> {
                    int held = sets.stream().mapToInt(s -> s.seconds() == null ? 0 : s.seconds()).max().orElse(0);
                    int target = Progression.clamp(held * 2 / 3 / 5 * 5, exercise.secondsMin(), exercise.secondsMax());
                    states.put(exercise.slug(), ExerciseState.start(exercise, Load.NONE, null, target, false));
                    events.add(new EngineEvent(Type.ASSESSMENT_RESULT, exercise.slug(),
                            exercise.nameDe() + ": Start " + target + " s"));
                }
                case MAX_REPS -> {
                    pushUps = sets.stream().mapToInt(s -> s.reps() == null ? 0 : s.reps()).max().orElse(0);
                    Catalog.Exercise rung = in.catalog().get(pushUpRung(pushUps));
                    trackRungs.put(rung.trackCode(), rung.slug());
                    int target = Progression.clamp(pushUps * 6 / 10, rung.repMin(), rung.repMax());
                    states.putIfAbsent(rung.slug(), ExerciseState.start(rung, Load.NONE, target, null, false));
                    events.add(new EngineEvent(Type.PUSH_UP_TEST, PUSH_UP, "Liegestütz-Test: " + pushUps));
                }
            }
        }
        return pushUps;
    }

    /**
     * Re-assessment after a long break, on logging B: the plans' exercises that no test measured start one load step
     * lighter and calibrating, so their first session sets the target again. Tested exercises got new start values.
     */
    static void recalibrate(EngineInput in, Map<String, ExerciseState> states, Iterable<String> exercises) {
        Set<String> tested = SESSIONS.values().stream().flatMap(List::stream).flatMap(List::stream)
                .map(Test::exercise).collect(java.util.stream.Collectors.toSet());
        for (String slug : exercises) {
            ExerciseState state = states.get(slug);
            if (tested.contains(slug) || state == null) {
                continue;
            }
            Load load = in.gear().down(state.load()).orElse(state.load());
            states.put(slug, state.withLoad(load).withMissCount(0).withStallCount(0).withCalibrating(true));
        }
        derive(in, states, exercises);
    }

    /**
     * After the last assessment session: start values for the plan's untested exercises from related results
     * (hip thrust from the RDL, Bulgarian split squat from the goblet squat; bodyweight at {@code rep_min}),
     * all calibrating.
     */
    static void derive(EngineInput in, Map<String, ExerciseState> states, Iterable<String> exercises) {
        for (String slug : exercises) {
            Catalog.Exercise exercise = in.catalog().get(slug);
            if (states.containsKey(slug) || !Catalog.eligible(exercise, in.gear().capabilities())) {
                continue;
            }
            Optional<Catalog.Edge> source = in.catalog().exercises().stream()
                    .map(e -> in.catalog().edge(e.slug(), slug)).flatMap(Optional::stream)
                    .filter(e -> e.loadFactor() != null && states.containsKey(e.from())
                            && states.get(e.from()).load().isDumbbell())
                    .findFirst();
            ExerciseState start = SessionGenerator.state(in, exercise);
            if (source.isPresent() && exercise.loadModel() == ExerciseLoadModel.DUMBBELL) {
                start = start.withLoad(in.gear().scaled(states.get(source.get().from()).load(),
                        source.get().loadFactor()));
            }
            states.put(slug, start.withCalibrating(true));
        }
    }
}

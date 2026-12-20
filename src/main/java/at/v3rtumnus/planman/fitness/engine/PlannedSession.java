package at.v3rtumnus.planman.fitness.engine;

import lombok.With;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * A generated session as served to the app (§ 5, {@code Session} in openapi.yaml), without names, images and cues:
 * the API layer adds those from the catalog. It is also the frozen snapshot the log is evaluated against.
 */
@With
public record PlannedSession(int sequenceNo, SessionKind kind, String templateCode, String titleDe,
                             LocalDate suggestedDate, Set<Modifier> modifiers, List<Notice> notices,
                             List<SetupItem> setup, Warmup warmup, List<Block> blocks, int estimatedMinutes) {

    public PlannedSession {
        modifiers = Set.copyOf(modifiers);
        notices = List.copyOf(notices);
        setup = List.copyOf(setup);
        blocks = List.copyOf(blocks);
    }

    public enum NoticeKind {
        FOOTBALL_TOMORROW, FOOTBALL_YESTERDAY, PAIN_REGRESSION, DELOAD, REENTRY, CALIBRATION, PUSHUP_TEST, ASSESSMENT,
        REPLACEMENT, COMPARISON
    }

    public record Notice(NoticeKind kind, String textDe) {
    }

    public enum SetupKind {
        DUMBBELL, BAND, PLACE
    }

    /** {@code colours}: BAND only, one per band the session uses. */
    public record SetupItem(SetupKind kind, String textDe, List<String> colours) {

        public SetupItem {
            colours = List.copyOf(colours);
        }
    }

    public record Warmup(int durationSeconds, List<WarmupItem> items) {

        public Warmup {
            items = List.copyOf(items);
        }
    }

    public record WarmupItem(String exercise, Integer reps, Integer seconds, Load load, String loadTextDe) {
    }

    public enum ChangeKind {
        DUMBBELL_CHANGE, PLACE
    }

    public record Change(ChangeKind kind, String textDe) {
    }

    public record Changeover(String textDe, List<Change> actions) {

        public Changeover {
            actions = List.copyOf(actions);
        }
    }

    /** A superset (two exercises alternated per round), a single exercise, or a circuit of timed intervals. */
    public record Block(String id, String labelDe, Priority priority, int rounds, int restAfterRoundSeconds,
                        int transitionSeconds, Changeover changeoverBefore, List<PlannedExercise> exercises) {

        public Block {
            exercises = List.copyOf(exercises);
        }

        public boolean superset() {
            return exercises.size() == 2;
        }

        public boolean circuit() {
            return exercises.size() > 2;
        }
    }

    /**
     * {@code progression}: false when the log must not move the exercise's state (re-entry, deload, pain regression,
     * football tomorrow on legs). {@code replaces}: the slot's own exercise when a pain flag swapped it.
     */
    public record PlannedExercise(long slotId, String exercise, String labelDe, Load load, String loadTextDe,
                                  int dumbbells, Technique technique, List<PlannedSet> sets, boolean progression,
                                  String replaces, AssessmentProtocol assessment) {

        public PlannedExercise {
            sets = List.copyOf(sets);
        }
    }

    public record PlannedSet(int setNo, Integer targetReps, Integer repRangeMin, Integer repRangeMax,
                             Integer targetSeconds, int targetRir, Integer restSeconds) {
    }

    public enum AssessmentMode {
        RAMP, MAX_REPS, MAX_HOLD
    }

    /** After a ramp set the app looks the logged RIR up in {@code jump} and moves that many steps up the ladder. */
    public record AssessmentProtocol(AssessmentMode mode, String instructionDe, Integer targetReps, List<Load> ladder,
                                     int startIndex, List<Jump> jump, int maxSets, int restSeconds) {

        public AssessmentProtocol {
            ladder = List.copyOf(ladder);
            jump = List.copyOf(jump);
        }
    }

    /** Applies when the logged RIR ≥ {@code minRir}; 0 steps = this exercise is done. */
    public record Jump(int minRir, int steps) {
    }

    public List<PlannedExercise> exercises() {
        return blocks.stream().flatMap(b -> b.exercises().stream()).toList();
    }
}

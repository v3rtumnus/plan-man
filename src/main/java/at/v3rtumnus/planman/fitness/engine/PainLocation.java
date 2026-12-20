package at.v3rtumnus.planman.fitness.engine;

import java.util.EnumSet;
import java.util.Set;

/** Where it hurts, and which movement patterns load that place (§ 4.7). */
public enum PainLocation {
    SHOULDER("Schulter", EnumSet.of(MovementPattern.V_PUSH, MovementPattern.H_PUSH, MovementPattern.V_PULL)),
    ELBOW("Ellbogen", EnumSet.of(MovementPattern.H_PUSH, MovementPattern.V_PUSH, MovementPattern.H_PULL, MovementPattern.V_PULL)),
    WRIST("Handgelenk", EnumSet.of(MovementPattern.H_PUSH, MovementPattern.V_PUSH)),
    NECK("Nacken", EnumSet.of(MovementPattern.V_PUSH)),
    UPPER_BACK("Oberer Rücken", EnumSet.of(MovementPattern.H_PULL, MovementPattern.V_PULL)),
    /** Hip patterns, plus knee exercises with dumbbells (axial load) and the front ab track (spinal flexion). */
    LOWER_BACK("Unterer Rücken", EnumSet.of(MovementPattern.HIP)),
    /** Includes the groin: hamstring and adductor work (Nordic, Copenhagen) counts whatever its pattern. */
    HIP("Hüfte", EnumSet.of(MovementPattern.HIP, MovementPattern.KNEE, MovementPattern.PLYO),
            Set.of("HAMSTRINGS", "ADDUCTORS")),
    /** Kneeling hamstring work (Nordic) counts. */
    KNEE("Knie", EnumSet.of(MovementPattern.KNEE, MovementPattern.PLYO), Set.of("HAMSTRINGS")),
    /** Calf raises count. */
    ANKLE("Sprunggelenk", EnumSet.of(MovementPattern.KNEE, MovementPattern.PLYO), Set.of("CALVES")),
    OTHER("Sonstiges", EnumSet.noneOf(MovementPattern.class));

    private final String labelDe;
    private final Set<MovementPattern> patterns;
    private final Set<String> muscles;

    PainLocation(String labelDe, Set<MovementPattern> patterns) {
        this(labelDe, patterns, Set.of());
    }

    PainLocation(String labelDe, Set<MovementPattern> patterns, Set<String> muscles) {
        this.labelDe = labelDe;
        this.patterns = patterns;
        this.muscles = muscles;
    }

    public String labelDe() {
        return labelDe;
    }

    /**
     * Does the exercise load the place? By pattern (prehab and warm-up never count by pattern) or by its main
     * muscles.
     */
    public boolean loads(Catalog.Exercise exercise) {
        if (this == LOWER_BACK && (exercise.pattern() == MovementPattern.KNEE && exercise.dumbbells() > 0
                || "CORE_FRONT".equals(exercise.trackCode()))) {
            return true;
        }
        return patterns.contains(exercise.pattern())
                || exercise.primaryMuscles().stream().anyMatch(muscles::contains);
    }
}

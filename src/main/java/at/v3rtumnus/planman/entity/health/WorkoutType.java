package at.v3rtumnus.planman.entity.health;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Training types with MET values per intensity (health.md § 4, MET table): football from the health section, the
 * rest from the training app (D20 removed Freeletics, walks, cycling and the AI-estimated "Sonstiges").
 */
@Getter
@RequiredArgsConstructor
public enum WorkoutType {
    FOOTBALL("Fußball", 6, 8, 10),
    /** Logged in the training app; intensity from the session's effort (≤ 4 light, 5–7 medium, ≥ 8 hard). */
    STRENGTH("Krafttraining", 3.5, 5, 6),
    /** The training app's football replacement (jumps and intervals); intensity from the session's effort. */
    INTERVALS("Intervalltraining", 5, 7, 9);

    private final String label;
    private final double metLight;
    private final double metMedium;
    private final double metHard;

    /** Booked by the training app (strength sessions and the football replacement). */
    public boolean fromTrainingApp() {
        return this == STRENGTH || this == INTERVALS;
    }

    public double met(Intensity intensity) {
        return switch (intensity == null ? Intensity.MEDIUM : intensity) {
            case LIGHT -> metLight;
            case MEDIUM -> metMedium;
            case HARD -> metHard;
        };
    }
}

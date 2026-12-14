package at.v3rtumnus.planman.fitness.engine;

import lombok.With;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * A pain flag (§ 4.7). Open until two following sessions are answered without pain. {@code id} 0 = new, not yet
 * stored.
 */
@With
public record PainFlag(long id, PainLocation location, PainSide side, int severity, String exercise,
                       LocalDate since, int painFreeSessions, LocalDate resolvedOn) {

    /** Pain-free sessions after which a flag is resolved. */
    public static final int PAIN_FREE_TO_RESOLVE = 2;

    public boolean open() {
        return resolvedOn == null;
    }

    /** "Schulter rechts". */
    public String textDe() {
        return side.labelDe() == null ? location.labelDe() : location.labelDe() + " " + side.labelDe();
    }

    public boolean affects(Catalog.Exercise exercise) {
        return exercise.slug().equals(this.exercise) || location.loads(exercise);
    }

    /** The most severe open flag that affects the exercise. */
    public static Optional<PainFlag> worst(List<PainFlag> flags, Catalog.Exercise exercise) {
        return flags.stream().filter(f -> f.open() && f.affects(exercise))
                .max(Comparator.comparingInt(PainFlag::severity));
    }
}

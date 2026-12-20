package at.v3rtumnus.planman.fitness.engine;

import lombok.With;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * The engine's memory per exercise and person (§ 3.2 {@code fitness_exercise_state}). Rep sets use
 * {@code targetReps} within {@code repMin..repMax}; holds use {@code targetSeconds}. {@code rangeSwitchedBlock}: the
 * block in which a stall switched the rep range (once per block, § 4.6.1).
 */
@With
public record ExerciseState(String exercise, Load load, Integer targetReps, Integer targetSeconds, int repMin,
                            int repMax, Technique technique, BigDecimal bestE1rm, int stallCount, int missCount,
                            int exposures, LocalDate lastProgressOn, boolean calibrating, Integer rangeSwitchedBlock) {

    /** A fresh state with the catalog's rep range. */
    public static ExerciseState start(Catalog.Exercise exercise, Load load, Integer targetReps, Integer targetSeconds,
                                      boolean calibrating) {
        return new ExerciseState(exercise.slug(), load, targetReps, targetSeconds,
                exercise.repMin() == null ? 0 : exercise.repMin(), exercise.repMax() == null ? 0 : exercise.repMax(),
                Technique.NORMAL, null, 0, 0, 0, null, calibrating, null);
    }
}

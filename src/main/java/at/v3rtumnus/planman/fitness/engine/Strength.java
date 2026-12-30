package at.v3rtumnus.planman.fitness.engine;

import java.math.BigDecimal;
import java.util.List;

/** Estimated strength for charts and records: the engine's Epley e1RM, load × (1 + (reps + RIR) / 30). */
public final class Strength {

    private Strength() {
    }

    /** Best e1RM of the sets (each with its own load, else {@code fallback}); null for bodyweight and holds. */
    public static BigDecimal e1rm(Gear gear, List<SessionLog.SetResult> sets, Load fallback) {
        List<SessionLog.SetResult> reps = sets.stream().filter(s -> s.reps() != null).toList();
        return reps.isEmpty() ? null : Progression.e1rm(gear, reps, fallback);
    }

    /** The set with the best e1RM, or null. */
    public static SessionLog.SetResult best(Gear gear, List<SessionLog.SetResult> sets, Load fallback) {
        SessionLog.SetResult best = null;
        BigDecimal value = null;
        for (SessionLog.SetResult set : sets) {
            BigDecimal v = e1rm(gear, List.of(set), fallback);
            if (v != null && (value == null || v.compareTo(value) > 0)) {
                best = set;
                value = v;
            }
        }
        return best;
    }
}

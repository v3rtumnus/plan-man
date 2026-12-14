package at.v3rtumnus.planman.fitness.engine;

import at.v3rtumnus.planman.fitness.engine.Catalog.UnlockRule;
import at.v3rtumnus.planman.fitness.engine.SessionLog.SetResult;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Tracks and unlocks (§ 4.6.2): rung status per track, the unlock check after a session, and the progress bar of
 * the current rung towards the next one.
 */
public final class Tracks {

    public enum RungStatus {
        MASTERED, CURRENT, READY, NEXT, LATER, LOCKED
    }

    public record Rung(String exercise, int rank, RungStatus status) {
    }

    /** {@code fraction} 0–1; full when the next rung is ready. */
    public record Progress(double fraction, String textDe) {
    }

    public record TrackView(String track, List<Rung> rungs, Progress progress) {
    }

    private Tracks() {
    }

    public static List<TrackView> all(EngineInput in) {
        return in.catalog().tracks().stream().map(t -> track(in, t.code())).toList();
    }

    public static TrackView track(EngineInput in, String trackCode) {
        List<Catalog.Exercise> rungs = in.catalog().rungs(trackCode);
        String current = in.currentRung(trackCode);
        int currentRank = rungs.stream().filter(r -> r.slug().equals(current)).mapToInt(Catalog.Exercise::trackRank)
                .findFirst().orElse(0);
        List<Rung> result = new ArrayList<>();
        Catalog.Exercise next = null;
        for (Catalog.Exercise rung : rungs) {
            RungStatus status = status(in, rung, currentRank);
            result.add(new Rung(rung.slug(), rung.trackRank(), status));
            if (rung.trackRank() == currentRank + 1) {
                next = rung;
            }
        }
        Catalog.Exercise currentExercise = current == null ? null : in.catalog().get(current);
        return new TrackView(trackCode, result, progress(in, currentExercise, next, result));
    }

    private static RungStatus status(EngineInput in, Catalog.Exercise rung, int currentRank) {
        if (rung.trackRank() < currentRank) {
            return RungStatus.MASTERED;
        }
        if (rung.trackRank() == currentRank) {
            return RungStatus.CURRENT;
        }
        if (!Catalog.eligible(rung, in.gear().capabilities())) {
            return RungStatus.LOCKED;
        }
        if (ready(in, rung)) {
            return RungStatus.READY;
        }
        return rung.trackRank() == currentRank + 1 ? RungStatus.NEXT : RungStatus.LATER;
    }

    /** Stored as unlocked, or a rule that needs no session: a capability, or the last push-up test. */
    static boolean ready(EngineInput in, Catalog.Exercise rung) {
        UnlockRule rule = rung.unlockRule();
        if (in.unlocked().contains(rung.slug()) || rule == null) {
            return in.unlocked().contains(rung.slug());
        }
        if (rule.capability() != null) {
            return in.gear().capabilities().contains(rule.capability());
        }
        return UnlockRule.PUSH_UP_TEST.equals(rule.from()) && in.pushUpMax() != null
                && in.pushUpMax() >= rule.maxReps();
    }

    /** Does a session's sets of the rule's {@code from} exercise meet the rule? Every work set must. */
    static boolean holds(UnlockRule rule, Gear gear, List<SetResult> sets) {
        List<SetResult> work = sets.stream().filter(s -> s.reps() != null || s.seconds() != null).toList();
        if (work.isEmpty()) {
            return false;
        }
        for (SetResult set : work) {
            Load load = set.load() == null ? Load.NONE : set.load();
            if (rule.loadKg() != null && (!load.isDumbbell() || load.kg().compareTo(rule.loadKg()) < 0)
                    || rule.reps() != null && (set.reps() == null || set.reps() < rule.reps())
                    || rule.rirMin() != null && Progression.rir(set) < rule.rirMin()
                    || rule.seconds() != null && (set.seconds() == null || set.seconds() < rule.seconds())
                    || rule.reserveMin() != null && (set.reserveSeconds() == null
                    || set.reserveSeconds() < rule.reserveMin())) {
                return false;
            }
            if (rule.bandRank() != null) {
                int rank = load.isBand() ? gear.level(load.bandLevelId()).map(Gear.BandLevel::rank).orElse(0) : 0;
                int grip = rule.grip() == null ? 1 : rule.grip();
                if (rank < rule.bandRank() || rank == rule.bandRank() && load.grip() < grip) {
                    return false;
                }
            }
        }
        return true;
    }

    private static Progress progress(EngineInput in, Catalog.Exercise current, Catalog.Exercise next,
                                     List<Rung> rungs) {
        if (current == null) {
            return null;
        }
        Gear gear = in.gear();
        ExerciseState state = in.states().get(current.slug());
        if (next == null) {
            // last rung: towards the top load
            if (state != null && state.load().isDumbbell()) {
                BigDecimal top = gear.topStep();
                return new Progress(fraction(gear.stepIndex(state.load().kg()) + 1, gear.stepIndex(top) + 1),
                        "bis " + Format.kg(top) + " kg");
            }
            return null;
        }
        RungStatus nextStatus = rungs.stream().filter(r -> r.exercise().equals(next.slug())).findFirst()
                .map(Rung::status).orElse(RungStatus.LATER);
        if (nextStatus == RungStatus.READY) {
            return new Progress(1, next.nameDe() + " bereit");
        }
        UnlockRule rule = next.unlockRule();
        if (rule == null) {
            return null;
        }
        if (rule.capability() != null) {
            return new Progress(0, "braucht " + in.catalog().capabilityLabel(rule.capability()));
        }
        if (UnlockRule.PUSH_UP_TEST.equals(rule.from())) {
            int reps = in.pushUpMax() == null ? 0 : in.pushUpMax();
            return new Progress(fraction(reps, rule.maxReps()), reps + " von " + rule.maxReps() + " im Test");
        }
        if (state == null) {
            return new Progress(0, null);
        }
        if (rule.loadKg() != null && state.load().isDumbbell()) {
            int have = gear.stepIndex(state.load().kg());
            int need = gear.stepIndex(rule.loadKg());
            String goal = (current.dumbbells() == 2 ? "2 × " : "") + Format.kg(rule.loadKg()) + " kg"
                    + (rule.reps() == null ? "" : " × " + rule.reps());
            if (need > have) {
                return new Progress(fraction(have + 1, need + 1), "noch " + steps(need - have) + " bis " + goal);
            }
            return repsProgress(state, rule, goal);
        }
        if (rule.bandRank() != null && state.load().isBand()) {
            int grip = rule.grip() == null ? 1 : rule.grip();
            int have = gear.bandPosition(state.load());
            int need = (rule.bandRank() - 1) * 3 + grip;
            String goal = gear.bandLevels().stream().filter(l -> l.rank() == rule.bandRank()).findFirst()
                    .map(Gear.BandLevel::labelDe).orElse("Stufe " + rule.bandRank())
                    + (grip > 1 ? " · " + gear.gripText(grip) : "");
            if (need > have) {
                return new Progress(fraction(have, need), "noch " + steps(need - have) + " bis " + goal);
            }
            return repsProgress(state, rule, goal);
        }
        if (rule.seconds() != null) {
            int have = state.targetSeconds() == null ? 0 : state.targetSeconds();
            return new Progress(fraction(have, rule.seconds()), have + " von " + rule.seconds() + " s");
        }
        return repsProgress(state, rule, null);
    }

    private static Progress repsProgress(ExerciseState state, UnlockRule rule, String goal) {
        if (rule.reps() == null) {
            return new Progress(1, goal);
        }
        int have = state.targetReps() == null ? 0 : state.targetReps();
        return new Progress(fraction(have, rule.reps()), have + " von " + rule.reps() + " Wdh."
                + (goal == null ? "" : " bei " + goal));
    }

    private static String steps(int n) {
        return n == 1 ? "1 Stufe" : n + " Stufen";
    }

    private static double fraction(int have, int need) {
        return need <= 0 ? 1 : Math.max(0, Math.min(1, (double) have / need));
    }
}

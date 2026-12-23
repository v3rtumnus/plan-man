package at.v3rtumnus.planman.fitness.engine;

import at.v3rtumnus.planman.fitness.engine.EngineEvent.Type;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.PlannedExercise;
import at.v3rtumnus.planman.fitness.engine.SessionLog.SetResult;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Double progression (§ 4.6): reps up within the range, then the next real load step; two misses → one step down.
 * At the top of the equipment (24 kg, last band level at grip 3, bodyweight at the top of the range) the technique
 * ladder follows, then a harder variation if it still fits the superset (§ 4.6.1, pairing rule). Holds progress in
 * seconds (§ 4.3). Logged values count, whatever the plan said.
 */
final class Progression {

    /** e1RM must improve by 1 % to count as progress. */
    static final BigDecimal PROGRESS_FACTOR = new BigDecimal("1.01");
    static final int MISSES_FOR_LOAD_DOWN = 2;
    static final int HOLD_STEP = 5;
    /** Exposures without e1RM progress that make a stall (§ 4.6). */
    static final int STALL_EXPOSURES = 3;
    /** Far too easy: every set at the target with this reserve ("5+" in the app) → one dumbbell step up. */
    static final int TOO_EASY_RIR = 5;

    /** {@code switched}: the harder variation the slots move to, with its (new or existing) state. */
    record Result(ExerciseState state, List<EngineEvent> events, ExerciseState switched) {
    }

    private Progression() {
    }

    static Result evaluate(EngineInput in, Collection<Template> templates, PlannedExercise planned,
                           ExerciseState state, List<SetResult> sets, LocalDate date) {
        Catalog.Exercise exercise = in.catalog().get(planned.exercise());
        List<SetResult> work = sets.stream()
                .filter(s -> exercise.timed() ? s.seconds() != null : s.reps() != null).toList();
        if (work.isEmpty()) {
            return new Result(state, List.of(), null);
        }
        Load used = work.getLast().load() != null ? work.getLast().load() : state.load();
        if (!planned.progression()) {
            // a lighter dose (pain flag, re-entry, deload) must not become the new normal: keep the stored load;
            // a record still counts (§ 4.6), without touching the stall count
            Load keep = in.states().containsKey(exercise.slug()) ? state.load() : used;
            ExerciseState kept = state.withLoad(keep).withExposures(state.exposures() + 1);
            BigDecimal e1rm = exercise.timed() ? null : e1rm(in.gear(), work, used);
            if (e1rm != null && (state.bestE1rm() == null
                    || e1rm.compareTo(state.bestE1rm().multiply(PROGRESS_FACTOR)) > 0)) {
                kept = kept.withBestE1rm(e1rm).withLastProgressOn(date);
            }
            return new Result(kept, List.of(), null);
        }
        ExerciseState s = state.withLoad(used).withExposures(state.exposures() + 1);
        int rirTarget = planned.sets().isEmpty() ? 2 : planned.sets().getFirst().targetRir();
        return exercise.timed() ? hold(in, templates, exercise, s, work)
                : reps(in, templates, exercise, s, work, rirTarget, date);
    }

    private static Result reps(EngineInput in, Collection<Template> templates, Catalog.Exercise exercise,
                               ExerciseState s, List<SetResult> work, int rirTarget, LocalDate date) {
        Gear gear = in.gear();
        List<EngineEvent> events = new ArrayList<>();
        int minRir = work.stream().mapToInt(Progression::rir).min().orElse(0);
        int target = s.targetReps() == null ? s.repMin() : s.targetReps();
        boolean top = work.stream().allMatch(r -> r.reps() >= s.repMax());
        boolean atTarget = work.stream().allMatch(r -> r.reps() >= target);
        double mean = work.stream().mapToInt(SetResult::reps).average().orElse(0);
        BigDecimal e1rm = e1rm(gear, work, s.load());
        ExerciseState next = s;
        ExerciseState switched = null;
        if (s.calibrating()) {
            // first session of a new variation: no miss, the result sets the next target
            int calibrated = e1rm == null ? (int) Math.floor(mean)
                    : repsAt(e1rm, gear.effectiveKg(s.load()), rirTarget);
            next = s.withCalibrating(false).withTargetReps(clamp(calibrated, s.repMin(), s.repMax()));
        } else if (top && minRir >= 1) {
            Optional<Load> up = gear.up(s.load());
            if (up.isPresent()) {
                Load load = up.get();
                boolean newLevel = load.isBand() && !load.bandLevelId().equals(s.load().bandLevelId());
                int reps = newLevel || e1rm == null ? s.repMin()
                        : clamp(repsAt(e1rm, gear.effectiveKg(load), rirTarget), s.repMin(), s.repMax());
                next = s.withLoad(load).withTargetReps(reps).withMissCount(0);
                events.add(new EngineEvent(Type.PROGRESS_LOAD, exercise.slug(), exercise.nameDe() + ": nächstes Mal "
                        + gear.loadText(load, exercise.dumbbells()) + ", " + reps + " Wdh."));
            } else {
                Result ceiling = ceiling(in, templates, exercise, s.withMissCount(0));
                next = ceiling.state();
                switched = ceiling.switched();
                events.addAll(ceiling.events());
            }
        } else if (atTarget && minRir >= TOO_EASY_RIR && e1rm != null && s.load().isDumbbell()
                && gear.up(s.load()).isPresent()) {
            // far too easy (often right after the assessment): one dumbbell step now instead of climbing the range
            // 2 reps at a time; the reps from the e1RM, at least rep_min
            Load load = gear.up(s.load()).get();
            int reps = clamp(repsAt(e1rm, gear.effectiveKg(load), rirTarget), s.repMin(), s.repMax());
            next = s.withLoad(load).withTargetReps(reps).withMissCount(0);
            events.add(new EngineEvent(Type.PROGRESS_LOAD, exercise.slug(), exercise.nameDe() + ": viel Reserve, "
                    + "nächstes Mal " + gear.loadText(load, exercise.dumbbells()) + ", " + reps + " Wdh."));
        } else if (atTarget && minRir >= 1) {
            int reps = Math.min(target + (minRir >= 3 ? 2 : 1), s.repMax());
            next = s.withTargetReps(reps).withMissCount(0);
            if (reps != target) {
                events.add(new EngineEvent(Type.PROGRESS_REPS, exercise.slug(),
                        exercise.nameDe() + ": nächstes Mal " + reps + " Wdh."));
            }
        } else if (mean < s.repMin() || minRir == 0 && work.stream().anyMatch(r -> r.reps() < target)) {
            next = s.withMissCount(s.missCount() + 1);
            if (next.missCount() >= MISSES_FOR_LOAD_DOWN) {
                Optional<Load> down = gear.down(s.load());
                int reps = Math.min(s.repMin() + 2, s.repMax());
                next = next.withMissCount(0).withTargetReps(down.isPresent() ? reps : s.repMin())
                        .withLoad(down.orElse(s.load()));
                events.add(new EngineEvent(Type.LOAD_DOWN, exercise.slug(), exercise.nameDe() + ": nächstes Mal "
                        + (down.isPresent() ? gear.loadText(down.get(), exercise.dumbbells()) + ", " + reps
                        : String.valueOf(s.repMin())) + " Wdh."));
            }
        }
        if (e1rm != null) {
            if (s.bestE1rm() == null || e1rm.compareTo(s.bestE1rm().multiply(PROGRESS_FACTOR)) > 0) {
                next = next.withBestE1rm(e1rm).withStallCount(0).withLastProgressOn(date);
            } else {
                next = next.withStallCount(next.stallCount() + 1);
            }
            // a session that already changed the load or the exercise waits with the stall ladder
            if (next.stallCount() >= STALL_EXPOSURES && events.isEmpty() && switched == null && !s.calibrating()) {
                Result stall = stall(in, templates, exercise, next, e1rm, rirTarget, date);
                next = stall.state();
                switched = stall.switched();
                events.addAll(stall.events());
            }
        }
        return new Result(next, events, switched);
    }

    /**
     * Stall below the ceiling (§ 4.6.1), one step per stall, the stall count starts again after each: switch the rep
     * range once per block (dumbbell exercises, not prehab), then a harder variation that fits every superset, then
     * the technique ladder, else a topic for the block review.
     */
    private static Result stall(EngineInput in, Collection<Template> templates, Catalog.Exercise exercise,
                                ExerciseState s, BigDecimal e1rm, int rirTarget, LocalDate date) {
        ExerciseState reset = s.withStallCount(0).withMissCount(0);
        int block = in.block() == null ? 0 : in.block().at(date).number();
        if (exercise.loadModel() == ExerciseLoadModel.DUMBBELL && exercise.pattern() != MovementPattern.PREHAB
                && s.load().isDumbbell() && (s.rangeSwitchedBlock() == null || s.rangeSwitchedBlock() != block)) {
            return range(in.gear(), exercise, reset.withRangeSwitchedBlock(block), e1rm, rirTarget);
        }
        Optional<Result> harder = harder(in, templates, exercise, reset);
        if (harder.isPresent()) {
            return harder.get();
        }
        Technique technique = s.technique().next();
        if (technique != null) {
            return new Result(reset.withTechnique(technique).withTargetReps(s.repMin()), List.of(new EngineEvent(
                    Type.STALL_TECHNIQUE, exercise.slug(), exercise.nameDe() + ": Stillstand, jetzt "
                    + technique.labelDe() + ".")), null);
        }
        return new Result(reset, List.of(new EngineEvent(Type.STALL_NO_OPTION, exercise.slug(), exercise.nameDe()
                + ": Stillstand ohne weitere Option, Thema für den Block-Review.")), null);
    }

    /**
     * The other rep range: the catalog range ↔ 12–15 (ranges up to 12 reps) or 6–10 (higher ranges); the load the
     * e1RM allows for the new range at the RIR target.
     */
    static Result range(Gear gear, Catalog.Exercise exercise, ExerciseState s, BigDecimal e1rm, int rirTarget) {
        int catalogMin = exercise.repMin();
        int catalogMax = exercise.repMax();
        boolean atCatalog = s.repMin() == catalogMin && s.repMax() == catalogMax;
        int min = !atCatalog ? catalogMin : catalogMax <= 12 ? 12 : 6;
        int max = !atCatalog ? catalogMax : catalogMax <= 12 ? 15 : 10;
        Load load = s.load();
        while (repsAt(e1rm, gear.effectiveKg(load), rirTarget) < min && gear.down(load).isPresent()) {
            load = gear.down(load).get();
        }
        while (repsAt(e1rm, gear.effectiveKg(load), rirTarget) > max && gear.up(load).isPresent()
                && repsAt(e1rm, gear.effectiveKg(gear.up(load).get()), rirTarget) >= min) {
            load = gear.up(load).get();
        }
        int target = clamp(repsAt(e1rm, gear.effectiveKg(load), rirTarget), min, max);
        return new Result(s.withRepMin(min).withRepMax(max).withLoad(load).withTargetReps(target), List.of(
                new EngineEvent(Type.STALL_RANGE, exercise.slug(), exercise.nameDe() + ": Stillstand, neuer Bereich "
                        + min + "–" + max + " Wdh., nächstes Mal " + gear.loadText(load, exercise.dumbbells()) + ", "
                        + target + " Wdh.")), null);
    }

    /**
     * Holds: all sets at the target with ≥ 10 s reserve → +5 s (+10 s with 20 s+), at {@code seconds_max} → harder
     * variation; target reached without reserve → hold; below target twice → −5 s.
     */
    private static Result hold(EngineInput in, Collection<Template> templates, Catalog.Exercise exercise,
                               ExerciseState s, List<SetResult> work) {
        int target = s.targetSeconds() == null ? exercise.secondsMin() : s.targetSeconds();
        int minHeld = work.stream().mapToInt(SetResult::seconds).min().orElse(0);
        int minReserve = work.stream().mapToInt(r -> r.reserveSeconds() == null ? 0 : r.reserveSeconds()).min()
                .orElse(0);
        if (s.calibrating()) {
            int seconds = clamp(minHeld / HOLD_STEP * HOLD_STEP, exercise.secondsMin(), exercise.secondsMax());
            return new Result(s.withCalibrating(false).withTargetSeconds(seconds), List.of(), null);
        }
        if (minHeld >= target && minReserve >= 10) {
            if (target >= exercise.secondsMax()) {
                return ceiling(in, templates, exercise, s.withMissCount(0));
            }
            int seconds = Math.min(target + (minReserve >= 20 ? 2 * HOLD_STEP : HOLD_STEP), exercise.secondsMax());
            return new Result(s.withTargetSeconds(seconds).withMissCount(0), List.of(new EngineEvent(
                    Type.PROGRESS_REPS, exercise.slug(), exercise.nameDe() + ": nächstes Mal " + seconds + " s.")), null);
        }
        if (minHeld >= target) {
            return new Result(s.withMissCount(0), List.of(), null);
        }
        ExerciseState next = s.withMissCount(s.missCount() + 1);
        if (next.missCount() < MISSES_FOR_LOAD_DOWN) {
            return new Result(next, List.of(), null);
        }
        int seconds = Math.max(target - HOLD_STEP, exercise.secondsMin());
        return new Result(next.withMissCount(0).withTargetSeconds(seconds), List.of(new EngineEvent(Type.LOAD_DOWN,
                exercise.slug(), exercise.nameDe() + ": nächstes Mal " + seconds + " s.")), null);
    }

    /**
     * Top of the range with no heavier load: with dumbbells or bands the technique ladder first, then a harder
     * variation that fits every superset it is in (§ 4.6.1). Bodyweight and holds have no load step, so the harder
     * rung comes first and the technique ladder only when there is none (a Nordic curl cannot pause at the bottom).
     */
    private static Result ceiling(EngineInput in, Collection<Template> templates, Catalog.Exercise exercise,
                                  ExerciseState s) {
        Optional<Catalog.Edge> harder = harderEdge(in, templates, exercise);
        boolean loaded = exercise.loadModel() == ExerciseLoadModel.DUMBBELL
                || exercise.loadModel() == ExerciseLoadModel.BAND;
        Technique technique = s.technique().next();
        if (!exercise.timed() && technique != null && (loaded || harder.isEmpty())) {
            return new Result(s.withTechnique(technique).withTargetReps(s.repMin()), List.of(new EngineEvent(
                    Type.CEILING_TECHNIQUE, exercise.slug(), exercise.nameDe() + ": oberste Stufe erreicht, jetzt "
                    + technique.labelDe() + ".")), null);
        }
        if (harder.isEmpty()) {
            return new Result(s, List.of(new EngineEvent(Type.STALL_NO_OPTION, exercise.slug(), exercise.nameDe()
                    + ": keine passende schwerere Variante, Thema für den Block-Review.")), null);
        }
        return switchTo(in, exercise, s, harder.get());
    }

    /** The harder variation the exercise can switch to: eligible and fitting every superset it is in. */
    private static Optional<Catalog.Edge> harderEdge(EngineInput in, Collection<Template> templates,
                                                     Catalog.Exercise exercise) {
        return in.catalog().edgesFrom(exercise.slug(), VariationKind.HARDER).stream()
                .filter(e -> Catalog.eligible(in.catalog().get(e.to()), in.gear().capabilities()))
                .filter(e -> fitsEverywhere(in.catalog(), templates, exercise.slug(), in.catalog().get(e.to())))
                .findFirst();
    }

    private static Optional<Result> harder(EngineInput in, Collection<Template> templates, Catalog.Exercise exercise,
                                           ExerciseState s) {
        return harderEdge(in, templates, exercise).map(edge -> switchTo(in, exercise, s, edge));
    }

    /** Switch to a harder variation: its own state if it had one, else the scaled load, calibrating. */
    private static Result switchTo(EngineInput in, Catalog.Exercise exercise, ExerciseState s, Catalog.Edge edge) {
        Catalog.Exercise to = in.catalog().get(edge.to());
        ExerciseState switched = in.states().get(to.slug());
        if (switched == null) {
            ExerciseState fresh = SessionGenerator.state(in, to);
            Load load = to.loadModel() == ExerciseLoadModel.DUMBBELL && s.load().isDumbbell()
                    ? in.gear().scaled(s.load(), edge.loadFactor() == null ? BigDecimal.ONE
                    : edge.loadFactor()) : fresh.load();
            switched = fresh.withLoad(load).withCalibrating(true);
        }
        return new Result(s, List.of(new EngineEvent(Type.VARIATION_SWITCH, to.slug(), exercise.nameDe() + " → "
                + to.nameDe() + " (" + (to.timed() ? switched.targetSeconds() + " s"
                : in.gear().loadText(switched.load(), to.dumbbells())) + "), "
                + SessionGenerator.calibrationCheck(to) + " prüfen.")), switched);
    }

    private static boolean fitsEverywhere(Catalog catalog, Collection<Template> templates, String from,
                                          Catalog.Exercise to) {
        return templates.stream().allMatch(t -> t.slots().stream().filter(sl -> sl.exercise().equals(from))
                .allMatch(sl -> TemplateRules.canSwitch(t, sl, to, catalog)));
    }

    static int rir(SetResult set) {
        return set.rir() == null ? 0 : set.rir();
    }

    /** Best Epley e1RM of the sets: load × (1 + (reps + rir) / 30); null for bodyweight. */
    static BigDecimal e1rm(Gear gear, List<SetResult> sets, Load fallback) {
        BigDecimal best = null;
        for (SetResult set : sets) {
            BigDecimal kg = gear.effectiveKg(set.load() != null ? set.load() : fallback);
            if (kg == null) {
                continue;
            }
            BigDecimal value = kg.multiply(BigDecimal.ONE.add(BigDecimal.valueOf(set.reps() + rir(set))
                    .divide(BigDecimal.valueOf(30), 6, RoundingMode.HALF_UP))).setScale(2, RoundingMode.HALF_UP);
            if (best == null || value.compareTo(best) > 0) {
                best = value;
            }
        }
        return best;
    }

    /** Reps possible at a load with the given reserve: 30 × (e1RM / load − 1) − rir. */
    static int repsAt(BigDecimal e1rm, BigDecimal kg, int rir) {
        double toFailure = 30 * (e1rm.doubleValue() / kg.doubleValue() - 1);
        return (int) Math.floor(toFailure + 1e-9) - rir;
    }

    static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}

package at.v3rtumnus.planman.fitness.engine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * The next enhancement of an exercise and the way there (phase 2b-1), by the rules of {@link Progression}: one pip
 * per rep of the current range (holds: per {@value Progression#HOLD_STEP} s), the target, and what comes after the
 * top of the range: the next dumbbell or band step, else (at the ceiling) the harder variation or the technique.
 *
 * <p>{@code sessions}: successful sessions until then at +1 rep (+5 s); {@code sessionsFast} at +2 reps (+10 s),
 * when every set has 3+ reps (20 s) in reserve. Null while calibrating (the first session sets the target).
 *
 * @param unit "Wdh." or "s"
 */
public record NextStep(String exercise, String nowDe, String unit, List<Pip> pips, String nextDe, Integer sessions,
                       Integer sessionsFast) {

    /** {@code state}: done (reached), next (the target), open. */
    public record Pip(int value, String state) {
    }

    public static Optional<NextStep> of(EngineInput in, Collection<Template> templates, Catalog.Exercise e,
                                        ExerciseState s) {
        if (s == null) {
            return Optional.empty();
        }
        Gear gear = in.gear();
        boolean timed = e.timed();
        int min = timed ? e.secondsMin() : s.repMin();
        int max = timed ? e.secondsMax() : s.repMax();
        int step = timed ? Progression.HOLD_STEP : 1;
        Integer rawTarget = timed ? s.targetSeconds() : s.targetReps();
        if (max <= 0 || min > max) {
            return Optional.empty();
        }
        int target = Math.max(min, Math.min(max, rawTarget == null ? min : rawTarget));
        List<Pip> pips = new ArrayList<>();
        for (int v = min; v <= max; v += step) {
            pips.add(new Pip(v, v < target ? "done" : v == target ? "next" : "open"));
        }
        if ((max - min) % step != 0) {
            pips.add(new Pip(max, max == target ? "next" : "open"));
        }
        String load = s.load() == null || s.load().equals(Load.NONE) ? null : gear.loadText(s.load(), e.dumbbells());
        String technique = s.technique() == null || s.technique() == Technique.NORMAL ? null : s.technique().labelDe();
        String now = load == null ? technique : technique == null ? load : load + " · " + technique;
        Integer sessions = s.calibrating() ? null : (max - target) / step + 1;
        Integer fast = s.calibrating() ? null : (int) Math.ceil((max - target) / (2.0 * step)) + 1;
        return Optional.of(new NextStep(e.slug(), now, timed ? "s" : "Wdh.", pips, next(in, templates, e, s),
                sessions, fast));
    }

    /** What the top of the range leads to, in the order of {@link Progression}'s ceiling rule. */
    private static String next(EngineInput in, Collection<Template> templates, Catalog.Exercise e, ExerciseState s) {
        Gear gear = in.gear();
        if (!e.timed() && s.load() != null && (s.load().isDumbbell() || s.load().isBand())) {
            Optional<Load> up = gear.up(s.load());
            if (up.isPresent()) {
                return gear.loadText(up.get(), e.dumbbells());
            }
        }
        Optional<Catalog.Edge> harder = Progression.harderEdge(in, templates, e);
        boolean loaded = e.loadModel() == ExerciseLoadModel.DUMBBELL || e.loadModel() == ExerciseLoadModel.BAND;
        Technique technique = s.technique() == null ? Technique.NORMAL.next() : s.technique().next();
        if (!e.timed() && technique != null && (loaded || harder.isEmpty())) {
            return technique.labelDe();
        }
        return harder.map(h -> in.catalog().get(h.to()).nameDe()).orElse("Ende der Leiter");
    }

    /** "noch 5 erfolgreiche Einheiten bis 2 × 13,5 kg (3 mit viel Reserve)". */
    public String textDe() {
        if (sessions == null) {
            return "Erste Einheit: das Ziel kommt aus deinem Ergebnis";
        }
        String count = sessions == 1 ? "noch 1 erfolgreiche Einheit" : "noch " + sessions + " erfolgreiche Einheiten";
        String faster = sessionsFast != null && sessionsFast < sessions
                ? " (" + sessionsFast + " mit viel Reserve)" : "";
        return count + " bis " + nextDe + faster;
    }
}

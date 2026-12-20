package at.v3rtumnus.planman.fitness.engine;

import at.v3rtumnus.planman.fitness.engine.PlannedSession.AssessmentMode;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.AssessmentProtocol;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.Block;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.Change;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.ChangeKind;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.Changeover;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.Notice;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.NoticeKind;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.PlannedExercise;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.PlannedSet;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.SetupItem;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.SetupKind;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.Warmup;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.WarmupItem;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * Session generation (§ 4.5): prescribe every slot, order the supersets by changeover cost (main before secondary),
 * cut rounds to the time cap, then derive the setup list and the changeover hints.
 */
final class SessionGenerator {

    /** Warm-up: seconds per rep (quick, light reps) and per item (reading, changing place). */
    static final int WARMUP_SECONDS_PER_REP = 2;
    static final int WARMUP_ITEM_OVERHEAD = 10;
    static final int WARMUP_REPS = 15;
    /** Reps of the warm-up items that differ from {@link #WARMUP_REPS} (per side for one-sided ones). */
    static final Map<String, Integer> WARMUP_REPS_BY_EXERCISE = Map.of("bodyweight-squat", 10, "leg-swing", 10,
            "lateral-bound-stick", 5);
    /** The warm-up set of the first main exercise: its working load, few reps. */
    static final int RAMP_UP_REPS = 5;
    /** Circuit: pause between two intervals and rest after a round. */
    static final int CIRCUIT_PAUSE = 30;
    static final int REST_CIRCUIT = 60;
    static final String REPLACEMENT_CODE = "F";
    /**
     * The jump block at the start of plans A and B (D19): landings with a held stop, a fixed dose, no progression.
     * Its group number 0 is below every template group.
     */
    static final Map<String, String> JUMPS = Map.of("A", "squat-jump-stick", "B", "lateral-bound-stick");
    static final int JUMP_GROUP = 0;
    static final int JUMP_ROUNDS = 2;
    static final int REST_JUMPS = 45;
    static final int DELOAD_RIR = 4;
    /** Comparison tests (D21): one block per test after the jumps. */
    static final int TEST_GROUP = -1;
    static final int REST_TEST = 90;
    static final String SIT_TO_STAND = "sit-to-stand";
    static final int SIT_TO_STAND_SECONDS = 60;
    static final String ROTATION = "SHOULDER_ROTATION";
    /** Tracks made lighter on the day after football. */
    static final Set<String> FOOTBALL_YESTERDAY_TRACKS = Set.of("NORDIC", "ADDUCTOR");
    static final int SECONDS_PER_REP = 3;
    static final int SET_OVERHEAD = 5;
    static final int TRANSITION = 15;
    static final int REST_MAIN = 75;
    static final int REST_SECONDARY = 60;
    static final int REST_SINGLE = 90;
    static final int REDIAL = 15;
    static final int PLACE_CHANGE = 20;
    /** Weight of a superset placed before one of higher rank, in changeover units. */
    static final int PRIORITY_PENALTY = 10;
    /** Places by capability, in setup order. */
    static final Map<String, String> PLACES = placeMap();

    private SessionGenerator() {
    }

    private static Map<String, String> placeMap() {
        Map<String, String> places = new LinkedHashMap<>();
        places.put("FLOOR", "Matte");
        places.put("CHAIR", "Stuhl");
        places.put("SOFA_EDGE", "Sofa");
        places.put("STAIR_STEP", "Treppe");
        return places;
    }

    /** A superset while it is being built: rounds may still be cut. */
    record Draft(int group, Priority priority, List<PlannedExercise> exercises) {
    }

    private record Dose(Load load, Integer reps, Integer seconds) {
    }

    static PlannedSession regular(EngineInput in, Scheduler.Slot slot, LocalDate today, Set<Modifier> modifiers) {
        Template template = in.templates().get(slot.templateCode());
        LocalDate date = slot.date() != null ? slot.date() : today;
        EngineInput.TrainingBlock block = in.block() == null ? null : in.block().at(date);
        int week = block == null ? 1 : block.week(date);
        boolean easyStart = block == null || block.number() == 1 && week <= 2;
        List<Notice> notices = new ArrayList<>();
        if (slot.kind() == SessionKind.REENTRY) {
            notices.add(new Notice(NoticeKind.REENTRY, "Wiedereinstieg: alles eine Stufe leichter."));
        }
        if (slot.kind() == SessionKind.DELOAD) {
            notices.add(new Notice(NoticeKind.DELOAD, "Deload-Woche: eine Runde weniger, Wiederholungen unten im "
                    + "Bereich, nichts wird gesteigert. Block " + (block.number() + 1) + " beginnt am "
                    + Format.date(block.endsOn())));
        }
        if (modifiers.contains(Modifier.FOOTBALL_TOMORROW)) {
            notices.add(new Notice(NoticeKind.FOOTBALL_TOMORROW, "Fußball morgen: Beine heute leicht."));
        }
        if (modifiers.contains(Modifier.FOOTBALL_YESTERDAY) && template.slots().stream()
                .anyMatch(s -> FOOTBALL_YESTERDAY_TRACKS.contains(s.trackCode()))) {
            notices.add(new Notice(NoticeKind.FOOTBALL_YESTERDAY,
                    "Fußball gestern: Beinbeuger und Adduktoren heute leicht."));
        }
        List<Draft> drafts = new ArrayList<>();
        for (List<Template.Slot> group : template.groups()) {
            List<PlannedExercise> exercises = new ArrayList<>();
            for (Template.Slot s : group) {
                prescribe(in, template, s, slot.kind(), modifiers, easyStart, notices).ifPresent(exercises::add);
            }
            if (!exercises.isEmpty()) {
                // dumbbell exercise first, band or bodyweight second (stable)
                exercises.sort(Comparator.comparingInt(e -> e.load().isDumbbell() ? 0 : 1));
                drafts.add(new Draft(group.getFirst().group(), group.getFirst().priority(), exercises));
            }
        }
        drafts.stream().flatMap(d -> d.exercises().stream()).filter(e -> e.replaces() == null)
                .map(e -> in.catalog().get(e.exercise())).filter(e -> state(in, e).calibrating())
                .sorted(Comparator.comparing(Catalog.Exercise::nameDe))
                .forEach(e -> notices.add(new Notice(NoticeKind.CALIBRATION,
                        (state(in, e).exposures() == 0 ? "Neu: " : "Nach der Pause: ") + e.nameDe() + " · "
                        + calibrationCheck(e) + " prüfen.")));
        List<Draft> ordered = order(in.catalog(), drafts);
        // the warm-up set belongs to the first lifting exercise; the jumps replace the warm-up's own jumps
        Warmup warmup = warmup(in, rampUp(in, ordered), false);
        List<Draft> withJumps = new ArrayList<>();
        jumps(in, template.code(), slot.kind(), modifiers, notices).ifPresent(withJumps::add);
        withJumps.addAll(comparisonTests(in, slot.kind(), date, notices));
        withJumps.addAll(ordered);
        ordered = timeCap(in, withJumps, warmup, (in.settings().sessionMinutes() + 2) * 60);
        String title = "Plan " + template.code() + " · " + switch (slot.kind()) {
            case REENTRY -> "Wiedereinstieg";
            case DELOAD -> "Deload";
            default -> "Ganzkörper";
        };
        return assemble(in, slot, title, modifiers, notices, warmup, ordered, true);
    }

    /** What to check on a new exercise: the load, or for bodyweight work the reps or the hold time. */
    static String calibrationCheck(Catalog.Exercise exercise) {
        return switch (exercise.loadModel()) {
            case DUMBBELL -> "Gewicht";
            case BAND -> "Band";
            case TIMED -> "Haltezeit";
            default -> "Wiederholungen";
        };
    }

    // --- prescription

    private static Optional<PlannedExercise> prescribe(EngineInput in, Template template, Template.Slot slot,
                                                       SessionKind kind, Set<Modifier> modifiers, boolean easyStart,
                                                       List<Notice> notices) {
        Catalog catalog = in.catalog();
        Gear gear = in.gear();
        Catalog.Exercise exercise = catalog.get(slot.exercise());
        ExerciseState state = state(in, exercise);
        Dose dose = new Dose(state.load(), state.targetReps(), state.targetSeconds());
        int rounds = slot.rounds();
        int rir = slot.rirTarget();
        boolean progression = true;
        String replaces = null;
        if (easyStart) {
            rounds = Math.min(rounds, 2);
            rir = Math.max(rir, 3);
        }
        Optional<PainFlag> flag = PainFlag.worst(in.painFlags(), exercise);
        if (flag.isPresent()) {
            PainFlag f = flag.get();
            progression = false;
            rir = Math.max(rir, 3);
            if (f.severity() >= 3) {
                notices.add(new Notice(NoticeKind.PAIN_REGRESSION, f.textDe() + ": " + exercise.nameDe() + " fällt aus."));
                return Optional.empty();
            }
            Optional<Catalog.Edge> relief = f.severity() == 2 ? relief(in, template, slot, exercise, f) : Optional.empty();
            if (relief.isPresent()) {
                Catalog.Exercise alternative = catalog.get(relief.get().to());
                ExerciseState own = in.states().get(alternative.slug());
                Dose start = own != null ? new Dose(own.load(), own.targetReps(), own.targetSeconds())
                        : startDose(gear, alternative, state.load(), relief.get().loadFactor());
                dose = lighter(gear, alternative, start);
                notices.add(new Notice(NoticeKind.PAIN_REGRESSION,
                        f.textDe() + ": " + alternative.nameDe() + " statt " + exercise.nameDe() + "."));
                replaces = exercise.slug();
                exercise = alternative;
            } else {
                dose = lighter(gear, exercise, dose);
                notices.add(new Notice(NoticeKind.PAIN_REGRESSION, f.textDe() + ": " + exercise.nameDe() + " leichter."));
            }
        } else if (exercise.pattern() == MovementPattern.PREHAB && dose.load().isBand() && in.painFlags().stream()
                .anyMatch(f -> f.open() && f.severity() >= 3 && f.location() == PainLocation.SHOULDER)) {
            // severe shoulder pain: prehab stays, at the lightest band
            dose = new Dose(Load.band(gear.lowestLevel().id(), 1), dose.reps(), dose.seconds());
            progression = false;
        }
        if (kind == SessionKind.REENTRY) {
            dose = lighter(gear, exercise, dose);
            rir = Math.max(rir, 3);
            progression = false;
        }
        if (kind == SessionKind.DELOAD) {
            // § 4.8: one round less (prehab keeps 2), same load, reps at the bottom of the range, RIR 4
            rounds = Math.max(Math.min(rounds, exercise.pattern() == MovementPattern.PREHAB ? 2 : 1), rounds - 1);
            dose = new Dose(dose.load(), exercise.timed() ? null : state.repMin(),
                    exercise.timed() ? exercise.secondsMin() : null);
            rir = Math.max(rir, DELOAD_RIR);
            progression = false;
        }
        if (modifiers.contains(Modifier.FOOTBALL_TOMORROW) && exercise.legs()) {
            rounds = Math.max(1, rounds - 1);
            rir = Math.max(rir, 3);
            progression = false;
        }
        // the day after a match the hamstrings and adductors are still tired: eccentric work lighter
        if (modifiers.contains(Modifier.FOOTBALL_YESTERDAY) && FOOTBALL_YESTERDAY_TRACKS.contains(slot.trackCode())) {
            rounds = Math.max(1, rounds - 1);
            rir = Math.max(rir, 3);
            progression = false;
        }
        List<PlannedSet> sets = new ArrayList<>();
        for (int i = 1; i <= rounds; i++) {
            sets.add(exercise.timed()
                    ? new PlannedSet(i, null, null, null, dose.seconds(), rir, null)
                    : new PlannedSet(i, dose.reps(), state.repMin(), state.repMax(), null, rir, null));
        }
        Technique technique = replaces == null ? state.technique() : Technique.NORMAL;
        return Optional.of(new PlannedExercise(slot.id(), exercise.slug(), null, dose.load(),
                gear.loadText(dose.load(), exercise.dumbbells()), exercise.dumbbells(), technique, sets, progression,
                replaces, null));
    }

    /** The stored state, or a cautious start for an exercise without one. */
    static ExerciseState state(EngineInput in, Catalog.Exercise exercise) {
        ExerciseState state = in.states().get(exercise.slug());
        if (state != null) {
            return state;
        }
        Dose start = startDose(in.gear(), exercise, null, null);
        return ExerciseState.start(exercise, start.load(), start.reps(), start.seconds(), true);
    }

    /**
     * Start load of an exercise, scaled from another exercise's load where both use dumbbells; otherwise the
     * lightest band (grip 1), or a moderate dumbbell step.
     */
    static Dose startDose(Gear gear, Catalog.Exercise exercise, Load from, BigDecimal factor) {
        Load load = switch (exercise.loadModel()) {
            case DUMBBELL -> from != null && from.isDumbbell()
                    ? gear.scaled(from, factor == null ? BigDecimal.ONE : factor)
                    : Load.dumbbell(gear.nearestStep(BigDecimal.valueOf(exercise.dumbbells() == 1 ? 8 : 5)));
            case BAND -> Load.band(gear.lowestLevel().id(), 1);
            default -> Load.NONE;
        };
        return exercise.timed() ? new Dose(load, null, exercise.secondsMin())
                : new Dose(load, exercise.repMin(), null);
    }

    /** One step lighter: a lighter load, or for bodyweight 2 reps fewer, for holds 5 s shorter. */
    private static Dose lighter(Gear gear, Catalog.Exercise exercise, Dose dose) {
        if (dose.load().isDumbbell() || dose.load().isBand()) {
            return new Dose(gear.downOrSame(dose.load()), dose.reps(), dose.seconds());
        }
        if (exercise.timed()) {
            return new Dose(dose.load(), null, Math.max(exercise.secondsMin(), dose.seconds() - 5));
        }
        return new Dose(dose.load(), Math.max(exercise.repMin(), dose.reps() - 2), null);
    }

    /** An easier or alternative variation that spares the painful place and still fits the superset. */
    private static Optional<Catalog.Edge> relief(EngineInput in, Template template, Template.Slot slot,
                                                 Catalog.Exercise exercise, PainFlag flag) {
        List<Catalog.Edge> edges = new ArrayList<>(in.catalog().edgesFrom(exercise.slug(), VariationKind.ALTERNATIVE));
        edges.addAll(in.catalog().edgesFrom(exercise.slug(), VariationKind.EASIER));
        return edges.stream().filter(e -> e.relieves().contains(flag.location().name()))
                .filter(e -> Catalog.eligible(in.catalog().get(e.to()), in.gear().capabilities()))
                .filter(e -> TemplateRules.canSwitch(template, slot, in.catalog().get(e.to()), in.catalog()))
                .findFirst();
    }

    // --- order and changeovers

    /** Simulated dumbbell pair; null = not set yet (the setup list presets it, no re-dial). */
    static final class Dial {
        final BigDecimal[] kg = new BigDecimal[2];
        final BigDecimal[] first = new BigDecimal[2];
        final List<Set<BigDecimal>> held = List.of(new HashSet<>(), new HashSet<>());
        /** Re-dials of the last {@link #apply} back to a weight the dumbbell held earlier in the session. */
        final Set<Integer> back = new HashSet<>();

        /** Sets the dumbbells for a superset; returns the re-dials (dumbbell index → kg), presets excluded. */
        Map<Integer, BigDecimal> apply(List<PlannedExercise> exercises) {
            List<BigDecimal> singles = new ArrayList<>();
            BigDecimal both = null;
            for (PlannedExercise e : exercises) {
                if (e.load().isDumbbell()) {
                    if (e.dumbbells() == 2) {
                        both = e.load().kg();
                    } else {
                        singles.add(e.load().kg());
                    }
                }
            }
            Map<Integer, BigDecimal> target = new TreeMap<>();
            if (both != null) {
                target.put(0, both);
                target.put(1, both);
            } else if (singles.size() >= 2) {
                BigDecimal a = singles.get(0);
                BigDecimal b = singles.get(1);
                boolean swap = diff(0, b) + diff(1, a) < diff(0, a) + diff(1, b);
                target.put(0, swap ? b : a);
                target.put(1, swap ? a : b);
            } else if (singles.size() == 1) {
                BigDecimal a = singles.getFirst();
                if (!same(kg[0], a) && !same(kg[1], a)) {
                    target.put(kg[0] == null || kg[1] != null ? 0 : 1, a);
                }
            }
            Map<Integer, BigDecimal> redials = new TreeMap<>();
            back.clear();
            target.forEach((i, value) -> {
                if (kg[i] == null) {
                    first[i] = value;
                } else if (!same(kg[i], value)) {
                    redials.put(i, value);
                    if (held.get(i).stream().anyMatch(v -> same(v, value))) {
                        back.add(i);
                    }
                }
                kg[i] = value;
                held.get(i).add(value);
            });
            return redials;
        }

        private int diff(int i, BigDecimal value) {
            return kg[i] != null && !same(kg[i], value) ? 1 : 0;
        }
    }

    private static boolean same(BigDecimal a, BigDecimal b) {
        return a != null && b != null && a.compareTo(b) == 0;
    }

    static Set<String> places(Catalog catalog, List<PlannedExercise> exercises) {
        Set<String> places = new LinkedHashSet<>();
        PLACES.forEach((capability, place) -> {
            if (exercises.stream().anyMatch(e -> catalog.get(e.exercise()).requirements().contains(capability))) {
                places.add(place);
            }
        });
        return places;
    }

    /**
     * Changeover cost of an order: re-dials + 0.5 per place change + a penalty per superset placed before one of
     * higher rank. Ranks: the lead superset (the first main one of the plan), other main ones, secondary ones.
     */
    static double cost(Catalog catalog, List<Draft> order) {
        int lead = order.stream().filter(d -> d.priority() == Priority.MAIN).mapToInt(Draft::group).min().orElse(-1);
        Dial dial = new Dial();
        double cost = 0;
        Set<String> previous = null;
        for (int i = 0; i < order.size(); i++) {
            Draft draft = order.get(i);
            cost += dial.apply(draft.exercises()).size();
            Set<String> places = places(catalog, draft.exercises());
            if (previous != null && !previous.equals(places)) {
                cost += 0.5;
            }
            previous = places;
            for (int j = i + 1; j < order.size(); j++) {
                if (rank(draft, lead) > rank(order.get(j), lead)) {
                    cost += PRIORITY_PENALTY;
                }
            }
        }
        return cost;
    }

    private static int rank(Draft draft, int lead) {
        if (draft.group() == lead) {
            return 0;
        }
        return draft.priority() == Priority.MAIN ? 1 : 2;
    }

    /** The cheapest permutation; ties keep the template order. */
    static List<Draft> order(Catalog catalog, List<Draft> drafts) {
        List<Draft> best = drafts;
        double bestCost = cost(catalog, drafts);
        for (List<Draft> permutation : permutations(drafts)) {
            double c = cost(catalog, permutation);
            if (c < bestCost) {
                best = permutation;
                bestCost = c;
            }
        }
        return best;
    }

    private static List<List<Draft>> permutations(List<Draft> items) {
        if (items.size() <= 1) {
            return List.of(items);
        }
        List<List<Draft>> result = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            List<Draft> rest = new ArrayList<>(items);
            Draft head = rest.remove(i);
            for (List<Draft> tail : permutations(rest)) {
                List<Draft> p = new ArrayList<>();
                p.add(head);
                p.addAll(tail);
                result.add(p);
            }
        }
        return result;
    }

    // --- time

    static int rest(Draft draft) {
        if (draft.group() == JUMP_GROUP) {
            return REST_JUMPS;
        }
        if (draft.group() == TEST_GROUP) {
            return REST_TEST;
        }
        if (draft.exercises().size() == 1) {
            // a small single block (calves, abs) rests like a secondary superset
            return draft.priority() == Priority.SECONDARY ? REST_SECONDARY : REST_SINGLE;
        }
        if (draft.exercises().size() > 2) {
            return REST_CIRCUIT;
        }
        return draft.priority() == Priority.MAIN ? REST_MAIN : REST_SECONDARY;
    }

    private static int work(Catalog catalog, PlannedExercise exercise, PlannedSet set) {
        Catalog.Exercise e = catalog.get(exercise.exercise());
        int base = e.timed() || set.targetSeconds() != null ? orElse(set.targetSeconds(), 30)
                : orElse(set.targetReps(), 10) * SECONDS_PER_REP;
        return base * e.sides() + SET_OVERHEAD;
    }

    private static int orElse(Integer value, int fallback) {
        return value == null ? fallback : value;
    }

    static int rounds(Draft draft) {
        return draft.exercises().stream().mapToInt(e -> e.sets().size()).max().orElse(0);
    }

    /** Estimated seconds: warm-up + rounds (work, transition, rest) + re-dials and place changes. */
    static int estimateSeconds(Catalog catalog, List<Draft> order, Warmup warmup, int restOverride) {
        int seconds = warmup == null ? 0 : warmup.durationSeconds();
        Dial dial = new Dial();
        Set<String> previous = null;
        for (Draft draft : order) {
            for (int round = 1; round <= rounds(draft); round++) {
                int present = 0;
                for (PlannedExercise e : draft.exercises()) {
                    if (e.sets().size() >= round) {
                        seconds += work(catalog, e, e.sets().get(round - 1));
                        present++;
                    }
                }
                seconds += (present == 2 ? TRANSITION : present > 2 ? (present - 1) * CIRCUIT_PAUSE : 0)
                        + (restOverride > 0 ? restOverride : rest(draft));
            }
            seconds += dial.apply(draft.exercises()).size() * REDIAL;
            if (draft.group() == JUMP_GROUP) {
                continue;
            }
            Set<String> places = places(catalog, draft.exercises());
            if (previous != null && !previous.equals(places)) {
                seconds += PLACE_CHANGE;
            }
            previous = places;
        }
        return seconds;
    }

    /**
     * While the estimate is above the cap, take one round from the lowest-priority superset that still has more
     * than 2 rounds (secondary first, later before earlier); nothing goes below 2 rounds.
     */
    static List<Draft> timeCap(EngineInput in, List<Draft> order, Warmup warmup, int capSeconds) {
        List<Draft> current = new ArrayList<>(order);
        while (estimateSeconds(in.catalog(), current, warmup, 0) > capSeconds) {
            int pick = -1;
            for (int i = current.size() - 1; i >= 0; i--) {
                Draft d = current.get(i);
                if (rounds(d) > 2 && (pick < 0 || d.priority() == Priority.SECONDARY
                        && current.get(pick).priority() == Priority.MAIN)) {
                    pick = i;
                }
            }
            if (pick < 0) {
                break;
            }
            Draft d = current.get(pick);
            int target = rounds(d) - 1;
            List<PlannedExercise> cut = d.exercises().stream().map(e -> e.sets().size() > target
                    ? withSets(e, e.sets().subList(0, target)) : e).toList();
            current.set(pick, new Draft(d.group(), d.priority(), cut));
        }
        return current;
    }

    private static PlannedExercise withSets(PlannedExercise e, List<PlannedSet> sets) {
        return new PlannedExercise(e.slotId(), e.exercise(), e.labelDe(), e.load(), e.loadTextDe(), e.dumbbells(),
                e.technique(), sets, e.progression(), e.replaces(), e.assessment());
    }

    // --- warm-up, setup, assembly

    /**
     * Legs first (squats, leg swings), then shoulders (band pull-apart, the current pulldown rung if it is a band one,
     * the shoulder rotation rung unless a plan has it as an exercise of its own), then the jumps (pogo jumps, lateral
     * bounds), and last {@code rampUp}, a warm-up set of the session's first exercise. Items the equipment or an
     * open pain flag rules out are left out.
     */
    static Warmup warmup(EngineInput in, Optional<WarmupItem> rampUp) {
        return warmup(in, rampUp, true);
    }

    /** With {@code jumps} false the pogo jumps and lateral bounds are left out (plans A and B have a jump block). */
    static Warmup warmup(EngineInput in, Optional<WarmupItem> rampUp, boolean jumps) {
        Catalog catalog = in.catalog();
        Gear gear = in.gear();
        List<WarmupItem> items = new ArrayList<>();
        String pulldown = Optional.ofNullable(in.currentRung("PULLDOWN")).orElse("band-overhead-pulldown");
        List<String> slugs = new ArrayList<>(List.of("bodyweight-squat", "leg-swing", "band-pull-apart", pulldown));
        if (in.templates().values().stream().flatMap(t -> t.slots().stream())
                .noneMatch(s -> ROTATION.equals(s.trackCode()))) {
            slugs.add(Optional.ofNullable(in.currentRung(ROTATION)).orElse("band-external-rotation"));
        }
        if (jumps) {
            slugs.addAll(List.of("pogo-jump", "lateral-bound-stick"));
        }
        for (String slug : slugs) {
            Optional<Catalog.Exercise> found = catalog.find(slug);
            if (found.isEmpty() || !Catalog.eligible(found.get(), gear.capabilities())
                    || found.get().loadModel() == ExerciseLoadModel.BAND && gear.bandLevels().isEmpty()
                    || PainFlag.worst(in.painFlags(), found.get()).isPresent()) {
                continue;
            }
            Catalog.Exercise e = found.get();
            if (e.timed()) {
                items.add(new WarmupItem(slug, null, e.secondsMin(), Load.NONE, null));
            } else {
                Load load = e.loadModel() == ExerciseLoadModel.BAND ? state(in, e).load() : Load.NONE;
                items.add(new WarmupItem(slug, WARMUP_REPS_BY_EXERCISE.getOrDefault(slug, WARMUP_REPS), null, load,
                        gear.loadText(load, 0)));
            }
        }
        rampUp.ifPresent(items::add);
        return new Warmup(warmupSeconds(catalog, items), items);
    }

    static int warmupSeconds(Catalog catalog, List<WarmupItem> items) {
        int seconds = 0;
        for (WarmupItem item : items) {
            Catalog.Exercise e = catalog.get(item.exercise());
            seconds += (item.seconds() != null ? item.seconds() : item.reps() * WARMUP_SECONDS_PER_REP) * e.sides()
                    + WARMUP_ITEM_OVERHEAD;
        }
        return seconds;
    }

    /** A warm-up set of the first exercise if it uses dumbbells: its working load, {@value #RAMP_UP_REPS} reps. */
    static Optional<WarmupItem> rampUp(EngineInput in, List<Draft> ordered) {
        if (ordered.isEmpty()) {
            return Optional.empty();
        }
        PlannedExercise first = ordered.getFirst().exercises().getFirst();
        if (!first.load().isDumbbell()) {
            return Optional.empty();
        }
        return Optional.of(new WarmupItem(first.exercise(), RAMP_UP_REPS, null, first.load(), first.loadTextDe()));
    }

    // --- football replacement

    /** Jumps of the replacement session (superset), then the interval circuit. */
    static final List<String> REPLACEMENT_JUMPS = List.of("squat-jump-stick", "lateral-bound-stick");
    static final List<String> REPLACEMENT_CIRCUIT = List.of("high-knees", "lateral-shuffle", "mountain-climber",
            "burpee");
    static final int REPLACEMENT_ROUNDS = 3;

    /**
     * "Ersatz Fußball" (D19): on a football day without football, about 25 minutes of what the match would have
     * trained: the normal warm-up, landings (squat jump and lateral bound, each landing held) and a circuit of 30 s
     * intervals with 30 s pauses. No progression, no rotation: the A/B queue does not see it. Exercises the equipment or
     * an open pain flag rules out are left out.
     */
    static PlannedSession replacement(EngineInput in, Scheduler.Slot slot) {
        List<Notice> notices = new ArrayList<>();
        notices.add(new Notice(NoticeKind.REPLACEMENT, "Kein Fußball heute: Sprünge und Intervalle statt dem Spiel."));
        List<Draft> drafts = new ArrayList<>();
        List<PlannedExercise> jumps = fixedExercises(in, REPLACEMENT_JUMPS, 810, REPLACEMENT_ROUNDS, notices);
        if (!jumps.isEmpty()) {
            drafts.add(new Draft(1, Priority.MAIN, jumps));
        }
        List<PlannedExercise> circuit = fixedExercises(in, REPLACEMENT_CIRCUIT, 820, REPLACEMENT_ROUNDS, notices);
        if (!circuit.isEmpty()) {
            drafts.add(new Draft(2, Priority.MAIN, circuit));
        }
        return assemble(in, slot, "Ersatz Fußball · Sprünge & Intervalle", Set.of(), notices,
                warmup(in, Optional.empty()), drafts, true);
    }

    /**
     * The jump block of a plan: {@value #JUMP_ROUNDS} rounds, one round before football, in a deload and on
     * re-entry; left out with a notice while a pain flag covers the jump.
     */
    static Optional<Draft> jumps(EngineInput in, String templateCode, SessionKind kind, Set<Modifier> modifiers,
                                 List<Notice> notices) {
        String slug = JUMPS.get(templateCode);
        if (slug == null) {
            return Optional.empty();
        }
        int rounds = modifiers.contains(Modifier.FOOTBALL_TOMORROW) || kind == SessionKind.DELOAD
                || kind == SessionKind.REENTRY ? 1 : JUMP_ROUNDS;
        List<PlannedExercise> exercises = fixedExercises(in, List.of(slug), 900, rounds, notices);
        return exercises.isEmpty() ? Optional.empty() : Optional.of(new Draft(JUMP_GROUP, Priority.MAIN, exercises));
    }

    /**
     * The comparison tests (D21) of a session: due when the last run is {@value EngineInput.Comparison#DUE_DAYS} days
     * old or there was none; a test {@value EngineInput.Comparison#ALONG_DAYS} days old joins. Not on re-entry, not without birth date and sex.
     * One single block per test, max reps (sit-to-stand: in {@value #SIT_TO_STAND_SECONDS} s).
     */
    static List<Draft> comparisonTests(EngineInput in, SessionKind kind, LocalDate date, List<Notice> notices) {
        EngineInput.Comparison last = in.comparison();
        if (last == null || kind == SessionKind.REENTRY) {
            return List.of();
        }
        Map<String, LocalDate> tests = new LinkedHashMap<>();
        tests.put(Assessment.PUSH_UP, last.pushUpsOn());
        tests.put(SIT_TO_STAND, last.sitToStandOn());
        if (tests.values().stream().noneMatch(d -> daysSince(d, date) >= EngineInput.Comparison.DUE_DAYS)) {
            return List.of();
        }
        List<Draft> drafts = new ArrayList<>();
        List<String> names = new ArrayList<>();
        int position = 1;
        for (Map.Entry<String, LocalDate> test : tests.entrySet()) {
            Optional<Catalog.Exercise> found = in.catalog().find(test.getKey());
            if (daysSince(test.getValue(), date) < EngineInput.Comparison.ALONG_DAYS || found.isEmpty()
                    || !Catalog.eligible(found.get(), in.gear().capabilities())) {
                continue;
            }
            Catalog.Exercise e = found.get();
            Optional<PainFlag> flag = PainFlag.worst(in.painFlags(), e);
            if (flag.isPresent()) {
                notices.add(new Notice(NoticeKind.PAIN_REGRESSION, flag.get().textDe() + ": " + e.nameDe()
                        + " fällt aus."));
                continue;
            }
            boolean timed = SIT_TO_STAND.equals(e.slug());
            AssessmentProtocol protocol = new AssessmentProtocol(AssessmentMode.MAX_REPS, timed
                    ? "Vergleichstest: so oft wie möglich in 1 Minute."
                    : "Vergleichstest: so viele saubere Wiederholungen wie möglich am Stück.",
                    null, List.of(), 0, List.of(), 1, REST_TEST);
            PlannedSet set = new PlannedSet(1, null, null, null, timed ? SIT_TO_STAND_SECONDS : null, 0, null);
            drafts.add(new Draft(TEST_GROUP, Priority.MAIN, List.of(new PlannedExercise(700 + position++, e.slug(),
                    null, Load.NONE, null, 0, Technique.NORMAL, List.of(set), false, null, protocol))));
            names.add(e.nameDe());
        }
        if (!drafts.isEmpty()) {
            notices.add(new Notice(NoticeKind.COMPARISON, "Vergleichstest (alle 4 Wochen): "
                    + String.join(", ", names) + "."));
        }
        return drafts;
    }

    private static long daysSince(LocalDate last, LocalDate date) {
        return last == null ? Long.MAX_VALUE : ChronoUnit.DAYS.between(last, date);
    }

    /** Exercises with a fixed dose (repetitions at rep_min, intervals at seconds_min) and no progression. */
    private static List<PlannedExercise> fixedExercises(EngineInput in, List<String> slugs, long idBase, int rounds,
                                                        List<Notice> notices) {
        List<PlannedExercise> exercises = new ArrayList<>();
        int position = 1;
        for (String slug : slugs) {
            Optional<Catalog.Exercise> found = in.catalog().find(slug);
            if (found.isEmpty() || !Catalog.eligible(found.get(), in.gear().capabilities())) {
                continue;
            }
            Catalog.Exercise e = found.get();
            Optional<PainFlag> flag = PainFlag.worst(in.painFlags(), e);
            if (flag.isPresent()) {
                notices.add(new Notice(NoticeKind.PAIN_REGRESSION, flag.get().textDe() + ": " + e.nameDe()
                        + " fällt aus."));
                continue;
            }
            List<PlannedSet> sets = new ArrayList<>();
            for (int i = 1; i <= rounds; i++) {
                sets.add(e.timed() ? new PlannedSet(i, null, null, null, e.secondsMin(), 0, null)
                        : new PlannedSet(i, e.repMin(), e.repMin(), e.repMax(), null, 3, null));
            }
            exercises.add(new PlannedExercise(idBase + position++, slug, null, Load.NONE, null, 0,
                    Technique.NORMAL, sets, false, null, null));
        }
        return exercises;
    }

    static PlannedSession assemble(EngineInput in, Scheduler.Slot slot, String title, Set<Modifier> modifiers,
                                   List<Notice> notices, Warmup warmup, List<Draft> order, boolean labelSupersets) {
        Catalog catalog = in.catalog();
        Gear gear = in.gear();
        Dial dial = new Dial();
        List<Block> blocks = new ArrayList<>();
        Set<String> previousPlaces = null;
        Set<String> allPlaces = new LinkedHashSet<>();
        // the jump and test blocks are not counted: the supersets keep their letters and numbers A/1, B/2, …
        int offset = (int) order.stream().takeWhile(d -> d.group() == JUMP_GROUP || d.group() == TEST_GROUP).count();
        for (int i = 0; i < order.size(); i++) {
            Draft draft = order.get(i);
            boolean jumpBlock = draft.group() == JUMP_GROUP;
            boolean testBlock = draft.group() == TEST_GROUP;
            int number = i + 1 - offset;
            char letter = (char) ('A' + number - 1);
            List<PlannedExercise> labelled = new ArrayList<>();
            for (int p = 0; p < draft.exercises().size(); p++) {
                PlannedExercise e = draft.exercises().get(p);
                labelled.add(new PlannedExercise(e.slotId(), e.exercise(),
                        jumpBlock ? "Sprünge" : testBlock ? "Test" : "" + letter + (p + 1), e.load(),
                        e.loadTextDe(), e.dumbbells(), e.technique(), e.sets(), e.progression(), e.replaces(),
                        e.assessment()));
            }
            Map<Integer, BigDecimal> redials = dial.apply(draft.exercises());
            List<Change> actions = new ArrayList<>(dumbbellChanges(dial, redials));
            Set<String> places = places(catalog, draft.exercises());
            allPlaces.addAll(places);
            if (previousPlaces != null && !previousPlaces.equals(places) && !places.isEmpty()) {
                actions.add(new Change(ChangeKind.PLACE, "Platz: " + String.join(", ", places)));
            }
            if (!jumpBlock) {   // jumps need no place: the first superset starts where the setup put everything
                previousPlaces = places;
            }
            Changeover changeover = actions.isEmpty() ? null
                    : new Changeover(String.join(" · ", actions.stream().map(Change::textDe).toList()), actions);
            boolean superset = labelled.size() == 2;
            boolean circuit = labelled.size() > 2;
            String label = !labelSupersets ? null : jumpBlock ? "Sprünge" : testBlock ? "Vergleichstest"
                    : (superset ? "Supersatz " : circuit ? "Zirkel " : "Übung ") + number;
            blocks.add(new Block("S" + (i + 1), label, draft.priority(), rounds(draft),
                    superset || circuit ? rest(draft) : 0, superset ? TRANSITION : circuit ? CIRCUIT_PAUSE : 0,
                    changeover, superset || circuit ? labelled : labelled.stream().map(e -> withSets(e, e.sets().stream()
                            .map(s -> new PlannedSet(s.setNo(), s.targetReps(), s.repRangeMin(), s.repRangeMax(),
                                    s.targetSeconds(), s.targetRir(), rest(draft))).toList())).toList()));
        }
        if (warmup != null) {
            warmup.items().forEach(w -> places(catalog, List.of(new PlannedExercise(0, w.exercise(), null, w.load(),
                    null, 0, Technique.NORMAL, List.of(), false, null, null))).forEach(allPlaces::add));
        }
        List<SetupItem> setup = new ArrayList<>(dumbbellSetup(dial));
        bandSetup(gear, blocks, warmup).ifPresent(setup::add);
        if (!allPlaces.isEmpty()) {
            setup.add(new SetupItem(SetupKind.PLACE, String.join(", ", orderedPlaces(allPlaces)), List.of()));
        }
        int minutes = Math.round(estimateSeconds(catalog, order, warmup, 0) / 60f);
        return new PlannedSession(slot.sequenceNo(), slot.kind(), slot.templateCode(), title, slot.date(), modifiers,
                notices, setup, warmup, blocks, minutes);
    }

    private static List<String> orderedPlaces(Set<String> places) {
        return PLACES.values().stream().filter(places::contains).toList();
    }

    private static List<Change> dumbbellChanges(Dial dial, Map<Integer, BigDecimal> redials) {
        if (redials.size() == 2 && same(redials.get(0), redials.get(1))) {
            return List.of(new Change(ChangeKind.DUMBBELL_CHANGE,
                    "Beide Hanteln auf " + Format.kg(redials.get(0)) + " kg stellen"));
        }
        List<Change> changes = new ArrayList<>();
        // "zurück": this dumbbell held the weight earlier in the session
        redials.forEach((i, kg) -> changes.add(new Change(ChangeKind.DUMBBELL_CHANGE, "Hantel " + (i + 1)
                + (dial.back.contains(i) ? " zurück" : "") + " auf " + Format.kg(kg) + " kg stellen")));
        return changes;
    }

    private static List<SetupItem> dumbbellSetup(Dial dial) {
        BigDecimal h1 = dial.first[0];
        BigDecimal h2 = dial.first[1];
        if (h1 != null && same(h1, h2)) {
            return List.of(new SetupItem(SetupKind.DUMBBELL, "Beide Hanteln: " + Format.kg(h1) + " kg", List.of()));
        }
        List<SetupItem> items = new ArrayList<>();
        if (h1 != null) {
            items.add(new SetupItem(SetupKind.DUMBBELL, "Hantel 1: " + Format.kg(h1) + " kg", List.of()));
        }
        if (h2 != null) {
            items.add(new SetupItem(SetupKind.DUMBBELL, "Hantel 2: " + Format.kg(h2) + " kg", List.of()));
        }
        return items;
    }

    /** Every band the session uses, warm-up included; a band used folded shows "(doppelt)". */
    private static Optional<SetupItem> bandSetup(Gear gear, List<Block> blocks, Warmup warmup) {
        Map<Long, Gear.Band> bands = new LinkedHashMap<>();
        List<Load> loads = new ArrayList<>();
        blocks.forEach(b -> b.exercises().forEach(e -> loads.add(e.load())));
        if (warmup != null) {
            warmup.items().forEach(w -> loads.add(w.load()));
        }
        for (Load load : loads) {
            for (Gear.Band band : gear.bands(load)) {
                bands.merge(band.id(), band, (a, b) -> a.strands() >= b.strands() ? a : b);
            }
        }
        if (bands.isEmpty()) {
            return Optional.empty();
        }
        List<Gear.Band> sorted = bands.values().stream()
                .sorted(Comparator.comparing(Gear.Band::nominalKg).thenComparingLong(Gear.Band::id)).toList();
        String text = (sorted.size() == 1 ? "Band: " : "Bänder: ") + String.join(", ", sorted.stream()
                .map(b -> b.labelDe() + (b.strands() == 2 ? " (doppelt)" : "")).toList());
        return Optional.of(new SetupItem(SetupKind.BAND, text, sorted.stream().map(Gear.Band::colourHex).toList()));
    }
}

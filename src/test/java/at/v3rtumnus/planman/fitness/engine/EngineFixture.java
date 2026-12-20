package at.v3rtumnus.planman.fitness.engine;

import at.v3rtumnus.planman.fitness.engine.PlannedSession.PlannedExercise;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.PlannedSet;
import at.v3rtumnus.planman.fitness.engine.SessionLog.SetResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Scenario fixtures: the real seed catalog (the changelog's CSVs), the ordered equipment (BRAINGAIN 24 kg, TheraBand
 * green / blue / black) and an input builder.
 */
final class EngineFixture {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** Changesets after 1_43 that add or replace catalog rows in their own folder. */
    private static final List<String> LATER_SEEDS = List.of("1_45/", "1_51/", "1_52/", "1_53/", "1_54/",
            "1_56/");
    /** Key per file: a later row replaces the earlier rows with the same key (requirements: all of the exercise). */
    private static final Map<String, String> KEYS = Map.of("exercise.csv", "id", "track.csv", "code",
            "capability.csv", "code", "exercise_requirement.csv", "exercise_id");
    static final Catalog CATALOG = loadCatalog();
    static final List<String> STEPS = List.of("2.5", "3.5", "4.5", "5.5", "6.5", "8", "9", "10", "11.5", "13.5", "16",
            "18", "20.5", "22.5", "24");
    static final Set<String> HOME = Set.of("DUMBBELL", "BAND", "FLOOR", "CHAIR", "SOFA_EDGE", "STAIR_STEP");
    static final Gear GEAR = gear(HOME);
    /** Wed 2027-03-10, week 2027-W10. */
    static final LocalDate WEDNESDAY = LocalDate.of(2027, 3, 10);

    private EngineFixture() {
    }

    static Gear gear(Set<String> capabilities) {
        List<BandLadder.BandSpec> specs = List.of(new BandLadder.BandSpec(1, "Grün", new BigDecimal("2.3")),
                new BandLadder.BandSpec(2, "Blau", new BigDecimal("3.2")),
                new BandLadder.BandSpec(3, "Schwarz", new BigDecimal("4.4")));
        Map<Long, String> colours = Map.of(1L, "#2f9a4f", 2L, "#3567d6", 3L, "#222222");
        List<BandLadder.Level> ladder = BandLadder.generate(specs);
        List<Gear.BandLevel> levels = new ArrayList<>();
        for (int i = 0; i < ladder.size(); i++) {
            BandLadder.Level level = ladder.get(i);
            if (!level.activeByDefault()) {
                continue;
            }
            List<Gear.Band> bands = level.members().stream().map(m -> {
                BandLadder.BandSpec spec = specs.get((int) m.key() - 1);
                return new Gear.Band(m.key(), spec.label(), colours.get(m.key()), spec.nominalKg(), m.strands());
            }).toList();
            levels.add(new Gear.BandLevel(i + 1, i + 1, level.label(), level.totalKg(), bands));
        }
        return new Gear(capabilities, STEPS.stream().map(BigDecimal::new).toList(), levels, null);
    }

    /** Band load by level label ("Grün", "2× Blau") and grip. */
    static Load band(String label, int grip) {
        return Load.band(GEAR.bandLevels().stream().filter(l -> l.labelDe().equals(label)).findFirst()
                .orElseThrow().id(), grip);
    }

    static ExerciseState db(String slug, String kg, int target) {
        return ExerciseState.start(CATALOG.get(slug), Load.dumbbell(kg), target, null, false);
    }

    static ExerciseState bandState(String slug, String label, int grip, int target) {
        return ExerciseState.start(CATALOG.get(slug), band(label, grip), target, null, false);
    }

    static ExerciseState bodyweight(String slug, int target) {
        return ExerciseState.start(CATALOG.get(slug), Load.NONE, target, null, false);
    }

    static ExerciseState hold(String slug, int seconds) {
        return ExerciseState.start(CATALOG.get(slug), Load.NONE, null, seconds, false);
    }

    /** The plans' exercises after a typical assessment. */
    static Map<String, ExerciseState> defaultStates() {
        Map<String, ExerciseState> states = new LinkedHashMap<>();
        for (ExerciseState s : List.of(db("goblet-squat", "16", 10), db("one-arm-row", "13.5", 10),
                db("floor-press", "10", 10), bandState("face-pull-seated", "Grün", 1, 15),
                db("hip-thrust-sofa", "16", 12), hold("plank", 45), db("romanian-deadlift", "13.5", 10),
                bodyweight("dead-bug", 8), db("seated-shoulder-press", "8", 10),
                bandState("band-external-rotation", "Grün", 1, 15), db("bulgarian-split-squat", "11.5", 8),
                hold("copenhagen-plank-short", 20), bodyweight("sliding-leg-curl-eccentric", 6),
                bodyweight("calf-raise-step", 15), bodyweight("reverse-crunch", 10))) {
            states.put(s.exercise(), s);
        }
        return states;
    }

    static SetResult set(String exercise, int reps, int rir, Load load) {
        return new SetResult(0, exercise, 1, reps, rir, null, null, load, null);
    }

    static List<SetResult> sets(String exercise, Load load, int rir, int... reps) {
        return IntStream.range(0, reps.length).mapToObj(i -> new SetResult(0, exercise, i + 1, reps[i], rir, null,
                null, load, null)).toList();
    }

    static List<SetResult> holds(String exercise, int reserve, int... seconds) {
        return IntStream.range(0, seconds.length).mapToObj(i -> new SetResult(0, exercise, i + 1, null, null,
                seconds[i], reserve, Load.NONE, null)).toList();
    }

    static SessionLog log(LocalDate date, List<SetResult> sets) {
        return new SessionLog(date, sets, 6, 1, List.of(), List.of());
    }

    /** A served exercise with progression on and the given RIR target. */
    static PlannedExercise planned(String exercise, Load load, int rir) {
        Catalog.Exercise e = CATALOG.get(exercise);
        return new PlannedExercise(1, exercise, "A1", load, GEAR.loadText(load, e.dumbbells()), e.dumbbells(),
                Technique.NORMAL, List.of(new PlannedSet(1, 10, e.repMin(), e.repMax(), null, rir, null)), true, null,
                null);
    }

    static PlannedSession served(PlannedExercise... exercises) {
        return new PlannedSession(1, SessionKind.REGULAR, "A", "Plan A", WEDNESDAY, Set.of(), List.of(), List.of(),
                null, List.of(new PlannedSession.Block("S1", null, Priority.MAIN, 1, 75, 15, null, List.of(exercises))),
                30);
    }

    /** Input builder with the defaults of a regular week 3 of block 1. */
    static final class In {
        Gear gear = GEAR;
        Scheduler.Settings settings = Scheduler.Settings.DEFAULT;
        Scheduler.Calendar calendar = Scheduler.Calendar.EMPTY;
        Scheduler.History history = new Scheduler.History(List.of(WEDNESDAY.minusDays(2)), 20, "B", 2);
        EngineInput.TrainingBlock block = new EngineInput.TrainingBlock(1, WEDNESDAY.minusWeeks(2), 6);
        Map<String, Template> templates = new HashMap<>(TemplateRules.defaults(CATALOG, HOME, 2));
        Map<String, ExerciseState> states = defaultStates();
        List<PainFlag> painFlags = new ArrayList<>();
        Set<String> unlocked = new HashSet<>();
        Map<String, String> trackRungs = new HashMap<>(Map.of("PULLDOWN", "band-overhead-pulldown",
                "PUSH_UP", "push-up", "SHOULDER_ROTATION", "band-external-rotation"));
        Integer pushUpMax = 15;
        EngineInput.Comparison comparison;

        In state(ExerciseState state) {
            states.put(state.exercise(), state);
            return this;
        }

        EngineInput build() {
            return new EngineInput(CATALOG, gear, settings, calendar, history, block, templates, states, painFlags,
                    unlocked, trackRungs, pushUpMax, comparison);
        }
    }

    // --- seed CSVs

    private static Catalog loadCatalog() {
        List<Map<String, String>> exerciseRows = csv("exercise.csv");
        Map<String, String> slugs = new HashMap<>();
        exerciseRows.forEach(r -> slugs.put(r.get("id"), r.get("slug")));
        Map<String, Set<String>> requirements = new HashMap<>();
        csv("exercise_requirement.csv").forEach(r -> requirements
                .computeIfAbsent(r.get("exercise_id"), k -> new HashSet<>()).add(r.get("capability_code")));
        Map<String, Map<String, Double>> muscles = new HashMap<>();
        csv("exercise_muscle.csv").forEach(r -> muscles.computeIfAbsent(r.get("exercise_id"), k -> new HashMap<>())
                .put(r.get("muscle_group"), Double.parseDouble(r.get("factor"))));
        List<Catalog.Exercise> exercises = exerciseRows.stream().map(r -> new Catalog.Exercise(r.get("slug"),
                r.get("name_de"), MovementPattern.valueOf(r.get("pattern")),
                ExerciseLoadModel.valueOf(r.get("load_model")), Integer.parseInt(r.get("dumbbells")),
                Laterality.valueOf(r.get("laterality")), r.get("band_hold") == null ? null
                : BandHold.valueOf(r.get("band_hold")), integer(r.get("rep_min")), integer(r.get("rep_max")),
                integer(r.get("seconds_min")), integer(r.get("seconds_max")), r.get("track_code"),
                integer(r.get("track_rank")), rule(r.get("unlock_rule_json")),
                requirements.getOrDefault(r.get("id"), Set.of()), muscles.getOrDefault(r.get("id"), Map.of()),
                Boolean.parseBoolean(r.get("active")))).toList();
        List<Catalog.Edge> edges = csv("variation.csv").stream().map(r -> new Catalog.Edge(
                slugs.get(r.get("from_exercise_id")), slugs.get(r.get("to_exercise_id")),
                VariationKind.valueOf(r.get("kind")), r.get("load_factor") == null ? null
                : new BigDecimal(r.get("load_factor")), relieves(r.get("relieves")))).toList();
        List<Catalog.Track> tracks = csv("track.csv").stream().map(r -> new Catalog.Track(r.get("code"),
                r.get("movement"), r.get("label_de"), Integer.parseInt(r.get("sort")))).toList();
        Map<String, String> capabilities = new HashMap<>();
        csv("capability.csv").forEach(r -> capabilities.put(r.get("code"), r.get("label_de")));
        return new Catalog(exercises, edges, tracks, capabilities);
    }

    private static Integer integer(String value) {
        return value == null ? null : Integer.valueOf(value);
    }

    private static Set<String> relieves(String json) {
        if (json == null) {
            return Set.of();
        }
        Set<String> result = new HashSet<>();
        JSON.readTree(json).forEach(n -> result.add(n.asString()));
        return result;
    }

    private static Catalog.UnlockRule rule(String json) {
        if (json == null) {
            return null;
        }
        JsonNode n = JSON.readTree(json);
        return new Catalog.UnlockRule(text(n, "from"), text(n, "capability"),
                n.has("load_kg") ? n.get("load_kg").decimalValue() : null, number(n, "reps"), number(n, "rir_min"),
                number(n, "max_reps"), number(n, "band_rank"), number(n, "grip"), number(n, "seconds"),
                number(n, "reserve_min"));
    }

    private static String text(JsonNode n, String field) {
        return n.has(field) ? n.get(field).asString() : null;
    }

    private static Integer number(JsonNode n, String field) {
        return n.has(field) ? n.get(field).intValue() : null;
    }

    /** Minimal CSV reader: quoted fields with doubled quotes, no line breaks inside fields; NULL → null. */
    /** Rows of a seed CSV merged with the same file of every later seed changeset, as the changelogs apply them. */
    static List<Map<String, String>> csv(String file) {
        List<Map<String, String>> rows = new ArrayList<>(readCsv(file));
        for (String folder : LATER_SEEDS) {
            if (EngineFixture.class.getResource("/db/changelog/fitness/" + folder + file) != null) {
                List<Map<String, String>> later = readCsv(folder + file);
                String key = KEYS.get(file);
                if (key != null) {
                    Set<String> replaced = new HashSet<>();
                    later.forEach(r -> replaced.add(r.get(key)));
                    rows.removeIf(r -> replaced.contains(r.get(key)));
                }
                rows.addAll(later);
            }
        }
        return rows;
    }

    private static List<Map<String, String>> readCsv(String file) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                EngineFixture.class.getResourceAsStream("/db/changelog/fitness/" + file), StandardCharsets.UTF_8))) {
            List<String> header = fields(reader.readLine());
            List<Map<String, String>> rows = new ArrayList<>();
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                if (line.isBlank()) {
                    continue;
                }
                List<String> values = fields(line);
                Map<String, String> row = new HashMap<>();
                for (int i = 0; i < header.size(); i++) {
                    String value = i < values.size() ? values.get(i) : null;
                    row.put(header.get(i), "NULL".equals(value) || "".equals(value) ? null : value);
                }
                rows.add(row);
            }
            return rows;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<String> fields(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                } else {
                    current.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                fields.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        fields.add(current.toString());
        return fields;
    }
}

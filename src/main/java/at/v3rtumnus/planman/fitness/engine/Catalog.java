package at.v3rtumnus.planman.fitness.engine;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** The exercise catalog as the engine sees it: exercises (keyed by slug), variation edges and tracks. */
public final class Catalog {

    static final Set<String> LEG_MUSCLES = Set.of("QUADS", "GLUTES", "HAMSTRINGS", "ADDUCTORS", "CALVES");

    public record Exercise(String slug, String nameDe, MovementPattern pattern, ExerciseLoadModel loadModel,
                           int dumbbells, Laterality laterality, BandHold bandHold, Integer repMin, Integer repMax,
                           Integer secondsMin, Integer secondsMax, String trackCode, Integer trackRank,
                           UnlockRule unlockRule, Set<String> requirements, Map<String, Double> muscles,
                           boolean active) {

        public Exercise {
            requirements = Set.copyOf(requirements);
            muscles = Map.copyOf(muscles);
        }

        public boolean timed() {
            return loadModel == ExerciseLoadModel.TIMED;
        }

        /**
         * Unilateral and alternating exercises are done per side, so they take twice as long; a timed alternating
         * exercise (mountain climber) alternates within its time.
         */
        public int sides() {
            return laterality == Laterality.BILATERAL || timed() && laterality == Laterality.ALTERNATING ? 1 : 2;
        }

        /** Knee and hip patterns, and every exercise whose main muscle is a leg muscle (Nordic, Copenhagen). */
        public boolean legs() {
            return pattern == MovementPattern.KNEE || pattern == MovementPattern.HIP
                    || primaryMuscles().stream().anyMatch(LEG_MUSCLES::contains);
        }

        /** Muscles with factor 1 (the exercise's main work). */
        public Set<String> primaryMuscles() {
            return muscles.entrySet().stream().filter(e -> e.getValue() >= 1.0).map(Map.Entry::getKey)
                    .collect(java.util.stream.Collectors.toUnmodifiableSet());
        }
    }

    /** {@code loadFactor}: start load of {@code to} ≈ factor × load of {@code from} (per dumbbell). */
    public record Edge(String from, String to, VariationKind kind, BigDecimal loadFactor, Set<String> relieves) {

        public Edge {
            relieves = Set.copyOf(relieves);
        }
    }

    /**
     * Unlock rule of a rung (§ 4.6.2): either a capability, or a result of the {@code from} exercise (or
     * {@code push-up-test}). Unset fields are not checked.
     */
    public record UnlockRule(String from, String capability, BigDecimal loadKg, Integer reps, Integer rirMin,
                             Integer maxReps, Integer bandRank, Integer grip, Integer seconds, Integer reserveMin) {

        public static final String PUSH_UP_TEST = "push-up-test";
    }

    public record Track(String code, String movement, String labelDe, int sort) {
    }

    private final Map<String, Exercise> exercises = new LinkedHashMap<>();
    private final List<Edge> edges;
    private final List<Track> tracks;
    private final Map<String, String> capabilityLabels;

    public Catalog(List<Exercise> exercises, List<Edge> edges, List<Track> tracks,
                   Map<String, String> capabilityLabels) {
        exercises.forEach(e -> this.exercises.put(e.slug(), e));
        this.edges = List.copyOf(edges);
        this.tracks = tracks.stream().sorted(Comparator.comparingInt(Track::sort)).toList();
        this.capabilityLabels = Map.copyOf(capabilityLabels);
    }

    public Exercise get(String slug) {
        Exercise exercise = exercises.get(slug);
        if (exercise == null) {
            throw new IllegalArgumentException("Unknown exercise " + slug);
        }
        return exercise;
    }

    public Optional<Exercise> find(String slug) {
        return Optional.ofNullable(exercises.get(slug));
    }

    public List<Exercise> exercises() {
        return List.copyOf(exercises.values());
    }

    public List<Track> tracks() {
        return tracks;
    }

    public List<Edge> edgesFrom(String slug, VariationKind kind) {
        return edges.stream().filter(e -> e.from().equals(slug) && e.kind() == kind).toList();
    }

    public Optional<Edge> edge(String from, String to) {
        return edges.stream().filter(e -> e.from().equals(from) && e.to().equals(to)).findFirst();
    }

    /** The rungs of a track, easy → hard. */
    public List<Exercise> rungs(String trackCode) {
        return exercises.values().stream().filter(e -> trackCode.equals(e.trackCode()))
                .sorted(Comparator.comparingInt(Exercise::trackRank)).toList();
    }

    /** Rungs whose unlock rule is a result of the given exercise. */
    public List<Exercise> unlockedBy(String from) {
        return exercises.values().stream()
                .filter(e -> e.unlockRule() != null && from.equals(e.unlockRule().from())).toList();
    }

    public String capabilityLabel(String code) {
        return capabilityLabels.getOrDefault(code, code);
    }

    /** Active and every required capability owned. */
    public static boolean eligible(Exercise exercise, Set<String> capabilities) {
        return exercise.active() && capabilities.containsAll(exercise.requirements());
    }
}

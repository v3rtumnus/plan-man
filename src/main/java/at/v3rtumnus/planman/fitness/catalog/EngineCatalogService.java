package at.v3rtumnus.planman.fitness.catalog;

import at.v3rtumnus.planman.fitness.catalog.entity.Band;
import at.v3rtumnus.planman.fitness.catalog.entity.BandLevel;
import at.v3rtumnus.planman.fitness.catalog.entity.Capability;
import at.v3rtumnus.planman.fitness.catalog.entity.DumbbellStep;
import at.v3rtumnus.planman.fitness.catalog.entity.Equipment;
import at.v3rtumnus.planman.fitness.catalog.entity.EquipmentLoadModel;
import at.v3rtumnus.planman.fitness.catalog.entity.Exercise;
import at.v3rtumnus.planman.fitness.catalog.repo.CapabilityRepository;
import at.v3rtumnus.planman.fitness.catalog.repo.ExerciseRepository;
import at.v3rtumnus.planman.fitness.catalog.repo.TrackRepository;
import at.v3rtumnus.planman.fitness.catalog.repo.VariationRepository;
import at.v3rtumnus.planman.fitness.engine.Catalog;
import at.v3rtumnus.planman.fitness.engine.Gear;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** The engine's view of the catalog and of a person's equipment, built from the JPA rows. */
@Service
@RequiredArgsConstructor
public class EngineCatalogService {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String GRIP_PREFIX = "Griff ";

    private final ExerciseRepository exerciseRepository;
    private final VariationRepository variationRepository;
    private final TrackRepository trackRepository;
    private final CapabilityRepository capabilityRepository;
    private final EquipmentService equipmentService;

    /**
     * The engine catalog plus the exercise rows by slug (names, cues, images for the API). Shared exercises and the
     * person's own.
     */
    public record Snapshot(Catalog catalog, Map<String, Exercise> bySlug) {

        public Exercise exercise(String slug) {
            Exercise exercise = bySlug.get(slug);
            if (exercise == null) {
                throw new IllegalArgumentException("Unknown exercise " + slug);
            }
            return exercise;
        }

        public long id(String slug) {
            return exercise(slug).getId();
        }

        /** The slug of an exercise id, null if unknown. */
        public String slug(Long id) {
            if (id == null) {
                return null;
            }
            return bySlug.values().stream().filter(e -> e.getId().equals(id)).map(Exercise::getSlug).findFirst()
                    .orElse(null);
        }
    }

    @Transactional(readOnly = true)
    public Snapshot snapshot(String user) {
        Map<String, Exercise> bySlug = new LinkedHashMap<>();
        exerciseRepository.findAllByOrderById().stream()
                .filter(e -> e.getUserProfileId() == null || e.getUserProfileId().equals(user))
                .forEach(e -> {
                    // touch the lazy collections inside the transaction
                    e.getMuscles().size();
                    bySlug.put(e.getSlug(), e);
                });
        List<Catalog.Exercise> exercises = bySlug.values().stream().map(EngineCatalogService::exercise).toList();
        List<Catalog.Edge> edges = variationRepository.findAllByOrderById().stream()
                .filter(v -> bySlug.containsKey(v.getFrom().getSlug()) && bySlug.containsKey(v.getTo().getSlug()))
                .map(v -> new Catalog.Edge(v.getFrom().getSlug(), v.getTo().getSlug(), v.getKind(), v.getLoadFactor(),
                        strings(v.getRelieves())))
                .toList();
        List<Catalog.Track> tracks = trackRepository.findAllByOrderBySort().stream()
                .map(t -> new Catalog.Track(t.getCode(), t.getMovement(), t.getLabelDe(), t.getSort())).toList();
        Map<String, String> capabilities = capabilityRepository.findAllByOrderBySort().stream()
                .collect(Collectors.toMap(Capability::getCode, Capability::getLabelDe));
        return new Snapshot(new Catalog(exercises, edges, tracks, capabilities), bySlug);
    }

    /** Owned capabilities, active dumbbell steps, active band levels with their bands, grip labels. */
    @Transactional
    public Gear gear(String user) {
        List<Equipment> equipment = equipmentService.equipment(user);
        Set<String> capabilities = equipmentService.capabilities(user);
        List<BigDecimal> steps = equipment.stream()
                .filter(e -> e.isActive() && e.getLoadModel() == EquipmentLoadModel.DUMBBELL_STEPS)
                .flatMap(e -> e.getSteps().stream()).filter(DumbbellStep::isActive).map(DumbbellStep::getKg).toList();
        Map<Long, Band> bands = new HashMap<>();
        List<String> grips = null;
        for (Equipment e : equipment) {
            if (e.isActive() && e.getLoadModel() == EquipmentLoadModel.BAND_LEVELS) {
                e.getBands().forEach(b -> bands.put(b.getId(), b));
                if (grips == null) {
                    grips = EquipmentService.gripLabels(e).stream()
                            .map(g -> g.startsWith(GRIP_PREFIX) ? g.substring(GRIP_PREFIX.length()) : g).toList();
                }
            }
        }
        List<Gear.BandLevel> levels = new ArrayList<>();
        for (BandLevel level : equipmentService.ladder(user)) {
            if (!level.isActive() || level.getMembers().stream().anyMatch(m -> !bands.containsKey(m.getBandId()))) {
                continue;
            }
            List<Gear.Band> members = level.getMembers().stream().map(m -> {
                Band band = bands.get(m.getBandId());
                return new Gear.Band(band.getId(), band.getLabelDe(), band.getColourHex(), band.getNominalKg(),
                        m.getStrands());
            }).toList();
            levels.add(new Gear.BandLevel(level.getId(), level.getSort(), level.getLabelDe(), level.getTotalKg(),
                    members));
        }
        return new Gear(capabilities, steps, levels, grips);
    }

    static Catalog.Exercise exercise(Exercise e) {
        Map<String, Double> muscles = new HashMap<>();
        e.getMuscles().forEach(m -> muscles.put(m.getMuscleGroup(), m.getFactor().doubleValue()));
        return new Catalog.Exercise(e.getSlug(), e.getNameDe(), e.getPattern(), e.getLoadModel(), e.getDumbbells(),
                e.getLaterality(), e.getBandHold(), e.getRepMin(), e.getRepMax(), e.getSecondsMin(),
                e.getSecondsMax(), e.getTrack() == null ? null : e.getTrack().getCode(), e.getTrackRank(),
                rule(e.getUnlockRuleJson()), e.getRequirements(), muscles, e.isActive());
    }

    static Catalog.UnlockRule rule(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        JsonNode n = JSON.readTree(json);
        return new Catalog.UnlockRule(text(n, "from"), text(n, "capability"),
                n.has("load_kg") ? n.get("load_kg").decimalValue() : null, number(n, "reps"), number(n, "rir_min"),
                number(n, "max_reps"), number(n, "band_rank"), number(n, "grip"), number(n, "seconds"),
                number(n, "reserve_min"));
    }

    private static Set<String> strings(String json) {
        if (json == null || json.isBlank()) {
            return Set.of();
        }
        Set<String> result = new java.util.HashSet<>();
        JSON.readTree(json).forEach(n -> result.add(n.asString()));
        return result;
    }

    private static String text(JsonNode n, String field) {
        return n.has(field) && !n.get(field).isNull() ? n.get(field).asString() : null;
    }

    private static Integer number(JsonNode n, String field) {
        return n.has(field) && !n.get(field).isNull() ? n.get(field).intValue() : null;
    }
}

package at.v3rtumnus.planman.fitness.catalog;

import at.v3rtumnus.planman.fitness.catalog.dto.CatalogViews.Movement;
import at.v3rtumnus.planman.fitness.catalog.dto.CatalogViews.Rung;
import at.v3rtumnus.planman.fitness.catalog.dto.CatalogViews.SourceRow;
import at.v3rtumnus.planman.fitness.catalog.dto.CatalogViews.TrackView;
import at.v3rtumnus.planman.fitness.catalog.dto.ExerciseForm;
import at.v3rtumnus.planman.fitness.catalog.entity.BandLevel;
import at.v3rtumnus.planman.fitness.catalog.entity.Capability;
import at.v3rtumnus.planman.fitness.catalog.entity.Equipment;
import at.v3rtumnus.planman.fitness.catalog.entity.EquipmentLoadModel;
import at.v3rtumnus.planman.fitness.catalog.entity.Exercise;
import at.v3rtumnus.planman.fitness.catalog.entity.FigureReview;
import at.v3rtumnus.planman.fitness.engine.ExerciseLoadModel;
import at.v3rtumnus.planman.fitness.catalog.entity.Media;
import at.v3rtumnus.planman.fitness.catalog.entity.MediaSource;
import at.v3rtumnus.planman.fitness.engine.MovementPattern;
import at.v3rtumnus.planman.fitness.catalog.entity.Track;
import at.v3rtumnus.planman.fitness.catalog.repo.CapabilityRepository;
import at.v3rtumnus.planman.fitness.catalog.repo.ExerciseRepository;
import at.v3rtumnus.planman.fitness.catalog.repo.TrackRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The exercise catalog: tracks and rungs for Programm, exercise editing, image sources. */
@Service
@RequiredArgsConstructor
public class CatalogService {

    /** Display group of exercises outside a track, by pattern (tracks carry their own). */
    static final Map<MovementPattern, String> MOVEMENT = Map.of(MovementPattern.KNEE, "Knie",
            MovementPattern.HIP, "Hüfte", MovementPattern.H_PUSH, "Drücken", MovementPattern.V_PUSH,
            "Drücken über Kopf", MovementPattern.H_PULL, "Ziehen", MovementPattern.V_PULL, "Ziehen",
            MovementPattern.PREHAB, "Schulter", MovementPattern.CORE, "Rumpf", MovementPattern.WARMUP, "Aufwärmen",
            MovementPattern.PLYO, "Sprünge & Intervalle");
    static final Map<String, String> SOURCE_LABEL = Map.of(MediaSource.FREE_EXERCISE_DB.name(), "free-exercise-db",
            MediaSource.OWN_FIGURE.name(), "Eigene Figur", MediaSource.OWN_PHOTO.name(), "Eigenes Foto");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final int MAX_CUES = 3;

    private final ExerciseRepository exerciseRepository;
    private final TrackRepository trackRepository;
    private final CapabilityRepository capabilityRepository;
    private final EquipmentService equipmentService;

    /** Movements in track order, warm-up last; each with its tracks (easy → hard) and alternatives. */
    @Transactional(readOnly = true)
    public List<Movement> program(String user) {
        Set<String> owned = equipmentService.capabilities(user);
        Map<String, String> capLabels = capabilityLabels();
        List<Exercise> all = exerciseRepository.findAllByOrderById();
        Map<String, Exercise> bySlug = all.stream().collect(Collectors.toMap(Exercise::getSlug, Function.identity()));
        RuleText rules = new RuleText(bySlug, equipmentService.ladder(user), gripLabels(user), capLabels);

        Map<String, List<TrackView>> tracks = new LinkedHashMap<>();
        for (Track track : trackRepository.findAllByOrderBySort()) {
            List<Rung> rungs = all.stream().filter(e -> e.getTrack() != null
                            && e.getTrack().getCode().equals(track.getCode()))
                    .sorted(Comparator.comparing(Exercise::getTrackRank, Comparator.nullsLast(Comparator.naturalOrder())))
                    .map(e -> rung(e, owned, capLabels, rules, false)).toList();
            tracks.computeIfAbsent(track.getMovement(), k -> new ArrayList<>())
                    .add(new TrackView(track.getCode(), track.getLabelDe(), rungs));
        }
        Map<String, List<Rung>> alternatives = new LinkedHashMap<>();
        all.stream().filter(e -> e.getTrack() == null).forEach(e -> alternatives
                .computeIfAbsent(MOVEMENT.get(e.getPattern()), k -> new ArrayList<>())
                .add(rung(e, owned, capLabels, rules, true)));

        List<String> order = new ArrayList<>(tracks.keySet());
        alternatives.keySet().stream().filter(m -> !order.contains(m)).forEach(order::add);
        return order.stream().map(m -> new Movement(m, tracks.getOrDefault(m, List.of()),
                alternatives.getOrDefault(m, List.of()))).toList();
    }

    @Transactional(readOnly = true)
    public Exercise exercise(long id) {
        Exercise exercise = exerciseRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Unbekannte Übung"));
        exercise.getMuscles().size();
        return exercise;
    }

    /** Equipment labels an exercise needs. */
    @Transactional(readOnly = true)
    public List<String> requirementLabels(Exercise exercise) {
        Map<String, String> labels = capabilityLabels();
        return exercise.getRequirements().stream().sorted().map(c -> labels.getOrDefault(c, c)).toList();
    }

    /** Unlock rule of an exercise as a short German text, or null. */
    @Transactional(readOnly = true)
    public String ruleText(String user, Exercise exercise) {
        Map<String, Exercise> bySlug = exerciseRepository.findAllByOrderById().stream()
                .collect(Collectors.toMap(Exercise::getSlug, Function.identity()));
        return new RuleText(bySlug, equipmentService.ladder(user), gripLabels(user), capabilityLabels())
                .text(exercise.getUnlockRuleJson());
    }

    public static List<String> cues(Exercise exercise) {
        if (exercise.getCuesDe() == null || exercise.getCuesDe().isBlank()) {
            return List.of();
        }
        return JSON.readValue(exercise.getCuesDe(), new TypeReference<List<String>>() {
        });
    }

    /**
     * The user's check of the 3D figure (§ 7.4 step 5). Accepted, the app shows it, and it replaces an own 2D figure
     * as the image; photos stay as the second view.
     */
    @Transactional
    public void reviewFigure(long id, FigureReview verdict) {
        Exercise exercise = exerciseRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Unbekannte Übung"));
        if (exercise.getFigureStart() == null || verdict == FigureReview.PENDING) {
            throw new IllegalArgumentException("Keine 3D-Figur");
        }
        exercise.setFigureReview(verdict);
        if (verdict == FigureReview.ACCEPTED) {
            if (ownFigure(exercise.getImageStart())) {
                exercise.setImageStart(exercise.getFigureStart());
            }
            if (ownFigure(exercise.getImageEnd())) {
                exercise.setImageEnd(exercise.getFigureEnd());
            }
        }
    }

    private static boolean ownFigure(Media image) {
        return image == null || image.getSource() == MediaSource.OWN_FIGURE;
    }

    @Transactional
    public Exercise update(long id, ExerciseForm form) {
        Exercise exercise = exerciseRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Unbekannte Übung"));
        String name = form.nameDe() == null ? "" : form.nameDe().strip();
        if (name.isEmpty() || name.length() > 128) {
            throw new IllegalArgumentException("Name fehlt");
        }
        boolean timed = exercise.getLoadModel() == ExerciseLoadModel.TIMED;
        int limit = timed ? 600 : 100;
        Integer min = form.rangeMin();
        Integer max = form.rangeMax();
        if (min == null || max == null || min < 1 || max > limit || min > max) {
            throw new IllegalArgumentException(timed ? "Sekunden: von ≤ bis, höchstens 600" : "Wdh.: von ≤ bis, höchstens 100");
        }
        if (exercise.getLoadModel() == ExerciseLoadModel.BAND && form.bandHold() == null) {
            throw new IllegalArgumentException("Wo das Band gehalten wird, fehlt");
        }
        List<String> cues = (form.cues() == null ? List.<String>of() : form.cues()).stream()
                .map(c -> c == null ? "" : c.strip()).filter(c -> !c.isEmpty()).toList();
        if (cues.size() > MAX_CUES || cues.stream().anyMatch(c -> c.length() > 120)) {
            throw new IllegalArgumentException("Höchstens 3 kurze Hinweise");
        }
        String setup = form.setupDe() == null || form.setupDe().isBlank() ? null : form.setupDe().strip();
        if (setup != null && setup.length() > 255) {
            throw new IllegalArgumentException("Aufbau zu lang");
        }
        exercise.setNameDe(name);
        if (timed) {
            exercise.setSecondsMin(min);
            exercise.setSecondsMax(max);
        } else {
            exercise.setRepMin(min);
            exercise.setRepMax(max);
        }
        if (exercise.getLoadModel() == ExerciseLoadModel.BAND) {
            exercise.setBandHold(form.bandHold());
        }
        exercise.setSetupDe(setup);
        exercise.setCuesDe(JSON.writeValueAsString(cues));
        exercise.setActive(form.active());
        return exercise;
    }

    /** Number of active exercises that need each capability ("+ 2 Übungen" next to Klimmzugstange). */
    @Transactional(readOnly = true)
    public Map<String, Long> exercisesNeeding() {
        return exerciseRepository.findAllByOrderById().stream().filter(Exercise::isActive)
                .flatMap(e -> e.getRequirements().stream())
                .collect(Collectors.groupingBy(Function.identity(), LinkedHashMap::new, Collectors.counting()));
    }

    /** Every exercise with its two images and their source, for the Quellen page. */
    @Transactional(readOnly = true)
    public List<SourceRow> sources() {
        return exerciseRepository.findAllByOrderById().stream().map(e -> {
            Media start = e.getImageStart();
            return new SourceRow(e.getNameDe(), start == null ? null : start.url(),
                    e.getImageEnd() == null ? null : e.getImageEnd().url(),
                    start == null ? null : SOURCE_LABEL.get(start.getSource().name()),
                    start == null || start.getSource() != MediaSource.FREE_EXERCISE_DB ? null
                            : start.getSourceRef().substring(0, start.getSourceRef().indexOf('/')),
                    start == null ? null : start.getLicense());
        }).toList();
    }

    private Rung rung(Exercise e, Set<String> owned, Map<String, String> capLabels, RuleText rules,
                      boolean alternative) {
        List<String> missing = e.getRequirements().stream().filter(c -> !owned.contains(c)).sorted()
                .map(c -> capLabels.getOrDefault(c, c)).toList();
        String status;
        String note;
        if (!missing.isEmpty()) {
            status = "locked";
            note = String.join(", ", missing);
        } else if (!e.isActive()) {
            status = "inactive";
            note = "inaktiv";
        } else if (alternative) {
            status = "alt";
            note = e.getPattern() == MovementPattern.WARMUP || e.getPattern() == MovementPattern.PLYO ? null
                    : "Alternative";
        } else {
            status = "later";
            note = rules.text(e.getUnlockRuleJson());
        }
        return new Rung(e.getId(), e.getNameDe(), e.appStart() == null ? null : e.appStart().url(),
                status, note, !e.hasImages(), e.getFigureReview() == FigureReview.PENDING);
    }

    private Map<String, String> capabilityLabels() {
        Map<String, String> labels = new LinkedHashMap<>();
        for (Capability c : capabilityRepository.findAllByOrderBySort()) {
            labels.put(c.getCode(), c.getLabelDe());
        }
        return labels;
    }

    private List<String> gripLabels(String user) {
        return equipmentService.equipment(user).stream()
                .filter(e -> e.getLoadModel() == EquipmentLoadModel.BAND_LEVELS).findFirst()
                .map(EquipmentService::gripLabels).orElse(EquipmentService.DEFAULT_GRIPS);
    }

    /** Unlock rules (§ 4.6.2) as short German text: "ab 2 × 18 kg × 12", "ab 25 im Liegestütz-Test". */
    record RuleText(Map<String, Exercise> bySlug, List<BandLevel> ladder, List<String> grips,
                    Map<String, String> capLabels) {

        String text(String json) {
            if (json == null || json.isBlank()) {
                return null;
            }
            JsonNode rule = JSON.readTree(json);
            if (rule.has("capability")) {
                return capLabels.getOrDefault(rule.get("capability").asString(), rule.get("capability").asString());
            }
            String from = rule.has("from") ? rule.get("from").asString() : "";
            if ("push-up-test".equals(from) && rule.has("max_reps")) {
                return "ab " + rule.get("max_reps").asInt() + " im Liegestütz-Test";
            }
            if (rule.has("load_kg")) {
                Exercise source = bySlug.get(from);
                String pair = source != null && source.getDumbbells() == 2 ? "2 × " : "";
                return "ab " + pair + kg(rule.get("load_kg").decimalValue()) + " kg" + reps(rule);
            }
            if (rule.has("band_rank")) {
                int rank = rule.get("band_rank").asInt();
                String level = ladder.stream().filter(l -> l.getSort() == rank).map(BandLevel::getLabelDe)
                        .findFirst().orElse("Stufe " + rank);
                String grip = rule.has("grip") && rule.get("grip").asInt() >= 1
                        && rule.get("grip").asInt() <= grips.size() ? " · " + grips.get(rule.get("grip").asInt() - 1) : "";
                return "ab " + level + grip;
            }
            if (rule.has("seconds")) {
                return "ab " + rule.get("seconds").asInt() + " s";
            }
            if (rule.has("reps")) {
                return "ab " + rule.get("reps").asInt() + " Wdh.";
            }
            return null;
        }

        private static String reps(JsonNode rule) {
            return rule.has("reps") ? " × " + rule.get("reps").asInt() : "";
        }
    }

    /** German kg: "11,5", "18". */
    public static String kg(BigDecimal kg) {
        DecimalFormat f = new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.GERMAN));
        return f.format(kg);
    }

    /** The bands of a person's first band set (for the settings page). */
    public static Equipment bandSet(List<Equipment> equipment) {
        return equipment.stream().filter(e -> e.getLoadModel() == EquipmentLoadModel.BAND_LEVELS).findFirst()
                .orElse(null);
    }
}

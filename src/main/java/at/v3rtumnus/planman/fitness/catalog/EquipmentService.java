package at.v3rtumnus.planman.fitness.catalog;

import at.v3rtumnus.planman.fitness.catalog.entity.Band;
import at.v3rtumnus.planman.fitness.catalog.entity.BandLevel;
import at.v3rtumnus.planman.fitness.catalog.entity.BandLevelMember;
import at.v3rtumnus.planman.fitness.catalog.entity.DumbbellStep;
import at.v3rtumnus.planman.fitness.catalog.entity.Equipment;
import at.v3rtumnus.planman.fitness.catalog.entity.EquipmentLoadModel;
import at.v3rtumnus.planman.fitness.catalog.repo.BandLevelRepository;
import at.v3rtumnus.planman.fitness.catalog.repo.EquipmentRepository;
import at.v3rtumnus.planman.fitness.engine.BandLadder;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;
import java.util.regex.Pattern;

/**
 * A person's equipment (§ 3.2, § 4.3): created with the ordered defaults on first use, edited on
 * Training → Einstellungen. The band ladder is regenerated whenever the bands change.
 */
@Service
@RequiredArgsConstructor
public class EquipmentService {

    static final List<String> DEFAULT_STEPS = List.of("2.5", "3.5", "4.5", "5.5", "6.5", "8", "9", "10", "11.5",
            "13.5", "16", "18", "20.5", "22.5", "24");
    static final List<String> DEFAULT_GRIPS = List.of("Griff normal", "Griff kurz", "Griff sehr kurz");
    /** TheraBand 3 m, values at 100 % stretch according to the shop (D8). */
    static final List<String[]> DEFAULT_BANDS = List.of(new String[]{"Grün", "#2f9a4f", "2.3"},
            new String[]{"Blau", "#3567d6", "3.2"}, new String[]{"Schwarz", "#222222", "4.4"});
    /** Props without a load: name, capability, owned. */
    static final List<Object[]> DEFAULT_PROPS = List.of(new Object[]{"Matte", "FLOOR", true},
            new Object[]{"Stuhl", "CHAIR", true}, new Object[]{"Sofakante", "SOFA_EDGE", true},
            new Object[]{"Treppenstufe", "STAIR_STEP", true}, new Object[]{"Türanker", "DOOR_ANCHOR", false},
            new Object[]{"Klimmzugstange", "PULLUP_BAR", false},
            new Object[]{"Schlingentrainer", "SUSPENSION_TRAINER", false});

    private static final BigDecimal MAX_KG = new BigDecimal("100");
    private static final Pattern HEX = Pattern.compile("^#[0-9a-fA-F]{6}$");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** One edited band row. */
    public record BandInput(long id, String colourHex, String labelDe, BigDecimal nominalKg) {
    }

    private final EquipmentRepository equipmentRepository;
    private final BandLevelRepository bandLevelRepository;
    private final ApplicationEventPublisher events;

    /** All equipment of the person, created with the defaults on first use. */
    @Transactional
    public List<Equipment> equipment(String user) {
        List<Equipment> all = equipmentRepository.findByUserProfileIdOrderBySort(user);
        if (!all.isEmpty()) {
            return all;
        }
        createDefaults(user);
        return equipmentRepository.findByUserProfileIdOrderBySort(user);
    }

    /** Capabilities of the person's active equipment. */
    @Transactional
    public Set<String> capabilities(String user) {
        Set<String> owned = new HashSet<>();
        equipment(user).stream().filter(Equipment::isActive).forEach(e -> owned.addAll(e.getCapabilities()));
        return owned;
    }

    @Transactional
    public List<BandLevel> ladder(String user) {
        equipment(user);
        return bandLevelRepository.findByUserProfileIdOrderBySort(user);
    }

    @Transactional
    public void toggleStep(String user, long stepId) {
        DumbbellStep step = equipment(user).stream().flatMap(e -> e.getSteps().stream())
                .filter(s -> s.getId() == stepId).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unbekannte Stufe"));
        step.setActive(!step.isActive());
    }

    @Transactional
    public void addStep(String user, BigDecimal kg) {
        if (kg == null || kg.signum() <= 0 || kg.compareTo(MAX_KG) > 0) {
            throw new IllegalArgumentException("Gewicht zwischen 0 und 100 kg");
        }
        Equipment dumbbells = first(user, EquipmentLoadModel.DUMBBELL_STEPS);
        if (dumbbells.getSteps().stream().anyMatch(s -> s.getKg().compareTo(kg) == 0)) {
            throw new IllegalArgumentException("Diese Stufe gibt es schon");
        }
        DumbbellStep step = new DumbbellStep();
        step.setEquipment(dumbbells);
        step.setKg(kg);
        dumbbells.getSteps().add(step);
        dumbbells.getSteps().sort((a, b) -> a.getKg().compareTo(b.getKg()));
    }

    /** Sets which props without a load (chair, sofa, door anchor, …) are at home. */
    @Transactional
    public void setHome(String user, Collection<Long> activeIds) {
        Set<Long> ids = activeIds == null ? Set.of() : new HashSet<>(activeIds);
        equipment(user).stream().filter(e -> e.getLoadModel() == EquipmentLoadModel.NONE)
                .forEach(e -> e.setActive(ids.contains(e.getId())));
    }

    /** Saves band colours, names and values plus the grip labels; regenerates the ladder. */
    @Transactional
    public void saveBands(String user, List<BandInput> inputs, List<String> gripLabels) {
        Equipment bandSet = first(user, EquipmentLoadModel.BAND_LEVELS);
        Map<Long, Band> bands = new HashMap<>();
        bandSet.getBands().forEach(b -> bands.put(b.getId(), b));
        for (BandInput in : inputs) {
            Band band = bands.get(in.id());
            if (band == null) {
                throw new IllegalArgumentException("Unbekanntes Band");
            }
            String label = in.labelDe() == null ? "" : in.labelDe().strip();
            if (label.isEmpty() || label.length() > 64) {
                throw new IllegalArgumentException("Bandname fehlt");
            }
            if (in.colourHex() == null || !HEX.matcher(in.colourHex()).matches()) {
                throw new IllegalArgumentException("Farbe ungültig");
            }
            if (in.nominalKg() == null || in.nominalKg().signum() <= 0 || in.nominalKg().compareTo(MAX_KG) > 0) {
                throw new IllegalArgumentException("kg zwischen 0 und 100");
            }
            band.setLabelDe(label);
            band.setColourHex(in.colourHex().toLowerCase());
            band.setNominalKg(in.nominalKg());
        }
        if (gripLabels != null) {
            List<String> grips = gripLabels.stream().map(g -> g == null ? "" : g.strip()).toList();
            if (grips.size() != 3 || grips.stream().anyMatch(g -> g.isEmpty() || g.length() > 40)) {
                throw new IllegalArgumentException("Drei Griffstufen angeben");
            }
            bandSet.setGripLabelsDe(JSON.writeValueAsString(grips));
        }
        regenerateLadder(user);
        events.publishEvent(new BandsChanged(user));
    }

    @Transactional
    public void toggleLevel(String user, long levelId) {
        BandLevel level = bandLevelRepository.findById(levelId)
                .filter(l -> l.getUserProfileId().equals(user))
                .orElseThrow(() -> new IllegalArgumentException("Unbekannte Stufe"));
        level.setActive(!level.isActive());
    }

    /** The three grip labels of a band set. */
    public static List<String> gripLabels(Equipment bandSet) {
        if (bandSet.getGripLabelsDe() == null) {
            return DEFAULT_GRIPS;
        }
        return JSON.readValue(bandSet.getGripLabelsDe(), new TypeReference<List<String>>() {
        });
    }

    /**
     * Colours for the shared exercise figures: band n = the n-th band (by sort) of the oldest band set,
     * the defaults when nobody has bands yet.
     */
    @Transactional(readOnly = true)
    public IntFunction<String> figureColours() {
        Map<Integer, String> colours = new HashMap<>();
        for (int i = 0; i < DEFAULT_BANDS.size(); i++) {
            colours.put(i + 1, DEFAULT_BANDS.get(i)[1]);
        }
        equipmentRepository.findFirstByLoadModelOrderById(EquipmentLoadModel.BAND_LEVELS)
                .ifPresent(e -> e.getBands().forEach(b -> colours.put(b.getSort(), b.getColourHex())));
        return n -> colours.getOrDefault(n, "#888888");
    }

    /** Rebuilds the person's band ladder from the bands; a level with the same bands keeps its switch. */
    @Transactional
    public void regenerateLadder(String user) {
        List<BandLadder.BandSpec> specs = new ArrayList<>();
        equipment(user).stream().filter(e -> e.getLoadModel() == EquipmentLoadModel.BAND_LEVELS && e.isActive())
                .flatMap(e -> e.getBands().stream())
                .forEach(b -> specs.add(new BandLadder.BandSpec(b.getId(), b.getLabelDe(), b.getNominalKg())));
        Map<String, BandLevel> existing = new HashMap<>();
        List<BandLevel> current = bandLevelRepository.findByUserProfileIdOrderBySort(user);
        current.forEach(l -> existing.put(BandLadder.Level.signature(l.getMembers().stream()
                .map(m -> new BandLadder.Member(m.getBandId(), m.getStrands())).toList()), l));
        int sort = 1;
        // the plan references levels from phase 1b on: unused levels then need to stay (inactive) instead
        for (BandLadder.Level generated : BandLadder.generate(specs)) {
            BandLevel level = existing.remove(generated.signature());
            if (level == null) {
                level = newLevel(user, generated);
            }
            level.setSort(sort++);
            level.setLabelDe(generated.label());
            level.setTotalKg(generated.totalKg());
            bandLevelRepository.save(level);
        }
        bandLevelRepository.deleteAll(existing.values());
    }

    private static BandLevel newLevel(String user, BandLadder.Level generated) {
        BandLevel level = new BandLevel();
        level.setUserProfileId(user);
        level.setActive(generated.activeByDefault());
        generated.members().forEach(m -> level.getMembers().add(new BandLevelMember(m.key(), m.strands())));
        return level;
    }

    private Equipment first(String user, EquipmentLoadModel model) {
        return equipment(user).stream().filter(e -> e.getLoadModel() == model).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Keine Ausrüstung dieser Art"));
    }

    private void createDefaults(String user) {
        int sort = 1;
        Equipment dumbbells = equipment(user, "BRAINGAIN 24 kg", EquipmentLoadModel.DUMBBELL_STEPS, "DUMBBELL", sort++);
        for (String kg : DEFAULT_STEPS) {
            DumbbellStep step = new DumbbellStep();
            step.setEquipment(dumbbells);
            step.setKg(new BigDecimal(kg));
            dumbbells.getSteps().add(step);
        }
        equipmentRepository.save(dumbbells);
        Equipment bandSet = equipment(user, "TheraBand 3 m", EquipmentLoadModel.BAND_LEVELS, "BAND", sort++);
        bandSet.setGripLabelsDe(JSON.writeValueAsString(DEFAULT_GRIPS));
        for (int i = 0; i < DEFAULT_BANDS.size(); i++) {
            Band band = new Band();
            band.setEquipment(bandSet);
            band.setLabelDe(DEFAULT_BANDS.get(i)[0]);
            band.setColourHex(DEFAULT_BANDS.get(i)[1]);
            band.setNominalKg(new BigDecimal(DEFAULT_BANDS.get(i)[2]));
            band.setSort(i + 1);
            bandSet.getBands().add(band);
        }
        equipmentRepository.save(bandSet);
        for (Object[] prop : DEFAULT_PROPS) {
            Equipment e = equipment(user, (String) prop[0], EquipmentLoadModel.NONE, (String) prop[1], sort++);
            e.setActive((Boolean) prop[2]);
            equipmentRepository.save(e);
        }
        equipmentRepository.flush();
        regenerateLadder(user);
    }

    private static Equipment equipment(String user, String name, EquipmentLoadModel model, String capability,
                                       int sort) {
        Equipment e = new Equipment();
        e.setUserProfileId(user);
        e.setName(name);
        e.setLoadModel(model);
        e.setSort(sort);
        e.getCapabilities().add(capability);
        return e;
    }
}

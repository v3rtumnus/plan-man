package at.v3rtumnus.planman.fitness.engine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Template validation and the default slot layout (§ 4.2). Pairing rule: two one-dumbbell exercises use dumbbell 1
 * and 2; a two-dumbbell exercise is paired only with a band or bodyweight exercise, so nobody re-dials within a round.
 */
public final class TemplateRules {

    public static final String PAIRING_ERROR = "Hanteln passen nicht zusammen";
    public static final int MAX_ROUNDS = 5;

    private record Spec(int group, int position, Priority priority, String track, String exercise, int rounds) {
    }

    private static final Map<String, List<Spec>> DEFAULT_LAYOUT = Map.of(
            "A", List.of(
                    new Spec(1, 1, Priority.MAIN, "KNEE_BILATERAL", "goblet-squat", 3),
                    new Spec(1, 2, Priority.MAIN, "ROW", "one-arm-row", 3),
                    new Spec(2, 1, Priority.MAIN, "PUSH_DB", "floor-press", 3),
                    new Spec(2, 2, Priority.MAIN, "SHOULDER_REAR", "face-pull-seated", 3),
                    new Spec(3, 1, Priority.SECONDARY, "HIP_BRIDGE", "hip-thrust-sofa", 2),
                    new Spec(3, 2, Priority.SECONDARY, "ADDUCTOR", "copenhagen-plank-short", 2),
                    // A has no front core work (B has the dead bug): a small ab block (D19b)
                    new Spec(4, 1, Priority.SECONDARY, "CORE_FRONT", "reverse-crunch", 2)),
            "B", List.of(
                    new Spec(1, 1, Priority.MAIN, "HIP_HINGE", "romanian-deadlift", 3),
                    new Spec(1, 2, Priority.MAIN, "CORE_ANTI_ROTATION", "dead-bug", 3),
                    new Spec(2, 1, Priority.MAIN, "OHP_DB", "seated-shoulder-press", 3),
                    new Spec(2, 2, Priority.MAIN, "NORDIC", "sliding-leg-curl-eccentric", 3),
                    new Spec(3, 1, Priority.SECONDARY, "KNEE_UNILATERAL", "bulgarian-split-squat", 2),
                    new Spec(3, 2, Priority.SECONDARY, "ROW", "one-arm-row", 2),
                    // B is the shorter plan: room for a small calf block (Achilles and calf strain prevention)
                    new Spec(4, 1, Priority.SECONDARY, "CALF", "calf-raise-step", 2)));

    /** Exercises of the default layout, for the assessment's derived start values. */
    public static final List<String> DEFAULT_EXERCISES = DEFAULT_LAYOUT.values().stream().flatMap(List::stream)
            .map(Spec::exercise).distinct().sorted().toList();

    private TemplateRules() {
    }

    public static boolean pairs(Catalog.Exercise a, Catalog.Exercise b) {
        return !(a.dumbbells() == 2 && b.dumbbells() > 0 || b.dumbbells() == 2 && a.dumbbells() > 0);
    }

    /** German error messages, empty if the template is valid. */
    public static List<String> validate(Template template, Catalog catalog) {
        List<String> errors = new ArrayList<>();
        Set<String> tracks = new HashSet<>();
        for (List<Template.Slot> group : template.groups()) {
            String label = "Supersatz " + group.getFirst().group();
            if (group.size() > 2) {
                errors.add(label + ": höchstens 2 Übungen");
            }
            if (group.size() == 2 && !pairs(catalog.get(group.get(0).exercise()), catalog.get(group.get(1).exercise()))) {
                errors.add(label + ": " + PAIRING_ERROR);
            }
            if (group.stream().map(Template.Slot::rounds).distinct().count() > 1) {
                errors.add(label + ": gleiche Rundenzahl nötig");
            }
            for (Template.Slot slot : group) {
                if (slot.rounds() < 1 || slot.rounds() > MAX_ROUNDS) {
                    errors.add(label + ": 1 bis " + MAX_ROUNDS + " Runden");
                }
                if (slot.trackCode() != null && !tracks.add(slot.trackCode())) {
                    errors.add(catalog.get(slot.exercise()).nameDe() + ": Strang doppelt im Plan");
                }
            }
        }
        return errors;
    }

    /** Would the exercise still fit the slot's superset? */
    public static boolean canSwitch(Template template, Template.Slot slot, Catalog.Exercise candidate,
                                    Catalog catalog) {
        return template.partners(slot).stream().allMatch(p -> pairs(candidate, catalog.get(p.exercise())));
    }

    /**
     * Plans A and B from the default layout. A slot gets the layout's exercise if the equipment allows it, else the
     * hardest eligible rung of its track below it; if the two exercises of a superset then break the pairing rule,
     * the first one goes further down its track. A slot without any fitting rung is left out.
     */
    public static Map<String, Template> defaults(Catalog catalog, Set<String> capabilities, int rirTarget) {
        return Map.of("A", template("A", 1, catalog, capabilities, rirTarget),
                "B", template("B", 2, catalog, capabilities, rirTarget));
    }

    private static Template template(String code, int number, Catalog catalog, Set<String> capabilities,
                                     int rirTarget) {
        List<Template.Slot> slots = new ArrayList<>();
        Map<Integer, List<Spec>> groups = new java.util.TreeMap<>();
        DEFAULT_LAYOUT.get(code).forEach(spec -> groups.computeIfAbsent(spec.group(), g -> new ArrayList<>()).add(spec));
        for (List<Spec> group : groups.values()) {
            List<List<Catalog.Exercise>> options = group.stream().map(spec -> options(catalog, spec, capabilities))
                    .toList();
            List<Catalog.Exercise> chosen = new ArrayList<>();
            options.forEach(o -> chosen.add(o.isEmpty() ? null : o.getFirst()));
            if (chosen.size() == 2 && chosen.get(0) != null && chosen.get(1) != null
                    && !pairs(chosen.get(0), chosen.get(1))) {
                Catalog.Exercise partner = chosen.get(1);
                chosen.set(0, options.get(0).stream().filter(e -> pairs(e, partner)).findFirst().orElse(null));
            }
            for (int i = 0; i < group.size(); i++) {
                Spec spec = group.get(i);
                if (chosen.get(i) != null) {
                    long id = number * 100L + spec.group() * 10L + spec.position();
                    slots.add(new Template.Slot(id, spec.group(), spec.position(), spec.priority(), spec.track(),
                            chosen.get(i).slug(), spec.rounds(), rirTarget));
                }
            }
        }
        return new Template(code, slots);
    }

    /** The layout's exercise and the rungs below it, hardest first, as far as the equipment allows. */
    private static List<Catalog.Exercise> options(Catalog catalog, Spec spec, Set<String> capabilities) {
        Catalog.Exercise wanted = catalog.get(spec.exercise());
        return catalog.rungs(spec.track()).reversed().stream()
                .filter(r -> r.trackRank() <= wanted.trackRank() && Catalog.eligible(r, capabilities)).toList();
    }
}

package at.v3rtumnus.planman.fitness.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static at.v3rtumnus.planman.fitness.engine.EngineFixture.CATALOG;
import static at.v3rtumnus.planman.fitness.engine.EngineFixture.HOME;
import static org.assertj.core.api.Assertions.assertThat;

class TemplateRulesTest {

    private static Template.Slot slot(long id, int group, int position, String track, String exercise, int rounds) {
        return new Template.Slot(id, group, position, Priority.MAIN, track, exercise, rounds, 2);
    }

    private static List<String> exercises(Template template) {
        return template.slots().stream().map(Template.Slot::exercise).toList();
    }

    @Test
    @DisplayName("T31 pairing rule: a two-dumbbell exercise only with band or bodyweight")
    void pairing() {
        Template edit = new Template("B", List.of(slot(1, 3, 1, "KNEE_UNILATERAL", "reverse-lunge", 2),
                slot(2, 3, 2, "ROW", "one-arm-row", 2)));

        assertThat(TemplateRules.validate(edit, CATALOG)).containsExactly("Supersatz 3: Hanteln passen nicht zusammen");
        assertThat(TemplateRules.pairs(CATALOG.get("romanian-deadlift"), CATALOG.get("dead-bug"))).isTrue();
        assertThat(TemplateRules.pairs(CATALOG.get("goblet-squat"), CATALOG.get("one-arm-row"))).isTrue();
        assertThat(TemplateRules.pairs(CATALOG.get("floor-press"), CATALOG.get("goblet-squat"))).isFalse();
        Template b = TemplateRules.defaults(CATALOG, HOME, 2).get("B");
        Template.Slot row = b.slots().stream().filter(s -> s.exercise().equals("one-arm-row")).findFirst().orElseThrow();
        assertThat(TemplateRules.canSwitch(b, row, CATALOG.get("bent-over-row"), CATALOG)).isFalse();
        assertThat(TemplateRules.canSwitch(b, row, CATALOG.get("band-row-seated"), CATALOG)).isTrue();
    }

    @Test
    void otherErrors() {
        Template bad = new Template("A", List.of(slot(1, 1, 1, "KNEE_BILATERAL", "goblet-squat", 3),
                slot(2, 1, 2, "ROW", "one-arm-row", 2), slot(3, 1, 3, "CORE_PLANK", "plank", 3),
                slot(4, 2, 1, "ROW", "band-row-seated", 6)));

        assertThat(TemplateRules.validate(bad, CATALOG)).containsExactly("Supersatz 1: höchstens 2 Übungen",
                "Supersatz 1: gleiche Rundenzahl nötig", "Supersatz 2: 1 bis 5 Runden",
                "Rudern sitzend (Band): Strang doppelt im Plan");
    }

    @Test
    @DisplayName("Default plans follow the equipment: lower rungs, pairing kept")
    void defaultsFollowEquipment() {
        Map<String, Template> full = TemplateRules.defaults(CATALOG, HOME, 2);
        assertThat(exercises(full.get("A"))).containsExactly("goblet-squat", "one-arm-row", "floor-press",
                "face-pull-seated", "hip-thrust-sofa", "copenhagen-plank-short", "reverse-crunch");
        assertThat(full.get("A").slots()).extracting(Template.Slot::id).containsExactly(111L, 112L, 121L, 122L, 131L,
                132L, 141L);

        Set<String> noSofaNoChair = new HashSet<>(HOME);
        noSofaNoChair.removeAll(Set.of("SOFA_EDGE", "CHAIR"));
        Map<String, Template> reduced = TemplateRules.defaults(CATALOG, noSofaNoChair, 2);
        // hip thrust → glute bridge; row → seated band row; Bulgarian → reverse lunge (pairs with the band row);
        // seated shoulder press and Copenhagen need the chair: no rung below them; the sliding leg curl needs the floor
        assertThat(exercises(reduced.get("A"))).containsExactly("goblet-squat", "band-row-seated", "floor-press",
                "face-pull-seated", "glute-bridge", "reverse-crunch");
        assertThat(exercises(reduced.get("B"))).containsExactly("romanian-deadlift", "dead-bug",
                "sliding-leg-curl-eccentric", "reverse-lunge", "band-row-seated", "calf-raise-step");
        reduced.values().forEach(t -> assertThat(TemplateRules.validate(t, CATALOG)).isEmpty());

        Set<String> chairNoSofa = new HashSet<>(HOME);
        chairNoSofa.remove("SOFA_EDGE");
        // D18: only the hip thrust needs the sofa; Bulgarian and Copenhagen work on the chair
        Map<String, Template> chair = TemplateRules.defaults(CATALOG, chairNoSofa, 2);
        assertThat(exercises(chair.get("A"))).contains("glute-bridge", "copenhagen-plank-short")
                .doesNotContain("hip-thrust-sofa");
        assertThat(exercises(chair.get("B"))).contains("bulgarian-split-squat", "one-arm-row");
    }

    @Test
    void templateHelpers() {
        Template a = TemplateRules.defaults(CATALOG, HOME, 2).get("A");
        Template.Slot goblet = a.slots().getFirst();

        assertThat(a.partners(goblet)).extracting(Template.Slot::exercise).containsExactly("one-arm-row");
        assertThat(exercises(a.replacing("goblet-squat", "bulgarian-split-squat")).getFirst())
                .isEqualTo("bulgarian-split-squat");
        assertThat(a.groups()).hasSize(4);
        assertThat(TemplateRules.DEFAULT_EXERCISES).contains("dead-bug", "sliding-leg-curl-eccentric", "copenhagen-plank-short").doesNotHaveDuplicates();
    }
}

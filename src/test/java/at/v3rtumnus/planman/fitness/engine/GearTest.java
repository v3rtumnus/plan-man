package at.v3rtumnus.planman.fitness.engine;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static at.v3rtumnus.planman.fitness.engine.EngineFixture.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GearTest {

    @Test
    void dumbbellSteps() {
        assertThat(GEAR.nearestStep(new BigDecimal("9.5"))).isEqualByComparingTo("9");
        assertThat(GEAR.nearestStep(new BigDecimal("30"))).isEqualByComparingTo("24");
        assertThat(GEAR.up(Load.dumbbell("11.5"))).contains(Load.dumbbell("13.5"));
        assertThat(GEAR.up(Load.dumbbell("24"))).isEmpty();
        assertThat(GEAR.down(Load.dumbbell("2.5"))).isEmpty();
        assertThat(GEAR.downOrSame(Load.dumbbell("2.5"))).isEqualTo(Load.dumbbell("2.5"));
        assertThat(GEAR.atTop(Load.dumbbell("24"))).isTrue();
        assertThat(GEAR.atTop(Load.NONE)).isFalse();
        assertThat(GEAR.scaled(Load.dumbbell("24"), new BigDecimal("0.4"))).isEqualTo(Load.dumbbell("10"));
        assertThat(GEAR.scaled(Load.NONE, BigDecimal.ONE)).isEqualTo(Load.NONE);
        assertThat(Load.dumbbell("24.00")).isEqualTo(Load.dumbbell("24"));
        assertThat(GEAR.loadText(Load.dumbbell("11.5"), 1)).isEqualTo("11,5 kg");
        assertThat(GEAR.loadText(Load.NONE, 0)).isEqualTo("Körpergewicht");
        assertThat(GEAR.effectiveKg(Load.NONE)).isNull();
    }

    @Test
    void bands() {
        assertThat(GEAR.bandLevels()).extracting(Gear.BandLevel::labelDe).containsExactly("Grün", "Blau", "Schwarz",
                "Grün + Blau", "2× Blau", "Blau + Schwarz", "2× Schwarz", "2× Blau + Schwarz");
        assertThat(GEAR.up(band("Schwarz", 3))).contains(band("Grün + Blau", 1));
        assertThat(GEAR.up(band("2× Blau + Schwarz", 3))).isEmpty();
        assertThat(GEAR.down(band("Blau", 1))).contains(band("Grün", 3));
        assertThat(GEAR.down(band("Blau", 3))).contains(band("Blau", 2));
        assertThat(GEAR.down(band("Grün", 1))).isEmpty();
        assertThat(GEAR.effectiveKg(band("Blau", 2))).isEqualByComparingTo("3.52");
        assertThat(GEAR.bandPosition(band("Blau", 3))).isEqualTo(6);
        assertThat(GEAR.loadText(band("2× Blau", 2), 0)).isEqualTo("2× Blau · Griff kurz");
        assertThat(GEAR.loadText(Load.band(99, 1), 0)).isEqualTo("Band");
        assertThat(GEAR.bands(band("2× Blau", 1))).singleElement().extracting(Gear.Band::strands).isEqualTo(2);
        assertThat(GEAR.bands(Load.band(99, 1))).isEmpty();
        assertThat(GEAR.bands(Load.NONE)).isEmpty();
        assertThat(GEAR.gripText(3)).isEqualTo("Griff sehr kurz");
        assertThat(GEAR.lowestLevel().labelDe()).isEqualTo("Grün");
        assertThat(GEAR.effectiveKg(Load.band(99, 1))).isEqualByComparingTo("0");
        assertThatThrownBy(() -> GEAR.up(Load.band(99, 3))).isInstanceOf(IllegalArgumentException.class);
        assertThat(new Gear(Set.of(), List.of(), List.of(), List.of("a", "b", "c")).gripText(1)).isEqualTo("Griff a");
    }

    @Test
    void catalogAndStates() {
        assertThatThrownBy(() -> CATALOG.get("nope")).hasMessage("Unknown exercise nope");
        assertThat(CATALOG.find("nope")).isEmpty();
        assertThat(CATALOG.capabilityLabel("NOPE")).isEqualTo("NOPE");
        assertThat(CATALOG.capabilityLabel("PULLUP_BAR")).isEqualTo("Klimmzugstange");
        assertThat(CATALOG.exercises()).hasSize(63);
        assertThat(CATALOG.tracks()).hasSize(18).first().extracting(Catalog.Track::code).isEqualTo("KNEE_BILATERAL");
        assertThat(CATALOG.rungs("KNEE_UNILATERAL")).extracting(Catalog.Exercise::slug).containsExactly("split-squat",
                "reverse-lunge", "bulgarian-split-squat", "single-leg-box-squat");
        assertThat(CATALOG.edge("goblet-squat", "bulgarian-split-squat")).get()
                .extracting(Catalog.Edge::loadFactor).isEqualTo(new BigDecimal("0.40"));
        assertThat(CATALOG.get("dead-bug").sides()).isEqualTo(2);
        assertThat(CATALOG.get("goblet-squat").legs()).isTrue();
        assertThat(ExerciseState.start(CATALOG.get("plank"), Load.NONE, null, 30, false).repMin()).isZero();
        assertThat(Technique.ONE_AND_HALF.next()).isNull();
        assertThat(Technique.NORMAL.labelDe()).isNull();
        assertThat(Format.kg(new BigDecimal("13.50"))).isEqualTo("13,5");
        assertThat(PainSide.NONE.labelDe()).isNull();
        assertThat(PainLocation.LOWER_BACK.loads(CATALOG.get("goblet-squat"))).isTrue();
        assertThat(PainLocation.LOWER_BACK.loads(CATALOG.get("split-squat"))).isFalse();
        // D19b: the front ab track flexes the spine; the dead bug and the plank stay
        assertThat(PainLocation.LOWER_BACK.loads(CATALOG.get("reverse-crunch"))).isTrue();
        assertThat(PainLocation.LOWER_BACK.loads(CATALOG.get("hollow-rock"))).isTrue();
        assertThat(PainLocation.LOWER_BACK.loads(CATALOG.get("dead-bug"))).isFalse();
        assertThat(SessionGenerator.calibrationCheck(CATALOG.get("reverse-crunch"))).isEqualTo("Wiederholungen");
        assertThat(SessionGenerator.calibrationCheck(CATALOG.get("hollow-hold"))).isEqualTo("Haltezeit");
        assertThat(SessionGenerator.calibrationCheck(CATALOG.get("goblet-squat"))).isEqualTo("Gewicht");
        assertThat(PainLocation.SHOULDER.loads(CATALOG.get("face-pull-seated"))).isFalse();
        Catalog.Exercise nordic = CATALOG.get("nordic-curl");
        Catalog.Exercise copenhagen = CATALOG.get("copenhagen-plank");
        assertThat(PainLocation.KNEE.loads(nordic)).isTrue();
        assertThat(PainLocation.HIP.loads(nordic)).isTrue();
        assertThat(PainLocation.HIP.loads(copenhagen)).isTrue();
        assertThat(PainLocation.KNEE.loads(copenhagen)).isFalse();
        assertThat(PainLocation.LOWER_BACK.loads(nordic)).isFalse();
        assertThat(nordic.legs()).isTrue();
        assertThat(copenhagen.legs()).isTrue();
        assertThat(copenhagen.primaryMuscles()).containsExactly("ADDUCTORS");
        assertThat(CATALOG.get("dead-bug").legs()).isFalse();
    }
}

package at.v3rtumnus.planman.fitness.catalog;

import at.v3rtumnus.planman.fitness.FitnessJpaTest;
import at.v3rtumnus.planman.fitness.catalog.EquipmentService.BandInput;
import at.v3rtumnus.planman.fitness.catalog.entity.Band;
import at.v3rtumnus.planman.fitness.catalog.entity.BandLevel;
import at.v3rtumnus.planman.fitness.catalog.entity.DumbbellStep;
import at.v3rtumnus.planman.fitness.catalog.entity.Equipment;
import at.v3rtumnus.planman.fitness.catalog.entity.EquipmentLoadModel;
import org.junit.jupiter.api.DisplayName;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@FitnessJpaTest
@Import(EquipmentService.class)
class EquipmentServiceTest {

    @MockitoBean
    private CacheManager cacheManager;

    @Autowired
    private EquipmentService service;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;


    @Test
    void defaultsOnFirstUse() {
        List<Equipment> all = service.equipment("michael");

        assertThat(all).extracting(Equipment::getName).containsExactly("BRAINGAIN 24 kg", "TheraBand 3 m", "Matte",
                "Stuhl", "Sofakante", "Treppenstufe", "Türanker", "Klimmzugstange", "Schlingentrainer");
        assertThat(all.get(0).getSteps()).hasSize(15).extracting(s -> s.getKg().stripTrailingZeros().toPlainString())
                .startsWith("2.5", "3.5").endsWith("22.5", "24");
        assertThat(all.get(1).getBands()).extracting(Band::getLabelDe).containsExactly("Grün", "Blau", "Schwarz");
        assertThat(service.equipment("michael")).hasSize(9);
        assertThat(service.capabilities("michael")).containsExactlyInAnyOrder("DUMBBELL", "BAND", "FLOOR", "CHAIR",
                "SOFA_EDGE", "STAIR_STEP");
        List<BandLevel> ladder = service.ladder("michael");
        assertThat(ladder).hasSize(9).extracting(BandLevel::getSort).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9);
        assertThat(ladder.getLast().isActive()).isFalse();
        assertThat(EquipmentService.gripLabels(all.get(1))).containsExactly("Griff normal", "Griff kurz", "Griff sehr kurz");
        assertThat(service.equipment("other")).hasSize(9);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("Defaults created inside a read-only transaction (Programm page on first use) keep the band ladder's bands")
    void defaultsInReadOnlyTransaction() {
        TransactionTemplate readOnly = new TransactionTemplate(transactionManager);
        readOnly.setReadOnly(true);
        try {
            readOnly.executeWithoutResult(t -> service.capabilities("other"));

            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM fitness_band_level WHERE user_profile_id = 'other'",
                    Integer.class)).isEqualTo(9);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM fitness_band_level_member m JOIN fitness_band_level l"
                    + " ON l.id = m.level_id WHERE l.user_profile_id = 'other'", Integer.class)).isEqualTo(13);
        } finally {
            new TransactionTemplate(transactionManager).executeWithoutResult(t -> {
                jdbc.update("DELETE FROM fitness_band_level WHERE user_profile_id = 'other'");
                jdbc.update("DELETE FROM fitness_equipment WHERE user_profile_id = 'other'");
            });
        }
    }

    @Test
    void dumbbellSteps() {
        DumbbellStep first = dumbbells().getSteps().getFirst();

        service.toggleStep("michael", first.getId());
        assertThat(first.isActive()).isFalse();
        service.addStep("michael", new BigDecimal("12.5"));
        assertThat(dumbbells().getSteps()).hasSize(16)
                .extracting(s -> s.getKg().stripTrailingZeros().toPlainString()).contains("12.5");

        assertThatThrownBy(() -> service.addStep("michael", new BigDecimal("24"))).hasMessage("Diese Stufe gibt es schon");
        assertThatThrownBy(() -> service.addStep("michael", BigDecimal.ZERO)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.addStep("michael", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.addStep("michael", new BigDecimal("101"))).isInstanceOf(IllegalArgumentException.class);
        long othersStep = service.equipment("other").getFirst().getSteps().getFirst().getId();
        assertThatThrownBy(() -> service.toggleStep("michael", othersStep)).hasMessage("Unbekannte Stufe");
    }

    @Test
    void homeEquipment() {
        Equipment bar = byName("Klimmzugstange");
        Equipment chair = byName("Stuhl");

        service.setHome("michael", List.of(bar.getId()));

        assertThat(service.capabilities("michael")).contains("PULLUP_BAR", "DUMBBELL", "BAND").doesNotContain("CHAIR", "FLOOR");
        assertThat(chair.isActive()).isFalse();
        service.setHome("michael", null);
        assertThat(service.capabilities("michael")).containsExactlyInAnyOrder("DUMBBELL", "BAND");
    }

    @Test
    void bandsAfterDeliveryRegenerateTheLadder() {
        List<Band> bands = byName("TheraBand 3 m").getBands();
        BandLevel blue = service.ladder("michael").get(1);
        service.toggleLevel("michael", blue.getId());

        service.saveBands("michael", List.of(
                new BandInput(bands.get(0).getId(), "#00AA00", " Hellgrün ", new BigDecimal("2.0")),
                new BandInput(bands.get(1).getId(), "#3567d6", "Blau", new BigDecimal("3.2")),
                new BandInput(bands.get(2).getId(), "#222222", "Schwarz", new BigDecimal("4.4"))),
                List.of("normal", "kurz", "sehr kurz"));

        assertThat(bands.get(0).getLabelDe()).isEqualTo("Hellgrün");
        assertThat(bands.get(0).getColourHex()).isEqualTo("#00aa00");
        List<BandLevel> ladder = service.ladder("michael");
        assertThat(ladder.getFirst().getLabelDe()).isEqualTo("Hellgrün");
        assertThat(ladder.getFirst().getTotalKg()).isEqualByComparingTo("2.0");
        // "Blau" is the same combination as before, so it keeps its switch
        assertThat(ladder).filteredOn(l -> l.getLabelDe().equals("Blau")).singleElement()
                .satisfies(l -> assertThat(l.isActive()).isFalse());
        assertThat(EquipmentService.gripLabels(byName("TheraBand 3 m"))).containsExactly("normal", "kurz", "sehr kurz");
    }

    @Test
    void invalidBandInput() {
        List<Band> bands = byName("TheraBand 3 m").getBands();
        long id = bands.getFirst().getId();

        assertThatThrownBy(() -> save(new BandInput(id, "#00aa00", "", BigDecimal.ONE))).hasMessage("Bandname fehlt");
        assertThatThrownBy(() -> save(new BandInput(id, "green", "Grün", BigDecimal.ONE))).hasMessage("Farbe ungültig");
        assertThatThrownBy(() -> save(new BandInput(id, "#00aa00", "Grün", BigDecimal.ZERO))).hasMessage("kg zwischen 0 und 100");
        assertThatThrownBy(() -> save(new BandInput(-1, "#00aa00", "Grün", BigDecimal.ONE))).hasMessage("Unbekanntes Band");
        assertThatThrownBy(() -> service.saveBands("michael", List.of(), List.of("a", "b")))
                .hasMessage("Drei Griffstufen angeben");
        assertThatThrownBy(() -> service.toggleLevel("other", service.ladder("michael").getFirst().getId()))
                .hasMessage("Unbekannte Stufe");
    }

    private void save(BandInput input) {
        service.saveBands("michael", List.of(input), null);
    }

    private Equipment dumbbells() {
        return service.equipment("michael").stream()
                .filter(e -> e.getLoadModel() == EquipmentLoadModel.DUMBBELL_STEPS).findFirst().orElseThrow();
    }

    private Equipment byName(String name) {
        return service.equipment("michael").stream().filter(e -> e.getName().equals(name)).findFirst().orElseThrow();
    }

}

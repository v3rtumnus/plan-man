package at.v3rtumnus.planman.fitness.catalog;

import at.v3rtumnus.planman.fitness.FitnessJpaTest;
import at.v3rtumnus.planman.fitness.catalog.dto.CatalogViews.Movement;
import at.v3rtumnus.planman.fitness.catalog.dto.CatalogViews.Rung;
import at.v3rtumnus.planman.fitness.catalog.dto.CatalogViews.SourceRow;
import at.v3rtumnus.planman.fitness.catalog.dto.CatalogViews.TrackView;
import at.v3rtumnus.planman.fitness.catalog.dto.ExerciseForm;
import at.v3rtumnus.planman.fitness.engine.BandHold;
import at.v3rtumnus.planman.fitness.catalog.entity.Equipment;
import at.v3rtumnus.planman.fitness.catalog.entity.Exercise;
import at.v3rtumnus.planman.fitness.catalog.entity.FigureReview;
import at.v3rtumnus.planman.fitness.catalog.entity.Media;
import at.v3rtumnus.planman.fitness.catalog.entity.MediaSource;
import at.v3rtumnus.planman.fitness.engine.ExerciseLoadModel;
import at.v3rtumnus.planman.fitness.engine.Laterality;
import at.v3rtumnus.planman.fitness.engine.MovementPattern;
import at.v3rtumnus.planman.fitness.catalog.repo.ExerciseRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@FitnessJpaTest
@Import({CatalogService.class, EquipmentService.class, MediaStore.class, MediaSeeder.class})
class CatalogServiceTest {

    @MockitoBean
    private CacheManager cacheManager;

    @Autowired
    private CatalogService service;

    @Autowired
    private EquipmentService equipmentService;

    @Autowired
    private ExerciseRepository exerciseRepository;

    @Autowired
    private MediaSeeder mediaSeeder;

    @Autowired
    private MediaStore mediaStore;

    @Test
    void programGroupsTracksByMovement() {
        List<Movement> program = service.program("michael");

        assertThat(program).extracting(Movement::label).containsExactly("Knie", "Hüfte", "Drücken",
                "Drücken über Kopf", "Ziehen", "Schulter", "Rumpf", "Verletzungsschutz", "Aufwärmen",
                "Sprünge & Intervalle");
        Movement pull = program.get(4);
        assertThat(pull.tracks()).extracting(TrackView::label).containsExactly("Rudern", "Latzug");
        assertThat(pull.tracks().get(1).rungs()).extracting(Rung::name).containsExactly("Latzug über Kopf (Band)",
                "Einarmiger Latzug (Band)", "Klimmzug Untergriff", "Klimmzug");
        assertThat(pull.alternatives()).extracting(Rung::name).containsExactly("Rudern vorgebeugt");
        assertThat(program.get(7).tracks()).extracting(TrackView::label)
                .containsExactly("Beinbeuger", "Adduktoren", "Waden");
        assertThat(program.get(7).tracks().get(2).rungs()).extracting(Rung::name).containsExactly(
                "Wadenheben auf der Stufe", "Einbeiniges Wadenheben", "Einbeiniges Wadenheben mit Hantel");
        for (Movement extras : program.subList(program.size() - 2, program.size())) {
            assertThat(extras.tracks()).isEmpty();
            assertThat(extras.alternatives()).extracting(Rung::note).containsOnlyNulls();
        }
        assertThat(program.getLast().alternatives()).extracting(Rung::name).containsExactly("Pogo-Sprünge",
                "Seitsprung mit Landung", "Strecksprung mit Landung", "Kniehebelauf", "Sidesteps", "Bergsteiger",
                "Burpee");
    }

    @Test
    void rungStatusAndUnlockTexts() {
        Map<String, Rung> rungs = rungs(service.program("michael"));

        assertThat(rungs.get("Klimmzug").status()).isEqualTo("locked");
        assertThat(rungs.get("Klimmzug").note()).isEqualTo("Klimmzugstange");
        assertThat(rungs.get("Pallof Press (Band)").note()).isEqualTo("Türanker");
        assertThat(rungs.get("Kniebeuge").note()).isNull();
        assertThat(rungs.get("Goblet Squat").note()).isEqualTo("ab 20 Wdh.");
        assertThat(rungs.get("Einbeinige Kniebeuge zum Stuhl").note()).isEqualTo("ab 11,5 kg × 12");
        assertThat(rungs.get("Einbeiniges Kreuzheben").note()).isEqualTo("ab 2 × 18 kg × 12");
        assertThat(rungs.get("Liegestütze Füße erhöht").note()).isEqualTo("ab 25 im Liegestütz-Test");
        assertThat(rungs.get("Reverse Flys").note()).isEqualTo("ab Blau · Griff sehr kurz");
        assertThat(rungs.get("Einarmiger Latzug (Band)").note()).isEqualTo("ab Schwarz");
        assertThat(rungs.get("Seitstütz").note()).isEqualTo("ab 60 s");
        assertThat(rungs.get("Gleit-Beincurl").note()).isEqualTo("ab 8 Wdh.");
        assertThat(rungs.get("Nordic Curl").note()).isEqualTo("inaktiv");
        assertThat(rungs.get("Einbeiniges Wadenheben").note()).isEqualTo("ab 20 Wdh.");
        assertThat(rungs.get("Einbeiniges Wadenheben mit Hantel").note()).isEqualTo("ab 15 Wdh.");
        assertThat(rungs.get("Step-up (Treppe)").status()).isEqualTo("alt");
        assertThat(rungs.get("Step-up (Treppe)").note()).isEqualTo("Alternative");
    }

    @Test
    void ownedPullUpBarUnlocksTheChinUp() {
        Equipment bar = equipmentService.equipment("michael").stream()
                .filter(e -> e.getName().equals("Klimmzugstange")).findFirst().orElseThrow();
        List<Long> active = equipmentService.equipment("michael").stream()
                .filter(e -> e.isActive() || e == bar).map(Equipment::getId).toList();
        equipmentService.setHome("michael", active);

        Map<String, Rung> rungs = rungs(service.program("michael"));

        assertThat(rungs.get("Klimmzug Untergriff").status()).isEqualTo("later");
        assertThat(rungs.get("Klimmzug Untergriff").note()).isEqualTo("Klimmzugstange");
        assertThat(rungs.get("Klimmzug").note()).isEqualTo("ab 8 Wdh.");
    }

    /** MediaSeeder ran at context start (ApplicationReadyEvent). */
    @Test
    void imagesAfterSeeding() {
        assertThat(mediaSeeder.seed()).isZero();

        Map<String, Rung> rungs = rungs(service.program("michael"));
        assertThat(rungs.values()).noneMatch(Rung::missingImages);
        assertThat(rungs.values()).allMatch(Rung::figureCheck);
        assertThat(rungs.get("Goblet Squat").imageUrl()).matches("/media/fitness/[a-f0-9]{64}\\.jpg");

        List<SourceRow> sources = service.sources();
        assertThat(sources).hasSize(63);
        assertThat(sources).filteredOn(r -> r.exerciseName().equals("Liegestütze")).singleElement()
                .satisfies(r -> {
                    assertThat(r.source()).isEqualTo("free-exercise-db");
                    assertThat(r.sourceRef()).isEqualTo("Pushups");
                    assertThat(r.license()).isEqualTo("Unlicense");
                    assertThat(r.endUrl()).endsWith(".jpg");
                });
        assertThat(sources).filteredOn(r -> r.exerciseName().equals("Bird Dog")).singleElement()
                .satisfies(r -> assertThat(r.source()).isEqualTo("Eigene Figur"));
    }

    @Test
    void acceptedFigureReplacesAnOwn2dFigureButNotAPhoto() {
        Exercise bird = exerciseRepository.findBySlug("bird-dog").orElseThrow();
        Media svg = mediaStore.store("<svg/>".getBytes(), "svg", 300, 200,
                new MediaStore.Origin(MediaSource.OWN_FIGURE, "bird-dog/0.svg", "eigenes Werk", "plan-man", null));
        bird.setImageStart(svg);
        bird.setImageEnd(svg);
        Exercise pushUp = exerciseRepository.findBySlug("push-up").orElseThrow();
        Media photo = pushUp.getImageStart();

        service.reviewFigure(bird.getId(), FigureReview.ACCEPTED);
        service.reviewFigure(pushUp.getId(), FigureReview.ACCEPTED);

        assertThat(bird.getImageStart()).isSameAs(bird.getFigureStart());
        assertThat(bird.getImageEnd()).isSameAs(bird.getFigureEnd());
        assertThat(bird.appAnimation()).isSameAs(bird.getAnimation()).isNotNull();
        assertThat(pushUp.getImageStart()).isSameAs(photo);
        assertThat(pushUp.appStart()).isSameAs(pushUp.getFigureStart());
        assertThat(rungs(service.program("michael")).get("Bird Dog").figureCheck()).isFalse();
    }

    @Test
    void unclearFigureKeepsTheImages() {
        Exercise pushUp = exerciseRepository.findBySlug("push-up").orElseThrow();
        Media photo = pushUp.getImageStart();

        service.reviewFigure(pushUp.getId(), FigureReview.UNCLEAR);

        assertThat(pushUp.getFigureReview()).isEqualTo(FigureReview.UNCLEAR);
        assertThat(pushUp.appStart()).isSameAs(photo);
        assertThat(pushUp.appAnimation()).isNull();
        assertThatThrownBy(() -> service.reviewFigure(pushUp.getId(), FigureReview.PENDING))
                .hasMessage("Keine 3D-Figur");
        assertThatThrownBy(() -> service.reviewFigure(-1, FigureReview.ACCEPTED)).hasMessage("Unbekannte Übung");
    }

    @Test
    void exerciseWithoutImages() {
        Exercise own = new Exercise();
        own.setSlug("own-exercise");
        own.setNameDe("Eigene Übung");
        own.setPattern(MovementPattern.CORE);
        own.setLoadModel(ExerciseLoadModel.BODYWEIGHT);
        own.setLaterality(Laterality.BILATERAL);
        own.setDifficulty(1);
        own.setCuesDe("[]");
        exerciseRepository.save(own);

        Rung rung = rungs(service.program("michael")).get("Eigene Übung");

        assertThat(rung.missingImages()).isTrue();
        assertThat(rung.imageUrl()).isNull();
        assertThat(service.sources()).filteredOn(r -> r.exerciseName().equals("Eigene Übung")).singleElement()
                .satisfies(r -> assertThat(r.source()).isNull());
    }

    @Test
    void exerciseDetails() {
        Exercise row = slug("one-arm-row");

        Exercise loaded = service.exercise(row.getId());

        assertThat(CatalogService.cues(loaded)).hasSize(3).first().isEqualTo("Freie Hand auf dem Stuhl, das Bein der Hantelseite hinten");
        assertThat(service.requirementLabels(loaded)).containsExactly("Stuhl", "Kurzhanteln");
        assertThat(service.ruleText("michael", loaded)).isEqualTo("ab 20 Wdh.");
        assertThat(service.ruleText("michael", slug("bodyweight-squat"))).isNull();
        assertThatThrownBy(() -> service.exercise(-1)).hasMessage("Unbekannte Übung");
        Exercise empty = new Exercise();
        assertThat(CatalogService.cues(empty)).isEmpty();
    }

    @Test
    void updateExercise() {
        Exercise squat = slug("goblet-squat");

        service.update(squat.getId(), new ExerciseForm(" Goblet Squat tief ", 8, 12, BandHold.HANDS, " ",
                Arrays.asList("Brust hoch", "", null, "  "), false));

        assertThat(squat.getNameDe()).isEqualTo("Goblet Squat tief");
        assertThat(squat.getRepMin()).isEqualTo(8);
        assertThat(squat.getBandHold()).isNull();
        assertThat(squat.getSetupDe()).isNull();
        assertThat(CatalogService.cues(squat)).containsExactly("Brust hoch");
        assertThat(squat.isActive()).isFalse();
        assertThat(rungs(service.program("michael")).get("Goblet Squat tief").status()).isEqualTo("inactive");

        Exercise plank = slug("plank");
        service.update(plank.getId(), new ExerciseForm("Unterarmstütz", 20, 90, null, "Matte", null, true));
        assertThat(plank.getSecondsMax()).isEqualTo(90);
        assertThat(plank.getRepMax()).isNull();

        Exercise band = slug("face-pull-seated");
        service.update(band.getId(), new ExerciseForm("Face Pull", 15, 20, BandHold.UNDER_FEET, null, List.of(), true));
        assertThat(band.getBandHold()).isEqualTo(BandHold.UNDER_FEET);
    }

    @Test
    void invalidUpdates() {
        long squat = slug("goblet-squat").getId();
        long band = slug("face-pull-seated").getId();
        long plank = slug("plank").getId();

        assertThatThrownBy(() -> service.update(squat, form(" ", 8, 12))).hasMessage("Name fehlt");
        assertThatThrownBy(() -> service.update(squat, form("x", 12, 8))).hasMessageStartingWith("Wdh.");
        assertThatThrownBy(() -> service.update(squat, form("x", null, 8))).hasMessageStartingWith("Wdh.");
        assertThatThrownBy(() -> service.update(squat, form("x", 0, 8))).hasMessageStartingWith("Wdh.");
        assertThatThrownBy(() -> service.update(squat, form("x", 8, 101))).hasMessageStartingWith("Wdh.");
        assertThatThrownBy(() -> service.update(plank, form("x", 30, 601))).hasMessageStartingWith("Sekunden");
        assertThatThrownBy(() -> service.update(band, form("x", 15, 20))).hasMessageContaining("Band");
        assertThatThrownBy(() -> service.update(squat, new ExerciseForm("x", 8, 12, null, null,
                List.of("a", "b", "c", "d"), true))).hasMessage("Höchstens 3 kurze Hinweise");
        assertThatThrownBy(() -> service.update(squat, new ExerciseForm("x", 8, 12, null, "a".repeat(256),
                List.of(), true))).hasMessage("Aufbau zu lang");
        assertThatThrownBy(() -> service.update(-1, form("x", 8, 12))).hasMessage("Unbekannte Übung");
    }

    @Test
    void exercisesNeedingACapability() {
        Map<String, Long> needing = service.exercisesNeeding();

        assertThat(needing).containsEntry("PULLUP_BAR", 2L).containsEntry("DOOR_ANCHOR", 1L);
    }

    @Test
    void ruleTextEdgeCases() {
        CatalogService.RuleText rules = new CatalogService.RuleText(Map.of(), List.of(), List.of("a", "b", "c"), Map.of());

        assertThat(rules.text(null)).isNull();
        assertThat(rules.text(" ")).isNull();
        assertThat(rules.text("{\"capability\":\"LADDER\"}")).isEqualTo("LADDER");
        assertThat(rules.text("{\"from\":\"x\",\"band_rank\":4,\"grip\":9}")).isEqualTo("ab Stufe 4");
        assertThat(rules.text("{\"from\":\"x\",\"band_rank\":4,\"grip\":2}")).isEqualTo("ab Stufe 4 · b");
        assertThat(rules.text("{\"from\":\"x\",\"load_kg\":10}")).isEqualTo("ab 10 kg");
        assertThat(rules.text("{\"from\":\"x\"}")).isNull();
        assertThat(CatalogService.kg(new BigDecimal("11.50"))).isEqualTo("11,5");
        assertThat(CatalogService.bandSet(List.of())).isNull();
    }

    private static ExerciseForm form(String name, Integer min, Integer max) {
        return new ExerciseForm(name, min, max, null, null, List.of(), true);
    }

    private Exercise slug(String slug) {
        return exerciseRepository.findBySlug(slug).orElseThrow();
    }

    private static Map<String, Rung> rungs(List<Movement> program) {
        return program.stream().flatMap(m -> Stream.concat(m.tracks().stream().flatMap(t -> t.rungs().stream()),
                m.alternatives().stream())).collect(java.util.stream.Collectors.toMap(Rung::name, r -> r));
    }
}

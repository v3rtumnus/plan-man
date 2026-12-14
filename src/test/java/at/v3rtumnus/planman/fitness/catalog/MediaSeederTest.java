package at.v3rtumnus.planman.fitness.catalog;

import at.v3rtumnus.planman.fitness.FitnessJpaTest;
import at.v3rtumnus.planman.fitness.catalog.EquipmentService.BandInput;
import at.v3rtumnus.planman.fitness.catalog.entity.Band;
import at.v3rtumnus.planman.fitness.catalog.entity.Exercise;
import at.v3rtumnus.planman.fitness.catalog.entity.Media;
import at.v3rtumnus.planman.fitness.catalog.entity.MediaSource;
import at.v3rtumnus.planman.fitness.catalog.repo.ExerciseRepository;
import at.v3rtumnus.planman.fitness.catalog.repo.MediaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@FitnessJpaTest
@Import({MediaSeeder.class, MediaStore.class, EquipmentService.class})
class MediaSeederTest {

    @MockitoBean
    private CacheManager cacheManager;

    @Autowired
    private MediaSeeder seeder;

    @Autowired
    private MediaStore store;

    @Autowired
    private ExerciseRepository exerciseRepository;

    @Autowired
    private MediaRepository mediaRepository;

    @Autowired
    private EquipmentService equipmentService;

    /** The seeder ran at context start (ApplicationReadyEvent), like in production. */
    @Test
    void everyExerciseGetsBothImages() {
        assertThat(seeder.seed()).isZero();

        List<Exercise> all = exerciseRepository.findAllByOrderById();
        assertThat(all).allMatch(Exercise::hasImages);
        // 45 exercises × 2, minus two identical poses stored once (Nordic upright, Copenhagen hips down)
        assertThat(mediaRepository.findAll()).hasSize(88);
        assertThat(exerciseRepository.findBySlug("nordic-curl").orElseThrow().getImageStart().getId())
                .isEqualTo(exerciseRepository.findBySlug("nordic-curl-full").orElseThrow().getImageEnd().getId());
        Exercise pushUp = exerciseRepository.findBySlug("push-up").orElseThrow();
        Media start = pushUp.getImageStart();
        assertThat(start.getSource()).isEqualTo(MediaSource.FREE_EXERCISE_DB);
        assertThat(start.getSourceRef()).isEqualTo("Pushups/0.jpg");
        assertThat(start.getWidth()).isEqualTo(850);
        assertThat(start.getHeight()).isEqualTo(567);
        assertThat(start.getSourceUrl()).contains(MediaSeeder.FEDB_COMMIT).endsWith("exercises/Pushups/0.jpg");
        assertThat(store.file(start.getFileName())).isPresent();
        Exercise bird = exerciseRepository.findBySlug("bird-dog").orElseThrow();
        assertThat(bird.getFigureJson()).startsWith("{\"props\"");
        assertThat(bird.getImageEnd().getSource()).isEqualTo(MediaSource.OWN_FIGURE);
        assertThat(bird.getImageEnd().getContentType()).isEqualTo("image/svg+xml");
        assertThat(pushUp.getFigureJson()).isNull();

        // idempotent: nothing changes the second time
        assertThat(seeder.seed()).isZero();
        assertThat(mediaRepository.findAll()).hasSize(88);
    }

    @Test
    void bandColourChangeRendersBandFiguresOnly() {
        seeder.seed();
        List<Band> bands = equipmentService.equipment("michael").get(1).getBands();
        Band green = bands.getFirst();
        Media pullApartPhoto = exerciseRepository.findBySlug("band-pull-apart").orElseThrow().getImageStart();

        equipmentService.saveBands("michael", List.of(new BandInput(green.getId(), "#ff0000", "Grün",
                new BigDecimal("2.3"))), null);

        // green figures: overhead pulldown, face pull, external rotation, chest press
        assertThat(seeder.seed()).isEqualTo(4);
        assertThat(exerciseRepository.findBySlug("band-pull-apart").orElseThrow().getImageStart().getId())
                .isEqualTo(pullApartPhoto.getId());
    }

    @Test
    void ownPhotosStay() {
        Exercise squat = exerciseRepository.findBySlug("bodyweight-squat").orElseThrow();
        Media own = store.store(new byte[]{1, 2, 3}, "jpg", 10, 10,
                new MediaStore.Origin(MediaSource.OWN_PHOTO, null, "eigenes Werk", "michael", null));
        squat.setImageStart(own);

        seeder.seed();

        assertThat(squat.getImageStart().getId()).isEqualTo(own.getId());
        assertThat(squat.getImageEnd().getSource()).isEqualTo(MediaSource.FREE_EXERCISE_DB);
    }

    @Test
    void missingFilesAreRestored() throws Exception {
        seeder.seed();
        Media plank = exerciseRepository.findBySlug("plank").orElseThrow().getImageStart();
        Files.delete(store.file(plank.getFileName()).orElseThrow());

        seeder.seed();

        assertThat(store.file(plank.getFileName())).isPresent();
    }

    @Test
    void exerciseWithoutSourceGetsNoImages() {
        Exercise own = new Exercise();
        own.setSlug("own-exercise");
        own.setNameDe("Eigene Übung");
        own.setPattern(at.v3rtumnus.planman.fitness.engine.MovementPattern.CORE);
        own.setLoadModel(at.v3rtumnus.planman.fitness.engine.ExerciseLoadModel.BODYWEIGHT);
        own.setLaterality(at.v3rtumnus.planman.fitness.engine.Laterality.BILATERAL);
        own.setDifficulty(1);
        exerciseRepository.save(own);

        seeder.seed();

        assertThat(own.hasImages()).isFalse();
    }

    @Test
    void imageSize() {
        assertThat(MediaSeeder.photoMapping()).hasSize(24).containsEntry("plank", "Plank");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> MediaSeeder.size(new byte[]{1, 2, 3}))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

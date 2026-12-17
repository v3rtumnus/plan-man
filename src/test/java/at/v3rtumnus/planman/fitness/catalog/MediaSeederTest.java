package at.v3rtumnus.planman.fitness.catalog;

import at.v3rtumnus.planman.fitness.FitnessJpaTest;
import at.v3rtumnus.planman.fitness.catalog.entity.Exercise;
import at.v3rtumnus.planman.fitness.catalog.entity.FigureReview;
import at.v3rtumnus.planman.fitness.catalog.entity.Media;
import at.v3rtumnus.planman.fitness.catalog.entity.MediaKind;
import at.v3rtumnus.planman.fitness.catalog.entity.MediaSource;
import at.v3rtumnus.planman.fitness.catalog.repo.ExerciseRepository;
import at.v3rtumnus.planman.fitness.catalog.repo.MediaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.nio.file.Files;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@FitnessJpaTest
@Import({MediaSeeder.class, MediaStore.class})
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

    /** The seeder ran at context start (ApplicationReadyEvent), like in production. */
    @Test
    void everyExerciseGetsImagesAndA3dFigure() {
        assertThat(seeder.seed()).isZero();

        List<Exercise> all = exerciseRepository.findAllByOrderById();
        assertThat(all).allMatch(Exercise::hasImages);
        assertThat(all).allSatisfy(e -> {
            assertThat(e.getFigureStart()).as(e.getSlug()).isNotNull();
            assertThat(e.getFigureEnd()).as(e.getSlug()).isNotNull();
            assertThat(e.getFigureReview()).as(e.getSlug()).isEqualTo(FigureReview.PENDING);
            // holds are a single still
            assertThat(e.getAnimation() == null).as(e.getSlug()).isEqualTo(e.getFigureStart() == e.getFigureEnd());
        });
        long media = mediaRepository.count();

        Exercise pushUp = exerciseRepository.findBySlug("push-up").orElseThrow();
        Media start = pushUp.getImageStart();
        assertThat(start.getSource()).isEqualTo(MediaSource.FREE_EXERCISE_DB);
        assertThat(start.getSourceRef()).isEqualTo("Pushups/0.jpg");
        assertThat(start.getWidth()).isEqualTo(850);
        assertThat(start.getHeight()).isEqualTo(567);
        assertThat(start.getSourceUrl()).contains(MediaSeeder.FEDB_COMMIT).endsWith("exercises/Pushups/0.jpg");
        assertThat(store.file(start.getFileName())).isPresent();
        Media animation = pushUp.getAnimation();
        assertThat(animation.getKind()).isEqualTo(MediaKind.ANIMATION);
        assertThat(animation.getContentType()).isEqualTo("video/webm");
        assertThat(animation.getSourceRef()).isEqualTo("animations/push-up.webm");
        assertThat(animation.getLicense()).isEqualTo("CC0");
        assertThat(pushUp.getFigureStart().getWidth()).isEqualTo(720);
        assertThat(pushUp.getFigureStart().getKind()).isEqualTo(MediaKind.STILL);
        // no photo: the figure's stills are the images
        Exercise bird = exerciseRepository.findBySlug("bird-dog").orElseThrow();
        assertThat(bird.getImageStart()).isSameAs(bird.getFigureStart());
        assertThat(bird.getImageEnd()).isSameAs(bird.getFigureEnd());
        Exercise plank = exerciseRepository.findBySlug("plank").orElseThrow();
        assertThat(plank.getAnimation()).isNull();

        // idempotent: nothing changes the second time
        assertThat(seeder.seed()).isZero();
        assertThat(mediaRepository.count()).isEqualTo(media);
    }

    @Test
    void aChangedFigureNeedsANewCheck() {
        Exercise bird = exerciseRepository.findBySlug("bird-dog").orElseThrow();
        Media seeded = bird.getFigureStart();
        Media old = store.store(new byte[]{9}, "jpg", 10, 10,
                new MediaStore.Origin(MediaSource.OWN_FIGURE, "animations/bird-dog-start.jpg", "CC0", "plan-man", null));
        bird.setFigureStart(old);
        bird.setFigureReview(FigureReview.ACCEPTED);

        assertThat(seeder.seed()).isEqualTo(1);

        assertThat(bird.getFigureStart().getId()).isEqualTo(seeded.getId());
        assertThat(bird.getFigureReview()).isEqualTo(FigureReview.PENDING);
    }

    @Test
    void anOld2dFigureStaysUntilTheCheck() {
        Exercise bird = exerciseRepository.findBySlug("bird-dog").orElseThrow();
        Media svg = store.store("<svg/>".getBytes(), "svg", 300, 200,
                new MediaStore.Origin(MediaSource.OWN_FIGURE, "bird-dog/0.svg", "eigenes Werk", "plan-man", null));
        bird.setImageStart(svg);
        bird.setImageEnd(svg);

        assertThat(seeder.seed()).isZero();

        assertThat(bird.getImageStart()).isSameAs(svg);
        assertThat(bird.appStart()).isSameAs(svg);
        assertThat(bird.appAnimation()).isNull();
    }

    @Test
    void ownPhotosStay() {
        Exercise squat = exerciseRepository.findBySlug("bodyweight-squat").orElseThrow();
        Media own = store.store(new byte[]{1, 2, 3}, "jpg", 10, 10,
                new MediaStore.Origin(MediaSource.OWN_PHOTO, null, "eigenes Werk", "michael", null));
        squat.setImageStart(own);

        seeder.seed();

        assertThat(squat.getImageStart().getId()).isEqualTo(own.getId());
        assertThat(squat.appStart().getId()).isEqualTo(own.getId());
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

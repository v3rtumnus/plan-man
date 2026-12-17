package at.v3rtumnus.planman.fitness.catalog;

import at.v3rtumnus.planman.fitness.catalog.MediaStore.Origin;
import at.v3rtumnus.planman.fitness.catalog.entity.Exercise;
import at.v3rtumnus.planman.fitness.catalog.entity.FigureReview;
import at.v3rtumnus.planman.fitness.catalog.entity.Media;
import at.v3rtumnus.planman.fitness.catalog.entity.MediaSource;
import at.v3rtumnus.planman.fitness.catalog.repo.ExerciseRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.IntFunction;

/**
 * Gives every exercise its images (§ 7.1, § 7.4): the 3D figure from {@code fitness-seed/animations/} (start and end
 * still, an animation of one rep) and, where one matches, a free-exercise-db photo from {@code fitness-seed/photos/}.
 * Runs at startup; idempotent by hash, so an unchanged catalog writes nothing. A changed figure needs the user's
 * check again. Own photos are never replaced. A failure is logged and never stops the app.
 */
@Component
@Slf4j
public class MediaSeeder {

    static final String FEDB_COMMIT = "c1909770434fa72c855a81faf0b5a65d6372da56";
    private static final String SEED = "fitness-seed/";

    private final ExerciseRepository exerciseRepository;
    private final MediaStore mediaStore;
    private final TransactionTemplate tx;

    public MediaSeeder(ExerciseRepository exerciseRepository, MediaStore mediaStore,
                       PlatformTransactionManager transactionManager) {
        this.exerciseRepository = exerciseRepository;
        this.mediaStore = mediaStore;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        try {
            int changed = seed();
            log.info("Fitness media seeded: {} exercises got new images", changed);
        } catch (RuntimeException e) {
            log.error("Fitness media seeding failed", e);
        }
    }

    /** Returns the number of exercises whose images or figure changed. */
    public int seed() {
        Integer changed = tx.execute(status -> {
            Map<String, String> photos = photoMapping();
            int n = 0;
            for (Exercise exercise : exerciseRepository.findAllByOrderById()) {
                boolean figure = seedFigure(exercise);
                if (seedImages(exercise, photos) | figure) {
                    n++;
                }
            }
            return n;
        });
        return changed == null ? 0 : changed;
    }

    /** The 3D figure: {@code <slug>-start.jpg}, {@code <slug>-end.jpg} (not for holds), {@code <slug>.webm}. */
    private boolean seedFigure(Exercise exercise) {
        String base = "animations/" + exercise.getSlug();
        if (!new ClassPathResource(SEED + base + "-start.jpg").exists()) {
            return false;
        }
        Media start = figureFile(base + "-start.jpg");
        Media end = new ClassPathResource(SEED + base + "-end.jpg").exists() ? figureFile(base + "-end.jpg") : start;
        Media animation = new ClassPathResource(SEED + base + ".webm").exists() ? figureFile(base + ".webm") : null;
        if (same(start, exercise.getFigureStart()) && same(end, exercise.getFigureEnd())
                && same(animation, exercise.getAnimation())) {
            return false;
        }
        exercise.setFigureStart(start);
        exercise.setFigureEnd(end);
        exercise.setAnimation(animation);
        exercise.setFigureReview(FigureReview.PENDING);
        return true;
    }

    private Media figureFile(String ref) {
        byte[] bytes = bytes(SEED + ref);
        String ext = ref.substring(ref.lastIndexOf('.') + 1);
        int[] size = ext.equals("webm") ? new int[]{720, 480} : size(bytes);
        return mediaStore.store(bytes, ext, size[0], size[1],
                new Origin(MediaSource.OWN_FIGURE, ref, "CC0", "plan-man (MakeHuman CC0, Blender)", null));
    }

    /** Start and end image: the photo where one matches, else the 3D figure's stills when there is no image yet. */
    private boolean seedImages(Exercise exercise, Map<String, String> photos) {
        String fedb = photos.get(exercise.getSlug());
        if (fedb != null) {
            return setImages(exercise, i -> {
                String ref = fedb + "/" + i + ".jpg";
                byte[] bytes = bytes(SEED + "photos/" + ref);
                int[] size = size(bytes);
                return mediaStore.store(bytes, "jpg", size[0], size[1], new Origin(MediaSource.FREE_EXERCISE_DB, ref,
                        "Unlicense", "free-exercise-db (yuhonas)",
                        "https://github.com/yuhonas/free-exercise-db/blob/" + FEDB_COMMIT + "/exercises/" + ref));
            });
        }
        if (exercise.getImageStart() == null && exercise.getImageEnd() == null && exercise.getFigureStart() != null) {
            exercise.setImageStart(exercise.getFigureStart());
            exercise.setImageEnd(exercise.getFigureEnd());
            return true;
        }
        return false;
    }

    /** Sets start (0) and end (1) unless the current image is an own photo. */
    private static boolean setImages(Exercise exercise, IntFunction<Media> image) {
        boolean changed = false;
        if (replaceable(exercise.getImageStart())) {
            Media start = image.apply(0);
            changed = !same(start, exercise.getImageStart());
            exercise.setImageStart(start);
        }
        if (replaceable(exercise.getImageEnd())) {
            Media end = image.apply(1);
            changed |= !same(end, exercise.getImageEnd());
            exercise.setImageEnd(end);
        }
        return changed;
    }

    private static boolean replaceable(Media current) {
        return current == null || current.getSource() != MediaSource.OWN_PHOTO;
    }

    private static boolean same(Media a, Media b) {
        return a == null ? b == null : b != null && a.getId().equals(b.getId());
    }

    /** slug → free-exercise-db id. */
    public static Map<String, String> photoMapping() {
        Map<String, String> map = new LinkedHashMap<>();
        String csv = resource(SEED + "photos.csv");
        if (csv == null) {
            return map;
        }
        csv.lines().skip(1).filter(l -> !l.isBlank()).forEach(l -> {
            String[] cols = l.split(",");
            map.put(cols[0].strip(), cols[1].strip());
        });
        return map;
    }

    private static String resource(String path) {
        ClassPathResource r = new ClassPathResource(path);
        if (!r.exists()) {
            return null;
        }
        return new String(bytes(path), StandardCharsets.UTF_8);
    }

    private static byte[] bytes(String path) {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Missing seed file " + path, e);
        }
    }

    /** Width and height from the image header, without decoding it. */
    static int[] size(byte[] bytes) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw new IllegalArgumentException("Not an image");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in);
                return new int[]{reader.getWidth(0), reader.getHeight(0)};
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

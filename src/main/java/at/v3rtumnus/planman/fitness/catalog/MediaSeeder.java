package at.v3rtumnus.planman.fitness.catalog;

import at.v3rtumnus.planman.fitness.catalog.MediaStore.Origin;
import at.v3rtumnus.planman.fitness.catalog.entity.Exercise;
import at.v3rtumnus.planman.fitness.catalog.entity.Media;
import at.v3rtumnus.planman.fitness.catalog.entity.MediaSource;
import at.v3rtumnus.planman.fitness.catalog.figure.FigureRenderer;
import at.v3rtumnus.planman.fitness.catalog.repo.ExerciseRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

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
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

/**
 * Gives every exercise its start and end image (§ 7.1): a free-exercise-db photo committed in
 * {@code fitness-seed/photos/} or an own figure rendered from {@code figure_json} (seeded from
 * {@code fitness-seed/figures/}). Runs at startup and after band changes; idempotent by hash, so an unchanged
 * catalog writes nothing. Own photos are never replaced. A failure is logged and never stops the app.
 */
@Component
@Slf4j
public class MediaSeeder {

    static final String FEDB_COMMIT = "c1909770434fa72c855a81faf0b5a65d6372da56";
    private static final String SEED = "fitness-seed/";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ExerciseRepository exerciseRepository;
    private final MediaStore mediaStore;
    private final EquipmentService equipmentService;
    private final TransactionTemplate tx;
    private final TransactionTemplate newTx;

    public MediaSeeder(ExerciseRepository exerciseRepository, MediaStore mediaStore,
                       EquipmentService equipmentService, PlatformTransactionManager transactionManager) {
        this.exerciseRepository = exerciseRepository;
        this.mediaStore = mediaStore;
        this.equipmentService = equipmentService;
        this.tx = new TransactionTemplate(transactionManager);
        // after the band settings were committed, writing needs a transaction of its own
        this.newTx = new TransactionTemplate(transactionManager);
        this.newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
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

    @TransactionalEventListener
    public void onBandsChanged(BandsChanged event) {
        try {
            newTx.executeWithoutResult(status -> seed());
        } catch (RuntimeException e) {
            log.error("Re-rendering fitness figures failed", e);
        }
    }

    /** Returns the number of exercises whose images changed. */
    public int seed() {
        Integer changed = tx.execute(status -> {
            Map<String, String> photos = photoMapping();
            IntFunction<String> colours = equipmentService.figureColours();
            int n = 0;
            for (Exercise exercise : exerciseRepository.findAllByOrderById()) {
                if (seed(exercise, photos, colours)) {
                    n++;
                }
            }
            return n;
        });
        return changed == null ? 0 : changed;
    }

    private boolean seed(Exercise exercise, Map<String, String> photos, IntFunction<String> colours) {
        if (exercise.getFigureJson() == null && !photos.containsKey(exercise.getSlug())) {
            String figure = resource(SEED + "figures/" + exercise.getSlug() + ".json");
            if (figure != null) {
                exercise.setFigureJson(figure);
            }
        }
        if (exercise.getFigureJson() != null) {
            List<String> svgs = FigureRenderer.renderAll(JSON.readTree(exercise.getFigureJson()), colours);
            return setImages(exercise, i -> mediaStore.store(svgs.get(i).getBytes(StandardCharsets.UTF_8), "svg",
                    300, 200, new Origin(MediaSource.OWN_FIGURE, exercise.getSlug() + "/" + i + ".svg",
                            "eigenes Werk", "plan-man", null)));
        }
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
        return b != null && a.getId().equals(b.getId());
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

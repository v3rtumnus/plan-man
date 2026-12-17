package at.v3rtumnus.planman.fitness.catalog;

import at.v3rtumnus.planman.fitness.catalog.entity.Media;
import at.v3rtumnus.planman.fitness.catalog.entity.MediaKind;
import at.v3rtumnus.planman.fitness.catalog.entity.MediaSource;
import at.v3rtumnus.planman.fitness.catalog.repo.MediaRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Exercise images and animations on the media volume, content-addressed: the file is {@code <sha256>.<ext>}, its metadata a
 * {@code fitness_media} row. Storing the same bytes twice returns the existing row and rewrites a missing file.
 */
@Service
public class MediaStore {

    private static final Pattern FILE_NAME = Pattern.compile("^[a-f0-9]{64}\\.(jpg|webp|png|svg|webm)$");
    private static final Map<String, String> CONTENT_TYPES = Map.of("jpg", "image/jpeg", "webp", "image/webp",
            "png", "image/png", "svg", "image/svg+xml", "webm", "video/webm");

    /** Who made it, for the sources page. */
    public record Origin(MediaSource source, String sourceRef, String license, String author, String sourceUrl) {
    }

    private final MediaRepository mediaRepository;
    private final Path dir;

    public MediaStore(MediaRepository mediaRepository,
                      @Value("${planman.fitness.media-dir:/data/fitness-media}") String dir) {
        this.mediaRepository = mediaRepository;
        this.dir = Path.of(dir);
    }

    /** Stores the bytes unless an image with the same hash exists; the file is (re)written if missing. */
    public Media store(byte[] bytes, String ext, Integer width, Integer height, Origin origin) {
        String type = CONTENT_TYPES.get(ext);
        if (type == null) {
            throw new IllegalArgumentException("Unsupported media type: " + ext);
        }
        String sha = sha256(bytes);
        String fileName = sha + "." + ext;
        writeIfMissing(fileName, bytes);
        return mediaRepository.findBySha256(sha).orElseGet(() -> {
            Media media = new Media();
            media.setId(UUID.randomUUID().toString());
            media.setSha256(sha);
            media.setContentType(type);
            media.setKind(type.startsWith("video/") ? MediaKind.ANIMATION : MediaKind.STILL);
            media.setWidth(width);
            media.setHeight(height);
            media.setFileName(fileName);
            media.setSource(origin.source());
            media.setSourceRef(origin.sourceRef());
            media.setLicense(origin.license());
            media.setAuthor(origin.author());
            media.setSourceUrl(origin.sourceUrl());
            media.setCreatedAt(LocalDateTime.now());
            return mediaRepository.save(media);
        });
    }

    /** The file for a served name, if the name is valid and the file exists. */
    public Optional<Path> file(String fileName) {
        if (fileName == null || !FILE_NAME.matcher(fileName).matches()) {
            return Optional.empty();
        }
        Path file = dir.resolve(fileName);
        return Files.isRegularFile(file) ? Optional.of(file) : Optional.empty();
    }

    public static String contentType(String fileName) {
        return CONTENT_TYPES.getOrDefault(fileName.substring(fileName.lastIndexOf('.') + 1),
                "application/octet-stream");
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private void writeIfMissing(String fileName, byte[] bytes) {
        Path file = dir.resolve(fileName);
        if (Files.isRegularFile(file)) {
            return;
        }
        try {
            Files.createDirectories(dir);
            Path tmp = Files.createTempFile(dir, ".upload-", ".tmp");
            Files.write(tmp, bytes);
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write " + file, e);
        }
    }
}

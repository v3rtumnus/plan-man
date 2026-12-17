package at.v3rtumnus.planman.fitness.catalog;

import at.v3rtumnus.planman.fitness.catalog.MediaStore.Origin;
import at.v3rtumnus.planman.fitness.catalog.entity.Media;
import at.v3rtumnus.planman.fitness.catalog.entity.MediaKind;
import at.v3rtumnus.planman.fitness.catalog.entity.MediaSource;
import at.v3rtumnus.planman.fitness.catalog.repo.MediaRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MediaStoreTest {

    private static final Origin FIGURE = new Origin(MediaSource.OWN_FIGURE, "x/0.svg", "eigenes Werk", "plan-man", null);

    @TempDir
    Path dir;

    private final MediaRepository repository = mock(MediaRepository.class);

    @Test
    void storesOnceByHash() throws Exception {
        MediaStore store = new MediaStore(repository, dir.resolve("media").toString());
        when(repository.findBySha256(any())).thenReturn(Optional.empty());
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Media media = store.store("<svg/>".getBytes(), "svg", 300, 200, FIGURE);

        String sha = MediaStore.sha256("<svg/>".getBytes());
        assertThat(media.getFileName()).isEqualTo(sha + ".svg");
        assertThat(media.getContentType()).isEqualTo("image/svg+xml");
        assertThat(media.getKind()).isEqualTo(MediaKind.STILL);
        assertThat(media.url()).isEqualTo("/media/fitness/" + sha + ".svg");
        assertThat(Files.readString(dir.resolve("media").resolve(sha + ".svg"))).isEqualTo("<svg/>");

        when(repository.findBySha256(sha)).thenReturn(Optional.of(media));
        assertThat(store.store("<svg/>".getBytes(), "svg", 300, 200, FIGURE)).isSameAs(media);
        verify(repository).save(any());
    }

    @Test
    void animationsAreVideos() {
        MediaStore store = new MediaStore(repository, dir.resolve("media").toString());
        when(repository.findBySha256(any())).thenReturn(Optional.empty());
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Media media = store.store(new byte[]{0x1a, 0x45}, "webm", 720, 480, FIGURE);

        assertThat(media.getContentType()).isEqualTo("video/webm");
        assertThat(media.getKind()).isEqualTo(MediaKind.ANIMATION);
        assertThat(store.file(media.getFileName())).isPresent();
        assertThat(MediaStore.contentType(media.getFileName())).isEqualTo("video/webm");
    }

    @Test
    void servesOnlyValidExistingNames() throws Exception {
        MediaStore store = new MediaStore(repository, dir.toString());
        String name = "a".repeat(64) + ".jpg";
        Files.writeString(dir.resolve(name), "x");

        assertThat(store.file(name)).contains(dir.resolve(name));
        assertThat(store.file("b".repeat(64) + ".jpg")).isEmpty();
        assertThat(store.file("../etc/passwd")).isEmpty();
        assertThat(store.file(null)).isEmpty();
        assertThat(MediaStore.contentType(name)).isEqualTo("image/jpeg");
        assertThat(MediaStore.contentType("x.gif")).isEqualTo("application/octet-stream");
    }

    @Test
    void rejectsUnknownTypesAndUnwritableDirs() throws Exception {
        assertThatThrownBy(() -> new MediaStore(repository, dir.toString()).store(new byte[1], "gif", 1, 1, FIGURE))
                .isInstanceOf(IllegalArgumentException.class);
        Path file = Files.writeString(dir.resolve("not-a-dir"), "x");
        assertThatThrownBy(() -> new MediaStore(repository, file.toString()).store(new byte[1], "png", 1, 1, FIGURE))
                .isInstanceOf(java.io.UncheckedIOException.class);
        verify(repository, never()).save(any());
    }
}

package at.v3rtumnus.planman.fitness.api;

import at.v3rtumnus.planman.fitness.catalog.MediaStore;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/**
 * Exercise images, content-addressed ({@code <sha256>.<ext>}), so cached forever. Not authenticated
 * (public-domain photos, own figures; LAN/VPN only via Traefik's internal-only), see openapi.yaml.
 */
@RestController
@RequiredArgsConstructor
public class FitnessMediaController {

    /** SVGs are our own output, but still: no scripts, no external loads. */
    static final String SVG_CSP = "default-src 'none'; style-src 'unsafe-inline'; sandbox";

    private final MediaStore mediaStore;

    @GetMapping("/media/fitness/{fileName:.+}")
    public ResponseEntity<Resource> media(@PathVariable("fileName") String fileName) {
        return mediaStore.file(fileName).<ResponseEntity<Resource>>map(file -> {
            ResponseEntity.BodyBuilder ok = ResponseEntity.ok()
                    .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                    .contentType(MediaType.parseMediaType(MediaStore.contentType(fileName)))
                    .header("X-Content-Type-Options", "nosniff");
            if (fileName.endsWith(".svg")) {
                ok.header("Content-Security-Policy", SVG_CSP);
            }
            return ok.body(new FileSystemResource(file));
        }).orElseGet(() -> ResponseEntity.notFound().build());
    }
}

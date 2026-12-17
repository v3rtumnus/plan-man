package at.v3rtumnus.planman.fitness.api;

import at.v3rtumnus.planman.fitness.catalog.MediaStore;
import at.v3rtumnus.planman.service.PlanManUserDetailsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.cache.CacheManager;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(FitnessMediaController.class)
@WithMockUser
class FitnessMediaControllerTest {

    private static final String SVG = "a".repeat(64) + ".svg";
    private static final String JPG = "b".repeat(64) + ".jpg";

    @TempDir
    Path dir;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MediaStore mediaStore;
    @MockitoBean
    private PlanManUserDetailsService userDetailsService;
    @MockitoBean
    private DataSource dataSource;
    @MockitoBean
    private CacheManager cacheManager;

    @Test
    void svgIsCachedAndSandboxed() throws Exception {
        Path file = Files.writeString(dir.resolve(SVG), "<svg/>");
        when(mediaStore.file(SVG)).thenReturn(Optional.of(file));

        mockMvc.perform(get("/media/fitness/" + SVG))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/svg+xml"))
                .andExpect(content().string("<svg/>"))
                .andExpect(header().string("Cache-Control", "max-age=31536000, public, immutable"))
                .andExpect(header().string("Content-Security-Policy", FitnessMediaController.SVG_CSP))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test
    void photo() throws Exception {
        Path file = Files.write(dir.resolve(JPG), new byte[]{1, 2});
        when(mediaStore.file(JPG)).thenReturn(Optional.of(file));

        mockMvc.perform(get("/media/fitness/" + JPG))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"))
                .andExpect(header().doesNotExist("Content-Security-Policy"));
    }

    /** Browsers fetch videos in ranges (Safari needs 206). */
    @Test
    void animationSupportsRanges() throws Exception {
        String webm = "c".repeat(64) + ".webm";
        Path file = Files.write(dir.resolve(webm), new byte[]{1, 2, 3, 4, 5});
        when(mediaStore.file(webm)).thenReturn(Optional.of(file));

        mockMvc.perform(get("/media/fitness/" + webm))
                .andExpect(status().isOk())
                .andExpect(content().contentType("video/webm"));
        mockMvc.perform(get("/media/fitness/" + webm).header("Range", "bytes=1-2"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string("Content-Range", "bytes 1-2/5"))
                .andExpect(content().bytes(new byte[]{2, 3}));
    }

    @Test
    void unknown() throws Exception {
        when(mediaStore.file("nope.jpg")).thenReturn(Optional.empty());

        mockMvc.perform(get("/media/fitness/nope.jpg")).andExpect(status().isNotFound());
    }
}

package at.v3rtumnus.planman.fitness.device;

import at.v3rtumnus.planman.fitness.FitnessJpaTest;
import at.v3rtumnus.planman.fitness.FitnessProblem;
import at.v3rtumnus.planman.fitness.device.entity.Device;
import at.v3rtumnus.planman.fitness.device.repo.DeviceRepository;
import at.v3rtumnus.planman.fitness.device.repo.PairingCodeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@FitnessJpaTest
class DeviceServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Vienna");
    private static final LocalDateTime NOW = LocalDateTime.of(2027, 3, 1, 18, 0);

    @MockitoBean
    private CacheManager cacheManager;
    @Autowired
    private DeviceRepository deviceRepository;
    @Autowired
    private PairingCodeRepository codeRepository;

    private Instant instant;

    @BeforeEach
    void setUp() {
        instant = NOW.atZone(ZONE).toInstant();
        SecurityContextHolder.clearContext();
    }

    private DeviceService service() {
        return new DeviceService(deviceRepository, codeRepository, Clock.fixed(instant, ZONE));
    }

    private void later(long minutes) {
        instant = instant.plusSeconds(minutes * 60);
    }

    @Test
    void pairOnceWithAFreshCode() {
        DeviceService.NewCode code = service().newCode("michael");
        assertThat(code.code()).matches("^[A-Z0-9]{8}$").doesNotContain("0", "O", "1", "I");
        assertThat(code.expiresAt()).isEqualTo(NOW.plusMinutes(10));
        assertThat(codeRepository.findAll()).singleElement()
                .satisfies(c -> assertThat(c.getCodeSha256()).isEqualTo(DeviceService.sha256(code.code()))
                        .isNotEqualTo(code.code()));

        DeviceService.Paired paired = service().pair(code.code(), "  Pixel 8  ", "1.0.0");
        assertThat(paired.token()).matches("^[A-Za-z0-9_-]{43}$");
        Device device = paired.device();
        assertThat(device.getUserProfileId()).isEqualTo("michael");
        assertThat(device.getName()).isEqualTo("Pixel 8");
        assertThat(device.getTokenSha256()).isEqualTo(DeviceService.sha256(paired.token()));
        assertThat(device.getLastAppVersion()).isEqualTo("1.0.0");

        assertThatThrownBy(() -> service().pair(code.code(), "Pixel 9", "1.0.0"))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(410));
        assertThatThrownBy(() -> service().pair("ZZZZZZZZ", "Pixel 9", "1.0.0"))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(400));
    }

    @Test
    void expiredCode() {
        DeviceService.NewCode code = service().newCode("michael");
        later(10);
        assertThatThrownBy(() -> service().pair(code.code(), "Pixel 8", "1.0.0"))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(410));
    }

    @Test
    void longOrBlankNames() {
        Device longName = service().pair(service().newCode("michael").code(), "x".repeat(80), null).device();
        assertThat(longName.getName()).hasSize(60);
        Device blank = service().pair(service().newCode("michael").code(), " ", null).device();
        assertThat(blank.getName()).isEqualTo("Gerät");
    }

    @Test
    void authenticateRecordsLastSeenHourlyAndRevocationIsImmediate() {
        DeviceService.Paired paired = service().pair(service().newCode("michael").code(), "Pixel 8", "1.0.0");
        assertThat(service().authenticate(null, null)).isEmpty();
        assertThat(service().authenticate("wrong", "1.0.0")).isEmpty();

        later(30);
        assertThat(service().authenticate(paired.token(), "1.0.0")).isPresent();
        assertThat(deviceRepository.findById(paired.device().getId()).orElseThrow().getLastSeenAt()).isEqualTo(NOW);
        later(31);
        service().authenticate(paired.token(), "1.0.0");
        assertThat(deviceRepository.findById(paired.device().getId()).orElseThrow().getLastSeenAt())
                .isEqualTo(NOW.plusMinutes(61));
        later(1);
        service().authenticate(paired.token(), "1.1.0");
        Device seen = deviceRepository.findById(paired.device().getId()).orElseThrow();
        assertThat(seen.getLastAppVersion()).isEqualTo("1.1.0");
        assertThat(seen.getLastSeenAt()).isEqualTo(NOW.plusMinutes(62));

        assertThatThrownBy(() -> service().revoke("other", paired.device().getId()))
                .isInstanceOf(IllegalArgumentException.class);
        service().revoke("michael", paired.device().getId());
        service().revoke("michael", paired.device().getId());
        assertThat(service().authenticate(paired.token(), "1.1.0")).isEmpty();
        assertThat(service().devices("michael")).singleElement()
                .satisfies(d -> assertThat(d.getRevokedAt()).isNotNull());
        assertThat(service().device(paired.device().getId())).isPresent();
    }

    @Test
    void filterAuthenticatesBearerTokens() throws Exception {
        DeviceService.Paired paired = service().pair(service().newCode("michael").code(), "Pixel 8", "1.0.0");
        DeviceTokenFilter filter = new DeviceTokenFilter(service());

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/fitness/me");
        request.addHeader("Authorization", "bearer " + paired.token());
        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
        DeviceAuthentication auth = (DeviceAuthentication) SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth.getName()).isEqualTo("michael");
        assertThat(auth.getPrincipal()).isEqualTo("michael");
        assertThat(auth.getCredentials()).isEqualTo("");
        assertThat(auth.deviceId()).isEqualTo(paired.device().getId());
        assertThat(auth.getAuthorities()).extracting(Object::toString).containsExactly("ROLE_FITNESS_DEVICE");

        SecurityContextHolder.clearContext();
        MockHttpServletRequest basic = new MockHttpServletRequest("GET", "/api/fitness/me");
        basic.addHeader("Authorization", "Basic abc");
        filter.doFilter(basic, new MockHttpServletResponse(), new MockFilterChain());
        filter.doFilter(new MockHttpServletRequest("GET", "/api/fitness/me"), new MockHttpServletResponse(),
                new MockFilterChain());
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void problemBody() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        FitnessSecurityConfig.problem(response, 401, "Unauthorized", "Bitte neu koppeln.");
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).isEqualTo(
                "{\"type\":\"about:blank\",\"title\":\"Unauthorized\",\"status\":401,\"detail\":\"Bitte neu koppeln.\"}");
    }
}

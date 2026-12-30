package at.v3rtumnus.planman.fitness.api;

import at.v3rtumnus.planman.fitness.FitnessProblem;
import at.v3rtumnus.planman.fitness.api.dto.Dto;
import at.v3rtumnus.planman.fitness.device.DeviceService;
import at.v3rtumnus.planman.fitness.device.FitnessSecurityConfig;
import at.v3rtumnus.planman.fitness.device.entity.Device;
import at.v3rtumnus.planman.service.PlanManUserDetailsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.cache.CacheManager;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Web layer of the fitness API: device-token chain, version check, status codes and the contract. */
@WebMvcTest(FitnessApiController.class)
@Import({FitnessSecurityConfig.class, FitnessApiConfig.class, FitnessProblemHandler.class,
        FitnessApiControllerTest.WebSecurity.class})
class FitnessApiControllerTest {

    /** The web slices of this project run without Spring Security; this test needs the real chain. */
    @TestConfiguration
    @EnableWebSecurity
    static class WebSecurity {
    }

    static final String TOKEN = "device-token";
    static final String VERSION = "1.0.0";
    static final String LOG_ID = "0193a5b2-7c3d-7e4f-8a9b-0c1d2e3f4a5b";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;
    @Autowired
    @Qualifier("fitnessApiFilterChain")
    private SecurityFilterChain fitnessChain;

    @MockitoBean
    private FitnessAppService service;
    @MockitoBean
    private DeviceService deviceService;
    @MockitoBean
    private PlanManUserDetailsService userDetailsService;
    @MockitoBean
    private DataSource dataSource;
    @MockitoBean
    private CacheManager cacheManager;

    @BeforeEach
    void setUp() {
        Device device = new Device();
        device.setId(7L);
        device.setUserProfileId("michael");
        device.setName("Pixel 8");
        when(deviceService.authenticate(eq(TOKEN), any())).thenReturn(Optional.of(device));
        when(deviceService.authenticate(eq("revoked"), any())).thenReturn(Optional.empty());
    }

    private static MockHttpServletRequestBuilder app(MockHttpServletRequestBuilder request) {
        return request.header("Authorization", "Bearer " + TOKEN).header(AppVersionInterceptor.HEADER, VERSION);
    }

    // --- security

    @Test
    void withoutTokenUnauthorized() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/fitness/me").header(AppVersionInterceptor.HEADER, VERSION))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)).andReturn();
        OpenApiContract.assertResponse("/api/fitness/me", "get", 401, body(result));
    }

    @Test
    void revokedTokenUnauthorized() throws Exception {
        mockMvc.perform(get("/api/fitness/me").header("Authorization", "Bearer revoked")
                .header(AppVersionInterceptor.HEADER, VERSION)).andExpect(status().isUnauthorized());
    }

    @Test
    void aPlanManLoginDoesNotOpenTheApi() throws Exception {
        mockMvc.perform(get("/api/fitness/me").with(user("michael")).header(AppVersionInterceptor.HEADER, VERSION))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void theTokenOpensNothingElse() {
        MockHttpServletRequest api = new MockHttpServletRequest("GET", "/api/fitness/me");
        api.setServletPath("/api/fitness/me");
        MockHttpServletRequest page = new MockHttpServletRequest("GET", "/training/settings");
        page.setServletPath("/training/settings");
        assertThat(fitnessChain.matches(api)).isTrue();
        assertThat(fitnessChain.matches(page)).isFalse();
    }

    @Test
    void versionHeaderRequiredAndChecked() throws Exception {
        mockMvc.perform(get("/api/fitness/me").header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        MvcResult old = mockMvc.perform(get("/api/fitness/me").header("Authorization", "Bearer " + TOKEN)
                        .header(AppVersionInterceptor.HEADER, "0.9.3"))
                .andExpect(status().is(426)).andReturn();
        OpenApiContract.assertResponse("/api/fitness/me", "get", 426, body(old));
    }

    // --- pairing

    @Test
    void pairingNeedsNoToken() throws Exception {
        when(service.pair(any(), eq(VERSION))).thenReturn(new Dto.PairResponse(7, "abc", "michael"));
        MvcResult result = mockMvc.perform(post("/api/fitness/devices/pair")
                        .header(AppVersionInterceptor.HEADER, VERSION).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pairingCode\":\"K7F29QXM\",\"deviceName\":\"Pixel 8\"}"))
                .andExpect(status().isCreated()).andReturn();
        OpenApiContract.assertResponse("/api/fitness/devices/pair", "post", 201, body(result));
    }

    @Test
    void pairingProblems() throws Exception {
        MvcResult invalid = mockMvc.perform(post("/api/fitness/devices/pair")
                        .header(AppVersionInterceptor.HEADER, VERSION).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pairingCode\":\"k7f2\",\"deviceName\":\"Pixel 8\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)).andReturn();
        OpenApiContract.assertResponse("/api/fitness/devices/pair", "post", 400, body(invalid));
        assertThat(body(invalid)).contains("\"field\":\"pairingCode\"");

        when(service.pair(any(), any())).thenThrow(FitnessProblem.gone("Der Code ist abgelaufen."));
        MvcResult gone = mockMvc.perform(post("/api/fitness/devices/pair")
                        .header(AppVersionInterceptor.HEADER, VERSION).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pairingCode\":\"K7F29QXM\",\"deviceName\":\"Pixel 8\"}"))
                .andExpect(status().isGone()).andReturn();
        OpenApiContract.assertResponse("/api/fitness/devices/pair", "post", 410, body(gone));
        assertThat(body(gone)).contains("Der Code ist abgelaufen.");

        mockMvc.perform(post("/api/fitness/devices/pair").header(AppVersionInterceptor.HEADER, VERSION)
                        .contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest());
    }

    // --- operations

    @Test
    void me() throws Exception {
        when(service.me("michael", 7L)).thenReturn(new Dto.Me(new Dto.MeUser("michael", true),
                new Dto.MeSettings(3, 2, 30, false), new Dto.MeApp(VERSION, 15, List.of("SHOULDER")),
                new Dto.MeDevice(7, "Pixel 8")));
        MvcResult result = mockMvc.perform(app(get("/api/fitness/me"))).andExpect(status().isOk()).andReturn();
        OpenApiContract.assertResponse("/api/fitness/me", "get", 200, body(result));
    }

    @Test
    void nextSessionOrNoContent() throws Exception {
        when(service.next("michael")).thenReturn(Optional.of(session()));
        MvcResult result = mockMvc.perform(app(get("/api/fitness/sessions/next"))).andExpect(status().isOk())
                .andReturn();
        OpenApiContract.assertResponse("/api/fitness/sessions/next", "get", 200, body(result));

        when(service.next("michael")).thenReturn(Optional.empty());
        mockMvc.perform(app(get("/api/fitness/sessions/next"))).andExpect(status().isNoContent());
    }

    @Test
    void upcomingCountIsChecked() throws Exception {
        when(service.upcoming("michael", 3)).thenReturn(new Dto.Upcoming(OffsetDateTime.now(), List.of(session())));
        MvcResult result = mockMvc.perform(app(get("/api/fitness/sessions/upcoming"))).andExpect(status().isOk())
                .andReturn();
        OpenApiContract.assertResponse("/api/fitness/sessions/upcoming", "get", 200, body(result));
        mockMvc.perform(app(get("/api/fitness/sessions/upcoming?count=9"))).andExpect(status().isBadRequest());
        mockMvc.perform(app(get("/api/fitness/sessions/upcoming?count=x"))).andExpect(status().isBadRequest());
    }

    @Test
    void sessionStartSkipReschedule() throws Exception {
        when(service.session("michael", 5L)).thenReturn(session());
        mockMvc.perform(app(get("/api/fitness/sessions/5"))).andExpect(status().isOk());
        when(service.session("michael", 6L)).thenThrow(FitnessProblem.notFound("Diese Einheit gibt es nicht."));
        MvcResult missing = mockMvc.perform(app(get("/api/fitness/sessions/6"))).andExpect(status().isNotFound())
                .andReturn();
        OpenApiContract.assertResponse("/api/fitness/sessions/{sessionId}", "get", 404, body(missing));

        when(service.start(eq("michael"), eq(5L), any())).thenReturn(session());
        mockMvc.perform(app(post("/api/fitness/sessions/5/start")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startedAt\":\"2027-03-03T18:04:11+01:00\",\"clientLogId\":\"" + LOG_ID + "\"}"))
                .andExpect(status().isOk());
        when(service.start(eq("michael"), eq(6L), any())).thenThrow(FitnessProblem.conflict("schon abgeschlossen"));
        mockMvc.perform(app(post("/api/fitness/sessions/6/start")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startedAt\":\"2027-03-03T18:04:11+01:00\",\"clientLogId\":\"" + LOG_ID + "\"}"))
                .andExpect(status().isConflict());

        when(service.skip(eq("michael"), eq(5L), any())).thenReturn(session());
        mockMvc.perform(app(post("/api/fitness/sessions/5/skip")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientRequestId\":\"" + LOG_ID + "\",\"reason\":\"NO_TIME\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(app(post("/api/fitness/sessions/5/skip")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientRequestId\":\"" + LOG_ID + "\",\"reason\":\"BORED\"}"))
                .andExpect(status().isBadRequest());

        when(service.reschedule(eq("michael"), eq(5L), any())).thenReturn(week());
        MvcResult moved = mockMvc.perform(app(post("/api/fitness/sessions/5/reschedule"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientRequestId\":\"" + LOG_ID + "\",\"date\":\"2027-03-05\"}"))
                .andExpect(status().isOk()).andReturn();
        OpenApiContract.assertResponse("/api/fitness/sessions/{sessionId}/reschedule", "post", 200, body(moved));
        when(service.reschedule(eq("michael"), eq(6L), any()))
                .thenThrow(FitnessProblem.unprocessable("Nach der letzten Einheit braucht es einen Ruhetag."));
        MvcResult refused = mockMvc.perform(app(post("/api/fitness/sessions/6/reschedule"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientRequestId\":\"" + LOG_ID + "\",\"date\":\"2027-03-05\"}"))
                .andExpect(status().is(422)).andReturn();
        OpenApiContract.assertResponse("/api/fitness/sessions/{sessionId}/reschedule", "post", 422, body(refused));
    }

    @Test
    void logCreatedOrDuplicate() throws Exception {
        Dto.LogResult result = new Dto.LogResult(11, false, List.of(), null, List.of("Goblet Squat: 10 Wdh."),
                new Dto.Next(6, "Plan B · Ganzkörper", LocalDate.of(2027, 3, 5)),
                List.of(new Dto.NextStep("floor-press", "Floor Press", "2 × 11,5 kg", "Wdh.",
                        List.of(new Dto.Pip(8, "done"), new Dto.Pip(9, "next"), new Dto.Pip(10, "open")), "2 × 13,5 kg",
                        2, 2, "noch 2 erfolgreiche Einheiten bis 2 × 13,5 kg")),
                new Dto.Level(31, 1));
        when(service.log(eq("michael"), eq(7L), eq(5L), any()))
                .thenReturn(new FitnessAppService.Logged(result, true))
                .thenReturn(new FitnessAppService.Logged(result.asDuplicate(), false));
        String log = logBody();
        OpenApiContract.assertRequest("/api/fitness/sessions/{sessionId}/log", "post", log);
        MvcResult created = mockMvc.perform(app(post("/api/fitness/sessions/5/log"))
                .contentType(MediaType.APPLICATION_JSON).content(log)).andExpect(status().isCreated()).andReturn();
        OpenApiContract.assertResponse("/api/fitness/sessions/{sessionId}/log", "post", 201, body(created));
        MvcResult again = mockMvc.perform(app(post("/api/fitness/sessions/5/log"))
                .contentType(MediaType.APPLICATION_JSON).content(log)).andExpect(status().isOk()).andReturn();
        OpenApiContract.assertResponse("/api/fitness/sessions/{sessionId}/log", "post", 200, body(again));
        assertThat(body(again)).isEqualTo(body(created).replace("\"duplicate\":false", "\"duplicate\":true"));
    }

    @Test
    void concurrentDuplicateLogs() throws Exception {
        Dto.LogResult stored = new Dto.LogResult(11, true, List.of(), null, List.of(), null, null, null);
        when(service.log(any(), any(), anyLong(), any())).thenThrow(new DataIntegrityViolationException("dup"));
        when(service.duplicate("michael", 5L, LOG_ID))
                .thenReturn(Optional.of(new FitnessAppService.Logged(stored, false)));
        mockMvc.perform(app(post("/api/fitness/sessions/5/log")).contentType(MediaType.APPLICATION_JSON)
                .content(logBody())).andExpect(status().isOk());
        when(service.duplicate("michael", 6L, LOG_ID)).thenReturn(Optional.empty());
        MvcResult conflict = mockMvc.perform(app(post("/api/fitness/sessions/6/log"))
                        .contentType(MediaType.APPLICATION_JSON).content(logBody()))
                .andExpect(status().isConflict()).andReturn();
        OpenApiContract.assertResponse("/api/fitness/sessions/{sessionId}/log", "post", 409, body(conflict));
    }

    @Test
    void invalidLogs() throws Exception {
        MvcResult bad = mockMvc.perform(app(post("/api/fitness/sessions/5/log"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(logBody().replace("\"effort\":7", "\"effort\":11")))
                .andExpect(status().isBadRequest()).andReturn();
        OpenApiContract.assertResponse("/api/fitness/sessions/{sessionId}/log", "post", 400, body(bad));
        mockMvc.perform(app(post("/api/fitness/sessions/5/log")).contentType(MediaType.APPLICATION_JSON)
                        .content(logBody().replace(LOG_ID, "not-a-uuid")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(app(post("/api/fitness/sessions/x/log")).contentType(MediaType.APPLICATION_JSON)
                .content(logBody())).andExpect(status().isBadRequest());
    }

    @Test
    void weekFootballPainFlagsSources() throws Exception {
        when(service.week("michael", null)).thenReturn(week());
        when(service.week("michael", LocalDate.of(2027, 3, 3))).thenReturn(week());
        MvcResult w = mockMvc.perform(app(get("/api/fitness/week"))).andExpect(status().isOk()).andReturn();
        OpenApiContract.assertResponse("/api/fitness/week", "get", 200, body(w));
        mockMvc.perform(app(get("/api/fitness/week?date=2027-03-03"))).andExpect(status().isOk());

        when(service.football(eq("michael"), eq("2027-W09"), any())).thenReturn(week());
        mockMvc.perform(app(put("/api/fitness/weeks/2027-W09/football")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"planned\":false}")).andExpect(status().isOk());
        mockMvc.perform(app(put("/api/fitness/weeks/2027-W09/football")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"planned\":true,\"weekday\":\"MONDAY\"}")).andExpect(status().isBadRequest());

        when(service.openPainFlags("michael")).thenReturn(List.of(new Dto.OpenPainFlag(3, "SHOULDER", "RIGHT", 1,
                LocalDate.of(2027, 3, 1), "Schulter rechts")));
        MvcResult flags = mockMvc.perform(app(get("/api/fitness/pain-flags/open"))).andExpect(status().isOk())
                .andReturn();
        OpenApiContract.assertResponse("/api/fitness/pain-flags/open", "get", 200, body(flags));

        when(service.sources("michael")).thenReturn(List.of(new Dto.MediaSource("/media/fitness/a.svg",
                "Goblet Squat", "OWN_FIGURE", "goblet-squat/0.svg", "eigenes Werk", null, null)));
        MvcResult sources = mockMvc.perform(app(get("/api/fitness/sources"))).andExpect(status().isOk()).andReturn();
        OpenApiContract.assertResponse("/api/fitness/sources", "get", 200, body(sources));
        verify(service).sources("michael");
    }

    /** Every operation of openapi.yaml under /api/fitness has a handler here. */
    @Test
    void everyOperationIsMapped() throws Exception {
        List<String> missing = new ArrayList<>();
        List<String> operations = new ArrayList<>();
        for (Map.Entry<String, JsonNode> path : OpenApiContract.SPEC.get("paths").properties()) {
            if (!path.getKey().startsWith("/api/fitness/")) {
                continue;
            }
            String uri = path.getKey().replace("{sessionId}", "1").replace("{isoWeek}", "2027-W09");
            for (String method : path.getValue().propertyNames()) {
                MockHttpServletRequest request = new MockHttpServletRequest(method.toUpperCase(), uri);
                HandlerExecutionChain handler = handlerMapping.getHandler(request);
                operations.add(method + " " + path.getKey());
                if (handler == null) {
                    missing.add(method + " " + path.getKey());
                }
            }
        }
        assertThat(operations).hasSize(13);
        assertThat(missing).isEmpty();
    }

    // --- data

    static Dto.Session session() {
        Dto.PlannedExercise squat = new Dto.PlannedExercise(31, "goblet-squat", "A1", "Goblet Squat", "KNEE",
                "BILATERAL", List.of(new Dto.Image("/media/fitness/a.svg", "START", null)),
                List.of("Brust bleibt oben"), null, "NORMAL", null,
                new Dto.DumbbellLoad("DUMBBELL", new BigDecimal("16"), 1, "16 kg"),
                new Dto.LoadOptions(List.of(new BigDecimal("13.5"), new BigDecimal("16")), null, null),
                List.of(new Dto.PlannedSet(1, 10, 8, 12, null, 2, null)), null);
        Dto.PlannedExercise row = new Dto.PlannedExercise(32, "band-row", "A2", "Rudern mit Band", "H_PULL",
                "BILATERAL", List.of(new Dto.Image("/media/fitness/b.svg", "START", null)), List.of(), null, null,
                null, new Dto.BandLoad("BAND", 4, List.of(new Dto.Band(1, "Blau", "#3567d6", new BigDecimal("3.2"), 2)),
                new BigDecimal("6.4"), "UNDER_FEET", "Band unter den Füßen", 2, "Griff kurz", "2× Blau · Griff kurz"),
                null, List.of(new Dto.PlannedSet(1, 12, 10, 15, null, 2, null)), null);
        return new Dto.Session(5, 1, 22, "REGULAR", "PLANNED", "A", "Plan A · Ganzkörper", LocalDate.of(2027, 3, 3),
                29, "Block 1 · Woche 2 von 6", List.of(new Dto.Notice("FOOTBALL_TOMORROW", "Fußball morgen")),
                List.of(new Dto.SetupItem("BAND", "Bänder: Blau (doppelt)", List.of("#3567d6"))),
                new Dto.Warmup(210, List.of(new Dto.WarmupItem("leg-swing", "Beinpendeln", 10, null, "UNILATERAL", null, List.of()))),
                List.of(new Dto.Block("S1", "SUPERSET", "Supersatz 1", 3, 75, 15, null, List.of(squat, row))));
    }

    static Dto.Week week() {
        List<Dto.Day> days = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            days.add(new Dto.Day(LocalDate.of(2027, 3, 1).plusDays(i), i == 2 ? "SUGGESTED" : "REST",
                    i == 2 ? 5L : null, i == 2 ? "Plan A" : null));
        }
        return new Dto.Week("2027-W09", 0, 3, 2, new Dto.Football(true, "TUE", "UNKNOWN"), days);
    }

    static String logBody() {
        return "{\"clientLogId\":\"" + LOG_ID + "\",\"planVersion\":1,"
                + "\"startedAt\":\"2027-03-03T18:00:00+01:00\",\"finishedAt\":\"2027-03-03T18:31:00+01:00\","
                + "\"sets\":[{\"slotId\":31,\"exerciseId\":\"goblet-squat\",\"setNo\":1,\"reps\":10,\"rir\":2,"
                + "\"load\":{\"type\":\"DUMBBELL\",\"kgPerDumbbell\":16,\"dumbbells\":1,\"textDe\":\"16 kg\"},"
                + "\"completedAt\":\"2027-03-03T18:05:00+01:00\"}],"
                + "\"feedback\":{\"effort\":7,\"soreness\":1,\"painFlags\":[],\"openFlagAnswers\":[]},"
                + "\"appVersion\":\"1.0.0\"}";
    }

    private static String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }
}

package at.v3rtumnus.planman.fitness.web;

import at.v3rtumnus.planman.fitness.FitnessProblem;
import at.v3rtumnus.planman.fitness.api.FitnessAppService;
import at.v3rtumnus.planman.fitness.api.dto.Dto;
import at.v3rtumnus.planman.fitness.planning.PlanningService;
import at.v3rtumnus.planman.fitness.planning.entity.EngineEventEntity;
import at.v3rtumnus.planman.service.PlanManUserDetailsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.cache.CacheManager;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import javax.sql.DataSource;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(TrainingWeekController.class)
@WithMockUser("michael")
class TrainingWeekControllerTest {

    /** A Wednesday. */
    private static final LocalDate TODAY = LocalDate.of(2027, 3, 3);
    private static final LocalDate MONDAY = TODAY.minusDays(2);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private FitnessAppService appService;
    @MockitoBean
    private PlanningService planning;
    @MockitoBean
    private PlanManUserDetailsService userDetailsService;
    @MockitoBean
    private DataSource dataSource;
    @MockitoBean
    private CacheManager cacheManager;

    @BeforeEach
    void setUp() {
        when(planning.today()).thenReturn(TODAY);
        when(appService.week(eq("michael"), any())).thenAnswer(i -> week(i.getArgument(1)));
        when(appService.upcoming("michael", 4)).thenReturn(new Dto.Upcoming(OffsetDateTime.now(), List.of(
                session(7, TODAY, "Plan A"), session(8, TODAY.plusDays(2), "Plan B"), session(9, null, "Plan A"))));
        EngineEventEntity event = new EngineEventEntity();
        event.setType("PROGRESS_LOAD");
        event.setAt(LocalDateTime.of(2027, 2, 28, 18, 40));
        event.setMessageDe("Goblet Squat: nächstes Mal 16 kg");
        when(planning.recentEvents("michael", TrainingWeekController.EVENTS)).thenReturn(List.of(event));
    }

    private static Dto.Week week(LocalDate monday) {
        return new Dto.Week("2027-W09", 1, 3, 2, new Dto.Football(true, "TUE", "PLAYED"), List.of(
                new Dto.Day(monday, "BLOCKED_BEFORE_FOOTBALL", null, null),
                new Dto.Day(monday.plusDays(1), "FOOTBALL", null, null),
                new Dto.Day(monday.plusDays(2), "SUGGESTED", 7L, "Plan A"),
                new Dto.Day(monday.plusDays(3), "REST", null, null),
                new Dto.Day(monday.plusDays(4), "DONE", 6L, "Plan B"),
                new Dto.Day(monday.plusDays(5), "REST", null, null),
                new Dto.Day(monday.plusDays(6), "PAUSED", null, null)));
    }

    private static Dto.Session session(long id, LocalDate date, String title) {
        Dto.PlannedExercise squat = new Dto.PlannedExercise(1, "goblet-squat", "A1", "Goblet Squat", "SQUAT",
                "BILATERAL", List.of(), List.of(), null, null, null, new Dto.DumbbellLoad("DUMBBELL",
                new java.math.BigDecimal("16"), 1, "16 kg"), null,
                List.of(new Dto.PlannedSet(1, null, 10, 12, null, 2, 90), new Dto.PlannedSet(2, null, 10, 12, null, 2, 90)),
                null);
        return new Dto.Session(id, 1, (int) id, "REGULAR", "PLANNED", "A", title, date, 31,
                "Block 1 · Woche 1 von 6", List.of(new Dto.Notice("FOOTBALL_TOMORROW", "Morgen Fußball: Beine leichter.")),
                List.of(), null, List.of(new Dto.Block("b1", "SUPERSET", "Block 1", 2, 90, null, null, List.of(squat))));
    }

    @Test
    void thisWeek() throws Exception {
        mockMvc.perform(get("/training/week"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("KW 9 · 1.–7. März")))
                .andExpect(content().string(containsString("1 von 3")))
                .andExpect(content().string(containsString("fit-day today")))
                .andExpect(content().string(containsString("fit-day blocked")))
                .andExpect(content().string(containsString("title=\"gespielt\"")))
                .andExpect(content().string(containsString("<span class=\"fit-pat\" title=\"Plan A\">A</span>")))
                .andExpect(content().string(containsString("bi-check2-circle")))
                .andExpect(content().string(containsString("<option value=\"TUE\" selected=\"selected\">Di</option>")))
                .andExpect(content().string(containsString("Nächste Einheit · Plan A · ≈ 31 min")))
                .andExpect(content().string(containsString("heute")))
                .andExpect(content().string(containsString("Morgen Fußball: Beine leichter.")))
                .andExpect(content().string(containsString("2 × 10–12 · 16 kg")))
                .andExpect(content().string(containsString("/training/week/session/7/reschedule")))
                .andExpect(content().string(containsString("href=\"https://training.altenburger.io\"")))
                .andExpect(content().string(containsString("Fr Plan B · ")))
                .andExpect(content().string(containsString("Plan A</span>")))
                .andExpect(content().string(containsString("Goblet Squat: nächstes Mal 16 kg")))
                .andExpect(content().string(containsString("So 28.2.")))
                .andExpect(content().string(containsString("bi-arrow-up-circle")))
                .andExpect(content().string(containsString("aria-current=\"page\">Woche")))
                .andExpect(content().string(not(containsString("Diese Woche</a>"))))
                .andExpect(content().string(not(containsString("Pause: es werden"))));
    }

    @Test
    void anotherWeekWithoutSessionsOrEventsDuringAPause() throws Exception {
        when(appService.upcoming("michael", 4)).thenReturn(new Dto.Upcoming(OffsetDateTime.now(), List.of()));
        when(planning.recentEvents("michael", TrainingWeekController.EVENTS)).thenReturn(List.of());
        when(planning.paused("michael")).thenReturn(true);
        mockMvc.perform(get("/training/week").param("date", "2027-03-11"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("KW 10 · 8.–14. März")))
                .andExpect(content().string(containsString("Diese Woche</a>")))
                .andExpect(content().string(containsString("href=\"/training/week?date=2027-03-01\"")))
                .andExpect(content().string(containsString("Pause: es werden")))
                .andExpect(content().string(containsString("Noch keine.")))
                .andExpect(content().string(not(containsString("Nächste Einheit"))));
        verify(appService).week("michael", LocalDate.of(2027, 3, 8));
    }

    @Test
    void footballThisWeek() throws Exception {
        mockMvc.perform(post("/training/week/football").param("date", "2027-03-08").param("planned", "true")
                        .param("weekday", "THU"))
                .andExpect(redirectedUrl("/training/week?date=2027-03-08"));
        verify(appService).football("michael", "2027-W10", new Dto.FootballRequest(true, "THU"));

        mockMvc.perform(post("/training/week/football").param("date", "2027-03-08"))
                .andExpect(redirectedUrl("/training/week?date=2027-03-08"));
        verify(appService).football("michael", "2027-W10", new Dto.FootballRequest(false, null));
    }

    @Test
    void skipAndReschedule() throws Exception {
        mockMvc.perform(post("/training/week/session/7/skip"))
                .andExpect(redirectedUrl("/training/week"))
                .andExpect(flash().attribute("successMessage", "Übersprungen"));
        verify(appService).skip(eq("michael"), eq(7L), any());

        mockMvc.perform(post("/training/week/session/7/reschedule").param("date", "2027-03-04"))
                .andExpect(redirectedUrl("/training/week?date=2027-03-04"))
                .andExpect(flash().attribute("successMessage", "Verschoben"));

        when(appService.reschedule(eq("michael"), anyLong(), any()))
                .thenThrow(FitnessProblem.conflict("Nach der letzten Einheit (2027-03-03) braucht es einen Ruhetag."));
        mockMvc.perform(post("/training/week/session/7/reschedule").param("date", "2027-03-04"))
                .andExpect(flash().attribute("errorMessage",
                        "Nach der letzten Einheit (2027-03-03) braucht es einen Ruhetag."));
    }
}

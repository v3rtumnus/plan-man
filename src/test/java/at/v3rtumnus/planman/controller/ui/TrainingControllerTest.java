package at.v3rtumnus.planman.controller.ui;

import at.v3rtumnus.planman.dto.health.FootballState;
import at.v3rtumnus.planman.dto.health.TrainingWeek;
import at.v3rtumnus.planman.entity.health.Intensity;
import at.v3rtumnus.planman.entity.health.Workout;
import at.v3rtumnus.planman.entity.health.WorkoutType;
import at.v3rtumnus.planman.service.PlanManUserDetailsService;
import at.v3rtumnus.planman.service.health.TrainingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.cache.CacheManager;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(TrainingController.class)
@WithMockUser
class TrainingControllerTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 10);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TrainingService trainingService;
    @MockitoBean
    private PlanManUserDetailsService userDetailsService;
    @MockitoBean
    private DataSource dataSource;
    @MockitoBean
    private CacheManager cacheManager;

    private static Workout workout(WorkoutType type, String title, int minutes, Intensity intensity, int bonus) {
        Workout w = new Workout();
        w.setId(3L);
        w.setType(type);
        w.setTitle(title);
        w.setDoneOn(TODAY.minusDays(1));
        w.setDurationMin(minutes);
        w.setIntensity(intensity);
        w.setBonusKcal(bonus);
        return w;
    }

    @BeforeEach
    void setUp() {
        when(trainingService.today()).thenReturn(TODAY);
        when(trainingService.week()).thenReturn(new TrainingWeek(1, 3, FootballState.OPEN));
        when(trainingService.recent()).thenReturn(List.of(workout(WorkoutType.STRENGTH, null, 35, Intensity.MEDIUM, 290)));
        when(trainingService.footballState(TODAY)).thenReturn(FootballState.OPEN);
        when(trainingService.footballMinutes()).thenReturn(70);
    }

    @Test
    void training_rendersWeekFootballAppLinkAndRecent() throws Exception {
        mockMvc.perform(get("/health/training"))
                .andExpect(status().isOk())
                .andExpect(view().name("health/training"))
                .andExpect(content().string(containsString("Diese Woche: Training 1 von 3 · Fußball offen")))
                .andExpect(content().string(containsString("70 min gespielt")))
                .andExpect(content().string(containsString("Kommt aus der Trainings-App")))
                .andExpect(content().string(containsString("href=\"https://training.altenburger.io\"")))
                .andExpect(content().string(containsString("Krafttraining · 35 min · mittel")))
                .andExpect(content().string(containsString("+290 kcal")))
                .andExpect(content().string(containsString(">Mo<")))
                .andExpect(content().string(not(containsString("Freeletics"))))
                .andExpect(content().string(not(containsString("Etwas anderes"))))
                .andExpect(content().string(containsString("aria-current=\"page\">Training")));
    }

    @Test
    void training_footballPlayedOrCancelled_offersChange() throws Exception {
        when(trainingService.footballState(TODAY)).thenReturn(FootballState.PLAYED);
        mockMvc.perform(get("/health/training"))
                .andExpect(content().string(containsString("Heute 70 min eingetragen")));
        when(trainingService.footballState(TODAY)).thenReturn(FootballState.CANCELLED);
        mockMvc.perform(get("/health/training"))
                .andExpect(content().string(containsString("Fällt heute aus")));
    }

    @Test
    void removedEntries_areGone() throws Exception {
        mockMvc.perform(post("/health/training/freeletics").param("minutes", "30").param("intensity", "MEDIUM"))
                .andExpect(status().is4xxClientError());
        mockMvc.perform(post("/health/training/other").param("description", "Tennis"))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void football_answers_returnToTheAskingPage() throws Exception {
        when(trainingService.logFootball(TODAY)).thenReturn(workout(WorkoutType.FOOTBALL, null, 70, Intensity.MEDIUM, 250));

        mockMvc.perform(post("/health/training/football").param("answer", "played").param("returnTo", "/health"))
                .andExpect(redirectedUrl("/health"))
                .andExpect(flash().attribute("successMessage", "Fußball eingetragen: +250 kcal"));
        mockMvc.perform(post("/health/training/football").param("answer", "cancelled"))
                .andExpect(redirectedUrl("/health/training"));
        verify(trainingService).cancelFootball(TODAY);
        mockMvc.perform(post("/health/training/football").param("answer", "reset").param("returnTo", "https://evil.example"))
                .andExpect(redirectedUrl("/health/training"));
        verify(trainingService).resetFootball(TODAY);
    }

    @Test
    void delete_removesWorkout() throws Exception {
        mockMvc.perform(post("/health/training/3/delete")).andExpect(redirectedUrl("/health/training"));
        verify(trainingService).delete(3L);
    }

    @Test
    void pastDay_formsCarryTheDateAndComeBackToIt() throws Exception {
        LocalDate past = TODAY.minusDays(3);
        when(trainingService.footballState(past)).thenReturn(FootballState.PLAYED);
        mockMvc.perform(get("/health/training").param("date", past.toString()))
                .andExpect(content().string(containsString("Nachtragen für")))
                .andExpect(content().string(containsString("An diesem Tag 70 min eingetragen")))
                .andExpect(content().string(containsString("name=\"date\" value=\"" + past + "\"")));

        when(trainingService.logFootball(past)).thenReturn(workout(WorkoutType.FOOTBALL, null, 70, Intensity.MEDIUM, 0));
        mockMvc.perform(post("/health/training/football").param("answer", "played").param("returnTo", "/health")
                        .param("date", past.toString()))
                .andExpect(redirectedUrl("/health/training?date=" + past))
                .andExpect(flash().attribute("successMessage", "Fußball eingetragen"));

        mockMvc.perform(post("/health/training/4/delete").param("date", past.toString()).param("returnTo", "day"))
                .andExpect(redirectedUrl("/health?date=" + past));
        mockMvc.perform(post("/health/training/5/delete").param("date", past.toString()))
                .andExpect(redirectedUrl("/health/training?date=" + past));
    }
}

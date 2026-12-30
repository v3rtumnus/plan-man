package at.v3rtumnus.planman.fitness.web;

import at.v3rtumnus.planman.fitness.engine.NextStep;
import at.v3rtumnus.planman.fitness.progress.ProgressService;
import at.v3rtumnus.planman.fitness.progress.ProgressService.Consistency;
import at.v3rtumnus.planman.fitness.progress.ProgressService.Curve;
import at.v3rtumnus.planman.fitness.progress.ProgressService.DayCell;
import at.v3rtumnus.planman.fitness.progress.ProgressService.Milestone;
import at.v3rtumnus.planman.fitness.progress.ProgressService.MovementBar;
import at.v3rtumnus.planman.fitness.progress.ProgressService.ProgressView;
import at.v3rtumnus.planman.fitness.progress.ProgressService.StepRow;
import at.v3rtumnus.planman.fitness.progress.ProgressService.WeekRow;
import at.v3rtumnus.planman.service.PlanManUserDetailsService;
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
import java.util.ArrayList;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TrainingProgressController.class)
@WithMockUser("michael")
class TrainingProgressControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProgressService progressService;
    @MockitoBean
    private PlanManUserDetailsService userDetailsService;
    @MockitoBean
    private DataSource dataSource;
    @MockitoBean
    private CacheManager cacheManager;

    @Test
    void beforeTheFirstSession() throws Exception {
        when(progressService.progress("michael")).thenReturn(new ProgressView(false, 0, 0, List.of(), List.of(),
                List.of(), List.of(), new Consistency(List.of(), 0, 0, 2)));
        mockMvc.perform(get("/training/progress"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Noch keine Einheit gespielt")))
                .andExpect(content().string(containsString("aria-current=\"page\">Fortschritt")))
                .andExpect(content().string(not(containsString("new Chart("))));
    }

    @Test
    void progress() throws Exception {
        LocalDate monday = LocalDate.of(2026, 12, 21);
        List<DayCell> days = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            days.add(new DayCell(monday.plusDays(i), i == 2 || i == 4, i == 1, false, i == 6, false));
        }
        when(progressService.progress("michael")).thenReturn(new ProgressView(true, 23, 4,
                List.of(new StepRow(2, "Goblet Squat", "13,5 kg · 12 Wdh.", 5, 77, "bis 24 kg · 15 Wdh.", 31,
                        new NextStep("goblet-squat", "13,5 kg", "Wdh.", List.of(new NextStep.Pip(11, "done"),
                                new NextStep.Pip(12, "next"), new NextStep.Pip(13, "open")), "16 kg", 2, 2),
                        "noch 2 erfolgreiche Einheiten bis 16 kg"),
                        new StepRow(9, "Seitstütz", "30 s", 0, 6, "bis 60 s", 50, null, null)),
                List.of(new MovementBar("Knie", 8, 40, 2), new MovementBar("Ziehen", null, 0, 0)),
                List.of(new Curve(2, "Goblet Squat", List.of("25.12.", "30.12."),
                        List.of(new BigDecimal("15.33"), new BigDecimal("16.50")))),
                List.of(new Milestone(LocalDate.of(2026, 12, 30), "bi-arrow-up-circle", "Floor Press: jetzt 2 × 11,5 kg")),
                new Consistency(List.of(new WeekRow("KW 52", days, 2, "ok")), 2, 2, 2)));
        mockMvc.perform(get("/training/progress"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Trainingslevel")))
                .andExpect(content().string(containsString("+4 in den letzten 7 Tagen")))
                .andExpect(content().string(containsString("2 Wochen")))
                                .andExpect(content().string(containsString("Leiter: noch 77 Stufen bis 24 kg · 15 Wdh.")))
                .andExpect(content().string(containsString("fit-pip next")))
                .andExpect(content().string(containsString("→ 16 kg")))
                .andExpect(content().string(containsString("noch 2 erfolgreiche Einheiten bis 16 kg")))
                .andExpect(content().string(containsString("href=\"/training/program/exercise/2\"")))
                .andExpect(content().string(containsString("+8 %")))
                .andExpect(content().string(containsString("+5 Stufen")))
                .andExpect(content().string(containsString("0 Stufen")))
                .andExpect(content().string(containsString("noch offen")))
                .andExpect(content().string(containsString("Floor Press: jetzt 2 × 11,5 kg")))
                .andExpect(content().string(containsString("KW 52")))
                .andExpect(content().string(containsString("fit-wk-ok")))
                .andExpect(content().string(containsString("⚽")))
                .andExpect(content().string(containsString("bi-bandaid")))
                .andExpect(content().string(containsString("new Chart(")))
                .andExpect(content().string(containsString("16.50")));
    }
}

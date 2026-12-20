package at.v3rtumnus.planman.fitness.web;

import at.v3rtumnus.planman.fitness.catalog.CatalogService;
import at.v3rtumnus.planman.fitness.catalog.EquipmentService;
import at.v3rtumnus.planman.fitness.device.DeviceService;
import at.v3rtumnus.planman.fitness.planning.PlanningService;
import at.v3rtumnus.planman.fitness.planning.entity.ScheduleSettings;
import at.v3rtumnus.planman.fitness.device.entity.Device;
import at.v3rtumnus.planman.fitness.catalog.dto.CatalogViews.Movement;
import at.v3rtumnus.planman.fitness.catalog.dto.CatalogViews.Rung;
import at.v3rtumnus.planman.fitness.catalog.dto.CatalogViews.SourceRow;
import at.v3rtumnus.planman.fitness.catalog.dto.CatalogViews.TrackView;
import at.v3rtumnus.planman.fitness.catalog.dto.ExerciseForm;
import at.v3rtumnus.planman.fitness.catalog.entity.Band;
import at.v3rtumnus.planman.fitness.engine.BandHold;
import at.v3rtumnus.planman.fitness.catalog.entity.BandLevel;
import at.v3rtumnus.planman.fitness.catalog.entity.BandLevelMember;
import at.v3rtumnus.planman.fitness.catalog.entity.DumbbellStep;
import at.v3rtumnus.planman.fitness.catalog.entity.Equipment;
import at.v3rtumnus.planman.fitness.catalog.entity.EquipmentLoadModel;
import at.v3rtumnus.planman.fitness.catalog.entity.Exercise;
import at.v3rtumnus.planman.fitness.engine.ExerciseLoadModel;
import at.v3rtumnus.planman.fitness.catalog.entity.FigureReview;
import at.v3rtumnus.planman.fitness.catalog.entity.Media;
import at.v3rtumnus.planman.fitness.catalog.entity.MediaSource;
import at.v3rtumnus.planman.fitness.catalog.entity.Track;
import at.v3rtumnus.planman.fitness.norms.NormService;
import at.v3rtumnus.planman.fitness.norms.NormTest;
import at.v3rtumnus.planman.fitness.norms.Sex;
import at.v3rtumnus.planman.fitness.planning.entity.FitnessProfile;
import at.v3rtumnus.planman.service.PlanManUserDetailsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.cache.CacheManager;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(TrainingPageController.class)
@WithMockUser("michael")
class TrainingPageControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CatalogService catalogService;
    @MockitoBean
    private EquipmentService equipmentService;
    @MockitoBean
    private DeviceService deviceService;
    @MockitoBean
    private PlanningService planning;
    @MockitoBean
    private NormService normService;
    @MockitoBean
    private PlanManUserDetailsService userDetailsService;
    @MockitoBean
    private DataSource dataSource;
    @MockitoBean
    private CacheManager cacheManager;

    @BeforeEach
    void setUp() {
        when(planning.settings("michael")).thenReturn(new ScheduleSettings());
    }

    @Test
    void indexRedirectsToTheWeek() throws Exception {
        mockMvc.perform(get("/training")).andExpect(redirectedUrl("/training/week"));
    }

    @Test
    void program() throws Exception {
        Rung squat = new Rung(2, "Goblet Squat", "/media/fitness/a.svg", "later", "ab 20 Wdh.", false, true);
        Rung chin = new Rung(27, "Klimmzug Untergriff", null, "locked", "Klimmzugstange", true, false);
        Rung step = new Rung(7, "Step-up (Treppe)", "/media/fitness/b.jpg", "alt", "Alternative", false, false);
        when(catalogService.program("michael")).thenReturn(List.of(
                new Movement("Knie", List.of(new TrackView("KNEE_BILATERAL", "beidbeinig", List.of(squat))), List.of(step)),
                new Movement("Ziehen", List.of(new TrackView("PULLDOWN", "Latzug", List.of(chin))), List.of()),
                new Movement("Aufwärmen", List.of(), List.of(new Rung(38, "Armkreisen", "/media/fitness/c.jpg", "alt", null, false, false)))));

        mockMvc.perform(get("/training/program"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Goblet Squat")))
                .andExpect(content().string(containsString("ab 20 Wdh.")))
                .andExpect(content().string(containsString("href=\"/training/program/exercise/2\"")))
                .andExpect(content().string(containsString("fit-rung locked")))
                .andExpect(content().string(containsString("Bild fehlt")))
                .andExpect(content().string(containsString("3D prüfen")))
                .andExpect(content().string(containsString("Alternativen")))
                .andExpect(content().string(containsString("Übungen")))
                .andExpect(content().string(containsString("aria-current=\"page\">Programm")))
                .andExpect(content().string(containsString("training-nav")));
    }

    @Test
    void exercisePageForABandExercise() throws Exception {
        Exercise ex = exercise(ExerciseLoadModel.BAND);
        ex.setBandHold(BandHold.AROUND_FEET);
        when(catalogService.exercise(29)).thenReturn(ex);
        when(catalogService.requirementLabels(ex)).thenReturn(List.of("Bänder", "Matte"));
        when(catalogService.ruleText("michael", ex)).thenReturn("ab Blau");

        mockMvc.perform(get("/training/program/exercise/29"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("value=\"Face Pull sitzend (Band)\"")))
                .andExpect(content().string(containsString("Eigene Figur")))
                .andExpect(content().string(not(containsString("3D-Animation"))))
                .andExpect(content().string(containsString("Band um die Füße")))
                .andExpect(content().string(containsString("ab Blau")))
                .andExpect(content().string(containsString("Bänder, Matte")))
                .andExpect(content().string(containsString("Schulter · hinten · 1")))
                .andExpect(content().string(containsString("value=\"Ellbogen hoch\"")))
                .andExpect(content().string(containsString("Wdh. von")));
    }

    @Test
    void exercisePageForAHoldWithoutImages() throws Exception {
        Exercise ex = exercise(ExerciseLoadModel.TIMED);
        ex.setImageStart(null);
        ex.setImageEnd(null);
        ex.setTrack(null);
        ex.setSecondsMin(30);
        when(catalogService.exercise(33)).thenReturn(ex);
        when(catalogService.requirementLabels(ex)).thenReturn(List.of());

        mockMvc.perform(get("/training/program/exercise/33"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Sekunden von")))
                .andExpect(content().string(containsString("value=\"30\"")))
                .andExpect(content().string(not(containsString("Band um die Füße"))));
    }

    @Test
    void exercisePageShowsPhotoSource() throws Exception {
        Exercise ex = exercise(ExerciseLoadModel.DUMBBELL);
        ex.setDumbbells(2);
        ex.getImageStart().setSource(MediaSource.FREE_EXERCISE_DB);
        ex.getImageStart().setLicense("Unlicense");
        when(catalogService.exercise(13)).thenReturn(ex);
        when(catalogService.requirementLabels(ex)).thenReturn(List.of());

        mockMvc.perform(get("/training/program/exercise/13"))
                .andExpect(content().string(containsString("free-exercise-db · Unlicense")))
                .andExpect(content().string(containsString("Zwei Kurzhanteln")));
    }

    @Test
    void exercisePageWithAFigureToCheck() throws Exception {
        Exercise ex = exercise(ExerciseLoadModel.BODYWEIGHT);
        Media still = new Media();
        still.setFileName("c.jpg");
        Media animation = new Media();
        animation.setFileName("d.webm");
        ex.setFigureStart(still);
        ex.setFigureEnd(still);
        ex.setAnimation(animation);
        ex.setFigureReview(FigureReview.PENDING);
        when(catalogService.exercise(29)).thenReturn(ex);
        when(catalogService.requirementLabels(ex)).thenReturn(List.of());

        mockMvc.perform(get("/training/program/exercise/29"))
                .andExpect(content().string(containsString("bitte prüfen")))
                .andExpect(content().string(containsString("src=\"/media/fitness/d.webm\"")))
                .andExpect(content().string(containsString("poster=\"/media/fitness/c.jpg\"")))
                .andExpect(content().string(containsString("Erst mit „Passt“")))
                .andExpect(content().string(containsString("action=\"/training/program/exercise/29/figure\"")));

        ex.setFigureReview(FigureReview.ACCEPTED);
        ex.setAnimation(null);
        mockMvc.perform(get("/training/program/exercise/29"))
                .andExpect(content().string(containsString("passt, in der App")))
                .andExpect(content().string(containsString("alt=\"Haltung\"")))
                .andExpect(content().string(not(containsString("Erst mit „Passt“"))));

        ex.setFigureReview(FigureReview.UNCLEAR);
        mockMvc.perform(get("/training/program/exercise/29"))
                .andExpect(content().string(containsString("bg-secondary\">unklar")));
    }

    @Test
    void reviewFigure() throws Exception {
        mockMvc.perform(post("/training/program/exercise/29/figure").param("verdict", "ACCEPTED"))
                .andExpect(redirectedUrl("/training/program/exercise/29"))
                .andExpect(flash().attribute("successMessage", "Animation übernommen"));
        verify(catalogService).reviewFigure(29L, FigureReview.ACCEPTED);

        mockMvc.perform(post("/training/program/exercise/29/figure").param("verdict", "UNCLEAR"))
                .andExpect(flash().attribute("successMessage", "Als unklar markiert"));

        doThrow(new IllegalArgumentException("Keine 3D-Figur")).when(catalogService).reviewFigure(30L, FigureReview.ACCEPTED);
        mockMvc.perform(post("/training/program/exercise/30/figure").param("verdict", "ACCEPTED"))
                .andExpect(flash().attribute("errorMessage", "Keine 3D-Figur"));
    }

    @Test
    void saveExercise() throws Exception {
        mockMvc.perform(post("/training/program/exercise/29").param("nameDe", "Face Pull").param("rangeMin", "15")
                        .param("rangeMax", "20").param("bandHold", "HANDS").param("setupDe", "Matte")
                        .param("cue", "a", "b", "").param("active", "true"))
                .andExpect(redirectedUrl("/training/program/exercise/29"))
                .andExpect(flash().attribute("successMessage", "Gespeichert"));

        ArgumentCaptor<ExerciseForm> form = ArgumentCaptor.forClass(ExerciseForm.class);
        verify(catalogService).update(eq(29L), form.capture());
        assertThat(form.getValue()).isEqualTo(new ExerciseForm("Face Pull", 15, 20, BandHold.HANDS, "Matte",
                List.of("a", "b", ""), true));
    }

    @Test
    void saveExerciseError() throws Exception {
        when(catalogService.update(anyLong(), any())).thenThrow(new IllegalArgumentException("Name fehlt"));

        mockMvc.perform(post("/training/program/exercise/29").param("nameDe", ""))
                .andExpect(redirectedUrl("/training/program/exercise/29"))
                .andExpect(flash().attribute("errorMessage", "Name fehlt"));
    }

    @Test
    void settings() throws Exception {
        when(equipmentService.equipment("michael")).thenReturn(equipment());
        BandLevel level = new BandLevel();
        level.setId(5L);
        level.setSort(1);
        level.setLabelDe("2× Grün");
        level.setTotalKg(new BigDecimal("4.60"));
        level.getMembers().add(new BandLevelMember(11L, 2));
        when(equipmentService.ladder("michael")).thenReturn(List.of(level));
        when(catalogService.exercisesNeeding()).thenReturn(Map.of("PULLUP_BAR", 2L, "CHAIR", 1L));

        mockMvc.perform(get("/training/settings"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Kurzhanteln · BRAINGAIN 24 kg")))
                .andExpect(content().string(containsString(">11,5</button>")))
                .andExpect(content().string(containsString("fit-step off")))
                .andExpect(content().string(containsString("+ 2 Übungen")))
                .andExpect(content().string(containsString("+ 1 Übung<")))
                .andExpect(content().string(containsString("value=\"#2f9a4f\"")))
                .andExpect(content().string(containsString("Griff sehr kurz")))
                .andExpect(content().string(containsString("Stufen (1)")))
                .andExpect(content().string(containsString("background:#2f9a4f")))
                .andExpect(content().string(containsString("4,6")));
    }

    @Test
    void settingsShowTheSchedule() throws Exception {
        when(equipmentService.equipment("michael")).thenReturn(List.of());
        ScheduleSettings schedule = new ScheduleSettings();
        schedule.setTargetPerWeek(4);
        schedule.setPreferredDays("MON,THU");
        schedule.setRemindersEnabled(true);
        schedule.setReminderTime(LocalTime.of(18, 15));
        when(planning.settings("michael")).thenReturn(schedule);

        mockMvc.perform(get("/training/settings"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Zeitplan")))
                .andExpect(content().string(containsString("<option value=\"4\" selected=\"selected\">4</option>")))
                .andExpect(content().string(containsString("<option value=\"30\" selected=\"selected\">30 min</option>")))
                .andExpect(content().string(containsString("<option value=\"TUE\" selected=\"selected\">Di</option>")))
                .andExpect(content().string(containsString("id=\"pdMON\" autocomplete=\"off\" checked=\"checked\"")))
                .andExpect(content().string(containsString("id=\"pdWED\" autocomplete=\"off\">")))
                .andExpect(content().string(containsString("value=\"18:15\"")));
    }

    @Test
    void programShowsPlansAndTrackProgress() throws Exception {
        Rung squat = new Rung(2, "Goblet Squat", "/media/fitness/a.jpg", "later", "ab 20 Wdh.", false, false);
        Rung bulgarian = new Rung(5, "Bulgarian Split Squat", null, "later", "ab 18 kg × 12", false, false);
        when(catalogService.program("michael")).thenReturn(List.of(new Movement("Knie",
                List.of(new TrackView("KNEE_BILATERAL", "beidbeinig", List.of(squat, bulgarian))), List.of())));
        when(planning.profile("michael")).thenReturn(Optional.empty());
        when(planning.program("michael")).thenReturn(new PlanningService.ProgramView("Block 1 · Woche 6 von 6 · Deload-Woche",
                List.of(new PlanningService.PlanCard("A", List.of(new PlanningService.PlanRow("A1", 2, "Goblet Squat",
                        "3 × 10–12", "16 kg · 11 Wdh.", "2 Sekunden Pause unten"))),
                        new PlanningService.PlanCard("B", List.of())),
                Map.of(2L, new PlanningService.RungView("cur", "aktuell", "16 kg · 11 Wdh.", 56,
                        "noch 4 Stufen bis 24 kg"))));

        mockMvc.perform(get("/training/program"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Block 1 · Woche 6 von 6 · Deload-Woche")))
                .andExpect(content().string(containsString("Plan A")))
                .andExpect(content().string(containsString("3 × 10–12 · 16 kg · 11 Wdh.")))
                .andExpect(content().string(containsString("2 Sekunden Pause unten")))
                .andExpect(content().string(containsString("fit-rung cur")))
                .andExpect(content().string(containsString("width:56%")))
                .andExpect(content().string(containsString("noch 4 Stufen bis 24 kg")))
                .andExpect(content().string(containsString("ab 18 kg × 12")));
    }

    @Test
    void programAsksForTheProfileFirst() throws Exception {
        when(catalogService.program("michael")).thenReturn(List.of());
        when(planning.profile("michael")).thenReturn(Optional.empty());
        mockMvc.perform(get("/training/program"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Vergleich mit der Bevölkerung")))
                .andExpect(content().string(containsString("Geburtsdatum und Geschlecht")))
                .andExpect(content().string(not(containsString("Nächster Test"))));
    }

    @Test
    void programComparesTheLastTests() throws Exception {
        FitnessProfile profile = new FitnessProfile();
        profile.setBirthDate(LocalDate.of(1983, 5, 1));
        profile.setSex(Sex.MALE);
        profile.setPushUpMax(16);
        profile.setPushUpTestedOn(LocalDate.of(2026, 12, 20));
        when(catalogService.program("michael")).thenReturn(List.of());
        when(planning.profile("michael")).thenReturn(Optional.of(profile));
        when(normService.compare(NormTest.PUSH_UPS, Sex.MALE, profile.getBirthDate(), LocalDate.of(2026, 12, 20), 16))
                .thenReturn(Optional.of(new NormService.Result(NormTest.PUSH_UPS, 16, "Männer 40–49", "Gut",
                        "CSEP Kanada")));
        mockMvc.perform(get("/training/program"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<strong>Gut</strong>")))
                .andExpect(content().string(containsString("Männer 40–49 · CSEP Kanada")))
                .andExpect(content().string(containsString("17.01.")))
                .andExpect(content().string(containsString("noch kein Test")))
                .andExpect(content().string(containsString("nächste Einheit")));
    }

    @Test
    void saveProfile() throws Exception {
        mockMvc.perform(post("/training/settings/profile").param("birthDate", "1983-05-01").param("sex", "MALE"))
                .andExpect(redirectedUrl("/training/settings"))
                .andExpect(flash().attribute("successMessage", "Profil gespeichert"));
        verify(planning).saveProfile("michael", LocalDate.of(1983, 5, 1), Sex.MALE);

        doThrow(new IllegalArgumentException("Geburtsdatum und Geschlecht angeben.")).when(planning)
                .saveProfile("michael", null, null);
        mockMvc.perform(post("/training/settings/profile").param("birthDate", "").param("sex", ""))
                .andExpect(redirectedUrl("/training/settings"))
                .andExpect(flash().attribute("errorMessage", "Geburtsdatum und Geschlecht angeben."));
    }

    @Test
    void saveSchedule() throws Exception {
        mockMvc.perform(post("/training/settings/schedule").param("targetPerWeek", "2")
                        .param("sessionMinutes", "40").param("preferredDay", "MON", "THU").param("footballWeekday", "")
                        .param("remindersEnabled", "true").param("reminderTime", "17:30"))
                .andExpect(redirectedUrl("/training/settings"))
                .andExpect(flash().attribute("successMessage", "Zeitplan gespeichert"));
        verify(planning).saveSchedule("michael", new PlanningService.ScheduleForm(2, 40,
                Set.of(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), false, null, true, LocalTime.of(17, 30)));

        doThrow(new IllegalArgumentException("Mindestens einen Tag wählen")).when(planning).saveSchedule(eq("michael"),
                eq(new PlanningService.ScheduleForm(3, 30, Set.of(), true, DayOfWeek.TUESDAY, false, null)));
        mockMvc.perform(post("/training/settings/schedule").param("targetPerWeek", "3")
                        .param("sessionMinutes", "30").param("footballWeekday", "TUE"))
                .andExpect(redirectedUrl("/training/settings"))
                .andExpect(flash().attribute("errorMessage", "Mindestens einen Tag wählen"));
    }

    @Test
    void settingsShowsDevicesAndAFreshPairingCode() throws Exception {
        when(equipmentService.equipment("michael")).thenReturn(List.of());
        when(equipmentService.ladder("michael")).thenReturn(List.of());
        when(catalogService.exercisesNeeding()).thenReturn(Map.of());
        Device active = new Device();
        active.setId(3L);
        active.setName("Pixel 8");
        active.setLastAppVersion("1.0.0");
        active.setLastSeenAt(LocalDateTime.of(2027, 3, 1, 18, 5));
        Device revoked = new Device();
        revoked.setId(2L);
        revoked.setName("Altes Handy");
        revoked.setRevokedAt(LocalDateTime.of(2027, 2, 1, 9, 0));
        when(deviceService.devices("michael")).thenReturn(List.of(active, revoked));

        mockMvc.perform(get("/training/settings").flashAttr("pairingCode", "K7F29QXM").flashAttr("pairingQr", "<svg id=\"qr\"></svg>")
                        .flashAttr("pairingExpires", LocalTime.of(18, 10)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("K7F29QXM")))
                .andExpect(content().string(containsString("<svg id=\"qr\"></svg>")))
                .andExpect(content().string(containsString("https://training.altenburger.io/#pair=K7F29QXM")))
                .andExpect(content().string(containsString("gültig bis <span>18:10</span>")))
                .andExpect(content().string(containsString("Pixel 8")))
                .andExpect(content().string(containsString("01.03. 18:05")))
                .andExpect(content().string(containsString("/training/settings/devices/3/revoke")))
                .andExpect(content().string(not(containsString("/training/settings/devices/2/revoke"))))
                .andExpect(content().string(containsString("widerrufen")));
    }

    @Test
    void pairAndRevokeDevices() throws Exception {
        when(deviceService.newCode("michael")).thenReturn(new DeviceService.NewCode("K7F29QXM",
                LocalDateTime.of(2027, 3, 1, 18, 10, 30)));
        mockMvc.perform(post("/training/settings/devices/pair"))
                .andExpect(redirectedUrl("/training/settings"))
                .andExpect(flash().attribute("pairingCode", "K7F29QXM"))
                .andExpect(flash().attribute("pairingExpires", LocalTime.of(18, 10)))
                .andExpect(flash().attribute("pairingQr", containsString("aria-label=\"QR-Code zum Koppeln\"")));
        mockMvc.perform(post("/training/settings/devices/3/revoke"))
                .andExpect(redirectedUrl("/training/settings"))
                .andExpect(flash().attribute("successMessage", "Gerät widerrufen"));
        verify(deviceService).revoke("michael", 3L);
    }

    @Test
    void settingsWithoutEquipment() throws Exception {
        when(equipmentService.equipment("michael")).thenReturn(List.of());
        when(equipmentService.ladder("michael")).thenReturn(List.of());
        when(catalogService.exercisesNeeding()).thenReturn(Map.of());

        mockMvc.perform(get("/training/settings")).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Kurzhanteln ·"))));
    }

    @Test
    void settingsActions() throws Exception {
        mockMvc.perform(post("/training/settings/steps").param("kg", "12.5"))
                .andExpect(redirectedUrl("/training/settings")).andExpect(flash().attribute("successMessage", "Stufe hinzugefügt"));
        verify(equipmentService).addStep("michael", new BigDecimal("12.5"));

        mockMvc.perform(post("/training/settings/steps/3/toggle")).andExpect(redirectedUrl("/training/settings"))
                .andExpect(flash().attributeCount(0));
        verify(equipmentService).toggleStep("michael", 3);

        mockMvc.perform(post("/training/settings/home").param("active", "1", "2"))
                .andExpect(redirectedUrl("/training/settings"));
        verify(equipmentService).setHome("michael", List.of(1L, 2L));

        mockMvc.perform(post("/training/settings/levels/5/toggle")).andExpect(redirectedUrl("/training/settings"));
        verify(equipmentService).toggleLevel("michael", 5);

        mockMvc.perform(post("/training/settings/bands").param("bandId", "11", "12").param("colour", "#00aa00", "#3567d6")
                        .param("label", "Grün", "Blau").param("kg", "2.3", "3.2").param("grip", "a", "b", "c"))
                .andExpect(redirectedUrl("/training/settings"))
                .andExpect(flash().attribute("successMessage", "Bänder gespeichert"));
        verify(equipmentService).saveBands("michael", List.of(
                new EquipmentService.BandInput(11, "#00aa00", "Grün", new BigDecimal("2.3")),
                new EquipmentService.BandInput(12, "#3567d6", "Blau", new BigDecimal("3.2"))), List.of("a", "b", "c"));
    }

    @Test
    void settingsErrors() throws Exception {
        doThrow(new IllegalArgumentException("Diese Stufe gibt es schon"))
                .when(equipmentService).addStep(any(), any());

        mockMvc.perform(post("/training/settings/steps").param("kg", "24"))
                .andExpect(flash().attribute("errorMessage", "Diese Stufe gibt es schon"));
        mockMvc.perform(post("/training/settings/bands").param("bandId", "11", "12").param("colour", "#00aa00")
                        .param("label", "Grün").param("kg", "2.3"))
                .andExpect(flash().attribute("errorMessage", "Bänder unvollständig"));
        verify(equipmentService, org.mockito.Mockito.never()).saveBands(any(), anyList(), any());
    }

    @Test
    void sources() throws Exception {
        when(catalogService.sources()).thenReturn(List.of(
                new SourceRow("Liegestütze", "/media/fitness/a.jpg", "/media/fitness/b.jpg", "free-exercise-db", "Pushups", "Unlicense"),
                new SourceRow("Eigene Übung", null, null, null, null, null)));

        mockMvc.perform(get("/training/sources"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Alle Übungen (2)")))
                .andExpect(content().string(containsString("<code>Pushups</code>")))
                .andExpect(content().string(containsString("Bild fehlt")));
    }

    private static Exercise exercise(ExerciseLoadModel model) {
        Exercise ex = new Exercise();
        ex.setId(29L);
        ex.setNameDe("Face Pull sitzend (Band)");
        ex.setLoadModel(model);
        ex.setRepMin(15);
        ex.setRepMax(20);
        ex.setTrackRank(1);
        ex.setCuesDe("[\"Band um beide Fußsohlen\",\"Ellbogen hoch\"]");
        Track track = new Track();
        track.setMovement("Schulter");
        track.setLabelDe("hinten");
        ex.setTrack(track);
        Media start = new Media();
        start.setFileName("a.svg");
        start.setSource(MediaSource.OWN_FIGURE);
        ex.setImageStart(start);
        Media end = new Media();
        end.setFileName("b.svg");
        end.setSource(MediaSource.OWN_FIGURE);
        ex.setImageEnd(end);
        return ex;
    }

    private static List<Equipment> equipment() {
        Equipment dumbbells = new Equipment();
        dumbbells.setName("BRAINGAIN 24 kg");
        dumbbells.setLoadModel(EquipmentLoadModel.DUMBBELL_STEPS);
        for (String kg : List.of("11.5", "13.5")) {
            DumbbellStep s = new DumbbellStep();
            s.setId((long) kg.length());
            s.setKg(new BigDecimal(kg));
            s.setActive(!kg.equals("13.5"));
            dumbbells.getSteps().add(s);
        }
        Equipment bands = new Equipment();
        bands.setName("TheraBand 3 m");
        bands.setLoadModel(EquipmentLoadModel.BAND_LEVELS);
        Band green = new Band();
        green.setId(11L);
        green.setColourHex("#2f9a4f");
        green.setLabelDe("Grün");
        green.setNominalKg(new BigDecimal("2.3"));
        bands.getBands().add(green);
        Equipment bar = new Equipment();
        bar.setId(8L);
        bar.setName("Klimmzugstange");
        bar.setLoadModel(EquipmentLoadModel.NONE);
        bar.getCapabilities().add("PULLUP_BAR");
        Equipment chair = new Equipment();
        chair.setId(4L);
        chair.setName("Stuhl");
        chair.setLoadModel(EquipmentLoadModel.NONE);
        chair.getCapabilities().add("CHAIR");
        Equipment mat = new Equipment();
        mat.setId(3L);
        mat.setName("Matte");
        mat.setLoadModel(EquipmentLoadModel.NONE);
        mat.setActive(false);
        mat.getCapabilities().add("FLOOR");
        return List.of(dumbbells, bands, mat, chair, bar);
    }
}

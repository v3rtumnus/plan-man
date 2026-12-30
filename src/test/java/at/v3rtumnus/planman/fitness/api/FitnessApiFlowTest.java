package at.v3rtumnus.planman.fitness.api;

import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import at.v3rtumnus.planman.fitness.FitnessJpaTest;
import at.v3rtumnus.planman.fitness.FitnessProblem;
import at.v3rtumnus.planman.fitness.api.dto.Dto;
import at.v3rtumnus.planman.fitness.catalog.EngineCatalogService;
import at.v3rtumnus.planman.fitness.catalog.EquipmentService;
import at.v3rtumnus.planman.fitness.device.DeviceService;
import at.v3rtumnus.planman.fitness.events.FootballCalendar;
import at.v3rtumnus.planman.fitness.progress.ProgressService;
import at.v3rtumnus.planman.fitness.events.HealthPauseCalendar;
import at.v3rtumnus.planman.fitness.events.PushUpTestRecorded;
import at.v3rtumnus.planman.fitness.events.SessionCompleted;
import at.v3rtumnus.planman.fitness.logging.LogService;
import at.v3rtumnus.planman.fitness.planning.PlanningService;
import at.v3rtumnus.planman.fitness.planning.TrainingReminderService;
import at.v3rtumnus.planman.fitness.events.TrainingReminders;
import at.v3rtumnus.planman.fitness.planning.entity.SessionStatus;
import at.v3rtumnus.planman.fitness.norms.NormService;
import at.v3rtumnus.planman.fitness.planning.repo.FitnessSessionRepository;
import at.v3rtumnus.planman.fitness.planning.repo.PlanBlockRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * The API flow on H2 with the real changelogs and seed: assessment, first block, regular sessions, idempotent logs
 * (T21), skip, reschedule, football, week, pain flags. Every answer is checked against openapi.yaml.
 */
@FitnessJpaTest
@RecordApplicationEvents
@Import({PlanningService.class, EngineCatalogService.class, EquipmentService.class, LogService.class,
        DeviceService.class, FitnessAppService.class, TrainingReminderService.class, NormService.class,
        ProgressService.class, FitnessApiFlowTest.Config.class})
class FitnessApiFlowTest {

    static final String USER = "michael";
    static final ZoneId ZONE = ZoneId.of("Europe/Vienna");
    /** A Monday. */
    static final LocalDate MONDAY = LocalDate.of(2027, 3, 1);

    @MockitoBean
    private CacheManager cacheManager;
    @MockitoBean
    private FootballCalendar footballCalendar;
    @MockitoBean
    private HealthPauseCalendar pauseCalendar;

    @Autowired
    private FitnessAppService service;
    @Autowired
    private PlanningService planning;
    @Autowired
    private FitnessSessionRepository sessionRepository;
    @Autowired
    private PlanBlockRepository blockRepository;
    @Autowired
    private DeviceService devices;
    @Autowired
    private MutableClock clock;
    @Autowired
    private JsonMapper json;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ApplicationEvents events;

    @TestConfiguration
    static class Config {

        @Bean
        MutableClock clock() {
            return new MutableClock();
        }

        @Bean
        JsonMapper jsonMapper() {
            return JsonMapper.builder().build();
        }
    }

    /** A clock the test moves from day to day (18:00 local time). */
    static class MutableClock extends Clock {

        private Instant instant = at(MONDAY);

        static Instant at(LocalDate date) {
            return date.atTime(18, 0).atZone(ZONE).toInstant();
        }

        void set(LocalDate date) {
            instant = at(date);
        }

        @Override
        public ZoneId getZone() {
            return ZONE;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    /** The app's first requests arrive in parallel; each creates settings and the queue on first use. */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    void parallelFirstRequestsOfOneUser() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Callable<Object>> calls = List.of(
                    () -> { go.await(); return service.upcoming("other", 3); },
                    () -> { go.await(); return service.week("other", null); },
                    () -> { go.await(); return service.next("other"); },
                    () -> { go.await(); return service.upcoming("other", 3); });
            List<Future<Object>> futures = calls.stream().map(pool::submit).toList();
            go.countDown();
            for (Future<Object> f : futures) {
                f.get(60, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM fitness_schedule_settings WHERE user_profile_id = 'other'",
                Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT sequence_no FROM fitness_session WHERE user_profile_id = 'other' ORDER BY sequence_no",
                Integer.class)).startsWith(1, 2).doesNotHaveDuplicates();
    }

    @BeforeEach
    void setUp() {
        clock.set(MONDAY);
        when(footballCalendar.actual(anyString(), any(), any())).thenReturn(Map.of());
        when(pauseCalendar.paused(anyString(), any(), any())).thenReturn(Set.of());
        // MediaSeeder does not run here: two shared images for every exercise
        jdbc.update("INSERT INTO fitness_media (id, sha256, content_type, file_name, source, source_ref, license,"
                + " created_at) VALUES ('m1', ?, 'image/svg+xml', 'a.svg', 'OWN_FIGURE', 'x/0.svg', 'eigenes Werk',"
                + " CURRENT_TIMESTAMP), ('m2', ?, 'image/jpeg', 'b.jpg', 'FREE_EXERCISE_DB', 'X/1.jpg', 'Unlicense',"
                + " CURRENT_TIMESTAMP)", "a".repeat(64), "b".repeat(64));
        jdbc.update("UPDATE fitness_exercise SET image_start_id = 'm1', image_end_id = 'm2'");
        // the goblet squat's 3D figure is accepted: the app gets its stills and the animation
        jdbc.update("INSERT INTO fitness_media (id, sha256, content_type, kind, file_name, source, source_ref, license,"
                + " created_at) VALUES ('m3', ?, 'image/jpeg', 'STILL', 'c.jpg', 'OWN_FIGURE', 'animations/g-start.jpg',"
                + " 'CC0', CURRENT_TIMESTAMP), ('m4', ?, 'video/webm', 'ANIMATION', 'd.webm', 'OWN_FIGURE',"
                + " 'animations/g.webm', 'CC0', CURRENT_TIMESTAMP)", "c".repeat(64), "d".repeat(64));
        jdbc.update("UPDATE fitness_exercise SET figure_start_id = 'm3', figure_end_id = 'm3', animation_id = 'm4',"
                + " figure_review = 'ACCEPTED' WHERE slug = 'goblet-squat'");
        jdbc.update("UPDATE fitness_exercise SET figure_start_id = 'm3', figure_end_id = 'm3', animation_id = 'm4',"
                + " figure_review = 'PENDING' WHERE slug = 'one-arm-row'");
    }

    @Test
    void assessmentThenFirstBlockThenRegularSessions() {
        Dto.Me me = service.me(USER, null);
        valid("Me", me);
        assertThat(me.user().assessmentDone()).isFalse();
        assertThat(me.app().minAppVersion()).isEqualTo("1.0.0");
        assertThat(me.app().painLocations()).contains("SHOULDER", "KNEE");

        Dto.Upcoming upcoming = service.upcoming(USER, 3);
        validResponse("/api/fitness/sessions/upcoming", "get", 200, upcoming);
        assertThat(upcoming.sessions()).extracting(Dto.Session::templateCode).containsExactly("EA", "EB");
        Dto.Session ea = upcoming.sessions().getFirst();
        assertThat(ea.kind()).isEqualTo("ASSESSMENT");
        assertThat(ea.blockInfoDe()).isEqualTo("Einstiegstest");
        assertThat(ea.blocks().getFirst().exercises().getFirst().assessment().ladder()).isNotEmpty();
        Map<String, List<Dto.Image>> images = upcoming.sessions().stream().flatMap(x -> x.blocks().stream())
                .flatMap(b -> b.exercises().stream()).collect(java.util.stream.Collectors.toMap(
                        Dto.PlannedExercise::exerciseId, Dto.PlannedExercise::images, (a, b) -> a));
        assertThat(images.get("goblet-squat")).extracting(Dto.Image::url, Dto.Image::position).containsExactly(
                org.assertj.core.groups.Tuple.tuple("/media/fitness/c.jpg", "START"),
                org.assertj.core.groups.Tuple.tuple("/media/fitness/c.jpg", "END"),
                org.assertj.core.groups.Tuple.tuple("/media/fitness/d.webm", "ANIMATION"));
        // not yet checked: the old images, no animation
        assertThat(images.get("one-arm-row")).extracting(Dto.Image::url)
                .containsExactly("/media/fitness/a.svg", "/media/fitness/b.jpg");
        // the same request again: nothing changed, same plan version
        assertThat(service.upcoming(USER, 3).sessions().getFirst().planVersion()).isEqualTo(ea.planVersion());

        Dto.Session started = service.start(USER, ea.id(), new Dto.StartRequest(time(MONDAY, 18), uuid()));
        valid("Session", started);
        assertThat(started.status()).isEqualTo("STARTED");
        // idempotent
        assertThat(service.start(USER, ea.id(), new Dto.StartRequest(time(MONDAY, 18), uuid())).status())
                .isEqualTo("STARTED");

        Dto.SessionLog eaLog = playAll(ea, MONDAY, 3);
        validRequest("/api/fitness/sessions/{sessionId}/log", "post", eaLog);
        FitnessAppService.Logged logged = service.log(USER, null, ea.id(), eaLog);
        validResponse("/api/fitness/sessions/{sessionId}/log", "post", 201, logged.result());
        assertThat(logged.created()).isTrue();
        assertThat(logged.result().assessmentResults()).extracting(Dto.AssessmentResult::exerciseId)
                .contains("goblet-squat", "one-arm-row", "copenhagen-plank-short");
        assertThat(logged.result().next().titleDe()).isNotBlank();
        assertThat(sessionRepository.findById(ea.id()).orElseThrow().getStatus()).isEqualTo(SessionStatus.DONE);
        assertThat(events.stream(SessionCompleted.class)).containsExactly(
                new SessionCompleted(USER, MONDAY, 35, 6, ea.id()));

        // T21: the same upload again → 200, duplicate, same body
        FitnessAppService.Logged again = service.log(USER, null, ea.id(), eaLog);
        assertThat(again.created()).isFalse();
        assertThat(again.result()).isEqualTo(logged.result().asDuplicate());
        assertThat(json.writeValueAsString(again.result()))
                .isEqualTo(json.writeValueAsString(logged.result()).replace("\"duplicate\":false",
                        "\"duplicate\":true"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM fitness_session_log", Integer.class)).isEqualTo(1);
        // another log for the done session → 409
        assertThatThrownBy(() -> service.log(USER, null, ea.id(), playAll(ea, MONDAY, 3)))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(409));

        LocalDate wednesday = MONDAY.plusDays(2);
        clock.set(wednesday);
        Dto.Session eb = service.next(USER).orElseThrow();
        assertThat(eb.templateCode()).isEqualTo("EB");
        Dto.SessionLog ebLog = playAll(eb, wednesday, 18);
        Dto.LogResult afterEb = service.log(USER, null, eb.id(), ebLog).result();
        assertThat(afterEb.engineMessagesDe()).anyMatch(m -> m.contains("Block 1 erstellt"));
        assertThat(events.stream(PushUpTestRecorded.class)).containsExactly(
                new PushUpTestRecorded(USER, wednesday, 18));
        assertThat(blockRepository.findAll()).hasSize(1);
        assertThat(service.me(USER, null).user().assessmentDone()).isTrue();
        assertThat(jdbc.queryForObject("SELECT push_up_max FROM fitness_profile", Integer.class)).isEqualTo(18);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM fitness_template_slot", Integer.class)).isEqualTo(14);
        assertThat(jdbc.queryForList("SELECT track_code FROM fitness_track_state", String.class))
                .contains("PUSH_UP", "PULLDOWN", "SHOULDER_ROTATION");

        clock.set(wednesday.plusDays(2));
        Dto.Upcoming regular = service.upcoming(USER, 3);
        validResponse("/api/fitness/sessions/upcoming", "get", 200, regular);
        assertThat(regular.sessions()).extracting(Dto.Session::templateCode).containsExactly("A", "B", "A");
        Dto.Session a = regular.sessions().getFirst();
        assertThat(a.blockInfoDe()).startsWith("Block 1 · Woche 1 von ");
        // slot ids are the stored template slots now (the jump block is not part of a plan)
        Set<Long> slots = Set.copyOf(jdbc.queryForList("SELECT id FROM fitness_template_slot", Long.class));
        assertThat(a.blocks().getFirst().labelDe()).isEqualTo("Sprünge");
        assertThat(a.blocks().stream().skip(1)).flatMap(Dto.Block::exercises).extracting(Dto.PlannedExercise::slotId)
                .allMatch(slots::contains);
        Dto.PlannedExercise squat = a.blocks().stream().flatMap(b -> b.exercises().stream())
                .filter(e -> e.load() instanceof Dto.DumbbellLoad).findFirst().orElseThrow();
        assertThat(squat.loadOptions().dumbbellSteps()).isNotEmpty();
        Dto.PlannedExercise band = a.blocks().stream().flatMap(b -> b.exercises().stream())
                .filter(e -> e.load() instanceof Dto.BandLoad).findFirst().orElseThrow();
        assertThat(((Dto.BandLoad) band.load()).bands()).isNotEmpty();
        assertThat(band.loadOptions().grips()).hasSize(3);

        Dto.LogResult afterA = service.log(USER, null, a.id(), playAll(a, wednesday.plusDays(2), 0)).result();
        validResponse("/api/fitness/sessions/{sessionId}/log", "post", 201, afterA);
        assertThat(afterA.assessmentResults()).isNull();
        assertThat(afterA.next().sessionId()).isNotEqualTo(a.id());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM fitness_set_log", Integer.class)).isPositive();
        assertThat(jdbc.queryForObject("SELECT MAX(exposures) FROM fitness_exercise_state", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void planChangesBumpThePlanVersionUntilStarted() {
        Dto.Session first = service.next(USER).orElseThrow();
        // football tomorrow (Tuesday) changes Monday's session: the queue moves to later days
        when(footballCalendar.actual(anyString(), any(), any())).thenReturn(Map.of());
        planning.footballWeek(USER, "2027-W09", true, java.time.DayOfWeek.WEDNESDAY);
        Dto.Session changed = service.next(USER).orElseThrow();
        assertThat(changed.id()).isEqualTo(first.id());
        assertThat(changed.planVersion()).isGreaterThan(first.planVersion());
        // D20: the earlier version stays readable, so a log of it is judged against what the app played
        var row = sessionRepository.findById(first.id()).orElseThrow();
        assertThat(planning.played(row, first.planVersion()).suggestedDate()).isEqualTo(first.suggestedDate());
        assertThat(planning.played(row, changed.planVersion()).suggestedDate()).isEqualTo(changed.suggestedDate());
        assertThat(planning.played(row, 99).suggestedDate()).isEqualTo(changed.suggestedDate());
        service.start(USER, changed.id(), new Dto.StartRequest(time(MONDAY, 18), uuid()));
        planning.footballWeek(USER, "2027-W09", false, null);
        assertThat(service.next(USER).orElseThrow().planVersion()).isEqualTo(changed.planVersion());
    }

    @Test
    @DisplayName("D20 a session left open for hours books at most twice the estimate; the log keeps the facts")
    void longSessionsBookTheCap() {
        Dto.Session ea = service.next(USER).orElseThrow();
        Dto.SessionLog log = playAll(ea, MONDAY, 3);
        Dto.SessionLog open = new Dto.SessionLog(uuid(), log.planVersion(), null, time(MONDAY, 10),
                log.finishedAt(), false, log.sets(), null, log.feedback(), null);
        service.log(USER, null, ea.id(), open);
        int cap = Math.max(30, ea.estimatedMinutes() * 2);
        assertThat(events.stream(SessionCompleted.class)).singleElement()
                .satisfies(e -> assertThat(e.durationMin()).isEqualTo(cap));
        assertThat(jdbc.queryForObject("SELECT duration_min FROM fitness_session_log", Integer.class))
                .isGreaterThan(400);
    }

    @Test
    void skipMovesTheQueueOnAndIsIdempotent() {
        Dto.Session first = service.next(USER).orElseThrow();
        Dto.SkipRequest skip = new Dto.SkipRequest(uuid(), "NO_TIME", null);
        Dto.Session next = service.skip(USER, first.id(), skip);
        valid("Session", next);
        assertThat(next.id()).isNotEqualTo(first.id());
        assertThat(next.sequenceNo()).isEqualTo(first.sequenceNo() + 1);
        // repeat: same answer, nothing changes
        assertThat(service.skip(USER, first.id(), skip).id()).isEqualTo(next.id());
        assertThatThrownBy(() -> service.skip(USER, first.id(), new Dto.SkipRequest(uuid(), null, null)))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(409));
        // only the next session can be skipped
        long later = service.upcoming(USER, 3).sessions().getLast().id();
        assertThatThrownBy(() -> service.skip(USER, later, new Dto.SkipRequest(uuid(), null, null)))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(409));
    }

    @Test
    @DisplayName("Phase 2a: week 6 is the deload, then block 2 starts by the rules with the same plans")
    void deloadWeekThenTheNextBlock() {
        Dto.Session ea = service.upcoming(USER, 3).sessions().getFirst();
        service.log(USER, null, ea.id(), playAll(ea, MONDAY, 3));
        LocalDate wednesday = MONDAY.plusDays(2);
        clock.set(wednesday);
        Dto.Session eb = service.next(USER).orElseThrow();
        service.log(USER, null, eb.id(), playAll(eb, wednesday, 18));
        LocalDate start = blockRepository.findAll().getFirst().getStartsOn();
        assertThat(start).isEqualTo(wednesday.plusDays(1));

        PlanningService.ProgramView program = planning.program(USER);
        assertThat(program.blockDe()).isEqualTo("Block 1 · Woche 1 von 6");
        assertThat(program.plans()).extracting(PlanningService.PlanCard::code).containsExactly("A", "B");
        assertThat(program.plans().getFirst().rows()).isNotEmpty().allSatisfy(r -> {
            assertThat(r.label()).startsWith("A");
            assertThat(r.volumeDe()).contains(" × ");
        });
        assertThat(program.rungs().values()).extracting(PlanningService.RungView::css).contains("cur");
        assertThat(program.rungs().values()).filteredOn(v -> v.css().equals("cur") && v.doseDe() != null)
                .isNotEmpty();

        LocalDate deloadDay = start.plusWeeks(5).plusDays(1);
        // train through weeks 1–5 (no pause, so no re-entry or re-assessment)
        LocalDate day = start;
        while (day.isBefore(deloadDay)) {
            clock.set(day);
            Dto.Session s = service.next(USER).orElseThrow();
            LocalDate on = s.suggestedDate() != null && s.suggestedDate().isAfter(day) ? s.suggestedDate() : day;
            if (!on.isBefore(deloadDay)) {
                break;
            }
            assertThat(s.kind()).isEqualTo("REGULAR");
            clock.set(on);
            service.log(USER, null, s.id(), playAll(s, on, 10));
            day = on.plusDays(2);
        }
        clock.set(deloadDay);
        Dto.Session deload = service.next(USER).orElseThrow();
        assertThat(deload.kind()).isEqualTo("DELOAD");
        assertThat(deload.notices()).extracting(Dto.Notice::kind).contains("DELOAD");
        assertThat(planning.program(USER).blockDe()).isEqualTo("Block 1 · Woche 6 von 6 · Deload-Woche");

        clock.set(start.plusWeeks(6));
        Dto.Session next = service.next(USER).orElseThrow();
        assertThat(next.kind()).isEqualTo("REGULAR");
        assertThat(next.blockInfoDe()).isEqualTo("Block 2 · Woche 1 von 6");
        assertThat(jdbc.queryForList("SELECT CONCAT(number, ' ', status, ' ', origin) FROM fitness_block ORDER BY number",
                String.class)).containsExactly("1 DONE ASSESSMENT", "2 ACTIVE RULES");
        assertThat(jdbc.queryForList("SELECT t.code || ':' || s.exercise_id FROM fitness_template_slot s "
                + "JOIN fitness_template t ON t.id = s.template_id JOIN fitness_block b ON b.id = t.block_id "
                + "WHERE b.number = 2 ORDER BY t.code, s.superset_group, s.position", String.class))
                .isEqualTo(jdbc.queryForList("SELECT t.code || ':' || s.exercise_id FROM fitness_template_slot s "
                        + "JOIN fitness_template t ON t.id = s.template_id JOIN fitness_block b ON b.id = t.block_id "
                        + "WHERE b.number = 1 ORDER BY t.code, s.superset_group, s.position", String.class));
        assertThat(jdbc.queryForObject("SELECT message_de FROM fitness_engine_event WHERE type = 'NEW_BLOCK'",
                String.class)).isEqualTo("Block 2 beginnt: gleiche Pläne, 6 Wochen, die letzte ist die Deload-Woche.");
        // the refresh is idempotent: no third block
        service.next(USER);
        assertThat(blockRepository.findAll()).hasSize(2);
    }

    @Test
    @DisplayName("2b-1 Fortschritt: steps, level, strength curves, milestones, weeks and streak; records on log")
    void progressPage(@Autowired ProgressService progress) {
        assertThat(progress.progress(USER).started()).isFalse();
        Dto.Session ea = service.upcoming(USER, 3).sessions().getFirst();
        service.log(USER, null, ea.id(), playAll(ea, MONDAY, 3));
        LocalDate wednesday = MONDAY.plusDays(2);
        clock.set(wednesday);
        Dto.Session eb = service.next(USER).orElseThrow();
        service.log(USER, null, eb.id(), playAll(eb, wednesday, 18));

        // two weeks of A/B: every set done as planned, so the reps go up
        LocalDate day = wednesday.plusDays(2);
        List<Dto.LogResult> results = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            clock.set(day);
            Dto.Session s = service.next(USER).orElseThrow();
            LocalDate on = s.suggestedDate() != null && s.suggestedDate().isAfter(day) ? s.suggestedDate() : day;
            clock.set(on);
            results.add(service.log(USER, null, s.id(), playAll(s, on, 10)).result());
            day = on.plusDays(2);
        }
        // a record beats the best e1RM so far (the assessment's or an earlier session's)
        assertThat(results.stream().flatMap(r -> r.personalRecords().stream())).isNotEmpty()
                .allSatisfy(r -> {
                    assertThat(r.kind()).isEqualTo("E1RM");
                    assertThat(r.textDe()).contains(": Bestwert ").endsWith(" Wdh.");
                });

        // result card: the way to the next enhancement per exercise, and the level
        Dto.LogResult last = results.getLast();
        assertThat(last.nextSteps()).isNotEmpty().allSatisfy(n -> {
            assertThat(n.pips()).isNotEmpty();
            assertThat(n.pips()).filteredOn(p -> p.state().equals("next")).hasSizeLessThanOrEqualTo(1);
            assertThat(n.textDe()).isNotBlank();
            assertThat(n.nextDe()).isNotBlank();
        });
        assertThat(last.nextSteps()).anyMatch(n -> n.textDe().startsWith("noch ") && n.textDe().contains(" kg"));
        assertThat(results.stream().mapToInt(r -> r.level().gained()).sum()).isPositive();

        ProgressService.ProgressView view = progress.progress(USER);
        assertThat(view.started()).isTrue();
        assertThat(view.level()).isPositive();
        assertThat(last.level().value()).isEqualTo(view.level());
        assertThat(view.steps()).anyMatch(r -> r.next() != null && r.nextTextDe().startsWith("noch "));
        assertThat(view.steps()).isNotEmpty().allSatisfy(r -> {
            assertThat(r.goalDe()).isNotBlank();
            assertThat(r.percent()).isBetween(0, 100);
            assertThat(r.topDe()).startsWith("bis ");
        });
        assertThat(view.steps()).anyMatch(r -> r.gained() > 0);
        assertThat(view.curves()).isNotEmpty().allSatisfy(c -> assertThat(c.dates()).hasSameSizeAs(c.values()));
        assertThat(view.movements()).extracting(ProgressService.MovementBar::labelDe)
                .containsExactly("Knie", "Hüfte", "Ziehen", "Drücken");
        assertThat(view.movements()).anyMatch(m -> m.percent() != null && m.percent() > 0);
        assertThat(view.milestones()).extracting(ProgressService.Milestone::textDe)
                .anyMatch(t -> t.startsWith("Block 1 erstellt"));
        // EA + EB in week 1 reach the minimum of 2; so do the A/B sessions of the next week
        assertThat(view.consistency().weeks()).hasSizeGreaterThanOrEqualTo(2);
        assertThat(view.consistency().weeks().getFirst().state()).isEqualTo("ok");
        assertThat(view.consistency().streak()).isGreaterThanOrEqualTo(2);
        assertThat(view.consistency().weeks().getFirst().days().getFirst().session()).isTrue();
    }

    @Test
    @DisplayName("D21 with birth date and sex the first regular session tests sit-to-stand; the result is compared")
    void comparisonTestAfterTheProfile() {
        Dto.Session ea = service.upcoming(USER, 3).sessions().getFirst();
        service.log(USER, null, ea.id(), playAll(ea, MONDAY, 3));
        LocalDate wednesday = MONDAY.plusDays(2);
        clock.set(wednesday);
        Dto.Session eb = service.next(USER).orElseThrow();
        service.log(USER, null, eb.id(), playAll(eb, wednesday, 18));
        LocalDate friday = wednesday.plusDays(2);
        clock.set(friday);
        assertThat(service.next(USER).orElseThrow().blocks()).extracting(Dto.Block::labelDe)
                .doesNotContain("Vergleichstest");

        planning.saveProfile(USER, LocalDate.of(1983, 5, 1), at.v3rtumnus.planman.fitness.norms.Sex.MALE);
        Dto.Session a = service.next(USER).orElseThrow();
        valid("Session", a);
        // push-ups were tested in B two days ago: only sit-to-stand is due
        assertThat(a.blocks()).extracting(Dto.Block::labelDe).startsWith("Sprünge", "Vergleichstest");
        Dto.PlannedExercise test = a.blocks().get(1).exercises().getFirst();
        assertThat(test.exerciseId()).isEqualTo("sit-to-stand");
        assertThat(test.assessment().mode()).isEqualTo("MAX_REPS");
        assertThat(test.sets().getFirst().targetSeconds()).isEqualTo(60);

        Dto.LogResult result = service.log(USER, null, a.id(), playAll(a, friday, 45)).result();
        assertThat(result.engineMessagesDe()).contains("Aufstehen in 1 Minute: 45",
                "Vergleich: Aufstehen in 1 Minute: 45 · ca. 50. Perzentil (Männer 40–44, Schweiz, Strassmann 2013)");
        assertThat(jdbc.queryForMap("SELECT sit_to_stand, sit_to_stand_tested_on, push_up_max FROM fitness_profile"))
                .containsEntry("SIT_TO_STAND", 45).containsEntry("PUSH_UP_MAX", 18)
                .containsEntry("SIT_TO_STAND_TESTED_ON", java.sql.Date.valueOf(friday));
        assertThat(events.stream(PushUpTestRecorded.class)).hasSize(1);
        assertThat(service.next(USER).orElseThrow().blocks()).extracting(Dto.Block::labelDe)
                .doesNotContain("Vergleichstest");
    }

    @Test
    void footballReplacementStaysOutsideTheRotation() {
        LocalDate tuesday = MONDAY.plusDays(1);
        clock.set(tuesday);
        when(footballCalendar.actual(anyString(), any(), any())).thenReturn(Map.of(tuesday, false));
        Dto.Upcoming upcoming = service.upcoming(USER, 3);
        validResponse("/api/fitness/sessions/upcoming", "get", 200, upcoming);
        assertThat(upcoming.sessions()).extracting(Dto.Session::templateCode).containsExactly("F", "EA", "EB");
        Dto.Session f = upcoming.sessions().getFirst();
        assertThat(f.kind()).isEqualTo("REPLACEMENT");
        assertThat(f.suggestedDate()).isEqualTo(tuesday);
        assertThat(f.blocks()).extracting(Dto.Block::type).containsExactly("SUPERSET", "CIRCUIT");
        assertThat(upcoming.sessions().get(1).suggestedDate()).isAfter(tuesday);
        assertThatThrownBy(() -> service.reschedule(USER, f.id(), new Dto.RescheduleRequest(uuid(), tuesday.plusDays(1))))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(422));

        service.log(USER, null, f.id(), playAll(f, tuesday, 10));
        assertThat(events.stream(SessionCompleted.class)).singleElement()
                .satisfies(e -> assertThat(e.intervals()).isTrue());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM fitness_exercise_state", Integer.class)).isZero();
        // not offered again today; no rest day after it: the assessment stays on the next preferred day
        Dto.Upcoming after = service.upcoming(USER, 3);
        assertThat(after.sessions()).extracting(Dto.Session::templateCode).containsExactly("EA", "EB");
        assertThat(after.sessions().getFirst().sequenceNo()).isEqualTo(f.sequenceNo() + 1);
        assertThat(after.sessions().getFirst().suggestedDate()).isEqualTo(tuesday.plusDays(1));
    }

    @Test
    void rescheduleKeepsTheDateAndTheOrder() {
        Dto.Session first = service.next(USER).orElseThrow();
        LocalDate friday = MONDAY.plusDays(4);
        Dto.Week week = service.reschedule(USER, first.id(), new Dto.RescheduleRequest(uuid(), friday));
        validResponse("/api/fitness/sessions/{sessionId}/reschedule", "post", 200, week);
        assertThat(week.days()).filteredOn(d -> d.date().equals(friday)).extracting(Dto.Day::state)
                .containsExactly("SUGGESTED");
        List<Dto.Session> sessions = service.upcoming(USER, 3).sessions();
        assertThat(sessions.getFirst().suggestedDate()).isEqualTo(friday);
        assertThat(sessions.get(1).suggestedDate()).isAfterOrEqualTo(friday.plusDays(2));

        assertThatThrownBy(() -> service.reschedule(USER, first.id(),
                new Dto.RescheduleRequest(uuid(), MONDAY.minusDays(1))))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(422));
        assertThatThrownBy(() -> service.reschedule(USER, sessions.get(1).id(),
                new Dto.RescheduleRequest(uuid(), friday.plusDays(3))))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(422));
        assertThatThrownBy(() -> service.reschedule(USER, first.id(),
                new Dto.RescheduleRequest(uuid(), MONDAY.plusDays(90))))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(422));

        // a passed fixed date is dropped
        clock.set(friday.plusDays(1));
        assertThat(service.next(USER).orElseThrow().suggestedDate()).isAfter(friday);
    }

    @Test
    void restDayAfterTheLastSession() {
        Dto.Session ea = service.next(USER).orElseThrow();
        service.log(USER, null, ea.id(), playAll(ea, MONDAY, 3));
        Dto.Session eb = service.next(USER).orElseThrow();
        assertThatThrownBy(() -> service.reschedule(USER, eb.id(),
                new Dto.RescheduleRequest(uuid(), MONDAY.plusDays(1))))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(422));
    }

    @Test
    void weekWithFootballAndPause() {
        when(footballCalendar.actual(anyString(), any(), any())).thenReturn(Map.of(MONDAY.plusDays(1), true));
        when(pauseCalendar.paused(anyString(), any(), any())).thenReturn(Set.of(MONDAY.plusDays(6)));
        Dto.Week week = service.week(USER, MONDAY.plusDays(3));
        validResponse("/api/fitness/week", "get", 200, week);
        assertThat(week.isoWeek()).isEqualTo("2027-W09");
        assertThat(week.target()).isEqualTo(3);
        assertThat(week.football()).isEqualTo(new Dto.Football(true, "TUE", "PLAYED"));
        assertThat(week.days()).extracting(Dto.Day::state).containsExactly("BLOCKED_BEFORE_FOOTBALL", "FOOTBALL",
                "SUGGESTED", "REST", "SUGGESTED", "REST", "PAUSED");

        Dto.Week noFootball = service.football(USER, "2027-W10", new Dto.FootballRequest(false, null));
        validResponse("/api/fitness/weeks/{isoWeek}/football", "put", 200, noFootball);
        assertThat(noFootball.isoWeek()).isEqualTo("2027-W10");
        assertThat(noFootball.football().planned()).isFalse();
        assertThat(noFootball.days()).extracting(Dto.Day::state).doesNotContain("FOOTBALL");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM fitness_football_week", Integer.class)).isEqualTo(1);
        // back to the default: no row
        service.football(USER, "2027-W10", new Dto.FootballRequest(true, "TUE"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM fitness_football_week", Integer.class)).isZero();
        Dto.Week thursday = service.football(USER, "2027-W10", new Dto.FootballRequest(true, "THU"));
        assertThat(thursday.football()).isEqualTo(new Dto.Football(true, "THU", "UNKNOWN"));
        assertThat(thursday.days().get(3).state()).isEqualTo("FOOTBALL");

        assertThatThrownBy(() -> FitnessAppService.monday("2027-W54"))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(400));
        // 2027 has 52 ISO weeks, 2026 has 53
        assertThatThrownBy(() -> FitnessAppService.monday("2027-W53"))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(400));
        assertThat(FitnessAppService.monday("2026-W53")).isEqualTo(LocalDate.of(2026, 12, 28));
        assertThatThrownBy(() -> FitnessAppService.monday("2027-9"))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(400));
    }

    @Test
    void scheduleSettingsChangeTheWeek() {
        planning.saveSchedule(USER, new PlanningService.ScheduleForm(2, 40, Set.of(DayOfWeek.THURSDAY, DayOfWeek.MONDAY),
                false, null, true, LocalTime.of(17, 30)));
        Dto.Me me = service.me(USER, null);
        assertThat(me.settings().targetPerWeek()).isEqualTo(2);
        assertThat(me.settings().sessionMinutes()).isEqualTo(40);
        assertThat(jdbc.queryForMap("SELECT preferred_days, min_per_week, football_enabled, football_weekday,"
                + " reminders_enabled, reminder_time FROM fitness_schedule_settings")).containsEntry("PREFERRED_DAYS",
                "MON,THU").containsEntry("MIN_PER_WEEK", 2).containsEntry("FOOTBALL_ENABLED", false)
                .containsEntry("FOOTBALL_WEEKDAY", "TUE").containsEntry("REMINDERS_ENABLED", true);
        Dto.Week week = service.week(USER, MONDAY);
        assertThat(week.football().planned()).isFalse();
        assertThat(week.days()).filteredOn(d -> "SUGGESTED".equals(d.state()))
                .extracting(d -> d.date().getDayOfWeek()).isNotEmpty()
                .isSubsetOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY);

        planning.saveSchedule(USER, new PlanningService.ScheduleForm(3, 30, Set.of(DayOfWeek.WEDNESDAY), true,
                DayOfWeek.FRIDAY, false, null));
        assertThat(service.week(USER, MONDAY.plusDays(7)).football()).isEqualTo(new Dto.Football(true, "FRI", "UNKNOWN"));
        // a missing time keeps the stored one
        assertThat(jdbc.queryForObject("SELECT reminder_time FROM fitness_schedule_settings", LocalTime.class))
                .isEqualTo(LocalTime.of(17, 30));

        for (PlanningService.ScheduleForm bad : List.of(
                new PlanningService.ScheduleForm(5, 30, Set.of(DayOfWeek.MONDAY), false, null, false, null),
                new PlanningService.ScheduleForm(3, 50, Set.of(DayOfWeek.MONDAY), false, null, false, null),
                new PlanningService.ScheduleForm(3, 30, Set.of(), false, null, false, null),
                new PlanningService.ScheduleForm(3, 30, Set.of(DayOfWeek.MONDAY), true, null, false, null),
                new PlanningService.ScheduleForm(3, 30, Set.of(DayOfWeek.MONDAY), false, null, true, null))) {
            assertThatThrownBy(() -> planning.saveSchedule(USER, bad)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void trainingRemindersOnTheSuggestedDay(@Autowired TrainingReminders reminders) {
        assertThat(reminders.today()).isEmpty();
        planning.saveSchedule(USER, new PlanningService.ScheduleForm(3, 30, Set.of(DayOfWeek.WEDNESDAY,
                DayOfWeek.FRIDAY, DayOfWeek.SUNDAY), true, DayOfWeek.TUESDAY, true, LocalTime.of(17, 0)));
        LocalDate first = service.next(USER).orElseThrow().suggestedDate();
        assertThat(first).isAfter(MONDAY);
        assertThat(reminders.today()).as("nothing suggested for today").isEmpty();

        clock.set(first);
        assertThat(reminders.today()).singleElement().satisfies(r -> {
            assertThat(r.user()).isEqualTo(USER);
            assertThat(r.date()).isEqualTo(first);
            assertThat(r.titleDe()).isEqualTo(service.next(USER).orElseThrow().titleDe());
            assertThat(r.minutes()).isPositive();
            assertThat(r.done()).isFalse();
            assertThat(r.timeReached()).isTrue();
        });
        planning.saveSchedule(USER, new PlanningService.ScheduleForm(3, 30, Set.of(DayOfWeek.WEDNESDAY,
                DayOfWeek.FRIDAY, DayOfWeek.SUNDAY), true, DayOfWeek.TUESDAY, true, LocalTime.of(19, 0)));
        assertThat(reminders.today()).singleElement().satisfies(r -> assertThat(r.timeReached()).isFalse());

        when(pauseCalendar.paused(anyString(), any(), any())).thenReturn(Set.of(first));
        assertThat(reminders.today()).isEmpty();
        when(pauseCalendar.paused(anyString(), any(), any())).thenReturn(Set.of());

        Dto.Session ea = service.next(USER).orElseThrow();
        service.log(USER, null, ea.id(), playAll(ea, first, 3));
        assertThat(reminders.today()).singleElement().satisfies(r -> assertThat(r.done()).isTrue());
        assertThat(planning.recentEvents(USER, 2)).hasSize(2).extracting(e -> e.getId()).isSortedAccordingTo(
                java.util.Comparator.reverseOrder());
    }

    @Test
    void painFlagsAreStoredAndAnswered() {
        Dto.Session ea = service.next(USER).orElseThrow();
        Dto.SessionLog log = playAll(ea, MONDAY, 3);
        Dto.SessionLog withPain = new Dto.SessionLog(log.clientLogId(), log.planVersion(), null, log.startedAt(),
                log.finishedAt(), false, log.sets(), List.of(), new Dto.Feedback(6, 1,
                List.of(new Dto.NewPainFlag("SHOULDER", "RIGHT", 1, "floor-press", "beim Absenken")), List.of(),
                null), "1.0.0");
        Dto.LogResult result = service.log(USER, null, ea.id(), withPain).result();
        assertThat(result.engineMessagesDe()).contains("Schmerz gemeldet: Schulter rechts.");
        List<Dto.OpenPainFlag> open = service.openPainFlags(USER);
        validResponse("/api/fitness/pain-flags/open", "get", 200, open);
        assertThat(open).singleElement().satisfies(f -> {
            assertThat(f.textDe()).isEqualTo("Schulter rechts");
            assertThat(f.sinceDate()).isEqualTo(MONDAY);
        });
        assertThat(jdbc.queryForObject("SELECT note FROM fitness_pain_flag", String.class)).isEqualTo("beim Absenken");

        // two pain-free answers resolve it
        long flag = open.getFirst().id();
        for (int day = 2; day <= 4; day += 2) {
            clock.set(MONDAY.plusDays(day));
            Dto.Session next = service.next(USER).orElseThrow();
            Dto.SessionLog played = playAll(next, MONDAY.plusDays(day), 15);
            service.log(USER, null, next.id(), new Dto.SessionLog(played.clientLogId(), played.planVersion(), null,
                    played.startedAt(), played.finishedAt(), false, played.sets(), null,
                    new Dto.Feedback(6, 0, null, List.of(new Dto.FlagAnswer(flag, false)), null), null));
        }
        assertThat(service.openPainFlags(USER)).isEmpty();
    }

    @Test
    void badLogsAreRejected() {
        Dto.Session ea = service.next(USER).orElseThrow();
        Dto.SessionLog log = playAll(ea, MONDAY, 3);
        Dto.SetLog set = log.sets().getFirst();
        assertThatThrownBy(() -> service.log(USER, null, ea.id(), withSet(log, new Dto.SetLog(set.slotId(),
                "unknown-exercise", 1, 10, null, null, null, 2, null, set.completedAt()))))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(400));
        assertThatThrownBy(() -> service.log(USER, null, ea.id(), withSet(log, new Dto.SetLog(set.slotId(),
                set.exerciseId(), 1, 10, null, null, new Dto.BandLoad("BAND", 99999L, List.of(), java.math.BigDecimal.ONE, "HANDS", null, 1, null, "x"), 2, null,
                set.completedAt()))))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(400));
        assertThatThrownBy(() -> service.log(USER, null, ea.id(), withSet(log, new Dto.SetLog(set.slotId(),
                set.exerciseId(), 1, 10, null, null, new Dto.DumbbellLoad("DUMBBELL", null, 1, "x"), 2, null,
                set.completedAt()))))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(400));
        Dto.SessionLog backwards = new Dto.SessionLog(uuid(), 1, null, log.finishedAt(), log.startedAt(), false,
                log.sets(), null, log.feedback(), null);
        assertThatThrownBy(() -> service.log(USER, null, ea.id(), backwards))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(400));
        Dto.SessionLog future = new Dto.SessionLog(uuid(), 1, null, log.startedAt(), time(MONDAY, 19), false,
                log.sets(), null, log.feedback(), null);
        assertThatThrownBy(() -> service.log(USER, null, ea.id(), future))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.getMessage())
                        .isEqualTo("Ende liegt in der Zukunft."));
        Dto.SessionLog badPain = new Dto.SessionLog(uuid(), 1, null, log.startedAt(), log.finishedAt(), false,
                log.sets(), null, new Dto.Feedback(5, 0, List.of(new Dto.NewPainFlag("NOSE", "LEFT", 1, null, null)),
                null, null), null);
        assertThatThrownBy(() -> service.log(USER, null, ea.id(), badPain))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(400));
        assertThatThrownBy(() -> service.log(USER, null, 999_999L, log))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(404));
        // another person's session is not found
        assertThatThrownBy(() -> service.session("other", ea.id()))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(404));
    }

    @Test
    void logIdOfAnotherSessionConflicts() {
        Dto.Session ea = service.next(USER).orElseThrow();
        Dto.SessionLog log = playAll(ea, MONDAY, 3);
        service.log(USER, null, ea.id(), log);
        long eb = service.next(USER).orElseThrow().id();
        assertThatThrownBy(() -> service.log(USER, null, eb, log))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(409));
    }

    @Test
    void startedOrDoneSessionsCannotBeStartedAgainOrAreFrozen() {
        Dto.Session ea = service.next(USER).orElseThrow();
        service.log(USER, null, ea.id(), playAll(ea, MONDAY, 3));
        assertThatThrownBy(() -> service.start(USER, ea.id(), new Dto.StartRequest(time(MONDAY, 19), uuid())))
                .isInstanceOfSatisfying(FitnessProblem.class, p -> assertThat(p.status()).isEqualTo(409));
        Dto.Session done = service.session(USER, ea.id());
        valid("Session", done);
        assertThat(done.status()).isEqualTo("DONE");
    }

    @Test
    void sourcesAndPairing() {
        List<Dto.MediaSource> sources = service.sources(USER);
        validResponse("/api/fitness/sources", "get", 200, sources);
        assertThat(sources).noneMatch(m -> m.mediaUrl().endsWith(".webm"));
        assertThat(sources).filteredOn(m -> m.mediaUrl().equals("/media/fitness/c.jpg")).hasSize(2)
                .allSatisfy(m -> assertThat(m.license()).isEqualTo("CC0"));

        DeviceService.NewCode code = devices.newCode(USER);
        Dto.PairResponse paired = service.pair(new Dto.PairRequest(code.code(), "Pixel 8"), "1.0.0");
        validResponse("/api/fitness/devices/pair", "post", 201, paired);
        assertThat(paired.userDisplayName()).isEqualTo(USER);
        Dto.Me me = service.me(USER, paired.deviceId());
        assertThat(me.device()).isEqualTo(new Dto.MeDevice(paired.deviceId(), "Pixel 8"));
    }

    // --- helpers

    /** Logs every planned set as done: ramps once at the start step with RIR 2, max tests with {@code max}. */
    private Dto.SessionLog playAll(Dto.Session session, LocalDate date, int max) {
        List<Dto.SetLog> sets = new ArrayList<>();
        OffsetDateTime start = time(date, 17);
        for (Dto.Block block : session.blocks()) {
            for (Dto.PlannedExercise e : block.exercises()) {
                Dto.AssessmentProtocol protocol = e.assessment();
                if (protocol != null) {
                    switch (protocol.mode()) {
                        case "RAMP" -> sets.add(new Dto.SetLog(e.slotId(), e.exerciseId(), 1,
                                protocol.targetReps() == null ? 10 : protocol.targetReps(), null, null,
                                input(protocol.ladder().get(protocol.startIndex())), 2, protocol.startIndex(),
                                start.plusMinutes(5)));
                        case "MAX_HOLD" -> sets.add(new Dto.SetLog(e.slotId(), e.exerciseId(), 1, null, max * 10,
                                0, input(e.load()), null, null, start.plusMinutes(10)));
                        default -> sets.add(new Dto.SetLog(e.slotId(), e.exerciseId(), 1, max, null, null,
                                input(e.load()), null, null, start.plusMinutes(15)));
                    }
                    continue;
                }
                for (Dto.PlannedSet planned : e.sets()) {
                    boolean hold = planned.targetSeconds() != null;
                    sets.add(new Dto.SetLog(e.slotId(), e.exerciseId(), planned.setNo(),
                            hold ? null : planned.targetReps(), hold ? planned.targetSeconds() : null,
                            hold ? 10 : null, input(e.load()), hold ? null : planned.targetRir(), null,
                            start.plusMinutes(planned.setNo() * 5L)));
                }
            }
        }
        return new Dto.SessionLog(uuid(), session.planVersion(), time(date, 19), start, start.plusMinutes(35),
                false, sets, List.of(), new Dto.Feedback(6, 1, List.of(), List.of(), null), "1.0.0");
    }

    /** The app sends back the load it was served. */
    private static Dto.Load input(Dto.Load load) {
        return load;
    }

    private static Dto.SessionLog withSet(Dto.SessionLog log, Dto.SetLog set) {
        return new Dto.SessionLog(uuid(), log.planVersion(), null, log.startedAt(), log.finishedAt(), false,
                List.of(set), null, log.feedback(), null);
    }

    private static OffsetDateTime time(LocalDate date, int hour) {
        return date.atTime(hour, 0).atZone(ZONE).toOffsetDateTime().withOffsetSameInstant(ZoneOffset.UTC);
    }

    private static String uuid() {
        return UUID.randomUUID().toString();
    }

    private void valid(String schema, Object body) {
        OpenApiContract.assertSchema(schema, json.writeValueAsString(body));
    }

    private void validResponse(String path, String method, int status, Object body) {
        OpenApiContract.assertResponse(path, method, status, json.writeValueAsString(body));
    }

    private void validRequest(String path, String method, Object body) {
        OpenApiContract.assertRequest(path, method, json.writeValueAsString(body));
    }
}

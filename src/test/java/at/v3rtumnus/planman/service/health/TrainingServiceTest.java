package at.v3rtumnus.planman.service.health;

import at.v3rtumnus.planman.dao.*;
import at.v3rtumnus.planman.dto.health.FootballState;
import at.v3rtumnus.planman.dto.health.TrainingWeek;
import at.v3rtumnus.planman.entity.UserProfile;
import at.v3rtumnus.planman.entity.health.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.cache.CacheManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DataJpaTest
@TestPropertySource(properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class TrainingServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Vienna");
    /** A Tuesday: the football day. */
    private static final LocalDate TUESDAY = LocalDate.of(2026, 11, 10);

    @MockitoBean
    private CacheManager cacheManager;

    @Autowired
    private TestEntityManager em;
    @Autowired
    private HealthGoalRepository goalRepository;
    @Autowired
    private HealthDayRepository dayRepository;
    @Autowired
    private HealthPauseRepository pauseRepository;
    @Autowired
    private BodyMeasurementRepository measurementRepository;
    @Autowired
    private UserProfileRepository userProfileRepository;
    @Autowired
    private WorkoutRepository workoutRepository;

    private LocalDate today = TUESDAY;

    @BeforeEach
    void setUp() {
        for (String name : List.of("michael", "other")) {
            UserProfile user = new UserProfile();
            user.setUsername(name);
            user.setPassword("pw");
            em.persist(user);
        }
        loginAs("michael");
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void loginAs(String username) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(username, null, List.of()));
    }

    private HealthService health() {
        Clock clock = Clock.fixed(today.atTime(18, 0).atZone(ZONE).toInstant(), ZONE);
        return new HealthService(goalRepository, dayRepository, pauseRepository, measurementRepository,
                userProfileRepository, clock);
    }

    private TrainingService service() {
        Clock clock = Clock.fixed(today.atTime(18, 0).atZone(ZONE).toInstant(), ZONE);
        return new TrainingService(workoutRepository, dayRepository, userProfileRepository,
                health(), new TuesdaySchedule(), clock, 70);
    }

    private void goal() {
        HealthGoal goal = new HealthGoal();
        goal.setUser(userProfileRepository.findByUsername("michael").orElseThrow());
        goal.setTitle("Ziel");
        goal.setValidFrom(TUESDAY.minusDays(30));
        goal.setKcalTarget(2000);
        goal.setProteinTargetG(160);
        goal.setFootballBonusKcal(250);
        goal.setStepsTarget(6000);
        goal.setStartWeightKg(new BigDecimal("83.0"));
        goal.setTargetWeightKg(new BigDecimal("77.0"));
        goal.setTargetDate(TUESDAY.plusMonths(4));
        goal.setCreatedAt(LocalDateTime.now());
        goalRepository.save(goal);
    }

    // --- kcal ---

    @Test
    void netKcal_matchesThePlan() {
        // health.md § 1: 30 min mittel at 83 kg ≈ 250
        assertThat(TrainingService.netKcal(7, new BigDecimal("83"), 30)).isEqualTo(250);
        assertThat(TrainingService.grossKcal(7, new BigDecimal("83"), 30)).isEqualTo(290);
        assertThat(TrainingService.netKcal(0.5, new BigDecimal("83"), 30)).isZero();
    }

    @Test
    void bodyWeight_usesLatestWeight_elseDefault() {
        assertThat(service().bodyWeightKg()).isEqualByComparingTo("83");
        health().saveMeasurement(MeasurementType.WEIGHT, TUESDAY, new BigDecimal("80.0"));
        assertThat(service().bodyWeightKg()).isEqualByComparingTo("80.0");
    }

    /** A session the training app booked (FitnessHealthBridge). */
    private Workout appSession(LocalDate day) {
        Workout workout = new Workout();
        workout.setUser(userProfileRepository.findByUsername("michael").orElseThrow());
        workout.setDoneOn(day);
        workout.setType(WorkoutType.STRENGTH);
        workout.setDurationMin(35);
        workout.setIntensity(Intensity.MEDIUM);
        workout.setMet(new BigDecimal("5.0"));
        workout.setKcal(240);
        workout.setBonusKcal(190);
        workout.setKcalSource(KcalSource.MET);
        workout.setCreatedAt(LocalDateTime.now());
        return workoutRepository.save(workout);
    }

    // --- football ---

    @Test
    void football_openWhenTheScheduleSaysSo_playedAddsGoalBonus_cancelAndReset() {
        goal();
        TrainingService service = service();
        assertThat(service.footballState(TUESDAY)).isEqualTo(FootballState.OPEN);
        assertThat(service.footballState(TUESDAY.plusDays(1))).isEqualTo(FootballState.NOT_ASKED);

        Workout played = service.logFootball();
        assertThat(played.getBonusKcal()).isEqualTo(250);
        assertThat(played.getDurationMin()).isEqualTo(70);
        assertThat(played.getKcal()).isEqualTo(770);
        assertThat(service.footballState(TUESDAY)).isEqualTo(FootballState.PLAYED);

        service.logFootball();
        assertThat(service.workoutsOn(TUESDAY)).hasSize(1);

        service.cancelFootball();
        assertThat(service.footballState(TUESDAY)).isEqualTo(FootballState.CANCELLED);
        assertThat(service.workoutsOn(TUESDAY)).isEmpty();

        service.resetFootball();
        assertThat(service.footballState(TUESDAY)).isEqualTo(FootballState.OPEN);
    }

    @Test
    void football_withoutGoal_addsNothing() {
        assertThat(service().logFootball().getBonusKcal()).isZero();
    }

    @Test
    void week_countsAppSessionsAndFootballFromMonday() {
        appSession(TUESDAY.minusDays(2)); // Sunday of the week before
        appSession(TUESDAY);

        TrainingWeek week = service().week();
        assertThat(week.sessions()).isEqualTo(1);
        assertThat(week.target()).isEqualTo(3);
        assertThat(week.footballLabel()).isEqualTo("Fußball offen");

        service().cancelFootball();
        assertThat(service().week().footballLabel()).isEqualTo("Fußball fällt aus");
        service().logFootball();
        assertThat(service().week().footballLabel()).isEqualTo("Fußball gespielt");
    }

    @Test
    void delete_andRecent_onlyOwn() {
        Workout workout = appSession(TUESDAY);
        loginAs("other");
        assertThat(service().recent()).isEmpty();
        service().delete(workout.getId());
        loginAs("michael");
        assertThat(service().recent()).hasSize(1);
        service().delete(workout.getId());
        assertThat(service().recent()).isEmpty();
    }

    @Test
    void pastDay_logsOnThatDayWithThatDaysGoal() {
        goal();
        LocalDate past = TUESDAY.minusDays(7);
        TrainingService service = service();

        Workout football = service.logFootball(past);
        assertThat(football.getDoneOn()).isEqualTo(past);
        assertThat(football.getBonusKcal()).isEqualTo(250);
        assertThat(service.footballState(past)).isEqualTo(FootballState.PLAYED);
        service.cancelFootball(past);
        assertThat(service.footballState(past)).isEqualTo(FootballState.CANCELLED);
        service.resetFootball(past);
        assertThat(service.footballState(past)).isEqualTo(FootballState.OPEN);
        assertThat(service.workoutsOn(past)).isEmpty();

        assertThatThrownBy(() -> service.logFootball(TUESDAY.plusDays(1))).isInstanceOf(IllegalArgumentException.class);

        // before any goal: football adds nothing
        assertThat(service.logFootball(TUESDAY.minusDays(60)).getBonusKcal()).isZero();
    }
}

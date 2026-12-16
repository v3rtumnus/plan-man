package at.v3rtumnus.planman.service.health;

import at.v3rtumnus.planman.dao.BodyMeasurementRepository;
import at.v3rtumnus.planman.dao.HealthDayRepository;
import at.v3rtumnus.planman.dao.HealthGoalRepository;
import at.v3rtumnus.planman.dao.HealthPauseRepository;
import at.v3rtumnus.planman.dao.UserProfileRepository;
import at.v3rtumnus.planman.dao.WorkoutRepository;
import at.v3rtumnus.planman.entity.UserProfile;
import at.v3rtumnus.planman.entity.health.BodyMeasurement;
import at.v3rtumnus.planman.entity.health.HealthDay;
import at.v3rtumnus.planman.entity.health.HealthPause;
import at.v3rtumnus.planman.entity.health.Intensity;
import at.v3rtumnus.planman.entity.health.MeasurementSource;
import at.v3rtumnus.planman.entity.health.MeasurementType;
import at.v3rtumnus.planman.entity.health.Workout;
import at.v3rtumnus.planman.entity.health.WorkoutType;
import at.v3rtumnus.planman.fitness.events.PushUpTestRecorded;
import at.v3rtumnus.planman.fitness.events.SessionCompleted;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@DataJpaTest
@TestPropertySource(properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class FitnessHealthBridgeTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Vienna");
    /** A Wednesday. */
    private static final LocalDate DAY = LocalDate.of(2027, 3, 3);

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

    private FitnessHealthBridge bridge;
    private HealthService health;

    @BeforeEach
    void setUp() {
        UserProfile user = new UserProfile();
        user.setUsername("michael");
        user.setPassword("pw");
        em.persist(user);
        Clock clock = Clock.fixed(DAY.atTime(20, 0).atZone(ZONE).toInstant(), ZONE);
        health = new HealthService(goalRepository, dayRepository, pauseRepository, measurementRepository,
                userProfileRepository, clock);
        TrainingService training = new TrainingService(workoutRepository, dayRepository, userProfileRepository,
                health, mock(ActivityEstimator.class), clock, DayOfWeek.TUESDAY, 70, 2);
        bridge = new FitnessHealthBridge(workoutRepository, dayRepository, pauseRepository, measurementRepository,
                userProfileRepository, health, training, clock);
    }

    @Test
    void effortToIntensity() {
        assertThat(FitnessHealthBridge.intensity(1)).isEqualTo(Intensity.LIGHT);
        assertThat(FitnessHealthBridge.intensity(4)).isEqualTo(Intensity.LIGHT);
        assertThat(FitnessHealthBridge.intensity(5)).isEqualTo(Intensity.MEDIUM);
        assertThat(FitnessHealthBridge.intensity(7)).isEqualTo(Intensity.MEDIUM);
        assertThat(FitnessHealthBridge.intensity(8)).isEqualTo(Intensity.HARD);
    }

    @Test
    void sessionBecomesOneStrengthWorkout() {
        bridge.onSessionCompleted(new SessionCompleted("michael", DAY, 31, 7, 42));
        bridge.onSessionCompleted(new SessionCompleted("michael", DAY, 31, 7, 42));
        List<Workout> workouts = workoutRepository.findAll();
        assertThat(workouts).singleElement().satisfies(w -> {
            assertThat(w.getType()).isEqualTo(WorkoutType.STRENGTH);
            assertThat(w.label()).isEqualTo("Krafttraining");
            assertThat(w.getDoneOn()).isEqualTo(DAY);
            assertThat(w.getDurationMin()).isEqualTo(31);
            assertThat(w.getIntensity()).isEqualTo(Intensity.MEDIUM);
            assertThat(w.getMet()).isEqualByComparingTo("5.0");
            // 83 kg default: 5 MET × 83 × 31/60 ≈ 214 → 210; net (MET − 1) ≈ 172 → 170
            assertThat(w.getKcal()).isEqualTo(210);
            assertThat(w.getBonusKcal()).isEqualTo(170);
            assertThat(w.getFitnessSessionId()).isEqualTo(42L);
        });
        assertThat(dayRepository.findByUserUsernameAndDate("michael", DAY)).isPresent();
    }

    @Test
    void pushUpTestFillsAnEmptyDayOnly() {
        bridge.onPushUpTest(new PushUpTestRecorded("michael", DAY, 18));
        bridge.onPushUpTest(new PushUpTestRecorded("michael", DAY, 25));
        assertThat(measurementRepository.findAll()).singleElement().satisfies(m -> {
            assertThat(m.getType()).isEqualTo(MeasurementType.PUSH_UPS);
            assertThat(m.getMeasuredValue()).isEqualByComparingTo("18");
            assertThat(m.getSource()).isEqualTo(MeasurementSource.FITNESS);
        });
    }

    @Test
    void footballAnswersAndPausedDays() {
        UserProfile user = userProfileRepository.findByUsername("michael").orElseThrow();
        LocalDate tuesday = DAY.minusDays(1);
        LocalDate lastTuesday = tuesday.minusDays(7);
        Workout football = new Workout();
        football.setUser(user);
        football.setDoneOn(tuesday);
        football.setType(WorkoutType.FOOTBALL);
        football.setDurationMin(70);
        football.setMet(new BigDecimal("8.0"));
        football.setCreatedAt(LocalDateTime.now());
        workoutRepository.save(football);
        HealthDay cancelled = new HealthDay();
        cancelled.setUser(user);
        cancelled.setDate(lastTuesday);
        cancelled.setFootballCancelled(true);
        dayRepository.save(cancelled);
        assertThat(bridge.actual("michael", lastTuesday.minusDays(1), DAY))
                .isEqualTo(Map.of(tuesday, true, lastTuesday, false));

        HealthPause pause = new HealthPause();
        pause.setUser(user);
        pause.setStartDate(DAY.minusDays(2));
        pause.setEndDate(DAY.minusDays(1));
        pauseRepository.save(pause);
        HealthPause open = new HealthPause();
        open.setUser(user);
        open.setStartDate(DAY.plusDays(5));
        pauseRepository.save(open);
        assertThat(bridge.paused("michael", DAY.minusDays(1), DAY.plusDays(6)))
                .containsExactlyInAnyOrder(DAY.minusDays(1), DAY.plusDays(5), DAY.plusDays(6));
    }

    @Test
    void bodyWeightWithoutLogin() {
        BodyMeasurement weight = new BodyMeasurement();
        weight.setUser(userProfileRepository.findByUsername("michael").orElseThrow());
        weight.setType(MeasurementType.WEIGHT);
        weight.setMeasuredOn(DAY.minusDays(40));
        weight.setMeasuredValue(new BigDecimal("80.0"));
        weight.setSource(MeasurementSource.MANUAL);
        weight.setCreatedAt(LocalDateTime.now());
        measurementRepository.save(weight);
        assertThat(health.weightTrend("michael").latestKg()).isEqualByComparingTo("80.0");
    }
}

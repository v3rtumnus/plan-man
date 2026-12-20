package at.v3rtumnus.planman.service.health;

import at.v3rtumnus.planman.dao.BodyMeasurementRepository;
import at.v3rtumnus.planman.dao.HealthDayRepository;
import at.v3rtumnus.planman.dao.HealthPauseRepository;
import at.v3rtumnus.planman.dao.UserProfileRepository;
import at.v3rtumnus.planman.dao.WorkoutRepository;
import at.v3rtumnus.planman.entity.UserProfile;
import at.v3rtumnus.planman.entity.health.BodyMeasurement;
import at.v3rtumnus.planman.entity.health.HealthDay;
import at.v3rtumnus.planman.entity.health.HealthPause;
import at.v3rtumnus.planman.entity.health.Intensity;
import at.v3rtumnus.planman.entity.health.KcalSource;
import at.v3rtumnus.planman.entity.health.MeasurementSource;
import at.v3rtumnus.planman.entity.health.MeasurementType;
import at.v3rtumnus.planman.entity.health.Workout;
import at.v3rtumnus.planman.entity.health.WorkoutType;
import at.v3rtumnus.planman.fitness.events.FootballCalendar;
import at.v3rtumnus.planman.fitness.events.HealthPauseCalendar;
import at.v3rtumnus.planman.fitness.events.PushUpTestRecorded;
import at.v3rtumnus.planman.fitness.events.SessionCompleted;
import at.v3rtumnus.planman.fitness.events.WorkoutBooking;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The health side of the fitness module (doc/fitness/IMPLEMENTATION_PLAN.md § 2.3): books logged sessions as
 * STRENGTH workouts (the football replacement as INTERVALS) and push-up tests as measurements, and answers the football and pause ports.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FitnessHealthBridge implements FootballCalendar, HealthPauseCalendar, WorkoutBooking {

    private final WorkoutRepository workoutRepository;
    private final HealthDayRepository dayRepository;
    private final HealthPauseRepository pauseRepository;
    private final BodyMeasurementRepository measurementRepository;
    private final UserProfileRepository userProfileRepository;
    private final HealthService healthService;
    private final TrainingService trainingService;
    private final Clock clock;

    /** Effort 1–10 → intensity: ≤ 4 light (MET 3.5), 5–7 medium (5), ≥ 8 hard (6). */
    static Intensity intensity(int effort) {
        return effort <= 4 ? Intensity.LIGHT : effort <= 7 ? Intensity.MEDIUM : Intensity.HARD;
    }

    /** Called by the fitness side after the log committed, and again by its retry job until it succeeds. */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void book(SessionCompleted event) {
        if (workoutRepository.findByFitnessSessionId(event.sessionId()).isPresent()) {
            return;
        }
        UserProfile user = user(event.user());
        healthService.day(event.user(), event.date());
        Intensity intensity = intensity(event.effort());
        WorkoutType type = event.intervals() ? WorkoutType.INTERVALS : WorkoutType.STRENGTH;
        double met = type.met(intensity);
        BigDecimal kg = trainingService.bodyWeightKg(event.user());
        int minutes = Math.max(1, event.durationMin());
        Workout workout = new Workout();
        workout.setUser(user);
        workout.setDoneOn(event.date());
        workout.setType(type);
        workout.setDurationMin(minutes);
        workout.setIntensity(intensity);
        workout.setMet(BigDecimal.valueOf(met).setScale(1, RoundingMode.HALF_UP));
        workout.setKcal(TrainingService.grossKcal(met, kg, minutes));
        workout.setBonusKcal(TrainingService.netKcal(met, kg, minutes));
        workout.setKcalSource(KcalSource.MET);
        workout.setCreatedAt(LocalDateTime.now(clock));
        workout.setFitnessSessionId(event.sessionId());
        workoutRepository.save(workout);
        log.info("Fitness session {} booked as {} workout ({} min) for {}", event.sessionId(), type, minutes,
                event.user());
    }

    /** A manual entry of the same day wins; the test only fills an empty day. */
    @TransactionalEventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onPushUpTest(PushUpTestRecorded event) {
        if (measurementRepository.findByUserUsernameAndTypeAndMeasuredOn(event.user(), MeasurementType.PUSH_UPS,
                event.date()).isPresent()) {
            return;
        }
        BodyMeasurement measurement = new BodyMeasurement();
        measurement.setUser(user(event.user()));
        measurement.setType(MeasurementType.PUSH_UPS);
        measurement.setMeasuredOn(event.date());
        measurement.setMeasuredValue(BigDecimal.valueOf(event.reps()));
        measurement.setSource(MeasurementSource.FITNESS);
        measurement.setCreatedAt(LocalDateTime.now(clock));
        measurementRepository.save(measurement);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<LocalDate, Boolean> actual(String user, LocalDate from, LocalDate to) {
        Map<LocalDate, Boolean> answers = new HashMap<>();
        dayRepository.findByUserUsernameAndDateBetween(user, from, to).stream()
                .filter(HealthDay::isFootballCancelled).forEach(d -> answers.put(d.getDate(), false));
        workoutRepository.findByUserUsernameAndDoneOnBetweenOrderByDoneOnAscCreatedAtAsc(user, from, to).stream()
                .filter(w -> w.getType() == WorkoutType.FOOTBALL).forEach(w -> answers.put(w.getDoneOn(), true));
        return answers;
    }

    @Override
    @Transactional(readOnly = true)
    public Set<LocalDate> paused(String user, LocalDate from, LocalDate to) {
        Set<LocalDate> days = new HashSet<>();
        for (HealthPause pause : pauseRepository.findOverlapping(user, from, to)) {
            LocalDate start = pause.getStartDate().isBefore(from) ? from : pause.getStartDate();
            LocalDate end = pause.getEndDate() == null || pause.getEndDate().isAfter(to) ? to : pause.getEndDate();
            for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
                days.add(d);
            }
        }
        return days;
    }

    private UserProfile user(String username) {
        return userProfileRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalStateException("Unknown user " + username));
    }
}

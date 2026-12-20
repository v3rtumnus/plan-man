package at.v3rtumnus.planman.service.health;

import at.v3rtumnus.planman.dao.*;
import at.v3rtumnus.planman.dto.health.FootballState;
import at.v3rtumnus.planman.dto.health.TrainingWeek;
import at.v3rtumnus.planman.dto.health.WeightTrend;
import at.v3rtumnus.planman.entity.UserProfile;
import at.v3rtumnus.planman.entity.health.*;
import at.v3rtumnus.planman.fitness.events.TrainingSchedule;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

/** Workouts and the football question of the logged-in user. */
@Service
public class TrainingService {

    /** Used for the MET formula until a weight is entered. */
    static final BigDecimal DEFAULT_BODY_WEIGHT_KG = new BigDecimal("83");

    private final WorkoutRepository workoutRepository;
    private final HealthDayRepository dayRepository;
    private final UserProfileRepository userProfileRepository;
    private final HealthService healthService;
    private final TrainingSchedule schedule;
    private final Clock clock;
    private final int footballMinutes;

    public TrainingService(WorkoutRepository workoutRepository, HealthDayRepository dayRepository, UserProfileRepository userProfileRepository,
                           HealthService healthService, TrainingSchedule schedule, Clock clock,
                           @Value("${planman.health.football-minutes:70}") int footballMinutes) {
        this.workoutRepository = workoutRepository;
        this.dayRepository = dayRepository;
        this.userProfileRepository = userProfileRepository;
        this.healthService = healthService;
        this.schedule = schedule;
        this.clock = clock;
        this.footballMinutes = footballMinutes;
    }

    public LocalDate today() {
        return healthService.today();
    }

    public int footballMinutes() {
        return footballMinutes;
    }

    // --- kcal ---

    /** Burn above what you burn anyway (~1 MET), rounded to 10 kcal: what a session adds to the target. */
    static int netKcal(double met, BigDecimal bodyKg, int minutes) {
        return roundTo10(Math.max(0, met - 1) * bodyKg.doubleValue() * minutes / 60.0);
    }

    static int grossKcal(double met, BigDecimal bodyKg, int minutes) {
        return roundTo10(met * bodyKg.doubleValue() * minutes / 60.0);
    }

    private static int roundTo10(double kcal) {
        return (int) Math.round(kcal / 10.0) * 10;
    }

    /** Weight trend, else the latest weight, else 83 kg. */
    public BigDecimal bodyWeightKg() {
        return bodyWeightKg(username());
    }

    /** Same as {@link #bodyWeightKg()} without a login (fitness events). */
    public BigDecimal bodyWeightKg(String username) {
        WeightTrend trend = healthService.weightTrend(username);
        if (trend.trendKg() != null) {
            return trend.trendKg();
        }
        return trend.latestKg() != null ? trend.latestKg() : DEFAULT_BODY_WEIGHT_KG;
    }

    // --- logging ---

    /** Football adds the goal's flat bonus: the daily burn already assumes two-thirds of it. */
    @Transactional
    public Workout logFootball() {
        return logFootball(healthService.today());
    }

    /** Uses the football bonus of the goal in force on {@code date}. */
    @Transactional
    public Workout logFootball(LocalDate date) {
        checkDate(date);
        UserProfile user = currentUser();
        workoutRepository.findByUserUsernameAndDoneOnOrderByCreatedAtAsc(user.getUsername(), date).stream()
                .filter(w -> w.getType() == WorkoutType.FOOTBALL)
                .forEach(workoutRepository::delete);
        HealthDay day = healthService.day(date);
        day.setFootballCancelled(false);
        dayRepository.save(day);
        int bonus = day.getGoal() != null ? day.getGoal().getFootballBonusKcal() : 0;
        double met = WorkoutType.FOOTBALL.met(Intensity.MEDIUM);
        return save(date, WorkoutType.FOOTBALL, null, footballMinutes, Intensity.MEDIUM, met,
                grossKcal(met, bodyWeightKg(), footballMinutes), bonus, KcalSource.MET);
    }

    @Transactional
    public void cancelFootball() {
        cancelFootball(healthService.today());
    }

    @Transactional
    public void cancelFootball(LocalDate date) {
        checkDate(date);
        resetFootball(date);
        HealthDay day = healthService.day(date);
        day.setFootballCancelled(true);
        dayRepository.save(day);
    }

    /** "Ändern": back to the open question. */
    @Transactional
    public void resetFootball() {
        resetFootball(healthService.today());
    }

    @Transactional
    public void resetFootball(LocalDate date) {
        workoutRepository.findByUserUsernameAndDoneOnOrderByCreatedAtAsc(username(), date).stream()
                .filter(w -> w.getType() == WorkoutType.FOOTBALL)
                .forEach(workoutRepository::delete);
        HealthDay day = healthService.day(date);
        day.setFootballCancelled(false);
        dayRepository.save(day);
    }

    @Transactional
    public void delete(Long workoutId) {
        workoutRepository.findByIdAndUserUsername(workoutId, username()).ifPresent(workoutRepository::delete);
    }

    private Workout save(LocalDate date, WorkoutType type, String title, int minutes, Intensity intensity, double met,
                         int kcal, int bonus, KcalSource source) {
        checkDate(date);
        healthService.day(date);
        Workout workout = new Workout();
        workout.setUser(currentUser());
        workout.setDoneOn(date);
        workout.setType(type);
        workout.setTitle(title);
        workout.setDurationMin(minutes);
        workout.setIntensity(intensity);
        workout.setMet(BigDecimal.valueOf(met).setScale(1, RoundingMode.HALF_UP));
        workout.setKcal(kcal);
        workout.setBonusKcal(bonus);
        workout.setKcalSource(source);
        workout.setCreatedAt(LocalDateTime.now(clock));
        return workoutRepository.save(workout);
    }

    private void checkDate(LocalDate date) {
        if (date.isAfter(healthService.today())) {
            throw new IllegalArgumentException("Das Datum darf nicht in der Zukunft liegen");
        }
    }

    // --- reading ---

    public List<Workout> recent() {
        return workoutRepository.findTop10ByUserUsernameOrderByDoneOnDescCreatedAtDesc(username());
    }

    public List<Workout> workoutsOn(LocalDate date) {
        return workoutRepository.findByUserUsernameAndDoneOnOrderByCreatedAtAsc(username(), date);
    }

    /** The football card on Heute: asked when the training schedule plans football, shown any day once answered. */
    public FootballState footballState(LocalDate date) {
        boolean played = workoutsOn(date).stream().anyMatch(w -> w.getType() == WorkoutType.FOOTBALL);
        if (played) {
            return FootballState.PLAYED;
        }
        boolean cancelled = dayRepository.findByUserUsernameAndDate(username(), date)
                .map(HealthDay::isFootballCancelled).orElse(false);
        if (cancelled) {
            return FootballState.CANCELLED;
        }
        return schedule.footballPlanned(username(), date) ? FootballState.OPEN : FootballState.NOT_ASKED;
    }

    /** Sessions from the training app (strength and the football replacement) and football, Monday to Sunday. */
    public TrainingWeek week() {
        String user = username();
        LocalDate today = healthService.today();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<Workout> workouts = workoutRepository.findByUserUsernameAndDoneOnBetweenOrderByDoneOnAscCreatedAtAsc(
                user, monday, monday.plusDays(6));
        int sessions = (int) workouts.stream().filter(w -> w.getType().fromTrainingApp()).count();
        boolean played = workouts.stream().anyMatch(w -> w.getType() == WorkoutType.FOOTBALL);
        boolean cancelled = !played && dayRepository.findByUserUsernameAndDateBetween(user, monday, monday.plusDays(6))
                .stream().anyMatch(HealthDay::isFootballCancelled);
        boolean planned = monday.datesUntil(monday.plusDays(7)).anyMatch(d -> schedule.footballPlanned(user, d));
        FootballState football = played ? FootballState.PLAYED : cancelled ? FootballState.CANCELLED
                : planned ? FootballState.OPEN : FootballState.NOT_ASKED;
        return new TrainingWeek(sessions, schedule.targetPerWeek(user), football);
    }

    private String username() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }

    private UserProfile currentUser() {
        return userProfileRepository.findByUsername(username())
                .orElseThrow(() -> new IllegalStateException("Unknown user " + username()));
    }
}

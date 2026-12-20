package at.v3rtumnus.planman.fitness.planning;

import at.v3rtumnus.planman.fitness.engine.Scheduler;
import at.v3rtumnus.planman.fitness.events.TrainingSchedule;
import at.v3rtumnus.planman.fitness.planning.entity.FootballWeek;
import at.v3rtumnus.planman.fitness.planning.entity.ScheduleSettings;
import at.v3rtumnus.planman.fitness.planning.repo.FootballWeekRepository;
import at.v3rtumnus.planman.fitness.planning.repo.ScheduleSettingsRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;

/**
 * The schedule settings for the health module. Reads the rows only (no {@link PlanningService}): health's
 * {@code TrainingService} uses it, and {@code PlanningService} depends on health's calendar ports.
 */
@Service
@RequiredArgsConstructor
public class TrainingScheduleService implements TrainingSchedule {

    private final ScheduleSettingsRepository settingsRepository;
    private final FootballWeekRepository footballWeekRepository;

    @Override
    @Transactional(readOnly = true)
    public boolean footballPlanned(String user, LocalDate date) {
        ScheduleSettings settings = settings(user);
        if (!settings.isFootballEnabled()) {
            return false;
        }
        DayOfWeek weekday = Weekdays.parse(settings.getFootballWeekday());
        FootballWeek week = footballWeekRepository.findById(new FootballWeek.Key(user, Scheduler.isoWeek(date)))
                .orElse(null);
        if (week != null) {
            return week.isPlanned()
                    && date.getDayOfWeek() == (week.getWeekday() == null ? weekday : Weekdays.parse(week.getWeekday()));
        }
        return date.getDayOfWeek() == weekday;
    }

    @Override
    @Transactional(readOnly = true)
    public int targetPerWeek(String user) {
        return settings(user).getTargetPerWeek();
    }

    private ScheduleSettings settings(String user) {
        return settingsRepository.findById(user).orElseGet(ScheduleSettings::new);
    }
}

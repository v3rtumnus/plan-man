package at.v3rtumnus.planman.fitness.planning;

import at.v3rtumnus.planman.fitness.engine.PlannedSession;
import at.v3rtumnus.planman.fitness.events.TrainingReminders;
import at.v3rtumnus.planman.fitness.planning.entity.FitnessSession;
import at.v3rtumnus.planman.fitness.planning.entity.ScheduleSettings;
import at.v3rtumnus.planman.fitness.planning.entity.SessionStatus;
import at.v3rtumnus.planman.fitness.planning.repo.FitnessSessionRepository;
import at.v3rtumnus.planman.fitness.planning.repo.ScheduleSettingsRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/** Who should train today (D10): reminders on, no Pause, the next session suggested for today. */
@Service
@RequiredArgsConstructor
public class TrainingReminderService implements TrainingReminders {

    private final ScheduleSettingsRepository settingsRepository;
    private final FitnessSessionRepository sessionRepository;
    private final PlanningService planning;

    /** Refreshes the queue of each person first, so the suggested date is current. */
    @Override
    @Transactional
    public List<Reminder> today() {
        LocalDate today = planning.today();
        List<Reminder> reminders = new ArrayList<>();
        for (ScheduleSettings settings : settingsRepository.findByRemindersEnabledTrue()) {
            String user = settings.getUserProfileId();
            if (planning.paused(user)) {
                continue;
            }
            boolean done = sessionRepository.findByUserProfileIdAndStatusInOrderBySequenceNo(user,
                    EnumSet.of(SessionStatus.DONE)).stream().anyMatch(s -> today.equals(s.getDoneOn()));
            if (done) {
                reminders.add(new Reminder(user, today, null, 0, true, false));
                continue;
            }
            List<FitnessSession> queue = planning.upcoming(user);
            if (queue.isEmpty() || queue.getFirst().getStatus() != SessionStatus.PLANNED
                    || !today.equals(queue.getFirst().getSuggestedDate())) {
                continue;
            }
            PlannedSession plan = PlanningService.plan(queue.getFirst());
            boolean timeReached = settings.getReminderTime() == null
                    || !planning.now().toLocalTime().isBefore(settings.getReminderTime());
            reminders.add(new Reminder(user, today, plan.titleDe(), plan.estimatedMinutes(), false, timeReached));
        }
        return reminders;
    }
}

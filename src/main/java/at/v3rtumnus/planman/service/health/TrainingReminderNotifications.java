package at.v3rtumnus.planman.service.health;

import at.v3rtumnus.planman.entity.notification.NotificationRule;
import at.v3rtumnus.planman.entity.notification.NotificationSeverity;
import at.v3rtumnus.planman.fitness.events.TrainingReminders;
import at.v3rtumnus.planman.service.notification.NotificationEvaluator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * *Training heute* (D10): on the day the next session is suggested, from the time set on *Training → Einstellungen*,
 * until it is done (then the open one is marked read). A health rule, so it shares the two health pushes a day.
 */
@Component
@RequiredArgsConstructor
public class TrainingReminderNotifications implements NotificationEvaluator {

    public static final String TRAINING = "HEALTH_TRAINING";

    private final TrainingReminders reminders;
    private final HealthNudgeNotifications.Nudges nudges;

    @Override
    public String ruleType() {
        return TRAINING;
    }

    @Override
    public List<NotificationCandidate> evaluate(NotificationRule rule) {
        List<NotificationCandidate> candidates = new ArrayList<>();
        for (TrainingReminders.Reminder r : reminders.today()) {
            String key = "training-" + r.date();
            if (r.done()) {
                nudges.resolve(rule, key);
            } else if (r.timeReached()) {
                candidates.add(new NotificationCandidate("Training heute", r.titleDe() + " · ≈ " + r.minutes() + " min",
                        NotificationSeverity.INFO, key, "/training/week", List.of(), nudges.pushAllowed(r.user()),
                        r.user()));
            }
        }
        return candidates;
    }
}

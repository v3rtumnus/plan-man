package at.v3rtumnus.planman.service.health;

import at.v3rtumnus.planman.entity.notification.NotificationRule;
import at.v3rtumnus.planman.entity.notification.NotificationSeverity;
import at.v3rtumnus.planman.fitness.events.TrainingReminders;
import at.v3rtumnus.planman.fitness.events.TrainingReminders.Reminder;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TrainingReminderNotificationsTest {

    private static final LocalDate DAY = LocalDate.of(2027, 3, 3);

    private final TrainingReminders reminders = mock(TrainingReminders.class);
    private final HealthNudgeNotifications.Nudges nudges = mock(HealthNudgeNotifications.Nudges.class);
    private final NotificationRule rule = new NotificationRule();
    private final TrainingReminderNotifications evaluator = new TrainingReminderNotifications(reminders, nudges);

    @Test
    void remindsOnceTheTimeIsReached() {
        when(reminders.today()).thenReturn(List.of(new Reminder("michael", DAY, "Plan A", 31, false, true),
                new Reminder("aga", DAY, "Plan B", 25, false, false)));
        when(nudges.pushAllowed("michael")).thenReturn(true);

        assertThat(evaluator.ruleType()).isEqualTo("HEALTH_TRAINING");
        assertThat(evaluator.evaluate(rule)).singleElement().satisfies(c -> {
            assertThat(c.title()).isEqualTo("Training heute");
            assertThat(c.message()).isEqualTo("Plan A · ≈ 31 min");
            assertThat(c.severity()).isEqualTo(NotificationSeverity.INFO);
            assertThat(c.periodKey()).isEqualTo("training-2027-03-03");
            assertThat(c.url()).isEqualTo("/training/week");
            assertThat(c.push()).isTrue();
            assertThat(c.recipient()).isEqualTo("michael");
        });
        verify(nudges, never()).resolve(rule, "training-2027-03-03");
    }

    @Test
    void overThePushCapItLandsInTheInboxOnly() {
        when(reminders.today()).thenReturn(List.of(new Reminder("michael", DAY, "Plan A", 31, false, true)));
        when(nudges.pushAllowed("michael")).thenReturn(false);
        assertThat(evaluator.evaluate(rule)).singleElement().satisfies(c -> assertThat(c.push()).isFalse());
    }

    @Test
    void doneMarksTheOpenReminderRead() {
        when(reminders.today()).thenReturn(List.of(new Reminder("michael", DAY, null, 0, true, false)));
        assertThat(evaluator.evaluate(rule)).isEmpty();
        verify(nudges).resolve(rule, "training-2027-03-03");
    }
}

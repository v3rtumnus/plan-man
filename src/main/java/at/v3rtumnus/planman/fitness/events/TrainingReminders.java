package at.v3rtumnus.planman.fitness.events;

import java.time.LocalDate;
import java.util.List;

/** Port for the health module's reminder rule *Training heute* (D10). */
public interface TrainingReminders {

    /**
     * A person with reminders on and the next session suggested for today.
     *
     * @param done        trained today already: an open reminder can be marked read
     * @param timeReached the reminder time has passed
     */
    record Reminder(String user, LocalDate date, String titleDe, int minutes, boolean done, boolean timeReached) {
    }

    /** Today's reminders; nobody during a <i>Pause</i>. */
    List<Reminder> today();
}

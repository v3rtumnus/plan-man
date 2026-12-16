package at.v3rtumnus.planman.fitness.events;

import java.time.LocalDate;

/** A push-up test ran in a session; the health module stores it as a PUSH_UPS measurement. */
public record PushUpTestRecorded(String user, LocalDate date, int reps) {
}

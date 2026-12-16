package at.v3rtumnus.planman.fitness.events;

import java.time.LocalDate;

/**
 * A training session was logged (§ 2.3). The health module books it as a workout of type STRENGTH, once per
 * {@code sessionId}. Published inside the log transaction; listeners act after commit.
 */
public record SessionCompleted(String user, LocalDate date, int durationMin, int effort, long sessionId) {
}

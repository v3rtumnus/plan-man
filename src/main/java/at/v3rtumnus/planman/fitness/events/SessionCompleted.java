package at.v3rtumnus.planman.fitness.events;

import java.time.LocalDate;

/**
 * A training session was logged (§ 2.3). The health module books it as a workout, once per {@code sessionId}: of
 * type STRENGTH, or as an interval workout for the football replacement ({@code intervals}). Published inside the
 * log transaction; listeners act after commit.
 */
public record SessionCompleted(String user, LocalDate date, int durationMin, int effort, long sessionId,
                               boolean intervals) {

    public SessionCompleted(String user, LocalDate date, int durationMin, int effort, long sessionId) {
        this(user, date, durationMin, effort, sessionId, false);
    }
}

package at.v3rtumnus.planman.fitness.api;

import at.v3rtumnus.planman.fitness.engine.PlannedSession;
import at.v3rtumnus.planman.fitness.engine.SessionKind;
import at.v3rtumnus.planman.fitness.events.SessionCompleted;
import at.v3rtumnus.planman.fitness.events.WorkoutBooking;
import at.v3rtumnus.planman.fitness.logging.LogService;
import at.v3rtumnus.planman.fitness.logging.entity.SessionLogEntity;
import at.v3rtumnus.planman.fitness.planning.PlanningService;
import at.v3rtumnus.planman.fitness.planning.entity.FitnessSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDateTime;

/**
 * Books logged sessions as health workouts after the log committed, and retries the ones that failed (D20): every
 * 15 minutes, logs older than 5 minutes and younger than 7 days without {@code booked_at}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WorkoutBookingDispatcher {

    static final int RETRY_AFTER_MIN = 5;
    static final int RETRY_DAYS = 7;

    private final WorkoutBooking booking;
    private final LogService logs;
    private final PlanningService planning;

    @TransactionalEventListener
    public void onCompleted(SessionCompleted completed) {
        book(completed);
    }

    @Scheduled(initialDelayString = "PT2M", fixedDelayString = "PT15M")
    public void retry() {
        LocalDateTime now = planning.now();
        for (SessionLogEntity row : logs.unbooked(now.minusDays(RETRY_DAYS), now.minusMinutes(RETRY_AFTER_MIN))) {
            try {
                book(completed(row));
            } catch (RuntimeException e) {
                log.warn("Fitness session {}: workout booking retry failed: {}", row.getSessionId(), e.toString());
            }
        }
    }

    /** {@code true} once booked; a failure stays for the next retry. */
    boolean book(SessionCompleted completed) {
        try {
            booking.book(completed);
        } catch (RuntimeException e) {
            log.warn("Fitness session {}: workout booking failed, retried later: {}", completed.sessionId(),
                    e.toString());
            return false;
        }
        logs.markBooked(completed.sessionId(), planning.now());
        return true;
    }

    private SessionCompleted completed(SessionLogEntity row) {
        FitnessSession session = planning.session(row.getUserProfileId(), row.getSessionId());
        PlannedSession plan = PlanningService.plan(session);
        int minutes = Math.min(row.getDurationMin(), FitnessAppService.bookingCap(plan));
        return new SessionCompleted(row.getUserProfileId(), row.getFinishedAt().toLocalDate(), minutes,
                row.getEffort(), row.getSessionId(), session.getKind() == SessionKind.REPLACEMENT);
    }
}

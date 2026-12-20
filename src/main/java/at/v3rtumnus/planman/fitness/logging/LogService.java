package at.v3rtumnus.planman.fitness.logging;

import at.v3rtumnus.planman.fitness.events.PushUpTestRecorded;
import at.v3rtumnus.planman.fitness.events.SessionCompleted;
import at.v3rtumnus.planman.fitness.logging.entity.SessionLogEntity;
import at.v3rtumnus.planman.fitness.logging.entity.SetLogEntity;
import at.v3rtumnus.planman.fitness.logging.repo.SessionLogRepository;
import at.v3rtumnus.planman.fitness.logging.repo.SetLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Session logs (§ 6.3): stored once per {@code clientLogId} with the answer given, so a repeated upload gets the same
 * answer. Publishes {@link SessionCompleted} (and {@link PushUpTestRecorded}) for the health module.
 */
@Service
@RequiredArgsConstructor
public class LogService {

    private final SessionLogRepository logRepository;
    private final SetLogRepository setRepository;
    private final ApplicationEventPublisher events;

    @Transactional(readOnly = true)
    public Optional<SessionLogEntity> find(String user, String clientLogId) {
        return logRepository.findByUserProfileIdAndClientLogId(user, clientLogId);
    }

    /** Inserts the log (flushed, so a concurrent duplicate fails here) and its sets. */
    @Transactional
    public SessionLogEntity store(SessionLogEntity log, List<SetLogEntity> sets) {
        if (log.getResultJson() == null) {
            log.setResultJson("{}");
        }
        SessionLogEntity saved = logRepository.saveAndFlush(log);
        sets.forEach(s -> s.setLogId(saved.getId()));
        setRepository.saveAll(sets);
        return saved;
    }

    @Transactional
    public void storeResult(SessionLogEntity log, String resultJson) {
        log.setResultJson(resultJson);
        logRepository.save(log);
    }

    @Transactional(readOnly = true)
    public List<SetLogEntity> sets(long logId) {
        return setRepository.findByLogIdOrderById(logId);
    }

    /** Logs received between {@code from} and {@code to} that are not booked as a workout yet. */
    @Transactional(readOnly = true)
    public List<SessionLogEntity> unbooked(LocalDateTime from, LocalDateTime to) {
        return logRepository.findByBookedAtIsNullAndReceivedAtBetweenOrderById(from, to);
    }

    /** Own transaction: called after the log transaction committed. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markBooked(long sessionId, LocalDateTime at) {
        logRepository.findBySessionId(sessionId).ifPresent(log -> {
            log.setBookedAt(at);
            logRepository.save(log);
        });
    }

    /** Health books it after the commit ({@code WorkoutBookingDispatcher}). */
    public void completed(SessionCompleted completed, PushUpTestRecorded pushUps) {
        events.publishEvent(completed);
        if (pushUps != null) {
            events.publishEvent(pushUps);
        }
    }
}

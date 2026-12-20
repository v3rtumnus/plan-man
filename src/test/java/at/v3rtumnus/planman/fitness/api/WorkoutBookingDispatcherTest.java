package at.v3rtumnus.planman.fitness.api;

import at.v3rtumnus.planman.fitness.engine.PlannedSession;
import at.v3rtumnus.planman.fitness.engine.SessionKind;
import at.v3rtumnus.planman.fitness.events.SessionCompleted;
import at.v3rtumnus.planman.fitness.events.WorkoutBooking;
import at.v3rtumnus.planman.fitness.logging.LogService;
import at.v3rtumnus.planman.fitness.logging.entity.SessionLogEntity;
import at.v3rtumnus.planman.fitness.planning.PlanningService;
import at.v3rtumnus.planman.fitness.planning.entity.FitnessSession;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkoutBookingDispatcherTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2027, 3, 1, 20, 0);

    private final WorkoutBooking booking = mock(WorkoutBooking.class);
    private final LogService logs = mock(LogService.class);
    private final PlanningService planning = mock(PlanningService.class);
    private final WorkoutBookingDispatcher dispatcher = new WorkoutBookingDispatcher(booking, logs, planning);

    @Test
    @DisplayName("D20 a failed booking stays unbooked; the retry books it from the stored log, capped")
    void failedBookingIsRetried() {
        when(planning.now()).thenReturn(NOW);
        SessionCompleted completed = new SessionCompleted("michael", NOW.toLocalDate(), 35, 6, 7L, true);
        doThrow(new IllegalStateException("db down")).when(booking).book(completed);

        dispatcher.onCompleted(completed);
        verify(logs, never()).markBooked(anyLong(), any());

        SessionLogEntity row = new SessionLogEntity();
        row.setSessionId(7L);
        row.setUserProfileId("michael");
        row.setFinishedAt(NOW.minusHours(1));
        row.setDurationMin(300);
        row.setEffort(6);
        when(logs.unbooked(NOW.minusDays(7), NOW.minusMinutes(5))).thenReturn(List.of(row));
        FitnessSession session = new FitnessSession();
        session.setKind(SessionKind.REPLACEMENT);
        when(planning.session("michael", 7L)).thenReturn(session);
        PlannedSession plan = new PlannedSession(1, SessionKind.REPLACEMENT, "F", "Ersatz", LocalDate.now(),
                Set.of(), List.of(), List.of(), null, List.of(), 25);
        try (MockedStatic<PlanningService> statics = mockStatic(PlanningService.class)) {
            statics.when(() -> PlanningService.plan(session)).thenReturn(plan);
            dispatcher.retry();
        }

        verify(booking).book(new SessionCompleted("michael", NOW.toLocalDate(), 50, 6, 7L, true));
        verify(logs).markBooked(7L, NOW);
    }
}

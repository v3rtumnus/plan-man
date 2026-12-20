package at.v3rtumnus.planman.fitness.events;

/**
 * Port to the health module: books a logged session as a workout. Idempotent per {@code sessionId}; throws if the
 * booking failed, so the fitness side retries it.
 */
public interface WorkoutBooking {

    void book(SessionCompleted completed);
}

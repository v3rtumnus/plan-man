package at.v3rtumnus.planman.fitness.events;

import java.time.LocalDate;
import java.util.Map;

/** Port to the health module: football as answered there (<i>Gespielt</i> = true, <i>Fällt aus</i> = false). */
public interface FootballCalendar {

    /** Answered days between {@code from} and {@code to} (inclusive); days without an answer are missing. */
    Map<LocalDate, Boolean> actual(String user, LocalDate from, LocalDate to);
}

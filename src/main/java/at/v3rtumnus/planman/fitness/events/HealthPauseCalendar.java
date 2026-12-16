package at.v3rtumnus.planman.fitness.events;

import java.time.LocalDate;
import java.util.Set;

/** Port to the health module: days of a <i>Pause</i> (no sessions suggested, nothing counts as missed). */
public interface HealthPauseCalendar {

    /** Paused days between {@code from} and {@code to} (inclusive). */
    Set<LocalDate> paused(String user, LocalDate from, LocalDate to);
}

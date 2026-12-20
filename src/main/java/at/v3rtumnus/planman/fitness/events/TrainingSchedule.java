package at.v3rtumnus.planman.fitness.events;

import java.time.LocalDate;

/**
 * Port for the health module: the training schedule from *Training → Einstellungen* is the one source of the
 * football weekday and the weekly session target (D20).
 */
public interface TrainingSchedule {

    /** Football planned on {@code date}: the default weekday or the week's override; false when switched off. */
    boolean footballPlanned(String user, LocalDate date);

    /** Sessions a week the plan aims at. */
    int targetPerWeek(String user);
}

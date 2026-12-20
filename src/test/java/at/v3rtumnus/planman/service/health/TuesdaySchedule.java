package at.v3rtumnus.planman.service.health;

import at.v3rtumnus.planman.fitness.events.TrainingSchedule;

import java.time.DayOfWeek;
import java.time.LocalDate;

/** Football on Tuesdays, 3 sessions a week: the training schedule's defaults. */
public class TuesdaySchedule implements TrainingSchedule {

    @Override
    public boolean footballPlanned(String user, LocalDate date) {
        return date.getDayOfWeek() == DayOfWeek.TUESDAY;
    }

    @Override
    public int targetPerWeek(String user) {
        return 3;
    }
}

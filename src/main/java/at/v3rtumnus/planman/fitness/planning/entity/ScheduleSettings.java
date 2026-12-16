package at.v3rtumnus.planman.fitness.planning.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalTime;

/** When a person wants to train (§ 3.2); created with the defaults on first use. */
@Entity
@Table(name = "FITNESS_SCHEDULE_SETTINGS")
@Getter
@Setter
public class ScheduleSettings {

    @Id
    private String userProfileId;

    private int targetPerWeek = 3;

    private int minPerWeek = 2;

    /** Comma-separated, e.g. {@code WED,FRI,SUN}. */
    private String preferredDays = "WED,FRI,SUN";

    private int sessionMinutes = 30;

    private boolean footballEnabled = true;

    /** {@code MON} … {@code SUN}. */
    private String footballWeekday = "TUE";

    private LocalTime reminderTime;

    private boolean remindersEnabled;
}

package at.v3rtumnus.planman.fitness.planning.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

/** A week whose football differs from the default weekday ({@code 2027-W09}). */
@Entity
@Table(name = "FITNESS_FOOTBALL_WEEK")
@IdClass(FootballWeek.Key.class)
@Getter
@Setter
public class FootballWeek {

    @Id
    private String userProfileId;

    @Id
    private String isoWeek;

    private boolean planned;

    /** {@code MON} … {@code SUN}; null when not planned. */
    private String weekday;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private String userProfileId;
        private String isoWeek;
    }
}

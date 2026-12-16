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
import java.time.LocalDate;

/** A rung whose unlock rule held once ({@code READY}). */
@Entity
@Table(name = "FITNESS_UNLOCKED_RUNG")
@IdClass(UnlockedRung.Key.class)
@Getter
@Setter
public class UnlockedRung {

    @Id
    private String userProfileId;

    @Id
    private long exerciseId;

    private LocalDate unlockedOn;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private String userProfileId;
        private long exerciseId;
    }
}

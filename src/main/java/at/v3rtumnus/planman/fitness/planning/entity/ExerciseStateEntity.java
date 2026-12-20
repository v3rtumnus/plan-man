package at.v3rtumnus.planman.fitness.planning.entity;

import at.v3rtumnus.planman.fitness.engine.Technique;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;

/** The engine's memory per exercise and person ({@link at.v3rtumnus.planman.fitness.engine.ExerciseState}). */
@Entity
@Table(name = "FITNESS_EXERCISE_STATE")
@IdClass(ExerciseStateEntity.Key.class)
@Getter
@Setter
public class ExerciseStateEntity {

    @Id
    private String userProfileId;

    @Id
    private long exerciseId;

    private BigDecimal dumbbellKg;

    private Long bandLevelId;

    private Integer bandGrip;

    private String variationLabel;

    private Integer targetReps;

    private Integer targetSeconds;

    private int repMin;

    private int repMax;

    @Enumerated(EnumType.STRING)
    private Technique technique;

    private BigDecimal bestE1rm;

    private int stallCount;

    private int missCount;

    private int exposures;

    private LocalDate lastProgressOn;

    private boolean calibrating;

    /** Block in which a stall switched the rep range (phase 2a, once per block). */
    private Integer rangeSwitchedBlock;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private String userProfileId;
        private long exerciseId;
    }
}

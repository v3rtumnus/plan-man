package at.v3rtumnus.planman.fitness.catalog.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** A muscle group an exercise loads: factor 1.0 primary, 0.5 secondary. */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ExerciseMuscle {

    @Column(name = "MUSCLE_GROUP")
    private String muscleGroup;

    private BigDecimal factor;
}

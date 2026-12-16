package at.v3rtumnus.planman.fitness.planning.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

/** Engine memory that belongs to no exercise: the last push-up test. */
@Entity
@Table(name = "FITNESS_PROFILE")
@Getter
@Setter
public class FitnessProfile {

    @Id
    private String userProfileId;

    private Integer pushUpMax;

    private LocalDate pushUpTestedOn;
}

package at.v3rtumnus.planman.fitness.planning.entity;

import at.v3rtumnus.planman.fitness.norms.Sex;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

/** Engine memory that belongs to no exercise: the last comparison tests, and birth date and sex for their norms. */
@Entity
@Table(name = "FITNESS_PROFILE")
@Getter
@Setter
public class FitnessProfile {

    @Id
    private String userProfileId;

    private Integer pushUpMax;

    private LocalDate pushUpTestedOn;

    private Integer sitToStand;

    private LocalDate sitToStandTestedOn;

    private LocalDate birthDate;

    @Enumerated(EnumType.STRING)
    private Sex sex;
}

package at.v3rtumnus.planman.fitness.norms;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * One cell of a published norm table (seeded by changelog 1_56): the least value for a rating ({@code category},
 * push-ups) or the value at a percentile (sit-to-stand), per sex and age group.
 */
@Entity
@Table(name = "FITNESS_NORM")
@Getter
@Setter
public class FitnessNorm {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    private NormTest test;

    @Enumerated(EnumType.STRING)
    private Sex sex;

    private int ageFrom;

    private int ageTo;

    private String category;

    private BigDecimal percentile;

    private int minValue;
}

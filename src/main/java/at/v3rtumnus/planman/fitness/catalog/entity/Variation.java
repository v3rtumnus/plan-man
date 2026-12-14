package at.v3rtumnus.planman.fitness.catalog.entity;

import at.v3rtumnus.planman.fitness.engine.VariationKind;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/** Edge of the variation graph; drives stall, ceiling and pain regressions. */
@Entity
@Table(name = "FITNESS_VARIATION")
@Getter
@Setter
public class Variation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "FROM_EXERCISE_ID")
    private Exercise from;

    @ManyToOne(optional = false)
    @JoinColumn(name = "TO_EXERCISE_ID")
    private Exercise to;

    @Enumerated(EnumType.STRING)
    private VariationKind kind;

    /** Start load of {@code to} ≈ factor × load of {@code from}; null between load models. */
    private BigDecimal loadFactor;

    /** JSON array of body locations the target spares, e.g. ["SHOULDER"]. */
    private String relieves;
}

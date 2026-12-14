package at.v3rtumnus.planman.fitness.catalog.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/** One weight an adjustable dumbbell can be set to; loads are always one of the active steps. */
@Entity
@Table(name = "FITNESS_DUMBBELL_STEP")
@Getter
@Setter
public class DumbbellStep {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "EQUIPMENT_ID")
    private Equipment equipment;

    private BigDecimal kg;

    private boolean active = true;
}

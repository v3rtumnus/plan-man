package at.v3rtumnus.planman.fitness.planning.entity;

import at.v3rtumnus.planman.fitness.engine.MovementPattern;
import at.v3rtumnus.planman.fitness.engine.Priority;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** One exercise of a superset in a plan; {@code sets} are its rounds. */
@Entity
@Table(name = "FITNESS_TEMPLATE_SLOT")
@Getter
@Setter
public class PlanSlot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "TEMPLATE_ID")
    private PlanTemplate template;

    private int position;

    private int supersetGroup;

    @Enumerated(EnumType.STRING)
    private MovementPattern pattern;

    private String trackCode;

    @Enumerated(EnumType.STRING)
    private Priority priority;

    private long exerciseId;

    private int sets;

    private Integer repMin;

    private Integer repMax;

    private int rirTarget;

    private Integer restSeconds;
}

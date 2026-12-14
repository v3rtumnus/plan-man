package at.v3rtumnus.planman.fitness.catalog.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** Something equipment provides and exercises require (DUMBBELL, SOFA_EDGE, PULLUP_BAR, …). */
@Entity
@Table(name = "FITNESS_CAPABILITY")
@Getter
@Setter
public class Capability {

    @Id
    private String code;

    private String labelDe;

    private int sort;
}

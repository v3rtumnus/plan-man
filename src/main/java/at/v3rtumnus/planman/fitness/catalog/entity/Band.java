package at.v3rtumnus.planman.fitness.catalog.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/** One resistance band; nominal kg = tension at 100 % stretch according to the shop. */
@Entity
@Table(name = "FITNESS_BAND")
@Getter
@Setter
public class Band {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "EQUIPMENT_ID")
    private Equipment equipment;

    private String colourHex;

    private String labelDe;

    private BigDecimal nominalKg;

    /** 1 = lightest; figures name bands by this number. */
    private int sort;
}

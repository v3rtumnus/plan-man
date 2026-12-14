package at.v3rtumnus.planman.fitness.catalog.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** One rung of a person's band ladder: a combination of bands, sorted by total tension. */
@Entity
@Table(name = "FITNESS_BAND_LEVEL")
@Getter
@Setter
public class BandLevel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String userProfileId;

    /** 1 = lightest level. */
    private int sort;

    private String labelDe;

    private BigDecimal totalKg;

    private boolean active = true;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "FITNESS_BAND_LEVEL_MEMBER", joinColumns = @JoinColumn(name = "LEVEL_ID"))
    private List<BandLevelMember> members = new ArrayList<>();
}

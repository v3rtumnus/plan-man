package at.v3rtumnus.planman.fitness.planning.entity;

import at.v3rtumnus.planman.fitness.engine.PainLocation;
import at.v3rtumnus.planman.fitness.engine.PainSide;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

/** A reported pain (§ 4.7); engine input, so it lives with the planning state. */
@Entity
@Table(name = "FITNESS_PAIN_FLAG")
@Getter
@Setter
public class PainFlagEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private long logId;

    private String userProfileId;

    @Enumerated(EnumType.STRING)
    private PainLocation location;

    @Enumerated(EnumType.STRING)
    private PainSide side;

    private int severity;

    private Long exerciseId;

    private String note;

    private LocalDate sinceDate;

    private int painFreeSessions;

    private LocalDate resolvedOn;
}

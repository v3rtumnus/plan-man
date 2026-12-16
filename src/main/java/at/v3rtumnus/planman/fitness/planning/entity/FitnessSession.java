package at.v3rtumnus.planman.fitness.planning.entity;

import at.v3rtumnus.planman.fitness.engine.SessionKind;
import jakarta.persistence.Column;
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
import java.time.LocalDateTime;

/**
 * A session of the rolling queue. Planned sessions are regenerated until they start; {@code planJson} is the
 * engine's {@link at.v3rtumnus.planman.fitness.engine.PlannedSession} as last served, frozen once started.
 */
@Entity
@Table(name = "FITNESS_SESSION")
@Getter
@Setter
public class FitnessSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String userProfileId;

    private Long blockId;

    private int sequenceNo;

    private String templateCode;

    @Enumerated(EnumType.STRING)
    private SessionKind kind;

    @Enumerated(EnumType.STRING)
    private SessionStatus status;

    private LocalDate suggestedDate;

    /** Set by "Verschieben"; wins over the engine's suggestion. */
    private LocalDate fixedDate;

    private int planVersion;

    @Column(columnDefinition = "TEXT")
    private String planJson;

    /** Comma-separated engine modifiers, e.g. {@code FOOTBALL_TOMORROW}. */
    private String modifiers;

    private String engineVersion;

    private LocalDateTime generatedAt;

    private LocalDateTime startedAt;

    /** The day it was played or skipped. */
    private LocalDate doneOn;

    private String clientRequestId;

    private String skipReason;
}

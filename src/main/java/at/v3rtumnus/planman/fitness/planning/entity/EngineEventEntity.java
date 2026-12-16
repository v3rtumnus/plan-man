package at.v3rtumnus.planman.fitness.planning.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** Audit trail: why the plan changed (§ 3.2). */
@Entity
@Table(name = "FITNESS_ENGINE_EVENT")
@Getter
@Setter
public class EngineEventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String userProfileId;

    private LocalDateTime at;

    private String type;

    private Long exerciseId;

    private Long sessionId;

    @Column(columnDefinition = "TEXT")
    private String detailsJson;

    private String messageDe;
}

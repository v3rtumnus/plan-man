package at.v3rtumnus.planman.fitness.logging.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** A logged session: facts, stored as posted ({@code payloadJson}) with the answer given ({@code resultJson}). */
@Entity
@Table(name = "FITNESS_SESSION_LOG")
@Getter
@Setter
public class SessionLogEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private long sessionId;

    private String userProfileId;

    private String clientLogId;

    private Long deviceId;

    private LocalDateTime startedAt;

    private LocalDateTime finishedAt;

    private int durationMin;

    private int effort;

    private int soreness;

    private String note;

    private String appVersion;

    private LocalDateTime receivedAt;

    /** When health booked it as a workout; null until then (the retry job books it). */
    private LocalDateTime bookedAt;

    @Column(columnDefinition = "TEXT")
    private String payloadJson;

    @Column(columnDefinition = "TEXT")
    private String resultJson;
}

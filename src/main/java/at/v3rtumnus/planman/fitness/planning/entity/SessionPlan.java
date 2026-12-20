package at.v3rtumnus.planman.fitness.planning.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

/** An earlier version of a planned session's plan, kept when the queue regenerates it (D20). */
@Entity
@Table(name = "FITNESS_SESSION_PLAN")
@IdClass(SessionPlan.Key.class)
@Getter
@Setter
public class SessionPlan {

    @Id
    private long sessionId;

    @Id
    private int planVersion;

    @Column(columnDefinition = "TEXT")
    private String planJson;

    private LocalDateTime generatedAt;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private long sessionId;
        private int planVersion;
    }
}

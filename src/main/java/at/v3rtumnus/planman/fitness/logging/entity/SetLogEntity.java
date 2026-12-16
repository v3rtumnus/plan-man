package at.v3rtumnus.planman.fitness.logging.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** One logged set: reps + rir, or seconds + reserve for holds; the load actually used. */
@Entity
@Table(name = "FITNESS_SET_LOG")
@Getter
@Setter
public class SetLogEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private long logId;

    private Long slotId;

    private long exerciseId;

    private int setNo;

    private Integer reps;

    private Integer seconds;

    private BigDecimal dumbbellKg;

    private Long bandLevelId;

    private Integer bandGrip;

    private Integer rir;

    private Integer reserveSeconds;

    private boolean skipped;

    private Integer assessmentStep;

    private LocalDateTime completedAt;
}

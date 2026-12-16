package at.v3rtumnus.planman.fitness.planning.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** A training block (mesocycle) with plans A and B; its last week is the deload week. */
@Entity
@Table(name = "FITNESS_BLOCK")
@Getter
@Setter
public class PlanBlock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String userProfileId;

    private int number;

    private LocalDate startsOn;

    private int weeks;

    private int deloadWeek;

    @Enumerated(EnumType.STRING)
    private BlockStatus status;

    @Enumerated(EnumType.STRING)
    private BlockOrigin origin;

    private Long reviewId;

    private LocalDateTime createdAt;

    @OneToMany(mappedBy = "block", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @OrderBy("code")
    private List<PlanTemplate> templates = new ArrayList<>();
}

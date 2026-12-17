package at.v3rtumnus.planman.fitness.catalog.entity;

import at.v3rtumnus.planman.fitness.engine.BandHold;
import at.v3rtumnus.planman.fitness.engine.Laterality;
import at.v3rtumnus.planman.fitness.engine.ExerciseLoadModel;
import at.v3rtumnus.planman.fitness.engine.MovementPattern;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A catalog exercise (§ 3.2). Shared rows have no user. Names and cues are German, identifiers English.
 * JSON columns (cues, unlock rule, figure) are kept as text and parsed where used.
 */
@Entity
@Table(name = "FITNESS_EXERCISE")
@Getter
@Setter
public class Exercise {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String slug;

    private String nameDe;

    @Enumerated(EnumType.STRING)
    private MovementPattern pattern;

    @Enumerated(EnumType.STRING)
    private ExerciseLoadModel loadModel;

    /** 0, 1 or 2 dumbbells. */
    private int dumbbells;

    @Enumerated(EnumType.STRING)
    private Laterality laterality;

    @Enumerated(EnumType.STRING)
    private BandHold bandHold;

    private int difficulty;

    private Integer repMin;

    private Integer repMax;

    private Integer secondsMin;

    private Integer secondsMax;

    private String tempo;

    /** JSON array of 2–3 German cues. */
    @Column(columnDefinition = "TEXT")
    private String cuesDe;

    private String setupDe;

    @ManyToOne
    @JoinColumn(name = "IMAGE_START_ID")
    private Media imageStart;

    @ManyToOne
    @JoinColumn(name = "IMAGE_END_ID")
    private Media imageEnd;

    /** The 3D figure (§ 7.4): start and end still and the animation of one rep (null for holds). */
    @ManyToOne
    @JoinColumn(name = "FIGURE_START_ID")
    private Media figureStart;

    @ManyToOne
    @JoinColumn(name = "FIGURE_END_ID")
    private Media figureEnd;

    @ManyToOne
    @JoinColumn(name = "ANIMATION_ID")
    private Media animation;

    @Enumerated(EnumType.STRING)
    private FigureReview figureReview;

    @ManyToOne
    @JoinColumn(name = "TRACK_CODE")
    private Track track;

    private Integer trackRank;

    @Column(columnDefinition = "TEXT")
    private String unlockRuleJson;

    private boolean active = true;

    private String userProfileId;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "FITNESS_EXERCISE_REQUIREMENT", joinColumns = @JoinColumn(name = "EXERCISE_ID"))
    @Column(name = "CAPABILITY_CODE")
    private Set<String> requirements = new HashSet<>();

    @ElementCollection
    @CollectionTable(name = "FITNESS_EXERCISE_MUSCLE", joinColumns = @JoinColumn(name = "EXERCISE_ID"))
    private List<ExerciseMuscle> muscles = new ArrayList<>();

    /** An exercise is used in a plan only with both images (§ 7). */
    public boolean hasImages() {
        return imageStart != null && imageEnd != null;
    }

    /** The user accepted the 3D figure: the app shows it instead of the images. */
    public boolean figureAccepted() {
        return figureReview == FigureReview.ACCEPTED && figureStart != null && figureEnd != null;
    }

    /** Start image as the app shows it: the accepted 3D figure, else the image. */
    public Media appStart() {
        return figureAccepted() ? figureStart : imageStart;
    }

    public Media appEnd() {
        return figureAccepted() ? figureEnd : imageEnd;
    }

    /** The animation the app plays; null until the figure is accepted, and for holds. */
    public Media appAnimation() {
        return figureAccepted() ? animation : null;
    }

    public boolean timed() {
        return loadModel == ExerciseLoadModel.TIMED;
    }
}

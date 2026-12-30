package at.v3rtumnus.planman.fitness.api.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Request and response bodies of the fitness API, one record per schema of {@code openapi.yaml} (same names).
 * Null fields are left out: the schema has no nullable fields.
 */
public final class Dto {

    private Dto() {
    }

    // --- devices

    public record PairRequest(@NotNull @Pattern(regexp = "^[A-Z0-9]{8}$") String pairingCode,
                              @NotBlank @Size(max = 60) String deviceName) {
    }

    public record PairResponse(long deviceId, String token, String userDisplayName) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Me(MeUser user, MeSettings settings, MeApp app, MeDevice device) {
    }

    public record MeUser(String displayName, boolean assessmentDone) {
    }

    public record MeSettings(int targetPerWeek, int minPerWeek, int sessionMinutes, boolean paused) {
    }

    public record MeApp(String minAppVersion, int transitionSeconds, List<String> painLocations) {
    }

    public record MeDevice(long id, String name) {
    }

    // --- sessions

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Session(long id, int planVersion, int sequenceNo, String kind, String status, String templateCode,
                          String titleDe, LocalDate suggestedDate, int estimatedMinutes, String blockInfoDe,
                          List<Notice> notices, List<SetupItem> setup, Warmup warmup, List<Block> blocks) {
    }

    public record Upcoming(OffsetDateTime generatedAt, List<Session> sessions) {
    }

    public record Notice(String kind, String textDe) {
    }

    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public record SetupItem(String kind, String textDe, List<String> colours) {
    }

    public record Warmup(int durationSeconds, List<WarmupItem> items) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record WarmupItem(String exerciseId, String nameDe, Integer reps, Integer seconds, String laterality,
                             String loadTextDe, List<Image> images) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Block(String id, String type, String labelDe, int rounds, int restAfterRoundSeconds,
                        Integer transitionSeconds, Changeover changeoverBefore, List<PlannedExercise> exercises) {
    }

    public record Changeover(String textDe, List<ChangeAction> actions) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ChangeAction(String kind, String textDe, String from, String to) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PlannedExercise(long slotId, String exerciseId, String labelDe, String nameDe, String pattern,
                                  String laterality, List<Image> images, List<String> cuesDe, String setupDe,
                                  String technique, String techniqueDe, Load load, LoadOptions loadOptions,
                                  List<PlannedSet> sets, AssessmentProtocol assessment) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Image(String url, String position, String altDe) {
    }

    /** {@code DumbbellLoad}, {@code BandLoad} or {@code BodyweightLoad}, told apart by {@code type}. */
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXISTING_PROPERTY, property = "type",
            visible = true)
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonSubTypes({@JsonSubTypes.Type(value = DumbbellLoad.class, name = "DUMBBELL"),
            @JsonSubTypes.Type(value = BandLoad.class, name = "BAND"),
            @JsonSubTypes.Type(value = BodyweightLoad.class, name = "BODYWEIGHT")})
    public sealed interface Load permits DumbbellLoad, BandLoad, BodyweightLoad {
        String type();
    }

    public record DumbbellLoad(String type, BigDecimal kgPerDumbbell, int dumbbells, String textDe) implements Load {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record BandLoad(String type, long levelId, List<Band> bands, BigDecimal totalKg, String hold,
                           String holdLabelDe, int grip, String gripLabelDe, String textDe) implements Load {
    }

    public record Band(long id, String labelDe, String colourHex, BigDecimal nominalKg, int strands) {
    }

    public record BodyweightLoad(String type, String textDe) implements Load {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record LoadOptions(List<BigDecimal> dumbbellSteps, List<BandLevelOption> bandLevels,
                              List<GripOption> grips) {
    }

    public record BandLevelOption(long levelId, String textDe, BigDecimal totalKg) {
    }

    public record GripOption(int grip, String labelDe) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PlannedSet(int setNo, Integer targetReps, Integer repRangeMin, Integer repRangeMax,
                             Integer targetSeconds, int targetRir, Integer restSeconds) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AssessmentProtocol(String mode, String instructionDe, Integer targetReps, List<Load> ladder,
                                     Integer startIndex, List<Jump> jump, Integer maxSets, Integer restSeconds) {
    }

    public record Jump(int minRir, int steps) {
    }

    // --- start, log, skip, reschedule

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record StartRequest(@NotNull OffsetDateTime startedAt, @NotNull @Pattern(regexp = UUID) String clientLogId) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SessionLog(@NotNull @Pattern(regexp = UUID) String clientLogId, @NotNull Integer planVersion,
                             OffsetDateTime deviceTime, @NotNull OffsetDateTime startedAt,
                             @NotNull OffsetDateTime finishedAt, Boolean warmupSkipped,
                             @NotNull List<@Valid SetLog> sets, List<SkippedExercise> skippedExercises,
                             @NotNull @Valid Feedback feedback, @Size(max = 32) String appVersion) {
    }

    /** {@code load}: the load actually used, as served (only the fields that identify it are read). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SetLog(@NotNull Long slotId, @NotBlank String exerciseId, @NotNull Integer setNo,
                         @Min(0) @Max(100) Integer reps, @Min(0) @Max(600) Integer seconds, Integer reserveSeconds,
                         Load load, @Min(0) @Max(6) Integer rir, Integer assessmentStep,
                         @NotNull OffsetDateTime completedAt) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SkippedExercise(Long slotId, String reason) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Feedback(@NotNull @Min(1) @Max(10) Integer effort, @NotNull @Min(0) @Max(3) Integer soreness,
                           List<@Valid NewPainFlag> painFlags, List<@Valid FlagAnswer> openFlagAnswers,
                           @Size(max = 500) String note) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record NewPainFlag(@NotNull String location, @NotNull String side, @NotNull @Min(1) @Max(3) Integer severity,
                              String exerciseId, @Size(max = 200) String note) {
    }

    public record FlagAnswer(@NotNull Long painFlagId, @NotNull Boolean stillPainful) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record LogResult(long logId, boolean duplicate, List<PersonalRecord> personalRecords,
                            List<AssessmentResult> assessmentResults, List<String> engineMessagesDe, Next next,
                            List<NextStep> nextSteps, Level level) {

        public LogResult asDuplicate() {
            return new LogResult(logId, true, personalRecords, assessmentResults, engineMessagesDe, next, nextSteps,
                    level);
        }
    }

    /** The next enhancement of an exercise of the session and the way there (phase 2b-1). */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record NextStep(String exerciseId, String nameDe, String nowDe, String unit, List<Pip> pips,
                           String nextDe, Integer sessions, Integer sessionsFast, String textDe) {
    }

    /** {@code state}: done, next (the target), open. */
    public record Pip(int value, String state) {
    }

    /** The *Trainingslevel* after the session and the steps this session added. */
    public record Level(int value, int gained) {
    }

    public record PersonalRecord(String exerciseId, String nameDe, String kind, String textDe) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AssessmentResult(String exerciseId, String nameDe, Load startLoad, String textDe) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Next(long sessionId, String titleDe, LocalDate suggestedDate) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SkipRequest(@NotNull @Pattern(regexp = UUID) String clientRequestId,
                              @Pattern(regexp = "NO_TIME|SICK|PAIN|TRAVEL|OTHER") String reason,
                              @Size(max = 200) String note) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RescheduleRequest(@NotNull @Pattern(regexp = UUID) String clientRequestId, @NotNull LocalDate date) {
    }

    // --- week

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Week(String isoWeek, int done, int target, int minimum, Football football, List<Day> days) {
    }

    public record Football(boolean planned, String weekday, String actual) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Day(LocalDate date, String state, Long sessionId, String titleDe) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record FootballRequest(@NotNull Boolean planned,
                                  @Pattern(regexp = "MON|TUE|WED|THU|FRI|SAT|SUN") String weekday) {
    }

    // --- pain flags, sources

    public record OpenPainFlag(long id, String location, String side, int severity, LocalDate sinceDate,
                               String textDe) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MediaSource(String mediaUrl, String exerciseNameDe, String source, String sourceRef,
                              String license, String author, String sourceUrl) {
    }

    static final String UUID = "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$";
}

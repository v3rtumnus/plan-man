package at.v3rtumnus.planman.fitness.api;

import at.v3rtumnus.planman.fitness.FitnessProblem;
import at.v3rtumnus.planman.fitness.api.dto.Dto;
import at.v3rtumnus.planman.fitness.catalog.EngineCatalogService;
import at.v3rtumnus.planman.fitness.catalog.entity.Exercise;
import at.v3rtumnus.planman.fitness.catalog.entity.Media;
import at.v3rtumnus.planman.fitness.device.DeviceService;
import at.v3rtumnus.planman.fitness.engine.Catalog;
import at.v3rtumnus.planman.fitness.engine.Engine;
import at.v3rtumnus.planman.fitness.engine.EngineEvent;
import at.v3rtumnus.planman.fitness.engine.Gear;
import at.v3rtumnus.planman.fitness.engine.ExerciseState;
import at.v3rtumnus.planman.fitness.engine.Ladder;
import at.v3rtumnus.planman.fitness.engine.Load;
import at.v3rtumnus.planman.fitness.engine.NextStep;
import at.v3rtumnus.planman.fitness.engine.Strength;
import at.v3rtumnus.planman.fitness.engine.PainFlag;
import at.v3rtumnus.planman.fitness.engine.PainLocation;
import at.v3rtumnus.planman.fitness.engine.PainSide;
import at.v3rtumnus.planman.fitness.engine.PlannedSession;
import at.v3rtumnus.planman.fitness.engine.SessionKind;
import at.v3rtumnus.planman.fitness.engine.SessionLog;
import at.v3rtumnus.planman.fitness.events.PushUpTestRecorded;
import at.v3rtumnus.planman.fitness.events.SessionCompleted;
import at.v3rtumnus.planman.fitness.logging.LogService;
import at.v3rtumnus.planman.fitness.logging.entity.SessionLogEntity;
import at.v3rtumnus.planman.fitness.logging.entity.SetLogEntity;
import at.v3rtumnus.planman.fitness.norms.NormService;
import at.v3rtumnus.planman.fitness.norms.NormTest;
import at.v3rtumnus.planman.fitness.planning.PlanningService;
import at.v3rtumnus.planman.fitness.progress.ProgressService;
import at.v3rtumnus.planman.fitness.planning.Weekdays;
import at.v3rtumnus.planman.fitness.planning.entity.FitnessProfile;
import at.v3rtumnus.planman.fitness.planning.entity.FitnessSession;
import at.v3rtumnus.planman.fitness.planning.entity.ScheduleSettings;
import at.v3rtumnus.planman.fitness.planning.entity.SessionStatus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The application layer behind {@code openapi.yaml}: one method per operation. */
@Slf4j
@Service
public class FitnessAppService {

    static final Pattern ISO_WEEK = Pattern.compile("^(\\d{4})-W(\\d{2})$");
    /** A phone clock running a few minutes ahead is fine; a finish further in the future is not. */
    static final int CLOCK_TOLERANCE_MIN = 10;
    static final int MIN_BOOKING_CAP = 30;

    private final PlanningService planning;
    private final EngineCatalogService catalog;
    private final LogService logs;
    private final DeviceService devices;
    private final JsonMapper json;
    private final NormService norms;
    private final ProgressService progress;
    private final String minAppVersion;

    public FitnessAppService(PlanningService planning, EngineCatalogService catalog, LogService logs,
                             DeviceService devices, JsonMapper json, NormService norms, ProgressService progress,
                             @Value("${planman.fitness.min-app-version:1.0.0}") String minAppVersion) {
        this.planning = planning;
        this.norms = norms;
        this.progress = progress;
        this.catalog = catalog;
        this.logs = logs;
        this.devices = devices;
        this.json = json;
        this.minAppVersion = minAppVersion;
    }

    public String minAppVersion() {
        return minAppVersion;
    }

    /** A stored or new log result; {@code created} decides 201 or 200. */
    public record Logged(Dto.LogResult result, boolean created) {
    }

    // --- devices

    public Dto.PairResponse pair(Dto.PairRequest request, String appVersion) {
        DeviceService.Paired paired = devices.pair(request.pairingCode(), request.deviceName(), appVersion);
        return new Dto.PairResponse(paired.device().getId(), paired.token(), paired.device().getUserProfileId());
    }

    @Transactional
    public Dto.Me me(String user, Long deviceId) {
        planning.lockUser(user);
        ScheduleSettings settings = planning.settings(user);
        Dto.MeDevice device = deviceId == null ? null : devices.device(deviceId)
                .map(d -> new Dto.MeDevice(d.getId(), d.getName())).orElse(null);
        return new Dto.Me(new Dto.MeUser(user, planning.assessmentDone(user)),
                new Dto.MeSettings(settings.getTargetPerWeek(), settings.getMinPerWeek(), settings.getSessionMinutes(),
                        planning.paused(user)),
                new Dto.MeApp(minAppVersion, Engine.TRANSITION_SECONDS,
                        Arrays.stream(PainLocation.values()).map(Enum::name).toList()),
                device);
    }

    // --- sessions

    @Transactional
    public Optional<Dto.Session> next(String user) {
        planning.lockUser(user);
        PlanningService.Context ctx = planning.context(user);
        List<FitnessSession> rows = planning.refresh(ctx);
        return rows.isEmpty() ? Optional.empty() : Optional.of(SessionMapper.session(ctx, rows.getFirst()));
    }

    @Transactional
    public Dto.Upcoming upcoming(String user, int count) {
        planning.lockUser(user);
        PlanningService.Context ctx = planning.context(user);
        List<FitnessSession> rows = planning.refresh(ctx);
        return new Dto.Upcoming(planning.now().atZone(planning.zone()).toOffsetDateTime(), rows.stream().limit(count)
                .map(r -> SessionMapper.session(ctx, r)).toList());
    }

    @Transactional
    public Dto.Session session(String user, long id) {
        planning.lockUser(user);
        FitnessSession row = planning.session(user, id);
        return SessionMapper.session(planning.context(user), row);
    }

    @Transactional
    public Dto.Session start(String user, long id, Dto.StartRequest request) {
        planning.lockUser(user);
        FitnessSession row = planning.start(user, id, local(request.startedAt()));
        return SessionMapper.session(planning.context(user), row);
    }

    @Transactional
    public Dto.Session skip(String user, long id, Dto.SkipRequest request) {
        planning.lockUser(user);
        planning.skip(user, id, request.clientRequestId(), request.reason());
        return next(user).orElseThrow(() -> FitnessProblem.notFound("Keine weitere Einheit geplant."));
    }

    @Transactional
    public Dto.Week reschedule(String user, long id, Dto.RescheduleRequest request) {
        planning.lockUser(user);
        planning.reschedule(user, id, request.clientRequestId(), request.date());
        return week(user, request.date());
    }

    /**
     * Stores a played session and evaluates it (T21: the same {@code clientLogId} again answers 200 with the stored
     * result). Logs are facts: accepted for any session that is not done yet, whatever the plan says meanwhile.
     */
    @Transactional
    public Logged log(String user, Long deviceId, long sessionId, Dto.SessionLog request) {
        planning.lockUser(user);
        Optional<Logged> duplicate = duplicate(user, sessionId, request.clientLogId());
        if (duplicate.isPresent()) {
            return duplicate.get();
        }
        FitnessSession session = planning.session(user, sessionId);
        if (session.getStatus() == SessionStatus.DONE) {
            throw FitnessProblem.conflict("Diese Einheit ist schon gespeichert (anderes Log).");
        }
        PlanningService.Context ctx = planning.context(user);
        PlannedSession served = planning.played(session, request.planVersion());
        LocalDateTime started = local(request.startedAt());
        LocalDateTime finished = local(request.finishedAt());
        if (finished.isBefore(started)) {
            throw FitnessProblem.badRequest("Ende liegt vor dem Start.");
        }
        if (finished.isAfter(planning.now().plusMinutes(CLOCK_TOLERANCE_MIN))) {
            throw FitnessProblem.badRequest("Ende liegt in der Zukunft.");
        }
        LocalDate date = finished.toLocalDate();
        int minutes = (int) Math.max(1, Math.round(Duration.between(started, finished).toSeconds() / 60.0));
        int booked = Math.min(minutes, bookingCap(served));

        List<SessionLog.SetResult> results = new ArrayList<>();
        List<SetLogEntity> rows = new ArrayList<>();
        for (Dto.SetLog set : request.sets()) {
            Catalog.Exercise exercise = ctx.catalog().find(set.exerciseId())
                    .orElseThrow(() -> FitnessProblem.badRequest("Unbekannte Übung: " + set.exerciseId()));
            Load load = load(ctx.gear(), set.load());
            results.add(new SessionLog.SetResult(set.slotId(), exercise.slug(), set.setNo(), set.reps(), set.rir(),
                    set.seconds(), set.reserveSeconds(), load, set.assessmentStep()));
            rows.add(setRow(ctx, set, load));
        }
        Dto.Feedback feedback = request.feedback();
        List<SessionLog.NewPainFlag> flags = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        for (Dto.NewPainFlag flag : feedback.painFlags() == null ? List.<Dto.NewPainFlag>of() : feedback.painFlags()) {
            String exercise = flag.exerciseId() == null ? null : ctx.catalog().find(flag.exerciseId())
                    .map(Catalog.Exercise::slug)
                    .orElseThrow(() -> FitnessProblem.badRequest("Unbekannte Übung: " + flag.exerciseId()));
            flags.add(new SessionLog.NewPainFlag(enumValue(PainLocation.class, flag.location()),
                    enumValue(PainSide.class, flag.side()), flag.severity(), exercise));
            notes.add(flag.note());
        }
        List<SessionLog.FlagAnswer> answers = feedback.openFlagAnswers() == null ? List.of()
                : feedback.openFlagAnswers().stream()
                .map(a -> new SessionLog.FlagAnswer(a.painFlagId(), a.stillPainful())).toList();
        SessionLog engineLog = new SessionLog(date, results, feedback.effort(), feedback.soreness(), flags, answers);
        Engine.LogOutcome outcome = Engine.applyLog(ctx.input(), served, engineLog);

        SessionLogEntity row = new SessionLogEntity();
        row.setSessionId(sessionId);
        row.setUserProfileId(user);
        row.setClientLogId(request.clientLogId());
        row.setDeviceId(deviceId);
        row.setStartedAt(started);
        row.setFinishedAt(finished);
        row.setDurationMin(minutes);
        row.setEffort(feedback.effort());
        row.setSoreness(feedback.soreness());
        row.setNote(feedback.note());
        row.setAppVersion(request.appVersion());
        row.setReceivedAt(planning.now());
        row.setPayloadJson(json.writeValueAsString(request));
        row = logs.store(row, rows);

        planning.apply(ctx, session, outcome, date, row.getId(), notes);
        if (booked < minutes) {
            log.info("Fitness session {}: {} min played, {} min booked (cap)", sessionId, minutes, booked);
        }
        logs.completed(new SessionCompleted(user, date, booked, feedback.effort(), sessionId,
                        served.kind() == SessionKind.REPLACEMENT),
                outcome.pushUpTested() == null ? null : new PushUpTestRecorded(user, date, outcome.pushUpTested()));

        List<FitnessSession> upcoming = planning.refresh(planning.context(user));
        boolean assessment = served.kind() == SessionKind.ASSESSMENT;
        Dto.LogResult result = new Dto.LogResult(row.getId(), false, records(ctx, outcome, results),
                assessment ? assessmentResults(ctx, outcome) : null,
                messages(user, date, outcome), upcoming.isEmpty() ? null : next(upcoming.getFirst()),
                assessment ? null : nextSteps(ctx, served, outcome),
                assessment ? null : new Dto.Level(progress.level(user), gained(ctx, served, outcome)));
        logs.storeResult(row, json.writeValueAsString(result));
        log.info("Fitness session {} logged by {} ({} sets, {} min)", sessionId, user, results.size(), minutes);
        return new Logged(result, true);
    }

    /**
     * New personal records: exercises whose best e1RM the engine raised, with the set that did it. An exercise
     * without a best yet (first exposure, bodyweight, holds) has no record.
     */
    static List<Dto.PersonalRecord> records(PlanningService.Context ctx, Engine.LogOutcome outcome,
                                            List<SessionLog.SetResult> results) {
        List<Dto.PersonalRecord> records = new ArrayList<>();
        for (Map.Entry<String, ExerciseState> e : outcome.states().entrySet()) {
            ExerciseState before = ctx.input().states().get(e.getKey());
            BigDecimal old = before == null ? null : before.bestE1rm();
            BigDecimal now = e.getValue().bestE1rm();
            if (old == null || now == null || now.compareTo(old) <= 0) {
                continue;
            }
            Catalog.Exercise exercise = ctx.catalog().get(e.getKey());
            List<SessionLog.SetResult> sets = results.stream().filter(r -> r.exercise().equals(e.getKey())).toList();
            SessionLog.SetResult best = Strength.best(ctx.gear(), sets, before.load());
            if (best == null) {
                continue;
            }
            Load load = best.load() != null ? best.load() : before.load();
            String loadText = load == null || load.equals(Load.NONE) ? "" : ctx.gear().loadText(load, exercise.dumbbells())
                    + " × ";
            records.add(new Dto.PersonalRecord(exercise.slug(), exercise.nameDe(), "E1RM",
                    exercise.nameDe() + ": Bestwert " + loadText + best.reps() + " Wdh."));
        }
        records.sort(java.util.Comparator.comparing(Dto.PersonalRecord::nameDe));
        return records;
    }

    /** The progressing exercises of the session, in plan order, still in the plans after the log. */
    private static List<String> played(PlannedSession served, Engine.LogOutcome outcome) {
        Set<String> inPlans = new HashSet<>();
        outcome.templates().values().forEach(t -> t.slots().forEach(slot -> inPlans.add(slot.exercise())));
        return served.blocks().stream().flatMap(b -> b.exercises().stream())
                .filter(e -> e.progression() && e.assessment() == null && inPlans.contains(e.exercise()))
                .map(PlannedSession.PlannedExercise::exercise).distinct().toList();
    }

    /** The next enhancement of each exercise of the session, from the states after the log (phase 2b-1). */
    static List<Dto.NextStep> nextSteps(PlanningService.Context ctx, PlannedSession served,
                                        Engine.LogOutcome outcome) {
        List<Dto.NextStep> steps = new ArrayList<>();
        for (String slug : played(served, outcome)) {
            Catalog.Exercise e = ctx.catalog().get(slug);
            NextStep.of(ctx.input(), outcome.templates().values(), e, outcome.states().get(slug))
                    .ifPresent(n -> steps.add(new Dto.NextStep(slug, e.nameDe(), n.nowDe(), n.unit(),
                            n.pips().stream().map(p -> new Dto.Pip(p.value(), p.state())).toList(), n.nextDe(),
                            n.sessions(), n.sessionsFast(), n.textDe())));
        }
        return steps;
    }

    /** Ladder steps the session added (negative after a load down). */
    static int gained(PlanningService.Context ctx, PlannedSession served, Engine.LogOutcome outcome) {
        int gained = 0;
        for (String slug : played(served, outcome)) {
            ExerciseState before = ctx.input().states().get(slug);
            ExerciseState after = outcome.states().get(slug);
            if (before == null || after == null || before.calibrating()) {
                continue;
            }
            Catalog.Exercise e = ctx.catalog().get(slug);
            gained += Ladder.position(e, ctx.gear(), after.load(), after.targetReps(), after.targetSeconds())
                    - Ladder.position(e, ctx.gear(), before.load(), before.targetReps(), before.targetSeconds());
        }
        return gained;
    }

    /** The engine's messages; a comparison test also gets its place in the age group (D21). */
    private List<String> messages(String user, LocalDate date, Engine.LogOutcome outcome) {
        List<String> messages = new ArrayList<>(outcome.events().stream().map(EngineEvent::messageDe).toList());
        FitnessProfile profile = planning.profile(user).orElse(null);
        if (profile != null) {
            if (outcome.pushUpTested() != null) {
                norms.compare(NormTest.PUSH_UPS, profile.getSex(), profile.getBirthDate(), date,
                        outcome.pushUpTested()).ifPresent(r -> messages.add("Vergleich: " + r.textDe()));
            }
            if (outcome.sitToStandTested() != null) {
                norms.compare(NormTest.SIT_TO_STAND, profile.getSex(), profile.getBirthDate(), date,
                        outcome.sitToStandTested()).ifPresent(r -> messages.add("Vergleich: " + r.textDe()));
            }
        }
        return messages;
    }

    /**
     * Minutes booked as a workout: at most twice the plan's estimate (at least 30), so a session left open
     * overnight does not book hours of training.
     */
    static int bookingCap(PlannedSession served) {
        return Math.max(MIN_BOOKING_CAP, served.estimatedMinutes() * 2);
    }

    /** The stored answer for a log already received; 409 if the id belongs to another session. */
    @Transactional(readOnly = true)
    public Optional<Logged> duplicate(String user, long sessionId, String clientLogId) {
        return logs.find(user, clientLogId).map(existing -> {
            if (existing.getSessionId() != sessionId) {
                throw FitnessProblem.conflict("Dieses Log gehört zu einer anderen Einheit.");
            }
            Dto.LogResult stored = json.readValue(existing.getResultJson(), Dto.LogResult.class);
            return new Logged(stored.asDuplicate(), false);
        });
    }

    private static Dto.Next next(FitnessSession session) {
        PlannedSession plan = PlanningService.plan(session);
        return new Dto.Next(session.getId(), plan.titleDe(), plan.suggestedDate());
    }

    private static List<Dto.AssessmentResult> assessmentResults(PlanningService.Context ctx,
                                                                Engine.LogOutcome outcome) {
        return outcome.events().stream().filter(e -> e.type() == EngineEvent.Type.ASSESSMENT_RESULT)
                .map(e -> {
                    Catalog.Exercise exercise = ctx.catalog().get(e.exercise());
                    var state = outcome.states().get(e.exercise());
                    return new Dto.AssessmentResult(e.exercise(), exercise.nameDe(), state == null ? null
                            : SessionMapper.load(ctx.gear(), exercise, state.load(), exercise.dumbbells(), null),
                            e.messageDe());
                }).toList();
    }

    /** The load of a logged set; a band level must be one of the person's levels. */
    static Load load(Gear gear, Dto.Load input) {
        return switch (input) {
            case null -> null;
            case Dto.DumbbellLoad d -> {
                if (d.kgPerDumbbell() == null || d.kgPerDumbbell().signum() <= 0) {
                    throw FitnessProblem.badRequest("Hantelgewicht fehlt.");
                }
                yield Load.dumbbell(d.kgPerDumbbell());
            }
            case Dto.BandLoad b -> {
                if (gear.level(b.levelId()).isEmpty()) {
                    throw FitnessProblem.badRequest("Unbekannte Bandstufe: " + b.levelId());
                }
                yield Load.band(b.levelId(), Math.max(1, Math.min(3, b.grip())));
            }
            case Dto.BodyweightLoad w -> Load.NONE;
        };
    }

    private SetLogEntity setRow(PlanningService.Context ctx, Dto.SetLog set, Load load) {
        SetLogEntity row = new SetLogEntity();
        row.setSlotId(set.slotId());
        row.setExerciseId(ctx.snapshot().id(set.exerciseId()));
        row.setSetNo(set.setNo());
        row.setReps(set.reps());
        row.setSeconds(set.seconds());
        if (load != null) {
            row.setDumbbellKg(load.kg());
            row.setBandLevelId(load.bandLevelId());
            row.setBandGrip(load.isBand() ? load.grip() : null);
        }
        row.setRir(set.rir());
        row.setReserveSeconds(set.reserveSeconds());
        row.setAssessmentStep(set.assessmentStep());
        row.setCompletedAt(local(set.completedAt()));
        return row;
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String value) {
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            throw FitnessProblem.badRequest("Unbekannter Wert: " + value);
        }
    }

    private LocalDateTime local(OffsetDateTime time) {
        return time.atZoneSameInstant(planning.zone()).toLocalDateTime();
    }

    // --- week

    @Transactional
    public Dto.Week week(String user, LocalDate date) {
        planning.lockUser(user);
        PlanningService.WeekView week = planning.week(user, date == null ? planning.today() : date);
        return new Dto.Week(week.isoWeek(), week.done(), week.target(), week.minimum(),
                new Dto.Football(week.footballPlanned(), Weekdays.code(week.footballWeekday()), week.footballActual()),
                week.days().stream().map(d -> new Dto.Day(d.date(), d.state(), d.sessionId(), d.titleDe())).toList());
    }

    @Transactional
    public Dto.Week football(String user, String isoWeek, Dto.FootballRequest request) {
        planning.lockUser(user);
        LocalDate monday = monday(isoWeek);
        planning.footballWeek(user, isoWeek, request.planned(),
                request.weekday() == null ? null : Weekdays.parse(request.weekday()));
        return week(user, monday);
    }

    static LocalDate monday(String isoWeek) {
        Matcher m = ISO_WEEK.matcher(isoWeek);
        if (!m.matches()) {
            throw FitnessProblem.badRequest("Woche im Format 2027-W09 angeben.");
        }
        try {
            LocalDate monday = LocalDate.of(Integer.parseInt(m.group(1)), 1, 4)
                    .with(IsoFields.WEEK_OF_WEEK_BASED_YEAR, Integer.parseInt(m.group(2)))
                    .with(DayOfWeek.MONDAY);
            if (monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) != Integer.parseInt(m.group(2))) {
                throw FitnessProblem.badRequest("Diese Woche gibt es nicht: " + isoWeek);
            }
            return monday;
        } catch (DateTimeException e) {
            throw FitnessProblem.badRequest("Diese Woche gibt es nicht: " + isoWeek);
        }
    }

    // --- pain flags, sources

    @Transactional(readOnly = true)
    public List<Dto.OpenPainFlag> openPainFlags(String user) {
        return planning.openPainFlags(user).stream().map(FitnessAppService::openFlag).toList();
    }

    private static Dto.OpenPainFlag openFlag(PainFlag flag) {
        return new Dto.OpenPainFlag(flag.id(), flag.location().name(), flag.side().name(), flag.severity(),
                flag.since(), flag.textDe());
    }

    @Transactional(readOnly = true)
    public List<Dto.MediaSource> sources(String user) {
        List<Dto.MediaSource> sources = new ArrayList<>();
        for (Exercise exercise : catalog.snapshot(user).bySlug().values()) {
            // the animation comes from the same figure as the stills, so the stills name its source
            for (Media media : new Media[]{exercise.appStart(), exercise.appEnd()}) {
                if (media != null) {
                    sources.add(new Dto.MediaSource(media.url(), exercise.getNameDe(), media.getSource().name(),
                            media.getSourceRef(), media.getLicense(), media.getAuthor(), media.getSourceUrl()));
                }
            }
        }
        return sources;
    }
}

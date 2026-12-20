package at.v3rtumnus.planman.fitness.planning;

import jakarta.persistence.EntityManager;
import at.v3rtumnus.planman.fitness.FitnessProblem;
import at.v3rtumnus.planman.fitness.norms.Sex;
import at.v3rtumnus.planman.fitness.catalog.EngineCatalogService;
import at.v3rtumnus.planman.fitness.engine.Catalog;
import at.v3rtumnus.planman.fitness.engine.Engine;
import at.v3rtumnus.planman.fitness.engine.EngineEvent;
import at.v3rtumnus.planman.fitness.engine.EngineInput;
import at.v3rtumnus.planman.fitness.engine.ExerciseState;
import at.v3rtumnus.planman.fitness.engine.Gear;
import at.v3rtumnus.planman.fitness.engine.Load;
import at.v3rtumnus.planman.fitness.engine.Modifier;
import at.v3rtumnus.planman.fitness.engine.PainFlag;
import at.v3rtumnus.planman.fitness.engine.PlannedSession;
import at.v3rtumnus.planman.fitness.engine.Scheduler;
import at.v3rtumnus.planman.fitness.engine.SessionKind;
import at.v3rtumnus.planman.fitness.engine.Technique;
import at.v3rtumnus.planman.fitness.engine.Template;
import at.v3rtumnus.planman.fitness.engine.Tracks;
import at.v3rtumnus.planman.fitness.events.FootballCalendar;
import at.v3rtumnus.planman.fitness.events.HealthPauseCalendar;
import at.v3rtumnus.planman.fitness.planning.entity.BlockOrigin;
import at.v3rtumnus.planman.fitness.planning.entity.BlockStatus;
import at.v3rtumnus.planman.fitness.planning.entity.EngineEventEntity;
import at.v3rtumnus.planman.fitness.planning.entity.ExerciseStateEntity;
import at.v3rtumnus.planman.fitness.planning.entity.FitnessProfile;
import at.v3rtumnus.planman.fitness.planning.entity.FitnessSession;
import at.v3rtumnus.planman.fitness.planning.entity.FootballWeek;
import at.v3rtumnus.planman.fitness.planning.entity.PainFlagEntity;
import at.v3rtumnus.planman.fitness.planning.entity.PlanBlock;
import at.v3rtumnus.planman.fitness.planning.entity.PlanSlot;
import at.v3rtumnus.planman.fitness.planning.entity.PlanTemplate;
import at.v3rtumnus.planman.fitness.planning.entity.ScheduleSettings;
import at.v3rtumnus.planman.fitness.planning.entity.SessionPlan;
import at.v3rtumnus.planman.fitness.planning.entity.SessionStatus;
import at.v3rtumnus.planman.fitness.planning.entity.TrackState;
import at.v3rtumnus.planman.fitness.planning.entity.UnlockedRung;
import at.v3rtumnus.planman.fitness.planning.repo.EngineEventRepository;
import at.v3rtumnus.planman.fitness.planning.repo.ExerciseStateRepository;
import at.v3rtumnus.planman.fitness.planning.repo.FitnessProfileRepository;
import at.v3rtumnus.planman.fitness.planning.repo.FitnessSessionRepository;
import at.v3rtumnus.planman.fitness.planning.repo.FootballWeekRepository;
import at.v3rtumnus.planman.fitness.planning.repo.PainFlagRepository;
import at.v3rtumnus.planman.fitness.planning.repo.PlanBlockRepository;
import at.v3rtumnus.planman.fitness.planning.repo.ScheduleSettingsRepository;
import at.v3rtumnus.planman.fitness.planning.repo.SessionPlanRepository;
import at.v3rtumnus.planman.fitness.planning.repo.TrackStateRepository;
import at.v3rtumnus.planman.fitness.planning.repo.UnlockedRungRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Adapter engine ↔ JPA (§ 2.2): builds the engine input from the stored state, keeps the rolling queue of planned
 * sessions in {@code fitness_session} and stores what a log changed.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlanningService {

    /** Days the next session can be moved ahead. */
    static final int RESCHEDULE_DAYS = 60;
    static final int MESSAGE_LENGTH = 500;

    private static final JsonMapper JSON = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

    private final EngineCatalogService catalogService;
    private final ScheduleSettingsRepository settingsRepository;
    private final FootballWeekRepository footballWeekRepository;
    private final FitnessProfileRepository profileRepository;
    private final TrackStateRepository trackStateRepository;
    private final UnlockedRungRepository unlockedRepository;
    private final PlanBlockRepository blockRepository;
    private final ExerciseStateRepository stateRepository;
    private final FitnessSessionRepository sessionRepository;
    private final PainFlagRepository painFlagRepository;
    private final EngineEventRepository eventRepository;
    private final SessionPlanRepository planRepository;
    private final FootballCalendar footballCalendar;
    private final HealthPauseCalendar pauseCalendar;
    private final Clock clock;
    private final EntityManager entityManager;

    /** Everything one request needs: the engine input plus the rows it came from. */
    public record Context(String user, LocalDate today, EngineCatalogService.Snapshot snapshot, Gear gear,
                          EngineInput input, PlanBlock block, ScheduleSettings settings) {

        public Catalog catalog() {
            return snapshot.catalog();
        }
    }

    /** One day of the week overview. */
    public record DayView(LocalDate date, String state, Long sessionId, String titleDe) {
    }

    /** The week overview (openapi {@code Week}); {@code footballActual} PLAYED, CANCELLED or UNKNOWN. */
    public record WeekView(String isoWeek, int done, int target, int minimum, boolean footballPlanned,
                           DayOfWeek footballWeekday, String footballActual, List<DayView> days) {
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    public LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    public java.time.ZoneId zone() {
        return clock.getZone();
    }

    // --- settings

    /**
     * Serializes a user's writes until the transaction ends ({@code user_profile ... FOR UPDATE}): the app sends its
     * first requests in parallel, and two of them would otherwise both create the settings and the same queue rows.
     * Must be the transaction's first statement: an earlier insert with a foreign key to the user holds a shared lock
     * on the same row, and two such transactions deadlock when both ask for the exclusive one.
     */
    @Transactional
    public void lockUser(String user) {
        entityManager.createNativeQuery("SELECT username FROM user_profile WHERE username = ?1 FOR UPDATE")
                .setParameter(1, user).getResultList();
    }

    @Transactional
    public ScheduleSettings settings(String user) {
        lockUser(user);
        return settingsRepository.findById(user).orElseGet(() -> {
            ScheduleSettings settings = new ScheduleSettings();
            settings.setUserProfileId(user);
            return settingsRepository.save(settings);
        });
    }

    /** The schedule from *Einstellungen*; the queue follows on its next refresh. */
    public record ScheduleForm(int targetPerWeek, int sessionMinutes, Set<DayOfWeek> preferredDays,
                               boolean footballEnabled, DayOfWeek footballWeekday, boolean remindersEnabled,
                               LocalTime reminderTime) {
    }

    static final Set<Integer> SESSION_MINUTES = Set.of(25, 30, 35, 40, 45);

    @Transactional
    public void saveSchedule(String user, ScheduleForm form) {
        if (form.targetPerWeek() < 2 || form.targetPerWeek() > 4) {
            throw new IllegalArgumentException("2 bis 4 Einheiten pro Woche");
        }
        if (!SESSION_MINUTES.contains(form.sessionMinutes())) {
            throw new IllegalArgumentException("Dauer 25 bis 45 min");
        }
        if (form.preferredDays() == null || form.preferredDays().isEmpty()) {
            throw new IllegalArgumentException("Mindestens einen Tag wählen");
        }
        if (form.footballEnabled() && form.footballWeekday() == null) {
            throw new IllegalArgumentException("Fußballtag fehlt");
        }
        if (form.remindersEnabled() && form.reminderTime() == null) {
            throw new IllegalArgumentException("Uhrzeit für die Erinnerung fehlt");
        }
        ScheduleSettings settings = settings(user);
        settings.setTargetPerWeek(form.targetPerWeek());
        settings.setMinPerWeek(Math.min(2, form.targetPerWeek()));
        settings.setSessionMinutes(form.sessionMinutes());
        settings.setPreferredDays(form.preferredDays().stream().sorted().map(Weekdays::code)
                .collect(Collectors.joining(",")));
        settings.setFootballEnabled(form.footballEnabled());
        if (form.footballWeekday() != null) {
            settings.setFootballWeekday(Weekdays.code(form.footballWeekday()));
        }
        settings.setRemindersEnabled(form.remindersEnabled());
        if (form.reminderTime() != null) {
            settings.setReminderTime(form.reminderTime());
        }
    }

    /** The latest engine decisions, newest first (*Letzte Anpassungen*). */
    @Transactional(readOnly = true)
    public List<EngineEventEntity> recentEvents(String user, int limit) {
        return eventRepository.findByUserProfileIdOrderByIdDesc(user, org.springframework.data.domain.Limit.of(limit));
    }

    @Transactional(readOnly = true)
    public boolean assessmentDone(String user) {
        return blockRepository.findFirstByUserProfileIdAndStatusOrderByNumberDesc(user, BlockStatus.ACTIVE)
                .isPresent();
    }

    public boolean paused(String user) {
        LocalDate today = today();
        return pauseCalendar.paused(user, today, today).contains(today);
    }

    // --- engine input

    @Transactional
    public Context context(String user) {
        lockUser(user);
        LocalDate today = today();
        EngineCatalogService.Snapshot snapshot = catalogService.snapshot(user);
        Gear gear = catalogService.gear(user);
        ScheduleSettings settings = settings(user);
        PlanBlock block = rollOver(user, blockRepository.findFirstByUserProfileIdAndStatusOrderByNumberDesc(user,
                BlockStatus.ACTIVE).orElse(null), today);
        FitnessProfile profile = profileRepository.findById(user).orElse(null);
        EngineInput input = new EngineInput(snapshot.catalog(), gear, schedulerSettings(settings),
                calendar(user, settings, today), history(user, block), trainingBlock(block),
                templates(snapshot, block), states(user, snapshot), painFlags(user, snapshot),
                unlocked(user, snapshot), trackRungs(user, snapshot),
                profile == null ? null : profile.getPushUpMax(), comparison(profile));
        return new Context(user, today, snapshot, gear, input, block, settings);
    }

    // --- Programm (phase 2a)

    /** One exercise of plan A or B: label (superset number), rounds × range, current dose, technique if any. */
    public record PlanRow(String label, long exerciseId, String nameDe, String volumeDe, String doseDe,
                          String techniqueDe) {
    }

    public record PlanCard(String code, List<PlanRow> rows) {
    }

    /** The engine's view of a rung: status label and CSS class; current rung with dose and progress (0–100). */
    public record RungView(String css, String labelDe, String doseDe, Integer percent, String progressDe) {
    }

    public record ProgramView(String blockDe, List<PlanCard> plans, Map<Long, RungView> rungs) {
    }

    /** Plans A/B of the current block and every track's rung status and progress (§ 4.6.2). */
    @Transactional
    public ProgramView program(String user) {
        Context ctx = context(user);
        EngineInput in = ctx.input();
        Catalog catalog = ctx.catalog();
        List<PlanCard> plans = new ArrayList<>();
        for (Template template : in.templates().values().stream().sorted(Comparator.comparing(Template::code))
                .toList()) {
            List<PlanRow> rows = template.slots().stream()
                    .sorted(Comparator.comparingInt(Template.Slot::group).thenComparingInt(Template.Slot::position))
                    .map(slot -> planRow(ctx, template.code(), slot)).toList();
            plans.add(new PlanCard(template.code(), rows));
        }
        Map<Long, RungView> rungs = new HashMap<>();
        for (Tracks.TrackView track : Tracks.all(in)) {
            for (Tracks.Rung rung : track.rungs()) {
                Long id = ctx.snapshot().id(rung.exercise());
                RungView view = switch (rung.status()) {
                    case CURRENT -> new RungView("cur", "aktuell", dose(ctx, catalog.get(rung.exercise())),
                            track.progress() == null ? null : (int) Math.round(track.progress().fraction() * 100),
                            track.progress() == null ? null : track.progress().textDe());
                    case MASTERED -> new RungView("done", "gemeistert", null, null, null);
                    case READY -> new RungView("ready", "bereit", null, null, null);
                    default -> null;   // next, later, locked: the catalog's own note
                };
                if (id != null && view != null) {
                    rungs.put(id, view);
                }
            }
        }
        String blockDe = ctx.block() == null ? null : "Block " + ctx.block().getNumber() + " · Woche "
                + Math.min(in.block().week(ctx.today()), ctx.block().getWeeks()) + " von " + ctx.block().getWeeks()
                + (in.block().deload(ctx.today()) ? " · Deload-Woche" : "");
        return new ProgramView(blockDe, plans, rungs);
    }

    private static PlanRow planRow(Context ctx, String code, Template.Slot slot) {
        Catalog.Exercise e = ctx.catalog().get(slot.exercise());
        ExerciseState state = ctx.input().states().get(e.slug());
        String side = e.sides() > 1 ? " je Seite" : "";
        String volume = slot.rounds() + " × " + (e.timed()
                ? e.secondsMin() + "–" + e.secondsMax() + " s"
                : (state != null ? state.repMin() : e.repMin()) + "–" + (state != null ? state.repMax() : e.repMax())
                + side);
        String technique = state == null || state.technique() == Technique.NORMAL ? null : state.technique().labelDe();
        return new PlanRow(code + slot.group(), ctx.snapshot().id(e.slug()), e.nameDe(), volume, dose(ctx, e),
                technique);
    }

    /** "16 kg · 11 Wdh.", "Grün · Griff kurz · 15 Wdh.", "45 s"; null without a state. */
    private static String dose(Context ctx, Catalog.Exercise e) {
        ExerciseState state = ctx.input().states().get(e.slug());
        if (state == null) {
            return null;
        }
        if (e.timed()) {
            return state.targetSeconds() == null ? null : state.targetSeconds() + " s";
        }
        String load = state.load() == null || state.load().equals(Load.NONE) ? null
                : ctx.gear().loadText(state.load(), e.dumbbells());
        String reps = state.targetReps() == null ? null : state.targetReps() + " Wdh.";
        return load == null ? reps : reps == null ? load : load + " · " + reps;
    }

    /** The comparison tests run once birth date and sex are set (D21). */
    public static EngineInput.Comparison comparison(FitnessProfile profile) {
        return profile == null || profile.getBirthDate() == null || profile.getSex() == null ? null
                : new EngineInput.Comparison(profile.getPushUpTestedOn(), profile.getSitToStandTestedOn());
    }

    @Transactional(readOnly = true)
    public Optional<FitnessProfile> profile(String user) {
        return profileRepository.findById(user);
    }

    /** Birth date and sex on Einstellungen; the queue gets the comparison tests on its next refresh. */
    @Transactional
    public void saveProfile(String user, LocalDate birthDate, Sex sex) {
        LocalDate today = today();
        if (birthDate == null || sex == null) {
            throw new IllegalArgumentException("Geburtsdatum und Geschlecht angeben.");
        }
        if (birthDate.isAfter(today.minusYears(15)) || birthDate.isBefore(today.minusYears(100))) {
            throw new IllegalArgumentException("Geburtsdatum prüfen.");
        }
        FitnessProfile profile = profileOf(user);
        profile.setBirthDate(birthDate);
        profile.setSex(sex);
        profileRepository.save(profile);
        log.info("Fitness profile of {}: birth date and sex saved", user);
    }

    private FitnessProfile profileOf(String user) {
        return profileRepository.findById(user).orElseGet(() -> {
            FitnessProfile created = new FitnessProfile();
            created.setUserProfileId(user);
            return created;
        });
    }

    static Scheduler.Settings schedulerSettings(ScheduleSettings s) {
        return new Scheduler.Settings(s.getTargetPerWeek(), s.getMinPerWeek(), Weekdays.parseList(s.getPreferredDays()),
                s.getSessionMinutes());
    }

    private Scheduler.Calendar calendar(String user, ScheduleSettings settings, LocalDate today) {
        LocalDate from = today.minusDays(14);
        LocalDate to = today.plusDays(Scheduler.HORIZON_DAYS + 7L);
        Map<String, Scheduler.WeekOverride> weeks = new HashMap<>();
        DayOfWeek weekday = Weekdays.parse(settings.getFootballWeekday());
        for (FootballWeek week : footballWeekRepository.findByUserProfileId(user)) {
            weeks.put(week.getIsoWeek(), new Scheduler.WeekOverride(week.isPlanned(),
                    week.getWeekday() == null ? weekday : Weekdays.parse(week.getWeekday())));
        }
        Scheduler.Football football = new Scheduler.Football(settings.isFootballEnabled(), weekday, weeks,
                footballCalendar.actual(user, from, today));
        return new Scheduler.Calendar(pauseCalendar.paused(user, from, to), football);
    }

    private Scheduler.History history(String user, PlanBlock block) {
        List<FitnessSession> finished = sessionRepository.findByUserProfileIdAndStatusInOrderBySequenceNo(user,
                List.of(SessionStatus.DONE, SessionStatus.SKIPPED));
        if (finished.isEmpty()) {
            return Scheduler.History.NONE;
        }
        // the football replacement stays outside the rotation, the rest days and the weekly count
        List<FitnessSession> rotation = finished.stream().filter(s -> s.getKind() != SessionKind.REPLACEMENT).toList();
        List<LocalDate> dates = rotation.stream().filter(s -> s.getStatus() == SessionStatus.DONE)
                .map(FitnessSession::getDoneOn).toList();
        Set<LocalDate> replacementDays = finished.stream().filter(s -> s.getKind() == SessionKind.REPLACEMENT)
                .map(FitnessSession::getDoneOn).filter(Objects::nonNull).collect(Collectors.toSet());
        long assessments = rotation.stream()
                .filter(s -> s.getStatus() == SessionStatus.DONE && s.getKind() == SessionKind.ASSESSMENT)
                .map(FitnessSession::getTemplateCode).distinct().count();
        int assessmentsDone = block != null ? 2 : (int) Math.min(2, assessments);
        return new Scheduler.History(dates, finished.getLast().getSequenceNo(),
                rotation.isEmpty() ? null : rotation.getLast().getTemplateCode(), assessmentsDone, replacementDays);
    }

    private static EngineInput.TrainingBlock trainingBlock(PlanBlock block) {
        return block == null ? null : new EngineInput.TrainingBlock(block.getNumber(), block.getStartsOn(),
                block.getWeeks());
    }

    private static Map<String, Template> templates(EngineCatalogService.Snapshot snapshot, PlanBlock block) {
        Map<String, Template> templates = new TreeMap<>();
        if (block == null) {
            return templates;
        }
        for (PlanTemplate t : block.getTemplates()) {
            templates.put(t.getCode(), new Template(t.getCode(), t.getSlots().stream()
                    .map(s -> new Template.Slot(s.getId(), s.getSupersetGroup(), s.getPosition(), s.getPriority(),
                            s.getTrackCode(), snapshot.slug(s.getExerciseId()), s.getSets(), s.getRirTarget()))
                    .toList()));
        }
        return templates;
    }

    private Map<String, ExerciseState> states(String user, EngineCatalogService.Snapshot snapshot) {
        Map<String, ExerciseState> states = new TreeMap<>();
        for (ExerciseStateEntity e : stateRepository.findByUserProfileId(user)) {
            String slug = snapshot.slug(e.getExerciseId());
            if (slug != null) {
                states.put(slug, new ExerciseState(slug, load(e), e.getTargetReps(), e.getTargetSeconds(),
                        e.getRepMin(), e.getRepMax(), e.getTechnique(), e.getBestE1rm(), e.getStallCount(),
                        e.getMissCount(), e.getExposures(), e.getLastProgressOn(), e.isCalibrating(),
                        e.getRangeSwitchedBlock()));
            }
        }
        return states;
    }

    private static Load load(ExerciseStateEntity e) {
        if (e.getDumbbellKg() != null) {
            return Load.dumbbell(e.getDumbbellKg());
        }
        if (e.getBandLevelId() != null) {
            return Load.band(e.getBandLevelId(), e.getBandGrip() == null ? 1 : e.getBandGrip());
        }
        return Load.NONE;
    }

    private List<PainFlag> painFlags(String user, EngineCatalogService.Snapshot snapshot) {
        return painFlagRepository.findByUserProfileIdAndResolvedOnIsNullOrderById(user).stream()
                .map(f -> painFlag(f, snapshot)).toList();
    }

    public static PainFlag painFlag(PainFlagEntity f, EngineCatalogService.Snapshot snapshot) {
        return new PainFlag(f.getId(), f.getLocation(), f.getSide(), f.getSeverity(),
                snapshot.slug(f.getExerciseId()), f.getSinceDate(), f.getPainFreeSessions(), f.getResolvedOn());
    }

    private Set<String> unlocked(String user, EngineCatalogService.Snapshot snapshot) {
        return unlockedRepository.findByUserProfileId(user).stream().map(u -> snapshot.slug(u.getExerciseId()))
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
    }

    private Map<String, String> trackRungs(String user, EngineCatalogService.Snapshot snapshot) {
        Map<String, String> rungs = new TreeMap<>();
        trackStateRepository.findByUserProfileId(user).forEach(t -> {
            String slug = snapshot.slug(t.getExerciseId());
            if (slug != null) {
                rungs.put(t.getTrackCode(), slug);
            }
        });
        return rungs;
    }

    // --- the rolling queue

    /** The next sessions (first = next), regenerated unless started. */
    @Transactional
    public List<FitnessSession> upcoming(String user) {
        return refresh(context(user));
    }

    /**
     * Regenerates the planned sessions of the queue. A started session keeps its frozen plan; a changed plan gets a
     * new {@code planVersion}; a session moved by "Verschieben" keeps its date and the later ones follow it.
     */
    @Transactional
    public List<FitnessSession> refresh(Context ctx) {
        List<PlannedSession> planned = new ArrayList<>(Engine.upcoming(ctx.input(), ctx.today()));
        pinFixedDate(ctx, planned);
        List<FitnessSession> rows = new ArrayList<>();
        for (PlannedSession p : planned) {
            FitnessSession row = sessionRepository.findByUserProfileIdAndSequenceNo(ctx.user(), p.sequenceNo())
                    .orElseGet(FitnessSession::new);
            if (row.getId() != null && row.getStatus() != SessionStatus.PLANNED) {
                if (row.getStatus() == SessionStatus.STARTED) {
                    rows.add(row);
                }
                continue;
            }
            String json = JSON.writeValueAsString(p);
            if (row.getId() == null) {
                row.setUserProfileId(ctx.user());
                row.setSequenceNo(p.sequenceNo());
                row.setStatus(SessionStatus.PLANNED);
                row.setPlanVersion(1);
            } else if (json.equals(row.getPlanJson())) {
                rows.add(row);
                continue;
            } else {
                keep(row);
                row.setPlanVersion(row.getPlanVersion() + 1);
            }
            row.setBlockId(ctx.block() == null ? null : ctx.block().getId());
            row.setTemplateCode(p.templateCode());
            row.setKind(p.kind());
            row.setSuggestedDate(p.suggestedDate());
            row.setPlanJson(json);
            row.setModifiers(p.modifiers().isEmpty() ? null : p.modifiers().stream().map(Modifier::name).sorted()
                    .collect(Collectors.joining(",")));
            row.setEngineVersion(Engine.VERSION);
            row.setGeneratedAt(now());
            rows.add(sessionRepository.save(row));
        }
        return rows;
    }

    private void pinFixedDate(Context ctx, List<PlannedSession> planned) {
        if (planned.isEmpty()) {
            return;
        }
        Optional<FitnessSession> first = sessionRepository.findByUserProfileIdAndSequenceNo(ctx.user(),
                planned.getFirst().sequenceNo());
        // the football replacement is today only; a moved session keeps its date on its row until it comes next
        if (first.isEmpty() || first.get().getFixedDate() == null
                || planned.getFirst().kind() == SessionKind.REPLACEMENT) {
            return;
        }
        LocalDate fixed = first.get().getFixedDate();
        if (fixed.isBefore(ctx.today())) {
            first.get().setFixedDate(null);
            sessionRepository.save(first.get());
            return;
        }
        planned.set(0, planned.getFirst().withSuggestedDate(fixed));
        Scheduler.History history = ctx.input().history();
        List<LocalDate> done = new ArrayList<>(history.doneDates());
        done.add(fixed);
        List<LocalDate> later = Scheduler.suggestDates(new Scheduler.History(done, history.lastSequenceNo(),
                        history.lastTemplateCode(), history.assessmentsDone(), history.replacementDays()),
                ctx.input().settings(),
                ctx.input().calendar(), ctx.today(), planned.size() - 1);
        for (int i = 1; i < planned.size(); i++) {
            planned.set(i, planned.get(i).withSuggestedDate(i - 1 < later.size() ? later.get(i - 1) : null));
        }
    }

    public static PlannedSession plan(FitnessSession session) {
        return JSON.readValue(session.getPlanJson(), PlannedSession.class);
    }

    /** The version before a regeneration stays readable: a log is judged against the version the app played. */
    private void keep(FitnessSession row) {
        SessionPlan old = new SessionPlan();
        old.setSessionId(row.getId());
        old.setPlanVersion(row.getPlanVersion());
        old.setPlanJson(row.getPlanJson());
        old.setGeneratedAt(row.getGeneratedAt());
        planRepository.save(old);
    }

    /** The plan of {@code version} (the one the app played); the current plan if that version is unknown. */
    @Transactional(readOnly = true)
    public PlannedSession played(FitnessSession session, Integer version) {
        if (version == null || version == session.getPlanVersion()) {
            return plan(session);
        }
        return planRepository.findById(new SessionPlan.Key(session.getId(), version))
                .map(p -> JSON.readValue(p.getPlanJson(), PlannedSession.class))
                .orElseGet(() -> {
                    log.warn("Fitness session {}: plan version {} unknown, judged against version {}",
                            session.getId(), version, session.getPlanVersion());
                    return plan(session);
                });
    }

    @Transactional(readOnly = true)
    public FitnessSession session(String user, long id) {
        return sessionRepository.findByIdAndUserProfileId(id, user)
                .orElseThrow(() -> FitnessProblem.notFound("Diese Einheit gibt es nicht."));
    }

    /** Freezes the plan; idempotent. */
    @Transactional
    public FitnessSession start(String user, long id, LocalDateTime startedAt) {
        FitnessSession session = session(user, id);
        if (session.getStatus() == SessionStatus.DONE || session.getStatus() == SessionStatus.SKIPPED) {
            throw FitnessProblem.conflict("Diese Einheit ist schon abgeschlossen.");
        }
        if (session.getStatus() == SessionStatus.PLANNED) {
            session.setStatus(SessionStatus.STARTED);
            session.setStartedAt(startedAt);
            session = sessionRepository.save(session);
        }
        return session;
    }

    /** Skips the next session; a repeat with the same request id changes nothing. */
    @Transactional
    public void skip(String user, long id, String clientRequestId, String reason) {
        FitnessSession session = session(user, id);
        if (session.getStatus() == SessionStatus.SKIPPED && clientRequestId.equals(session.getClientRequestId())) {
            return;
        }
        if (session.getStatus() == SessionStatus.DONE || session.getStatus() == SessionStatus.SKIPPED) {
            throw FitnessProblem.conflict("Diese Einheit ist schon abgeschlossen.");
        }
        List<FitnessSession> next = upcoming(user);
        if (next.isEmpty() || !next.getFirst().getId().equals(session.getId())) {
            throw FitnessProblem.conflict("Nur die nächste Einheit kann übersprungen werden.");
        }
        session.setStatus(SessionStatus.SKIPPED);
        session.setDoneOn(today());
        session.setClientRequestId(clientRequestId);
        session.setSkipReason(reason);
        sessionRepository.save(session);
        log.info("Fitness session {} of {} skipped ({})", id, user, reason);
    }

    /** Moves the next session to {@code date}; at least one rest day after the last session. */
    @Transactional
    public void reschedule(String user, long id, String clientRequestId, LocalDate date) {
        Context ctx = context(user);
        FitnessSession session = session(user, id);
        if (clientRequestId.equals(session.getClientRequestId()) && date.equals(session.getFixedDate())) {
            return;
        }
        List<FitnessSession> next = refresh(ctx);
        if (next.isEmpty() || !next.getFirst().getId().equals(session.getId())) {
            throw FitnessProblem.unprocessable("Nur die nächste Einheit kann verschoben werden.");
        }
        if (session.getKind() == SessionKind.REPLACEMENT) {
            throw FitnessProblem.unprocessable("Ersatz Fußball gibt es nur heute.");
        }
        if (date.isBefore(ctx.today())) {
            throw FitnessProblem.unprocessable("Das Datum liegt in der Vergangenheit.");
        }
        if (date.isAfter(ctx.today().plusDays(RESCHEDULE_DAYS))) {
            throw FitnessProblem.unprocessable("Höchstens " + RESCHEDULE_DAYS + " Tage im Voraus.");
        }
        LocalDate last = ctx.input().history().lastDone();
        if (last != null && date.isBefore(last.plusDays(2))) {
            throw FitnessProblem.unprocessable("Nach der letzten Einheit (" + last + ") braucht es einen Ruhetag.");
        }
        session.setFixedDate(date);
        session.setClientRequestId(clientRequestId);
        sessionRepository.save(session);
    }

    // --- football

    /** "Fußball diese Woche ja/nein"; a week like the default keeps no row. */
    @Transactional
    public void footballWeek(String user, String isoWeek, boolean planned, DayOfWeek weekday) {
        ScheduleSettings settings = settings(user);
        DayOfWeek standard = Weekdays.parse(settings.getFootballWeekday());
        DayOfWeek day = weekday == null ? standard : weekday;
        boolean asDefault = settings.isFootballEnabled() ? planned && day == standard : !planned;
        FootballWeek.Key key = new FootballWeek.Key(user, isoWeek);
        if (asDefault) {
            footballWeekRepository.deleteById(key);
            return;
        }
        FootballWeek week = footballWeekRepository.findById(key).orElseGet(FootballWeek::new);
        week.setUserProfileId(user);
        week.setIsoWeek(isoWeek);
        week.setPlanned(planned);
        week.setWeekday(planned ? Weekdays.code(day) : null);
        footballWeekRepository.save(week);
    }

    // --- week overview

    @Transactional
    public WeekView week(String user, LocalDate anyDay) {
        Context ctx = context(user);
        List<FitnessSession> upcoming = refresh(ctx);
        LocalDate monday = anyDay.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate sunday = monday.plusDays(6);
        Map<LocalDate, FitnessSession> done = new LinkedHashMap<>();
        sessionRepository.findByUserProfileIdAndStatusInOrderBySequenceNo(user, EnumSet.of(SessionStatus.DONE))
                .stream().filter(s -> s.getDoneOn() != null && !s.getDoneOn().isBefore(monday)
                        && !s.getDoneOn().isAfter(sunday)).forEach(s -> done.put(s.getDoneOn(), s));
        Map<LocalDate, FitnessSession> suggested = new HashMap<>();
        for (FitnessSession s : upcoming) {
            if (s.getSuggestedDate() != null) {
                suggested.putIfAbsent(s.getSuggestedDate(), s);
            }
        }
        Scheduler.Calendar calendar = ctx.input().calendar();
        Map<LocalDate, Boolean> actual = calendar.football().actual();
        List<DayView> days = new ArrayList<>();
        for (LocalDate d = monday; !d.isAfter(sunday); d = d.plusDays(1)) {
            FitnessSession session = done.getOrDefault(d, suggested.get(d));
            String state = done.containsKey(d) ? "DONE"
                    : calendar.paused().contains(d) ? "PAUSED"
                    : calendar.football().on(d) ? "FOOTBALL"
                    : suggested.containsKey(d) ? "SUGGESTED"
                    : calendar.football().on(d.plusDays(1)) ? "BLOCKED_BEFORE_FOOTBALL" : "REST";
            boolean withSession = "DONE".equals(state) || "SUGGESTED".equals(state);
            days.add(new DayView(d, state, withSession ? session.getId() : null,
                    withSession ? plan(session).titleDe() : null));
        }
        ScheduleSettings settings = ctx.settings();
        String iso = Scheduler.isoWeek(monday);
        DayOfWeek standard = Weekdays.parse(settings.getFootballWeekday());
        Scheduler.WeekOverride override = calendar.football().weeks().get(iso);
        boolean planned = override != null ? override.planned() : settings.isFootballEnabled();
        DayOfWeek weekday = override != null && override.weekday() != null ? override.weekday() : standard;
        Boolean answer = actual.get(monday.plusDays(weekday.getValue() - 1L));
        return new WeekView(iso, done.size(), settings.getTargetPerWeek(), settings.getMinPerWeek(), planned, weekday,
                answer == null ? "UNKNOWN" : answer ? "PLAYED" : "CANCELLED", days);
    }

    // --- pain flags

    @Transactional(readOnly = true)
    public List<PainFlag> openPainFlags(String user) {
        return painFlags(user, catalogService.snapshot(user));
    }

    // --- after a log

    /**
     * Stores what the engine decided after a log: states, plan changes, a new block, pain flags, unlocked rungs,
     * track rungs, the push-up test and the events; marks the session done.
     *
     * @param newFlagNotes notes of the newly reported pain flags, in reporting order
     */
    @Transactional
    public void apply(Context ctx, FitnessSession session, Engine.LogOutcome outcome, LocalDate date, long logId,
                      List<String> newFlagNotes) {
        String user = ctx.user();
        EngineCatalogService.Snapshot snapshot = ctx.snapshot();
        outcome.states().forEach((slug, state) -> {
            if (!state.equals(ctx.input().states().get(slug))) {
                saveState(user, snapshot.id(slug), state);
            }
        });
        if (outcome.block() != null) {
            createBlock(ctx, outcome);
        } else if (ctx.block() != null) {
            updateTemplates(ctx, outcome.templates());
        }
        savePainFlags(ctx, outcome.painFlags(), logId, newFlagNotes);
        for (String slug : outcome.unlocked()) {
            if (!ctx.input().unlocked().contains(slug)) {
                UnlockedRung rung = new UnlockedRung();
                rung.setUserProfileId(user);
                rung.setExerciseId(snapshot.id(slug));
                rung.setUnlockedOn(date);
                unlockedRepository.save(rung);
            }
        }
        outcome.trackRungs().forEach((code, slug) -> {
            if (!slug.equals(ctx.input().trackRungs().get(code))) {
                TrackState track = new TrackState();
                track.setUserProfileId(user);
                track.setTrackCode(code);
                track.setExerciseId(snapshot.id(slug));
                trackStateRepository.save(track);
            }
        });
        if (outcome.pushUpTested() != null || outcome.sitToStandTested() != null) {
            FitnessProfile profile = profileOf(user);
            if (outcome.pushUpTested() != null) {
                profile.setPushUpMax(outcome.pushUpTested());
                profile.setPushUpTestedOn(date);
            }
            if (outcome.sitToStandTested() != null) {
                profile.setSitToStand(outcome.sitToStandTested());
                profile.setSitToStandTestedOn(date);
            }
            profileRepository.save(profile);
        }
        LocalDateTime now = now();
        for (EngineEvent event : outcome.events()) {
            EngineEventEntity row = new EngineEventEntity();
            row.setUserProfileId(user);
            row.setAt(now);
            row.setType(event.type().name());
            row.setExerciseId(event.exercise() == null ? null
                    : snapshot.catalog().find(event.exercise()).map(e -> snapshot.id(e.slug())).orElse(null));
            row.setSessionId(session.getId());
            row.setMessageDe(event.messageDe().length() > MESSAGE_LENGTH
                    ? event.messageDe().substring(0, MESSAGE_LENGTH) : event.messageDe());
            eventRepository.save(row);
        }
        session.setStatus(SessionStatus.DONE);
        session.setDoneOn(date);
        sessionRepository.save(session);
    }

    private void saveState(String user, long exerciseId, ExerciseState state) {
        ExerciseStateEntity e = stateRepository.findById(new ExerciseStateEntity.Key(user, exerciseId))
                .orElseGet(ExerciseStateEntity::new);
        e.setUserProfileId(user);
        e.setExerciseId(exerciseId);
        Load load = state.load() == null ? Load.NONE : state.load();
        e.setDumbbellKg(load.kg());
        e.setBandLevelId(load.bandLevelId());
        e.setBandGrip(load.isBand() ? load.grip() : null);
        e.setTargetReps(state.targetReps());
        e.setTargetSeconds(state.targetSeconds());
        e.setRepMin(state.repMin());
        e.setRepMax(state.repMax());
        e.setTechnique(state.technique());
        e.setBestE1rm(state.bestE1rm() == null ? null : state.bestE1rm().setScale(2, RoundingMode.HALF_UP));
        e.setStallCount(state.stallCount());
        e.setMissCount(state.missCount());
        e.setExposures(state.exposures());
        e.setLastProgressOn(state.lastProgressOn());
        e.setCalibrating(state.calibrating());
        e.setRangeSwitchedBlock(state.rangeSwitchedBlock());
        stateRepository.save(e);
    }

    /**
     * § 8.1 step 7 (no review yet): once the deload week is over, the next block starts by the rules, with the same
     * plans; it starts the day after the old one ended, whenever plan-man notices.
     */
    private PlanBlock rollOver(String user, PlanBlock block, LocalDate today) {
        while (block != null && !today.isBefore(block.getStartsOn().plusWeeks(block.getWeeks()))) {
            PlanBlock next = new PlanBlock();
            next.setUserProfileId(user);
            next.setNumber(block.getNumber() + 1);
            next.setStartsOn(block.getStartsOn().plusWeeks(block.getWeeks()));
            next.setWeeks(block.getWeeks());
            next.setDeloadWeek(block.getWeeks());
            next.setStatus(BlockStatus.ACTIVE);
            next.setOrigin(BlockOrigin.RULES);
            next.setCreatedAt(now());
            for (PlanTemplate old : block.getTemplates()) {
                PlanTemplate t = new PlanTemplate();
                t.setBlock(next);
                t.setCode(old.getCode());
                t.setNameDe(old.getNameDe());
                for (PlanSlot o : old.getSlots()) {
                    PlanSlot s = new PlanSlot();
                    s.setTemplate(t);
                    s.setPosition(o.getPosition());
                    s.setSupersetGroup(o.getSupersetGroup());
                    s.setPattern(o.getPattern());
                    s.setTrackCode(o.getTrackCode());
                    s.setPriority(o.getPriority());
                    s.setExerciseId(o.getExerciseId());
                    s.setSets(o.getSets());
                    s.setRepMin(o.getRepMin());
                    s.setRepMax(o.getRepMax());
                    s.setRirTarget(o.getRirTarget());
                    s.setRestSeconds(o.getRestSeconds());
                    t.getSlots().add(s);
                }
                next.getTemplates().add(t);
            }
            block.setStatus(BlockStatus.DONE);
            blockRepository.save(block);
            next = blockRepository.save(next);
            EngineEventEntity row = new EngineEventEntity();
            row.setUserProfileId(user);
            row.setAt(now());
            row.setType(EngineEvent.Type.NEW_BLOCK.name());
            row.setMessageDe("Block " + next.getNumber() + " beginnt: gleiche Pläne, " + next.getWeeks()
                    + " Wochen, die letzte ist die Deload-Woche.");
            eventRepository.save(row);
            log.info("Fitness block {} created by the rules for {} ({} weeks from {})", next.getNumber(), user,
                    next.getWeeks(), next.getStartsOn());
            block = next;
        }
        return block;
    }

    private void createBlock(Context ctx, Engine.LogOutcome outcome) {
        LocalDateTime now = now();
        for (PlanBlock old : blockRepository.findByUserProfileIdAndStatus(ctx.user(), BlockStatus.ACTIVE)) {
            old.setStatus(BlockStatus.DONE);
            blockRepository.save(old);
        }
        EngineInput.TrainingBlock spec = outcome.block();
        PlanBlock block = new PlanBlock();
        block.setUserProfileId(ctx.user());
        block.setNumber(spec.number());
        block.setStartsOn(spec.startsOn());
        block.setWeeks(spec.weeks());
        block.setDeloadWeek(spec.weeks());
        block.setStatus(BlockStatus.ACTIVE);
        block.setOrigin(BlockOrigin.ASSESSMENT);
        block.setCreatedAt(now);
        for (Template template : outcome.templates().values()) {
            PlanTemplate t = new PlanTemplate();
            t.setBlock(block);
            t.setCode(template.code());
            t.setNameDe("Plan " + template.code());
            for (Template.Slot slot : template.slots()) {
                PlanSlot s = new PlanSlot();
                s.setTemplate(t);
                fillSlot(ctx, s, slot);
                t.getSlots().add(s);
            }
            block.getTemplates().add(t);
        }
        blockRepository.save(block);
        log.info("Fitness block {} created for {} ({} weeks from {})", spec.number(), ctx.user(), spec.weeks(),
                spec.startsOn());
    }

    private void updateTemplates(Context ctx, Map<String, Template> templates) {
        boolean changed = false;
        for (PlanTemplate t : ctx.block().getTemplates()) {
            Template template = templates.get(t.getCode());
            if (template == null) {
                continue;
            }
            for (Template.Slot slot : template.slots()) {
                for (PlanSlot s : t.getSlots()) {
                    if (s.getId() == slot.id() && s.getExerciseId() != ctx.snapshot().id(slot.exercise())) {
                        fillSlot(ctx, s, slot);
                        changed = true;
                    }
                }
            }
        }
        if (changed) {
            blockRepository.save(ctx.block());
        }
    }

    private static void fillSlot(Context ctx, PlanSlot s, Template.Slot slot) {
        Catalog.Exercise exercise = ctx.catalog().get(slot.exercise());
        s.setPosition(slot.position());
        s.setSupersetGroup(slot.group());
        s.setPattern(exercise.pattern());
        s.setTrackCode(slot.trackCode());
        s.setPriority(slot.priority());
        s.setExerciseId(ctx.snapshot().id(slot.exercise()));
        s.setSets(slot.rounds());
        s.setRepMin(exercise.repMin());
        s.setRepMax(exercise.repMax());
        s.setRirTarget(slot.rirTarget());
    }

    private void savePainFlags(Context ctx, List<PainFlag> flags, long logId, List<String> notes) {
        int next = 0;
        Set<Long> known = new HashSet<>();
        ctx.input().painFlags().forEach(f -> known.add(f.id()));
        for (PainFlag flag : flags) {
            if (flag.id() == 0) {
                PainFlagEntity e = new PainFlagEntity();
                e.setLogId(logId);
                e.setUserProfileId(ctx.user());
                e.setLocation(flag.location());
                e.setSide(flag.side());
                e.setSeverity(flag.severity());
                e.setExerciseId(flag.exercise() == null ? null
                        : ctx.catalog().find(flag.exercise()).map(x -> ctx.snapshot().id(x.slug())).orElse(null));
                e.setNote(next < notes.size() ? notes.get(next) : null);
                next++;
                e.setSinceDate(flag.since());
                e.setPainFreeSessions(flag.painFreeSessions());
                e.setResolvedOn(flag.resolvedOn());
                painFlagRepository.save(e);
            } else if (known.contains(flag.id())) {
                painFlagRepository.findById(flag.id()).ifPresent(e -> {
                    e.setSeverity(flag.severity());
                    e.setPainFreeSessions(flag.painFreeSessions());
                    e.setResolvedOn(flag.resolvedOn());
                    painFlagRepository.save(e);
                });
            }
        }
    }
}

package at.v3rtumnus.planman.fitness.progress;

import at.v3rtumnus.planman.fitness.engine.Catalog;
import at.v3rtumnus.planman.fitness.engine.ExerciseState;
import at.v3rtumnus.planman.fitness.engine.Gear;
import at.v3rtumnus.planman.fitness.engine.Ladder;
import at.v3rtumnus.planman.fitness.engine.Load;
import at.v3rtumnus.planman.fitness.engine.MovementPattern;
import at.v3rtumnus.planman.fitness.engine.NextStep;
import at.v3rtumnus.planman.fitness.engine.PlannedSession;
import at.v3rtumnus.planman.fitness.engine.SessionKind;
import at.v3rtumnus.planman.fitness.engine.SessionLog;
import at.v3rtumnus.planman.fitness.engine.Strength;
import at.v3rtumnus.planman.fitness.engine.Template;
import at.v3rtumnus.planman.fitness.events.FootballCalendar;
import at.v3rtumnus.planman.fitness.events.HealthPauseCalendar;
import at.v3rtumnus.planman.fitness.logging.entity.SessionLogEntity;
import at.v3rtumnus.planman.fitness.logging.entity.SetLogEntity;
import at.v3rtumnus.planman.fitness.logging.repo.SessionLogRepository;
import at.v3rtumnus.planman.fitness.logging.repo.SetLogRepository;
import at.v3rtumnus.planman.fitness.norms.NormService;
import at.v3rtumnus.planman.fitness.norms.NormTest;
import at.v3rtumnus.planman.fitness.planning.PlanningService;
import at.v3rtumnus.planman.fitness.planning.entity.EngineEventEntity;
import at.v3rtumnus.planman.fitness.planning.entity.FitnessProfile;
import at.v3rtumnus.planman.fitness.planning.entity.FitnessSession;
import at.v3rtumnus.planman.fitness.planning.entity.PlanBlock;
import at.v3rtumnus.planman.fitness.planning.entity.SessionStatus;
import at.v3rtumnus.planman.fitness.planning.repo.EngineEventRepository;
import at.v3rtumnus.planman.fitness.planning.repo.FitnessSessionRepository;
import at.v3rtumnus.planman.fitness.planning.repo.PlanBlockRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.IsoFields;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The *Fortschritt* page (phase 2b-1): steps per exercise and the *Trainingslevel* (their sum), strength per movement
 * since the start, milestones, and sessions per week with the streak of weeks that reached the minimum.
 */
@Service
@RequiredArgsConstructor
public class ProgressService {

    static final int WEEKS_SHOWN = 12;
    static final int MILESTONES_SHOWN = 20;
    static final int BAR_SCALE = 20;
    private static final Set<String> SICK = Set.of("SICK", "PAIN");
    private static final Pattern NEXT_LOAD = Pattern.compile("^(.*?): (?:viel Reserve, )?nächstes Mal (.+?), \\d+ Wdh\\.$");
    private static final Pattern TRAILING_NUMBER = Pattern.compile("(\\d+)$");
    private static final Map<String, String> ICONS = Map.ofEntries(
            Map.entry("PROGRESS_LOAD", "bi-arrow-up-circle"), Map.entry("VARIATION_SWITCH", "bi-arrow-right-circle"),
            Map.entry("UNLOCKED", "bi-unlock"), Map.entry("STALL_RANGE", "bi-arrow-repeat"),
            Map.entry("STALL_TECHNIQUE", "bi-arrow-repeat"), Map.entry("CEILING_TECHNIQUE", "bi-arrow-repeat"),
            Map.entry("FIRST_BLOCK", "bi-flag"), Map.entry("NEW_BLOCK", "bi-flag"),
            Map.entry("PUSH_UP_TEST", "bi-clipboard-data"), Map.entry("SIT_TO_STAND_TEST", "bi-clipboard-data"));
    /** Movements for the strength bars; prehab and core have no e1RM worth comparing. */
    private static final Map<String, Set<MovementPattern>> MOVEMENTS = movements();

    private final PlanningService planning;
    private final FitnessSessionRepository sessionRepository;
    private final SessionLogRepository sessionLogRepository;
    private final SetLogRepository setLogRepository;
    private final EngineEventRepository eventRepository;
    private final PlanBlockRepository blockRepository;
    private final FootballCalendar footballCalendar;
    private final HealthPauseCalendar pauseCalendar;
    private final NormService norms;

    public record ProgressView(boolean started, int level, int levelWeek, List<StepRow> steps,
                               List<MovementBar> movements, List<Curve> curves, List<Milestone> milestones,
                               Consistency consistency) {
    }

    /** One exercise of the current plans: next goal, steps since its start, steps left to the ladder's top. */
    public record StepRow(long exerciseId, String nameDe, String goalDe, int gained, int left, String topDe,
                          int percent, NextStep next, String nextTextDe) {
    }

    /**
     * Strength change of a movement since its first regular session; {@code percent} null without two sessions.
     * {@code width}: the bar, full at the largest gain shown (at least {@value #BAR_SCALE} %).
     */
    public record MovementBar(String labelDe, Integer percent, int width, int exercises) {
    }

    /** Best e1RM per training day of one exercise. */
    public record Curve(long exerciseId, String nameDe, List<String> dates, List<BigDecimal> values) {
    }

    public record Milestone(LocalDate on, String icon, String textDe) {
    }

    /** {@code state}: ok (minimum reached), neutral (pause, sick, deload), missed, current (week not over). */
    public record WeekRow(String labelDe, List<DayCell> days, int sessions, String state) {
    }

    public record DayCell(LocalDate date, boolean session, boolean football, boolean paused, boolean sick,
                          boolean future) {
    }

    public record Consistency(List<WeekRow> weeks, int streak, int best, int minimum) {
    }

    record Dose(LocalDate on, Load load, Integer reps, Integer seconds) {
    }

    @Transactional
    public ProgressView progress(String user) {
        PlanningService.Context ctx = planning.context(user);
        List<FitnessSession> sessions = sessionRepository.findByUserProfileIdAndStatusInOrderBySequenceNo(user,
                EnumSet.of(SessionStatus.DONE, SessionStatus.SKIPPED));
        List<FitnessSession> done = sessions.stream()
                .filter(s -> s.getStatus() == SessionStatus.DONE && s.getDoneOn() != null).toList();
        Map<String, List<Dose>> history = history(done);

        List<String> planned = plannedSlugs(ctx);
        Map<String, Dose> now = now(ctx, history, planned);
        int[] levels = levels(ctx, history, now);
        int level = levels[0];
        int levelBefore = levels[1];

        List<StepRow> steps = new ArrayList<>();
        for (String slug : planned) {
            Catalog.Exercise e = ctx.catalog().find(slug).orElse(null);
            Dose current = now.get(slug);
            if (e == null || current == null) {
                continue;
            }
            List<Dose> past = history.getOrDefault(slug, List.of());
            int pos = position(ctx.gear(), e, current);
            int gained = past.isEmpty() ? 0 : pos - position(ctx.gear(), e, past.getFirst());
            int top = Ladder.top(e, ctx.gear());
            NextStep next = NextStep.of(ctx.input(), ctx.input().templates().values(), e,
                    ctx.input().states().get(slug)).orElse(null);
            steps.add(new StepRow(ctx.snapshot().id(slug), e.nameDe(), dose(ctx.gear(), e, current), gained,
                    Math.max(0, top - pos), topDe(ctx.gear(), e), top <= 0 ? 100 : Math.min(100, pos * 100 / top),
                    next, next == null ? null : next.textDe()));
        }

        Set<Long> regular = new HashSet<>();
        done.stream().filter(s -> s.getKind() == SessionKind.REGULAR).forEach(s -> regular.add(s.getId()));
        List<Curve> curves = curves(ctx, user, planned, regular);
        return new ProgressView(!done.isEmpty(), level, level - levelBefore, steps, movementBars(ctx, curves),
                curves, milestones(ctx, user), consistency(ctx, user, sessions, done));
    }

    /** The *Trainingslevel* now (for the app's result card). */
    @Transactional
    public int level(String user) {
        PlanningService.Context ctx = planning.context(user);
        List<FitnessSession> done = sessionRepository.findByUserProfileIdAndStatusInOrderBySequenceNo(user,
                EnumSet.of(SessionStatus.DONE)).stream().filter(s -> s.getDoneOn() != null).toList();
        Map<String, List<Dose>> history = history(done);
        return levels(ctx, history, now(ctx, history, plannedSlugs(ctx)))[0];
    }

    // --- steps

    /** The current dose per exercise: its state, else its last prescription. */
    private static Map<String, Dose> now(PlanningService.Context ctx, Map<String, List<Dose>> history,
                                         List<String> planned) {
        Map<String, Dose> now = new HashMap<>();
        Set<String> slugs = new LinkedHashSet<>(history.keySet());
        slugs.addAll(planned);
        for (String slug : slugs) {
            ExerciseState state = ctx.input().states().get(slug);
            List<Dose> past = history.getOrDefault(slug, List.of());
            if (state != null) {
                now.put(slug, new Dose(ctx.today(), state.load(), state.targetReps(), state.targetSeconds()));
            } else if (!past.isEmpty()) {
                now.put(slug, past.getLast());
            }
        }
        return now;
    }

    /** The level now and 7 days ago: the sum of steps from each exercise's first regular prescription. */
    private static int[] levels(PlanningService.Context ctx, Map<String, List<Dose>> history, Map<String, Dose> now) {
        LocalDate weekAgo = ctx.today().minusDays(7);
        int level = 0;
        int levelBefore = 0;
        for (String slug : history.keySet()) {
            Catalog.Exercise e = ctx.catalog().find(slug).orElse(null);
            if (e == null || !now.containsKey(slug)) {
                continue;
            }
            List<Dose> past = history.get(slug);
            int first = position(ctx.gear(), e, past.getFirst());
            level += position(ctx.gear(), e, now.get(slug)) - first;
            Dose then = past.stream().filter(d -> !d.on().isBefore(weekAgo)).findFirst().orElse(now.get(slug));
            levelBefore += position(ctx.gear(), e, then) - first;
        }
        return new int[] {level, levelBefore};
    }

    /** The prescription of each exercise in every regular session played, oldest first (deload and re-entry
     * sessions prescribe less on purpose and are left out). */
    static Map<String, List<Dose>> history(List<FitnessSession> done) {
        Map<String, List<Dose>> history = new LinkedHashMap<>();
        for (FitnessSession s : done) {
            if (s.getKind() != SessionKind.REGULAR || s.getPlanJson() == null) {
                continue;
            }
            PlannedSession plan = PlanningService.plan(s);
            for (PlannedSession.Block block : plan.blocks()) {
                for (PlannedSession.PlannedExercise e : block.exercises()) {
                    if (e.assessment() != null || !e.progression() || e.sets().isEmpty()) {
                        continue;
                    }
                    PlannedSession.PlannedSet first = e.sets().getFirst();
                    history.computeIfAbsent(e.exercise(), k -> new ArrayList<>())
                            .add(new Dose(s.getDoneOn(), e.load(), first.targetReps(), first.targetSeconds()));
                }
            }
        }
        return history;
    }

    private static List<String> plannedSlugs(PlanningService.Context ctx) {
        List<String> slugs = new ArrayList<>();
        ctx.input().templates().values().stream().sorted(Comparator.comparing(Template::code))
                .forEach(t -> t.slots().stream()
                        .sorted(Comparator.comparingInt(Template.Slot::group).thenComparingInt(Template.Slot::position))
                        .map(Template.Slot::exercise).filter(slug -> !slugs.contains(slug)).forEach(slugs::add));
        return slugs;
    }

    static int position(Gear gear, Catalog.Exercise e, Dose dose) {
        return Ladder.position(e, gear, dose.load(), dose.reps(), dose.seconds());
    }

    private static String dose(Gear gear, Catalog.Exercise e, Dose d) {
        if (e.timed()) {
            return d.seconds() == null ? "–" : d.seconds() + " s";
        }
        String load = d.load() == null || d.load().equals(Load.NONE) ? null : gear.loadText(d.load(), e.dumbbells());
        String reps = d.reps() == null ? null : d.reps() + " Wdh.";
        return load == null ? (reps == null ? "–" : reps) : reps == null ? load : load + " · " + reps;
    }

    /** "bis 24 kg · 15 Wdh.", "bis 2× Grün + 2× Schwarz · Griff sehr kurz · 20 Wdh.", "bis 12 Wdh.", "bis 60 s". */
    static String topDe(Gear gear, Catalog.Exercise e) {
        if (e.timed()) {
            return "bis " + e.secondsMax() + " s";
        }
        String reps = e.repMax() + " Wdh.";
        return switch (e.loadModel()) {
            case DUMBBELL -> "bis " + gear.loadText(Load.dumbbell(gear.topStep()), e.dumbbells()) + " · " + reps;
            case BAND -> "bis " + gear.loadText(Load.band(gear.bandLevels().getLast().id(), 3), 0) + " · " + reps;
            default -> "bis " + reps + ", dann die nächste Übung";
        };
    }

    // --- strength

    /**
     * Curves from regular sessions only: the assessment's ramp estimates high, deload and replacement sessions
     * are light on purpose.
     */
    private List<Curve> curves(PlanningService.Context ctx, String user, List<String> planned, Set<Long> regular) {
        List<SessionLogEntity> logs = sessionLogRepository.findByUserProfileIdOrderById(user).stream()
                .filter(l -> regular.contains(l.getSessionId())).toList();
        if (logs.isEmpty()) {
            return List.of();
        }
        Map<Long, LocalDate> dayOf = new HashMap<>();
        logs.forEach(l -> dayOf.put(l.getId(), (l.getStartedAt() != null ? l.getStartedAt()
                : l.getReceivedAt()).toLocalDate()));
        Map<Long, TreeMap<LocalDate, List<SessionLog.SetResult>>> byExercise = new LinkedHashMap<>();
        for (SetLogEntity set : setLogRepository.findByLogIdInOrderById(dayOf.keySet())) {
            if (set.isSkipped() || set.getReps() == null || set.getAssessmentStep() != null) {
                continue;
            }
            Load load = set.getDumbbellKg() != null ? Load.dumbbell(set.getDumbbellKg())
                    : set.getBandLevelId() != null ? Load.band(set.getBandLevelId(),
                    set.getBandGrip() == null ? 1 : set.getBandGrip()) : Load.NONE;
            byExercise.computeIfAbsent(set.getExerciseId(), k -> new TreeMap<>())
                    .computeIfAbsent(dayOf.get(set.getLogId()), k -> new ArrayList<>())
                    .add(new SessionLog.SetResult(0, "", set.getSetNo(), set.getReps(), set.getRir(), null, null, load,
                            set.getAssessmentStep()));
        }
        List<Curve> curves = new ArrayList<>();
        for (Map.Entry<Long, TreeMap<LocalDate, List<SessionLog.SetResult>>> e : byExercise.entrySet()) {
            String slug = ctx.snapshot().slug(e.getKey());
            Optional<Catalog.Exercise> exercise = slug == null ? Optional.empty() : ctx.catalog().find(slug);
            if (exercise.isEmpty()) {
                continue;
            }
            List<String> dates = new ArrayList<>();
            List<BigDecimal> values = new ArrayList<>();
            e.getValue().forEach((day, sets) -> {
                BigDecimal v = Strength.e1rm(ctx.gear(), sets, Load.NONE);
                if (v != null) {
                    dates.add(day.getDayOfMonth() + "." + day.getMonthValue() + ".");
                    values.add(v);
                }
            });
            if (!values.isEmpty()) {
                curves.add(new Curve(e.getKey(), exercise.get().nameDe(), dates, values));
            }
        }
        curves.sort(Comparator.comparingInt((Curve c) -> {
            int i = planned.indexOf(ctx.snapshot().slug(c.exerciseId()));
            return i < 0 ? Integer.MAX_VALUE : i;
        }).thenComparing(Curve::nameDe));
        return curves;
    }

    static List<MovementBar> movementBars(PlanningService.Context ctx, List<Curve> curves) {
        List<MovementBar> bars = new ArrayList<>();
        for (Map.Entry<String, Set<MovementPattern>> m : MOVEMENTS.entrySet()) {
            List<Double> changes = new ArrayList<>();
            for (Curve c : curves) {
                Catalog.Exercise e = ctx.catalog().find(ctx.snapshot().slug(c.exerciseId())).orElse(null);
                if (e == null || !m.getValue().contains(e.pattern()) || c.values().size() < 2) {
                    continue;
                }
                changes.add(c.values().getLast().divide(c.values().getFirst(), 6, RoundingMode.HALF_UP).doubleValue()
                        - 1);
            }
            Integer percent = changes.isEmpty() ? null
                    : (int) Math.round(changes.stream().mapToDouble(Double::doubleValue).average().orElse(0) * 100);
            bars.add(new MovementBar(m.getKey(), percent, 0, changes.size()));
        }
        int scale = Math.max(BAR_SCALE, bars.stream().filter(b -> b.percent() != null)
                .mapToInt(MovementBar::percent).max().orElse(0));
        return bars.stream().map(b -> new MovementBar(b.labelDe(), b.percent(),
                b.percent() == null ? 0 : Math.max(0, Math.min(100, b.percent() * 100 / scale)), b.exercises()))
                .toList();
    }

    private static Map<String, Set<MovementPattern>> movements() {
        Map<String, Set<MovementPattern>> m = new LinkedHashMap<>();
        m.put("Knie", EnumSet.of(MovementPattern.KNEE));
        m.put("Hüfte", EnumSet.of(MovementPattern.HIP));
        m.put("Ziehen", EnumSet.of(MovementPattern.H_PULL, MovementPattern.V_PULL));
        m.put("Drücken", EnumSet.of(MovementPattern.H_PUSH, MovementPattern.V_PUSH));
        return m;
    }

    // --- milestones

    private List<Milestone> milestones(PlanningService.Context ctx, String user) {
        List<EngineEventEntity> events = eventRepository.findByUserProfileIdOrderById(user).stream()
                .filter(e -> ICONS.containsKey(e.getType())).toList();
        Set<String> switched = new HashSet<>();
        events.stream().filter(e -> "VARIATION_SWITCH".equals(e.getType()))
                .forEach(e -> switched.add(e.getSessionId() + "/" + e.getExerciseId()));
        FitnessProfile profile = planning.profile(user).orElse(null);
        List<Milestone> milestones = new ArrayList<>();
        for (EngineEventEntity e : events.reversed()) {
            if ("UNLOCKED".equals(e.getType()) && switched.contains(e.getSessionId() + "/" + e.getExerciseId())) {
                continue;   // the switch already says it
            }
            LocalDate on = e.getAt().toLocalDate();
            milestones.add(new Milestone(on, ICONS.get(e.getType()), text(e, profile, on)));
            if (milestones.size() == MILESTONES_SHOWN) {
                break;
            }
        }
        return milestones;
    }

    private String text(EngineEventEntity e, FitnessProfile profile, LocalDate on) {
        String message = e.getMessageDe();
        if ("PROGRESS_LOAD".equals(e.getType())) {
            Matcher m = NEXT_LOAD.matcher(message);
            return m.matches() ? m.group(1) + ": jetzt " + m.group(2) : message;
        }
        NormTest test = "PUSH_UP_TEST".equals(e.getType()) ? NormTest.PUSH_UPS
                : "SIT_TO_STAND_TEST".equals(e.getType()) ? NormTest.SIT_TO_STAND : null;
        Matcher value = TRAILING_NUMBER.matcher(message);
        if (test != null && profile != null && profile.getSex() != null && profile.getBirthDate() != null
                && value.find()) {
            return norms.compare(test, profile.getSex(), profile.getBirthDate(), on, Integer.parseInt(value.group(1)))
                    .map(NormService.Result::textDe).orElse(message);
        }
        return message;
    }

    // --- consistency

    private Consistency consistency(PlanningService.Context ctx, String user, List<FitnessSession> sessions,
                                    List<FitnessSession> done) {
        int minimum = ctx.settings().getMinPerWeek();
        LocalDate today = ctx.today();
        LocalDate thisMonday = monday(today);
        if (done.isEmpty()) {
            return new Consistency(List.of(), 0, 0, minimum);
        }
        LocalDate start = monday(done.stream().map(FitnessSession::getDoneOn).min(LocalDate::compareTo).orElseThrow());
        Map<LocalDate, Integer> count = new HashMap<>();
        Set<LocalDate> trained = new HashSet<>();
        for (FitnessSession s : done) {
            trained.add(s.getDoneOn());
            count.merge(monday(s.getDoneOn()), 1, Integer::sum);
        }
        Set<LocalDate> sick = new HashSet<>();
        sessions.stream().filter(s -> s.getStatus() == SessionStatus.SKIPPED && s.getDoneOn() != null
                && s.getSkipReason() != null && SICK.contains(s.getSkipReason())).forEach(s -> sick.add(s.getDoneOn()));
        Set<LocalDate> deload = new HashSet<>();
        for (PlanBlock b : blockRepository.findByUserProfileIdOrderByNumber(user)) {
            LocalDate from = b.getStartsOn().plusWeeks(b.getDeloadWeek() - 1L);
            for (int i = 0; i < 7; i++) {
                deload.add(from.plusDays(i));
            }
        }
        Set<LocalDate> paused = pauseCalendar.paused(user, start, today);
        Map<LocalDate, Boolean> football = footballCalendar.actual(user, start, today);

        List<WeekRow> all = new ArrayList<>();
        for (LocalDate monday = start; !monday.isAfter(thisMonday); monday = monday.plusWeeks(1)) {
            List<DayCell> days = new ArrayList<>();
            boolean neutral = false;
            for (int i = 0; i < 7; i++) {
                LocalDate d = monday.plusDays(i);
                boolean isPaused = paused.contains(d);
                boolean isSick = sick.contains(d);
                neutral |= isPaused || isSick || deload.contains(d);
                days.add(new DayCell(d, trained.contains(d), Boolean.TRUE.equals(football.get(d)), isPaused, isSick,
                        d.isAfter(today)));
            }
            int n = count.getOrDefault(monday, 0);
            // the first week counts only if it reached the minimum: it usually starts mid-week
            String state = n >= minimum ? "ok" : monday.equals(thisMonday) ? "current"
                    : neutral || monday.equals(start) ? "neutral" : "missed";
            all.add(new WeekRow("KW " + monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR), days, n, state));
        }
        return new Consistency(all.subList(Math.max(0, all.size() - WEEKS_SHOWN), all.size()), streak(all), best(all),
                minimum);
    }

    /** Weeks that reached the minimum, back from now; neutral weeks and the running week do not break it. */
    static int streak(List<WeekRow> weeks) {
        int streak = 0;
        for (WeekRow w : weeks.reversed()) {
            switch (w.state()) {
                case "ok" -> streak++;
                case "missed" -> {
                    return streak;
                }
                default -> {
                }
            }
        }
        return streak;
    }

    static int best(List<WeekRow> weeks) {
        int best = 0;
        int run = 0;
        for (WeekRow w : weeks) {
            if ("ok".equals(w.state())) {
                best = Math.max(best, ++run);
            } else if ("missed".equals(w.state())) {
                run = 0;
            }
        }
        return best;
    }

    private static LocalDate monday(LocalDate d) {
        return d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }
}

package at.v3rtumnus.planman.fitness.engine;

import at.v3rtumnus.planman.fitness.engine.EngineEvent.Type;
import at.v3rtumnus.planman.fitness.engine.EngineInput.TrainingBlock;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.PlannedExercise;
import at.v3rtumnus.planman.fitness.engine.SessionLog.SetResult;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeMap;

/**
 * The rule engine (§ 4): pure and deterministic. {@link #upcoming} plans the next sessions, {@link #applyLog}
 * evaluates a logged session against the plan it was served from.
 */
public final class Engine {

    /** Stored with every generated session. */
    public static final String VERSION = "1b";
    public static final int UPCOMING = 3;
    /** Pause between the two exercises of a superset. */
    public static final int TRANSITION_SECONDS = SessionGenerator.TRANSITION;
    static final int DEFAULT_RIR = 2;

    /**
     * Everything a log changes. {@code block} is set when a new block starts (after the assessment);
     * {@code pushUpTested} and {@code sitToStandTested} are the test results if this session ran the tests.
     */
    public record LogOutcome(Map<String, ExerciseState> states, Map<String, Template> templates,
                             List<PainFlag> painFlags, Set<String> unlocked, Map<String, String> trackRungs,
                             Integer pushUpMax, Integer pushUpTested, Integer sitToStandTested, TrainingBlock block,
                             List<EngineEvent> events) {
    }

    private Engine() {
    }

    /** The next sessions of the queue (assessment first), the first one served for today. */
    public static List<PlannedSession> upcoming(EngineInput in, LocalDate today) {
        List<PlannedSession> sessions = new ArrayList<>();
        List<Scheduler.Slot> queue = Scheduler.queue(in.history(), in.settings(), in.calendar(), today, UPCOMING);
        for (int i = 0; i < queue.size(); i++) {
            Scheduler.Slot slot = deload(in, queue.get(i), today);
            sessions.add(switch (slot.kind()) {
                case ASSESSMENT -> Assessment.session(in, slot);
                case REPLACEMENT -> SessionGenerator.replacement(in, slot);
                default -> SessionGenerator.regular(in, slot, today,
                        i == 0 ? Scheduler.modifiers(in.calendar(), today) : Set.of());
            });
        }
        return sessions;
    }

    /** A regular session in the last week of a block is a deload session (§ 4.8, planned deload). */
    static Scheduler.Slot deload(EngineInput in, Scheduler.Slot slot, LocalDate today) {
        LocalDate date = slot.date() != null ? slot.date() : today;
        return slot.kind() == SessionKind.REGULAR && in.block() != null && in.block().deload(date)
                ? new Scheduler.Slot(slot.sequenceNo(), slot.templateCode(), SessionKind.DELOAD, slot.date()) : slot;
    }

    public static LogOutcome applyLog(EngineInput in, PlannedSession served, SessionLog log) {
        Map<String, ExerciseState> states = new TreeMap<>(in.states());
        Map<String, Template> templates = new TreeMap<>(in.templates());
        Set<String> unlocked = new LinkedHashSet<>(in.unlocked());
        Map<String, String> trackRungs = new TreeMap<>(in.trackRungs());
        List<EngineEvent> events = new ArrayList<>();
        Integer pushUpMax = in.pushUpMax();
        TrainingBlock block = null;
        Integer tested = null;
        Integer sitToStand = null;
        if (served.kind() == SessionKind.ASSESSMENT) {
            tested = Assessment.evaluate(in, served, log, states, trackRungs, events);
            pushUpMax = tested != null ? tested : pushUpMax;
            if ("EB".equals(served.templateCode()) && templates.isEmpty()) {
                templates.putAll(TemplateRules.defaults(in.catalog(), in.gear().capabilities(), DEFAULT_RIR));
                trackRungs.putIfAbsent("PULLDOWN", "band-overhead-pulldown");
                trackRungs.putIfAbsent(SessionGenerator.ROTATION, "band-external-rotation");
                Assessment.derive(in, states, templates.values().stream().flatMap(t -> t.slots().stream())
                        .map(Template.Slot::exercise).distinct().sorted().toList());
                int number = in.block() == null ? 1 : in.block().number() + 1;
                block = new TrainingBlock(number, log.date().plusDays(1), TrainingBlock.DEFAULT_WEEKS);
                events.add(new EngineEvent(Type.FIRST_BLOCK, null, "Block " + number + " erstellt."));
            } else if ("EB".equals(served.templateCode())) {
                Assessment.recalibrate(in, states, templates.values().stream()
                        .flatMap(t -> t.slots().stream()).map(Template.Slot::exercise).distinct().sorted().toList());
            }
        } else if (served.kind() != SessionKind.REPLACEMENT) {
            // the football replacement has no progression: its exercises are not part of the plans
            for (PlannedExercise planned : served.exercises()) {
                if (planned.assessment() != null) {
                    // the comparison tests (D21): recorded, no progression; a skipped test stays due
                    OptionalInt reps = log.setsOf(planned.exercise()).stream()
                            .mapToInt(r -> r.reps() == null ? 0 : r.reps()).max();
                    if (reps.isEmpty()) {
                        continue;
                    }
                    if (Assessment.PUSH_UP.equals(planned.exercise())) {
                        tested = reps.getAsInt();
                        pushUpMax = tested;
                        events.add(new EngineEvent(Type.PUSH_UP_TEST, planned.exercise(), "Liegestütz-Test: " + tested));
                    } else if (SessionGenerator.SIT_TO_STAND.equals(planned.exercise())) {
                        sitToStand = reps.getAsInt();
                        events.add(new EngineEvent(Type.SIT_TO_STAND_TEST, planned.exercise(),
                                "Aufstehen in 1 Minute: " + sitToStand));
                    }
                    continue;
                }
                if (planned.replaces() == null && templates.values().stream().flatMap(t -> t.slots().stream())
                        .noneMatch(slot -> slot.exercise().equals(planned.exercise()))) {
                    continue;   // the jump block: a fixed dose outside the plans, no state
                }
                List<SetResult> sets = log.setsOf(planned.exercise());
                ExerciseState state = states.getOrDefault(planned.exercise(),
                        SessionGenerator.state(in, in.catalog().get(planned.exercise())));
                Progression.Result result = Progression.evaluate(in, templates.values(), planned, state, sets,
                        log.date());
                states.put(planned.exercise(), result.state());
                events.addAll(result.events());
                if (result.switched() != null) {
                    String to = result.switched().exercise();
                    states.putIfAbsent(to, result.switched());
                    templates.replaceAll((code, t) -> t.replacing(planned.exercise(), to));
                }
            }
        }
        EngineInput after = withPushUps(in, pushUpMax, unlocked);
        unlock(after, log, tested != null, unlocked, events);
        List<PainFlag> flags = Pain.update(in, log, states, templates, events);
        return new LogOutcome(states, templates, flags, unlocked, trackRungs, pushUpMax, tested, sitToStand, block,
                events);
    }

    private static EngineInput withPushUps(EngineInput in, Integer pushUpMax, Set<String> unlocked) {
        return new EngineInput(in.catalog(), in.gear(), in.settings(), in.calendar(), in.history(), in.block(),
                in.templates(), in.states(), in.painFlags(), unlocked, in.trackRungs(), pushUpMax, in.comparison());
    }

    /**
     * Rungs whose rule this session met become {@code READY} (stored); the plan does not change. Rules on the push-up
     * test are only checked in the session that ran the test.
     */
    private static void unlock(EngineInput in, SessionLog log, boolean pushUpTest, Set<String> unlocked,
                               List<EngineEvent> events) {
        Map<String, Catalog.Exercise> candidates = new LinkedHashMap<>();
        log.sets().stream().map(SetResult::exercise).distinct()
                .forEach(slug -> in.catalog().unlockedBy(slug).forEach(r -> candidates.put(r.slug(), r)));
        if (pushUpTest) {
            in.catalog().unlockedBy(Catalog.UnlockRule.PUSH_UP_TEST).forEach(r -> candidates.put(r.slug(), r));
        }
        for (Catalog.Exercise rung : candidates.values()) {
            Catalog.UnlockRule rule = rung.unlockRule();
            boolean met = Catalog.UnlockRule.PUSH_UP_TEST.equals(rule.from()) ? Tracks.ready(in, rung)
                    : Tracks.holds(rule, in.gear(), log.setsOf(rule.from()));
            if (met && unlocked.add(rung.slug())) {
                events.add(new EngineEvent(Type.UNLOCKED, rung.slug(), rung.nameDe() + ": freigeschaltet."));
            }
        }
    }
}

package at.v3rtumnus.planman.fitness.engine;

import at.v3rtumnus.planman.fitness.engine.EngineEvent.Type;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pain flags after a log (§ 4.7). While a flag is open, the generator regresses the exercises it affects
 * (severity 1 lighter, 2 a relieving variation, 3 left out). Two pain-free answers resolve it; the affected exercises
 * come back one step below their load before the flag.
 */
final class Pain {

    private Pain() {
    }

    static List<PainFlag> update(EngineInput in, SessionLog log, Map<String, ExerciseState> states,
                                 Map<String, Template> templates, List<EngineEvent> events) {
        List<PainFlag> flags = new ArrayList<>();
        for (PainFlag flag : in.painFlags()) {
            SessionLog.FlagAnswer answer = log.flagAnswers().stream().filter(a -> a.painFlagId() == flag.id())
                    .findFirst().orElse(null);
            if (!flag.open() || answer == null) {
                flags.add(flag);
            } else if (answer.stillPainful()) {
                flags.add(flag.withPainFreeSessions(0));
            } else if (flag.painFreeSessions() + 1 < PainFlag.PAIN_FREE_TO_RESOLVE) {
                flags.add(flag.withPainFreeSessions(flag.painFreeSessions() + 1));
            } else {
                flags.add(flag.withPainFreeSessions(flag.painFreeSessions() + 1).withResolvedOn(log.date()));
                resolve(in, flag, states, templates, events);
            }
        }
        for (SessionLog.NewPainFlag reported : log.painFlags()) {
            PainFlag flag = new PainFlag(0, reported.location(), reported.side(), reported.severity(),
                    reported.exercise(), log.date(), 0, null);
            flags.add(flag);
            events.add(reported.severity() >= 3
                    ? new EngineEvent(Type.PAIN_SEVERE, reported.exercise(),
                    "Schmerz gemeldet: " + flag.textDe() + ". Im Zweifel ärztlich abklären.")
                    : new EngineEvent(Type.PAIN_FLAG, reported.exercise(), "Schmerz gemeldet: " + flag.textDe() + "."));
        }
        return flags;
    }

    private static void resolve(EngineInput in, PainFlag flag, Map<String, ExerciseState> states,
                                Map<String, Template> templates, List<EngineEvent> events) {
        Set<String> affected = new LinkedHashSet<>();
        templates.values().forEach(t -> t.slots().stream().map(Template.Slot::exercise)
                .filter(slug -> flag.affects(in.catalog().get(slug))).forEach(affected::add));
        List<String> back = new ArrayList<>();
        for (String slug : affected) {
            ExerciseState state = states.get(slug);
            if (state == null) {
                continue;
            }
            Catalog.Exercise exercise = in.catalog().get(slug);
            ExerciseState lighter = state.withLoad(in.gear().downOrSame(state.load())).withMissCount(0);
            states.put(slug, lighter);
            back.add(exercise.nameDe() + " " + in.gear().loadText(lighter.load(), exercise.dumbbells()));
        }
        events.add(new EngineEvent(Type.PAIN_RESOLVED, flag.exercise(), flag.textDe() + ": schmerzfrei"
                + (back.isEmpty() ? "." : ", wieder " + String.join(", ", back) + ".")));
    }
}

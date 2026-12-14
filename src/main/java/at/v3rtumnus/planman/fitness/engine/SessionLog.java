package at.v3rtumnus.planman.fitness.engine;

import java.time.LocalDate;
import java.util.List;

/** A logged session as the engine needs it (§ 5 {@code SessionLog}): facts, whatever the plan said. */
public record SessionLog(LocalDate date, List<SetResult> sets, int effort, int soreness, List<NewPainFlag> painFlags,
                         List<FlagAnswer> flagAnswers) {

    public SessionLog {
        sets = List.copyOf(sets);
        painFlags = List.copyOf(painFlags);
        flagAnswers = List.copyOf(flagAnswers);
    }

    /**
     * One set: reps + rir for rep sets, seconds + reserveSeconds for holds; {@code load} is what was actually used
     * (may differ from the plan); {@code assessmentStep} = index in the assessment ladder.
     */
    public record SetResult(long slotId, String exercise, int setNo, Integer reps, Integer rir, Integer seconds,
                            Integer reserveSeconds, Load load, Integer assessmentStep) {
    }

    public record NewPainFlag(PainLocation location, PainSide side, int severity, String exercise) {
    }

    public record FlagAnswer(long painFlagId, boolean stillPainful) {
    }

    public List<SetResult> setsOf(String exercise) {
        return sets.stream().filter(s -> s.exercise().equals(exercise)).toList();
    }
}

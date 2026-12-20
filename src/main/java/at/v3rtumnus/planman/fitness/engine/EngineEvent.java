package at.v3rtumnus.planman.fitness.engine;

/** Every decision of the engine, with a German one-liner (§ 4.1, {@code fitness_engine_event}). */
public record EngineEvent(Type type, String exercise, String messageDe) {

    public enum Type {
        PROGRESS_REPS, PROGRESS_LOAD, LOAD_DOWN, CEILING_TECHNIQUE, VARIATION_SWITCH, STALL_NO_OPTION, UNLOCKED,
        STALL_RANGE, STALL_TECHNIQUE, PAIN_FLAG, PAIN_SEVERE, PAIN_RESOLVED, ASSESSMENT_RESULT, PUSH_UP_TEST, SIT_TO_STAND_TEST, FIRST_BLOCK, NEW_BLOCK
    }
}

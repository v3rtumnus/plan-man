package at.v3rtumnus.planman.fitness.engine;

/** Changes to a served session that the engine also needs when the log comes back. */
public enum Modifier {
    /** Started on the day before football: legs lighter, no leg progression (§ 4.4). */
    FOOTBALL_TOMORROW,
    /** Started on the day after football: the injury-prevention exercises lighter, no progression there. */
    FOOTBALL_YESTERDAY
}

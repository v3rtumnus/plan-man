package at.v3rtumnus.planman.fitness.engine;

import java.math.BigDecimal;

/**
 * What to use for an exercise: a dumbbell step (kg per dumbbell), a band level with a grip step (1–3), or nothing
 * (bodyweight, holds). Always a real step or level (§ 4.3).
 */
public record Load(BigDecimal kg, Long bandLevelId, int grip) {

    public static final Load NONE = new Load(null, null, 0);

    public Load {
        if (kg != null) {
            // 24, 24.0 and 24.00 are one step
            kg = kg.stripTrailingZeros();
        }
    }

    public static Load dumbbell(BigDecimal kg) {
        return new Load(kg, null, 0);
    }

    public static Load dumbbell(String kg) {
        return dumbbell(new BigDecimal(kg));
    }

    public static Load band(long levelId, int grip) {
        return new Load(null, levelId, grip);
    }

    public boolean isDumbbell() {
        return kg != null;
    }

    public boolean isBand() {
        return bandLevelId != null;
    }
}

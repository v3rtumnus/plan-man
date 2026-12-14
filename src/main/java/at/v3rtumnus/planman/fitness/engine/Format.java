package at.v3rtumnus.planman.fitness.engine;

import java.math.BigDecimal;

/** German number formatting for engine messages. */
public final class Format {

    private Format() {
    }

    /** 11.5 → "11,5", 24.00 → "24". */
    public static String kg(BigDecimal kg) {
        return kg.stripTrailingZeros().toPlainString().replace('.', ',');
    }
}

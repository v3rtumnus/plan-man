package at.v3rtumnus.planman.fitness.engine;

import java.math.BigDecimal;
import java.time.LocalDate;

/** German number and date formatting for engine messages. */
public final class Format {

    private Format() {
    }

    /** 11.5 → "11,5", 24.00 → "24". */
    public static String kg(BigDecimal kg) {
        return kg.stripTrailingZeros().toPlainString().replace('.', ',');
    }

    /** 2027-02-03 → "3.2.". */
    public static String date(LocalDate date) {
        return date.getDayOfMonth() + "." + date.getMonthValue() + ".";
    }
}

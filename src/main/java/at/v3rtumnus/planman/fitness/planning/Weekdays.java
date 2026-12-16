package at.v3rtumnus.planman.fitness.planning;

import java.time.DayOfWeek;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

/** Weekdays as stored and sent: {@code MON} … {@code SUN}. */
public final class Weekdays {

    private Weekdays() {
    }

    public static DayOfWeek parse(String code) {
        for (DayOfWeek day : DayOfWeek.values()) {
            if (code(day).equals(code)) {
                return day;
            }
        }
        throw new IllegalArgumentException("Unknown weekday " + code);
    }

    public static String code(DayOfWeek day) {
        return day.name().substring(0, 3);
    }

    /** {@code WED,FRI,SUN} → the days; blank → none. */
    public static Set<DayOfWeek> parseList(String codes) {
        if (codes == null || codes.isBlank()) {
            return EnumSet.noneOf(DayOfWeek.class);
        }
        return Arrays.stream(codes.split(",")).map(String::trim).map(Weekdays::parse)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(DayOfWeek.class)));
    }
}

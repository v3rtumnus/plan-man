package at.v3rtumnus.planman.fitness.web;

import at.v3rtumnus.planman.fitness.api.dto.Dto;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.time.temporal.IsoFields;
import java.util.List;
import java.util.Locale;

/** German labels for the Woche page. */
public final class WeekFormat {

    private WeekFormat() {
    }

    /** "Mi" */
    public static String weekday(LocalDate date) {
        return date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.GERMAN).replace(".", "");
    }

    /** "Mi 17.12." */
    public static String day(LocalDate date) {
        return weekday(date) + " " + date.getDayOfMonth() + "." + date.getMonthValue() + ".";
    }

    /** "KW 51 · 15.–21. Dezember", or across months "KW 1 · 29. Dezember – 4. Januar". */
    public static String heading(LocalDate monday) {
        LocalDate sunday = monday.plusDays(6);
        String week = "KW " + monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) + " · ";
        if (monday.getMonth() == sunday.getMonth()) {
            return week + monday.getDayOfMonth() + ".–" + sunday.getDayOfMonth() + ". " + month(sunday);
        }
        return week + monday.getDayOfMonth() + ". " + month(monday) + " – " + sunday.getDayOfMonth() + ". "
                + month(sunday);
    }

    private static String month(LocalDate date) {
        return date.getMonth().getDisplayName(TextStyle.FULL, Locale.GERMAN);
    }

    /** Fits a day tile: "Plan A" → "A", "Einstufung B" → "Test B"; anything else unchanged. */
    public static String shortTitle(String title) {
        if (title == null) {
            return null;
        }
        if (title.startsWith("Plan ")) {
            return title.substring("Plan ".length());
        }
        if (title.startsWith("Einstufung ")) {
            return "Test " + title.substring("Einstufung ".length());
        }
        return title;
    }

    /** "3 × 8–12", "2 × 30 s", "3 × 10"; empty without sets. */
    public static String sets(List<Dto.PlannedSet> sets) {
        if (sets == null || sets.isEmpty()) {
            return "";
        }
        Dto.PlannedSet s = sets.getFirst();
        String target = s.targetSeconds() != null ? s.targetSeconds() + " s"
                : s.repRangeMin() != null && s.repRangeMax() != null ? s.repRangeMin() + "–" + s.repRangeMax()
                : s.targetReps() != null ? String.valueOf(s.targetReps()) : "";
        if (target.isEmpty()) {
            return sets.size() == 1 ? "1 Satz" : sets.size() + " Sätze";
        }
        return sets.size() + " × " + target;
    }

    /** Bootstrap icon and colour for an engine event type. */
    public static String eventIcon(String type) {
        return switch (type == null ? "" : type) {
            case "PROGRESS_REPS", "PROGRESS_LOAD", "UNLOCKED", "VARIATION_SWITCH" -> "bi-arrow-up-circle text-success";
            case "LOAD_DOWN" -> "bi-arrow-down-circle text-warning";
            case "PAIN_FLAG", "PAIN_SEVERE" -> "bi-bandaid text-warning";
            case "PAIN_RESOLVED" -> "bi-check-circle text-success";
            case "STALL_NO_OPTION", "CEILING_TECHNIQUE" -> "bi-pause-circle text-secondary";
            default -> "bi-info-circle text-primary";
        };
    }
}

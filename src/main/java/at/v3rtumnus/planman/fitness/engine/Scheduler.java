package at.v3rtumnus.planman.fitness.engine;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rolling queue (§ 4.4): the next session is always the next one in order; dates are suggestions that keep a rest day,
 * avoid football days and the day before, skip paused days and prefer the preferred weekdays.
 */
public final class Scheduler {

    /** Days without training after which the next session is a re-entry. */
    public static final int REENTRY_DAYS = 10;
    /** Days without training after which plan-man suggests a re-assessment. */
    public static final int REASSESSMENT_DAYS = 21;
    /** Search horizon for suggestions; beyond it (e.g. a long pause) the queue stays unscheduled. */
    public static final int HORIZON_DAYS = 120;

    public record Settings(int targetPerWeek, int minPerWeek, Set<DayOfWeek> preferredDays, int sessionMinutes) {

        public static final Settings DEFAULT = new Settings(3, 2,
                Set.of(DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY, DayOfWeek.SUNDAY), 30);

        public Settings {
            preferredDays = Set.copyOf(preferredDays);
        }
    }

    /** A week that differs from the default football plan. */
    public record WeekOverride(boolean planned, DayOfWeek weekday) {
    }

    /**
     * Football: the plan (default weekday, per-week overrides by ISO week such as {@code 2027-W10}) and the actual
     * answers from the health module (<i>Gespielt</i> = true, <i>Fällt aus</i> = false), which win.
     */
    public record Football(boolean enabled, DayOfWeek weekday, Map<String, WeekOverride> weeks,
                           Map<LocalDate, Boolean> actual) {

        public static final Football NONE = new Football(false, DayOfWeek.TUESDAY, Map.of(), Map.of());

        public Football {
            weeks = Map.copyOf(weeks);
            actual = Map.copyOf(actual);
        }

        public boolean on(LocalDate date) {
            Boolean answer = actual.get(date);
            if (answer != null) {
                return answer;
            }
            if (!enabled) {
                return false;
            }
            WeekOverride week = weeks.get(isoWeek(date));
            if (week != null) {
                return week.planned() && date.getDayOfWeek() == week.weekday();
            }
            return date.getDayOfWeek() == weekday;
        }
    }

    public record Calendar(Set<LocalDate> paused, Football football) {

        public static final Calendar EMPTY = new Calendar(Set.of(), Football.NONE);

        public Calendar {
            paused = Set.copyOf(paused);
        }

        /** No session on a paused day, a football day or the day before football. */
        public boolean blocked(LocalDate date) {
            return paused.contains(date) || football.on(date) || football.on(date.plusDays(1));
        }
    }

    /**
     * What was done: dates of finished sessions (any order), the last sequence number and template code
     * ({@code A}, {@code B}, {@code EA}, {@code EB}), and how many assessment sessions of the current assessment are
     * done (0–2).
     */
    public record History(List<LocalDate> doneDates, int lastSequenceNo, String lastTemplateCode,
                          int assessmentsDone) {

        public static final History NONE = new History(List.of(), 0, null, 0);

        public History {
            doneDates = doneDates.stream().sorted().toList();
        }

        public LocalDate lastDone() {
            return doneDates.isEmpty() ? null : doneDates.getLast();
        }
    }

    /** A slot in the queue: sequence number, plan code, kind and suggested date (null beyond the horizon). */
    public record Slot(int sequenceNo, String templateCode, SessionKind kind, LocalDate date) {
    }

    private Scheduler() {
    }

    public static String isoWeek(LocalDate date) {
        return "%d-W%02d".formatted(date.get(IsoFields.WEEK_BASED_YEAR), date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
    }

    /** The next {@code count} sessions: the open assessment sessions first, then A/B alternating. */
    public static List<Slot> queue(History history, Settings settings, Calendar calendar, LocalDate today,
                                   int count) {
        List<String> codes = new ArrayList<>();
        if (history.assessmentsDone() < 2) {
            // regular plans exist only after the assessment
            for (int i = history.assessmentsDone(); i < 2; i++) {
                codes.add(i == 0 ? "EA" : "EB");
            }
        } else {
            String last = history.lastTemplateCode();
            for (int i = 0; i < count; i++) {
                last = "A".equals(last) ? "B" : "A";
                codes.add(last);
            }
        }
        List<LocalDate> dates = suggestDates(history, settings, calendar, today, codes.size());
        boolean reentry = reentry(history, today);
        List<Slot> slots = new ArrayList<>();
        for (int i = 0; i < codes.size(); i++) {
            SessionKind kind = codes.get(i).startsWith("E") ? SessionKind.ASSESSMENT
                    : i == 0 && reentry ? SessionKind.REENTRY : SessionKind.REGULAR;
            slots.add(new Slot(history.lastSequenceNo() + i + 1, codes.get(i), kind,
                    i < dates.size() ? dates.get(i) : null));
        }
        return slots;
    }

    public static boolean reentry(History history, LocalDate today) {
        LocalDate last = history.lastDone();
        return last != null && ChronoUnit.DAYS.between(last, today) > REENTRY_DAYS;
    }

    public static boolean reassessmentDue(History history, LocalDate today) {
        LocalDate last = history.lastDone();
        return last != null && ChronoUnit.DAYS.between(last, today) > REASSESSMENT_DAYS;
    }

    /** Modifiers for a session started today. */
    public static Set<Modifier> modifiers(Calendar calendar, LocalDate today) {
        return calendar.football().on(today.plusDays(1)) ? Set.of(Modifier.FOOTBALL_TOMORROW) : Set.of();
    }

    /**
     * Suggested dates: the earliest allowed day at least two days after the last session, then every allowed day two
     * days on. Preferred weekdays are always allowed; another day only if it does not cost a preferred day (the
     * session after it still fits on the next preferred day), or if the week's target would otherwise be missed. No
     * day is suggested once the week's target is reached, except a preferred one.
     */
    public static List<LocalDate> suggestDates(History history, Settings settings, Calendar calendar,
                                               LocalDate today, int count) {
        Map<String, Integer> perWeek = new HashMap<>();
        history.doneDates().forEach(d -> perWeek.merge(isoWeek(d), 1, Integer::sum));
        LocalDate last = history.lastDone();
        LocalDate day = last == null || last.plusDays(2).isBefore(today) ? today : last.plusDays(2);
        LocalDate end = today.plusDays(HORIZON_DAYS);
        List<LocalDate> dates = new ArrayList<>();
        while (dates.size() < count && !day.isAfter(end)) {
            if (allowed(day, settings, calendar, perWeek.getOrDefault(isoWeek(day), 0))) {
                dates.add(day);
                perWeek.merge(isoWeek(day), 1, Integer::sum);
                day = day.plusDays(2);
            } else {
                day = day.plusDays(1);
            }
        }
        return dates;
    }

    private static boolean allowed(LocalDate day, Settings settings, Calendar calendar, int doneInWeek) {
        if (calendar.blocked(day)) {
            return false;
        }
        if (settings.preferredDays().contains(day.getDayOfWeek()) || settings.preferredDays().isEmpty()) {
            return true;
        }
        int remaining = settings.targetPerWeek() - doneInWeek;
        if (remaining <= 0) {
            return false;
        }
        LocalDate nextPreferred = null;
        int preferredLeftInWeek = 0;
        for (LocalDate d = day.plusDays(1); !d.isAfter(day.plusDays(7)); d = d.plusDays(1)) {
            if (settings.preferredDays().contains(d.getDayOfWeek()) && !calendar.blocked(d)) {
                if (nextPreferred == null) {
                    nextPreferred = d;
                }
                if (isoWeek(d).equals(isoWeek(day))) {
                    preferredLeftInWeek++;
                }
            }
        }
        boolean costsNothing = nextPreferred == null || !day.plusDays(2).isAfter(nextPreferred);
        return costsNothing || preferredLeftInWeek < remaining;
    }
}

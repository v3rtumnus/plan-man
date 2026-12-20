package at.v3rtumnus.planman.fitness.engine;

import at.v3rtumnus.planman.fitness.engine.Scheduler.Calendar;
import at.v3rtumnus.planman.fitness.engine.Scheduler.Football;
import at.v3rtumnus.planman.fitness.engine.Scheduler.History;
import at.v3rtumnus.planman.fitness.engine.Scheduler.Settings;
import at.v3rtumnus.planman.fitness.engine.Scheduler.Slot;
import at.v3rtumnus.planman.fitness.engine.Scheduler.WeekOverride;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class SchedulerTest {

    private static final LocalDate SAT = LocalDate.of(2027, 3, 6);
    private static final LocalDate SUN = SAT.plusDays(1);
    private static final LocalDate MON = SAT.plusDays(2);
    private static final LocalDate TUE = SAT.plusDays(3);
    private static final LocalDate WED = SAT.plusDays(4);
    private static final LocalDate THU = SAT.plusDays(5);
    private static final LocalDate FRI = SAT.plusDays(6);
    private static final Football TUESDAYS = new Football(true, DayOfWeek.TUESDAY, Map.of(), Map.of());
    private static final History AFTER_SATURDAY = new History(List.of(SAT.minusDays(2), SAT), 12, "A", 2);

    private static List<LocalDate> dates(History history, Calendar calendar, LocalDate today) {
        return Scheduler.suggestDates(history, Settings.DEFAULT, calendar, today, 3);
    }

    @Test
    @DisplayName("T9 football cancelled: Monday becomes possible")
    void footballCancelled() {
        Calendar planned = new Calendar(Set.of(), TUESDAYS);
        assertThat(dates(AFTER_SATURDAY, planned, SUN)).containsExactly(WED, FRI, FRI.plusDays(2));

        Calendar cancelled = new Calendar(Set.of(), new Football(true, DayOfWeek.TUESDAY, Map.of(), Map.of(TUE, false)));
        assertThat(dates(AFTER_SATURDAY, cancelled, MON)).containsExactly(MON, WED, FRI);
    }

    @Test
    @DisplayName("T10 started on the day before football: FOOTBALL_TOMORROW; on the day after: FOOTBALL_YESTERDAY")
    void dayBeforeFootball() {
        Calendar calendar = new Calendar(Set.of(), TUESDAYS);

        assertThat(Scheduler.modifiers(calendar, MON)).containsExactly(Modifier.FOOTBALL_TOMORROW);
        assertThat(Scheduler.modifiers(calendar, WED)).containsExactly(Modifier.FOOTBALL_YESTERDAY);
        assertThat(Scheduler.modifiers(calendar, THU)).isEmpty();
        Calendar cancelled = new Calendar(Set.of(), new Football(true, DayOfWeek.TUESDAY, Map.of(), Map.of(TUE, false)));
        assertThat(Scheduler.modifiers(cancelled, WED)).isEmpty();
        assertThat(new Calendar(Set.of(), new Football(true, DayOfWeek.TUESDAY, Map.of(), Map.of(SAT, true)))
                .blocked(SAT.minusDays(1))).isTrue();
    }

    @Test
    @DisplayName("T11 football off for one week only")
    void footballOffForAWeek() {
        Calendar calendar = new Calendar(Set.of(), new Football(true, DayOfWeek.TUESDAY,
                Map.of("2027-W10", new WeekOverride(false, DayOfWeek.TUESDAY)), Map.of()));

        assertThat(calendar.blocked(MON)).isFalse();
        assertThat(calendar.blocked(MON.plusWeeks(1))).isTrue();
        assertThat(dates(AFTER_SATURDAY, calendar, SUN)).containsExactly(MON, WED, FRI);

        Calendar moved = new Calendar(Set.of(), new Football(true, DayOfWeek.TUESDAY,
                Map.of("2027-W10", new WeekOverride(true, DayOfWeek.THURSDAY)), Map.of()));
        assertThat(moved.blocked(MON)).isFalse();
        assertThat(moved.blocked(WED)).isTrue();
        assertThat(Scheduler.isoWeek(MON)).isEqualTo("2027-W10");
    }

    @Test
    @DisplayName("Preferred days, the weekly target and paused days")
    void preferredDays() {
        History none = History.NONE;
        assertThat(dates(none, Calendar.EMPTY, MON)).containsExactly(MON, WED, FRI);
        // Thursday would cost Friday: not suggested
        assertThat(dates(new History(List.of(TUE), 3, "A", 2), Calendar.EMPTY, TUE.plusDays(2)))
                .containsExactly(FRI, FRI.plusDays(2), FRI.plusDays(5));
        // target already reached this week: Saturday is not suggested
        History three = new History(List.of(MON, WED, FRI), 3, "A", 2);
        assertThat(dates(three, Calendar.EMPTY, FRI.plusDays(1)))
                .containsExactly(FRI.plusDays(2), FRI.plusDays(5), FRI.plusDays(7));
        Calendar paused = new Calendar(Set.of(WED, FRI), Football.NONE);
        assertThat(dates(AFTER_SATURDAY, paused, MON)).containsExactly(MON, FRI.minusDays(1), FRI.plusDays(2));
        // no preferred days: every day with a rest day in between
        Settings any = new Settings(3, 2, Set.of(), 30);
        assertThat(Scheduler.suggestDates(none, any, Calendar.EMPTY, TUE, 2)).containsExactly(TUE, TUE.plusDays(2));
    }

    @Test
    @DisplayName("Late in the week a non-preferred day keeps the target")
    void catchUp() {
        Settings sundayOnly = new Settings(2, 1, Set.of(DayOfWeek.SUNDAY), 30);
        History none = History.NONE;

        assertThat(Scheduler.suggestDates(none, sundayOnly, Calendar.EMPTY, FRI, 2))
                .containsExactly(FRI, FRI.plusDays(2));
        // Saturday costs Sunday, but Sunday alone cannot reach 2
        assertThat(Scheduler.suggestDates(none, sundayOnly, Calendar.EMPTY, FRI.plusDays(1), 2))
                .containsExactly(FRI.plusDays(1), MON.plusWeeks(1));
    }

    @Test
    @DisplayName("Nothing is suggested beyond the horizon")
    void horizon() {
        Set<LocalDate> paused = new java.util.HashSet<>();
        for (int i = 0; i <= Scheduler.HORIZON_DAYS; i++) {
            paused.add(MON.plusDays(i));
        }
        List<Slot> queue = Scheduler.queue(AFTER_SATURDAY, Settings.DEFAULT, new Calendar(paused, Football.NONE),
                MON, 3);
        assertThat(queue).extracting(Slot::date).containsOnlyNulls();
        assertThat(queue).extracting(Slot::templateCode).containsExactly("B", "A", "B");
    }

    @Test
    @DisplayName("Queue: assessment first, then A/B; T17 re-entry after more than 10 days")
    void queue() {
        assertThat(Scheduler.queue(History.NONE, Settings.DEFAULT, Calendar.EMPTY, MON, 3))
                .containsExactly(new Slot(1, "EA", SessionKind.ASSESSMENT, MON),
                        new Slot(2, "EB", SessionKind.ASSESSMENT, WED));
        History oneDone = new History(List.of(MON), 1, "EA", 1);
        assertThat(Scheduler.queue(oneDone, Settings.DEFAULT, Calendar.EMPTY, TUE, 3))
                .containsExactly(new Slot(2, "EB", SessionKind.ASSESSMENT, WED));

        History old = new History(List.of(SAT.minusDays(12)), 30, "B", 2);
        List<Slot> reentry = Scheduler.queue(old, Settings.DEFAULT, Calendar.EMPTY, SAT, 3);
        assertThat(reentry).extracting(Slot::kind)
                .containsExactly(SessionKind.REENTRY, SessionKind.REGULAR, SessionKind.REGULAR);
        assertThat(reentry).extracting(Slot::templateCode).containsExactly("A", "B", "A");
        assertThat(reentry.getFirst().sequenceNo()).isEqualTo(31);
        assertThat(Scheduler.reentry(old, SAT.minusDays(2))).isFalse();
        assertThat(Scheduler.reentry(History.NONE, SAT)).isFalse();
        assertThat(Scheduler.reassessmentDue(old, SAT)).isFalse();
        assertThat(Scheduler.reassessmentDue(old, SAT.plusDays(10))).isTrue();
        assertThat(Scheduler.reassessmentDue(History.NONE, SAT)).isFalse();
    }

    @Test
    @DisplayName("D20 more than 21 days off: Einstufung A and B again, then the plans; skipping it ends it")
    void reassessmentQueue() {
        LocalDate later = SAT.plusDays(10);
        History old = new History(List.of(SAT.minusDays(12)), 30, "B", 2);
        assertThat(Scheduler.queue(old, Settings.DEFAULT, Calendar.EMPTY, later, 3))
                .extracting(Slot::sequenceNo, Slot::templateCode, Slot::kind)
                .containsExactly(tuple(31, "EA", SessionKind.ASSESSMENT), tuple(32, "EB", SessionKind.ASSESSMENT));

        History aDone = new History(List.of(SAT.minusDays(12), later), 31, "EA", 2);
        assertThat(Scheduler.queue(aDone, Settings.DEFAULT, Calendar.EMPTY, later.plusDays(1), 3))
                .extracting(Slot::templateCode).containsExactly("EB");
        History bDone = new History(List.of(SAT.minusDays(12), later, later.plusDays(2)), 32, "EB", 2);
        assertThat(Scheduler.queue(bDone, Settings.DEFAULT, Calendar.EMPTY, later.plusDays(3), 3))
                .extracting(Slot::templateCode, Slot::kind).containsExactly(tuple("A", SessionKind.REGULAR),
                        tuple("B", SessionKind.REGULAR), tuple("A", SessionKind.REGULAR));

        // skipped (no new done date): A skipped → B is offered; B skipped too → plans again, as a re-entry
        History aSkipped = new History(List.of(SAT.minusDays(12)), 31, "EA", 2);
        assertThat(Scheduler.queue(aSkipped, Settings.DEFAULT, Calendar.EMPTY, later, 3))
                .extracting(Slot::templateCode).containsExactly("EB");
        History bSkipped = new History(List.of(SAT.minusDays(12)), 32, "EB", 2);
        assertThat(Scheduler.queue(bSkipped, Settings.DEFAULT, Calendar.EMPTY, later, 3))
                .extracting(Slot::templateCode, Slot::kind).first().isEqualTo(tuple("A", SessionKind.REENTRY));
    }

    @Test
    @DisplayName("D19 replacement: on the football day without football, first and today; the others from tomorrow")
    void replacement() {
        Calendar cancelled = new Calendar(Set.of(), new Football(true, DayOfWeek.TUESDAY, Map.of(), Map.of(TUE, false)));
        assertThat(Scheduler.queue(AFTER_SATURDAY, Settings.DEFAULT, cancelled, TUE, 3)).containsExactly(
                new Slot(13, "F", SessionKind.REPLACEMENT, TUE), new Slot(14, "B", SessionKind.REGULAR, WED),
                new Slot(15, "A", SessionKind.REGULAR, FRI));
        // the week switched off in the plan, the day moved by the week's override
        Calendar off = new Calendar(Set.of(), new Football(true, DayOfWeek.TUESDAY,
                Map.of(Scheduler.isoWeek(TUE), new WeekOverride(false, DayOfWeek.TUESDAY)), Map.of()));
        assertThat(Scheduler.replacementDue(AFTER_SATURDAY, off, TUE)).isTrue();
        Calendar thursday = new Calendar(Set.of(), new Football(true, DayOfWeek.TUESDAY,
                Map.of(Scheduler.isoWeek(TUE), new WeekOverride(true, DayOfWeek.THURSDAY)), Map.of(THU, false)));
        assertThat(Scheduler.replacementDue(AFTER_SATURDAY, thursday, TUE)).isFalse();
        assertThat(Scheduler.replacementDue(AFTER_SATURDAY, thursday, THU)).isTrue();
        // not offered: football planned, another day, paused, football switched off, one done or skipped today
        assertThat(Scheduler.replacementDue(AFTER_SATURDAY, new Calendar(Set.of(), TUESDAYS), TUE)).isFalse();
        assertThat(Scheduler.replacementDue(AFTER_SATURDAY, cancelled, WED)).isFalse();
        assertThat(Scheduler.replacementDue(AFTER_SATURDAY, new Calendar(Set.of(TUE), cancelled.football()), TUE))
                .isFalse();
        assertThat(Scheduler.replacementDue(AFTER_SATURDAY, new Calendar(Set.of(), new Football(false,
                DayOfWeek.TUESDAY, Map.of(), Map.of(TUE, false))), TUE)).isFalse();
        History doneToday = new History(AFTER_SATURDAY.doneDates(), 13, "A", 2, Set.of(TUE));
        assertThat(Scheduler.queue(doneToday, Settings.DEFAULT, cancelled, TUE, 3)).extracting(Slot::templateCode)
                .containsExactly("B", "A", "B");
    }
}

package at.v3rtumnus.planman.fitness.web;

import at.v3rtumnus.planman.fitness.api.dto.Dto;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WeekFormatTest {

    @Test
    void daysAndHeadings() {
        assertThat(WeekFormat.day(LocalDate.of(2026, 12, 17))).isEqualTo("Do 17.12.");
        assertThat(WeekFormat.heading(LocalDate.of(2026, 12, 14))).isEqualTo("KW 51 · 14.–20. Dezember");
        assertThat(WeekFormat.heading(LocalDate.of(2026, 12, 28))).isEqualTo("KW 53 · 28. Dezember – 3. Januar");
    }

    @Test
    void shortTitles() {
        assertThat(WeekFormat.shortTitle("Plan A")).isEqualTo("A");
        assertThat(WeekFormat.shortTitle("Einstufung B")).isEqualTo("Test B");
        assertThat(WeekFormat.shortTitle("Deload")).isEqualTo("Deload");
        assertThat(WeekFormat.shortTitle(null)).isNull();
    }

    @Test
    void sets() {
        assertThat(WeekFormat.sets(null)).isEmpty();
        assertThat(WeekFormat.sets(List.of())).isEmpty();
        assertThat(WeekFormat.sets(List.of(set(null, 8, 12, null), set(null, 8, 12, null)))).isEqualTo("2 × 8–12");
        assertThat(WeekFormat.sets(List.of(set(null, null, null, 45)))).isEqualTo("1 × 45 s");
        assertThat(WeekFormat.sets(List.of(set(10, null, null, null)))).isEqualTo("1 × 10");
        assertThat(WeekFormat.sets(List.of(set(null, null, null, null)))).isEqualTo("1 Satz");
        assertThat(WeekFormat.sets(List.of(set(null, null, null, null), set(null, null, null, null)))).isEqualTo("2 Sätze");
    }

    @Test
    void eventIcons() {
        assertThat(WeekFormat.eventIcon("PROGRESS_LOAD")).contains("arrow-up", "success");
        assertThat(WeekFormat.eventIcon("LOAD_DOWN")).contains("arrow-down");
        assertThat(WeekFormat.eventIcon("PAIN_FLAG")).contains("bandaid");
        assertThat(WeekFormat.eventIcon("PAIN_RESOLVED")).contains("check-circle");
        assertThat(WeekFormat.eventIcon("STALL_NO_OPTION")).contains("pause");
        assertThat(WeekFormat.eventIcon("FIRST_BLOCK")).contains("info");
        assertThat(WeekFormat.eventIcon(null)).contains("info");
    }

    private static Dto.PlannedSet set(Integer reps, Integer min, Integer max, Integer seconds) {
        return new Dto.PlannedSet(1, reps, min, max, seconds, 2, 60);
    }
}

package at.v3rtumnus.planman.fitness.engine;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Everything the engine decides from (§ 4.1). Same input → same output.
 *
 * @param block      the current training block, null before the first plan
 * @param templates  plans A and B by code, empty before the first plan
 * @param states     progression state by exercise slug
 * @param unlocked   rungs whose unlock rule held once ({@code READY})
 * @param trackRungs current rung of tracks without a template slot (push-up track, pulldown in the warm-up)
 * @param pushUpMax  last push-up test result, null if none
 * @param comparison dates of the last comparison tests (D21); null while birth date or sex is missing
 */
public record EngineInput(Catalog catalog, Gear gear, Scheduler.Settings settings, Scheduler.Calendar calendar,
                          Scheduler.History history, TrainingBlock block, Map<String, Template> templates,
                          Map<String, ExerciseState> states, List<PainFlag> painFlags, Set<String> unlocked,
                          Map<String, String> trackRungs, Integer pushUpMax, Comparison comparison) {

    public EngineInput(Catalog catalog, Gear gear, Scheduler.Settings settings, Scheduler.Calendar calendar,
                       Scheduler.History history, TrainingBlock block, Map<String, Template> templates,
                       Map<String, ExerciseState> states, List<PainFlag> painFlags, Set<String> unlocked,
                       Map<String, String> trackRungs, Integer pushUpMax) {
        this(catalog, gear, settings, calendar, history, block, templates, states, painFlags, unlocked, trackRungs,
                pushUpMax, null);
    }

    public EngineInput {
        templates = Map.copyOf(templates);
        states = Map.copyOf(states);
        painFlags = List.copyOf(painFlags);
        unlocked = Set.copyOf(unlocked);
        trackRungs = Map.copyOf(trackRungs);
    }

    /** When the comparison tests last ran (null: never). */
    public record Comparison(LocalDate pushUpsOn, LocalDate sitToStandOn) {

        /** A test is due this many days after its last run. */
        public static final int DUE_DAYS = 28;
        /** A test this old joins a due one, so both stay in the same session. */
        public static final int ALONG_DAYS = 21;
    }

    /** A block of {@code weeks} weeks; the last one is the deload week. */
    public record TrainingBlock(int number, LocalDate startsOn, int weeks) {

        public static final int DEFAULT_WEEKS = 6;

        /** Block week of a date, 1-based (dates before the start count as week 1). */
        public int week(LocalDate date) {
            long days = ChronoUnit.DAYS.between(startsOn, date);
            return days < 0 ? 1 : (int) (days / 7) + 1;
        }

        /** First day after the block (the deload week is the block's last week). */
        public LocalDate endsOn() {
            return startsOn.plusWeeks(weeks);
        }

        /**
         * The block a date falls into when blocks roll over by the rules (§ 8.1 step 7): the same length, numbered on,
         * each starting the day after the previous one ended.
         */
        public TrainingBlock at(LocalDate date) {
            long days = ChronoUnit.DAYS.between(startsOn, date);
            int passed = days < 0 ? 0 : (int) (days / (weeks * 7L));
            return passed == 0 ? this : new TrainingBlock(number + passed, startsOn.plusWeeks((long) passed * weeks),
                    weeks);
        }

        /** The planned deload: the last week of the block the date falls into (§ 4.8). */
        public boolean deload(LocalDate date) {
            TrainingBlock block = at(date);
            return block.week(date) >= block.weeks();
        }
    }

    /** The current rung of a track: its exercise in plan A or B, else the stored one. */
    public String currentRung(String trackCode) {
        return templates.values().stream().flatMap(t -> t.slots().stream())
                .filter(s -> trackCode.equals(s.trackCode()) && catalog.get(s.exercise()).trackCode() != null
                        && trackCode.equals(catalog.get(s.exercise()).trackCode()))
                .map(Template.Slot::exercise).findFirst().orElse(trackRungs.get(trackCode));
    }
}

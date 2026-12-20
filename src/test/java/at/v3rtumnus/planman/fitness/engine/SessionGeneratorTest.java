package at.v3rtumnus.planman.fitness.engine;

import at.v3rtumnus.planman.fitness.engine.PlannedSession.Block;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.Notice;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.NoticeKind;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.PlannedExercise;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.PlannedSet;
import at.v3rtumnus.planman.fitness.engine.PlannedSession.SetupItem;
import at.v3rtumnus.planman.fitness.engine.Scheduler.Calendar;
import at.v3rtumnus.planman.fitness.engine.Scheduler.Football;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static at.v3rtumnus.planman.fitness.engine.EngineFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SessionGeneratorTest {

    private static PlannedSession first(In in) {
        return Engine.upcoming(in.build(), WEDNESDAY).getFirst();
    }

    private static PlannedSession planB(In in) {
        in.history = new Scheduler.History(List.of(WEDNESDAY.minusDays(2)), 21, "A", 2);
        return first(in);
    }

    private static PlannedExercise exercise(PlannedSession session, String slug) {
        return session.exercises().stream().filter(e -> e.exercise().equals(slug)).findFirst().orElseThrow();
    }

    private static List<String> changeovers(PlannedSession session) {
        return session.blocks().stream().map(b -> b.changeoverBefore() == null ? null : b.changeoverBefore().textDe())
                .toList();
    }

    @Test
    @DisplayName("Plan A: order, setup list, changeovers, labels and estimate (§ 4.5 example)")
    void planA() {
        PlannedSession a = first(new In());

        assertThat(a.templateCode()).isEqualTo("A");
        assertThat(a.titleDe()).isEqualTo("Plan A · Ganzkörper");
        assertThat(a.sequenceNo()).isEqualTo(21);
        assertThat(a.suggestedDate()).isEqualTo(WEDNESDAY);
        assertThat(a.blocks()).extracting(b -> b.exercises().stream().map(PlannedExercise::exercise).toList())
                .containsExactly(List.of("squat-jump-stick"), List.of("goblet-squat", "one-arm-row"),
                        List.of("floor-press", "face-pull-seated"), List.of("reverse-crunch"),
                        List.of("hip-thrust-sofa", "copenhagen-plank-short"));
        assertThat(a.exercises()).extracting(PlannedExercise::labelDe)
                .containsExactly("Sprünge", "A1", "A2", "B1", "B2", "C1", "D1", "D2");
        assertThat(a.setup()).extracting(SetupItem::textDe)
                .containsExactly("Hantel 1: 16 kg", "Hantel 2: 13,5 kg", "Band: Grün", "Matte, Stuhl, Sofa");
        assertThat(a.setup().get(2).colours()).containsExactly("#2f9a4f");
        // the ab block follows the floor press on the mat: no extra place change
        assertThat(changeovers(a)).containsExactly(null, null, "Beide Hanteln auf 10 kg stellen · Platz: Matte", null,
                "Hantel 1 zurück auf 16 kg stellen · Platz: Matte, Stuhl, Sofa");
        // at 30 minutes the time cap takes the third round of superset 2 (35 minutes keep it)
        assertThat(a.blocks()).extracting(Block::rounds).containsExactly(2, 3, 2, 2, 2);
        assertThat(a.blocks()).extracting(Block::labelDe)
                .containsExactly("Sprünge", "Supersatz 1", "Supersatz 2", "Übung 3", "Supersatz 4");
        assertThat(a.blocks()).extracting(Block::restAfterRoundSeconds).containsExactly(0, 75, 75, 0, 60);
        assertThat(exercise(a, "reverse-crunch").sets()).allMatch(s -> s.restSeconds() == 60);
        // the jumps: fixed dose, 45 s rest, no progression
        PlannedExercise jump = a.exercises().getFirst();
        assertThat(jump.sets()).extracting(PlannedSet::targetReps, PlannedSet::restSeconds)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(5, 45), org.assertj.core.groups.Tuple.tuple(5, 45));
        assertThat(jump.progression()).isFalse();
        assertThat(a.estimatedMinutes()).isEqualTo(31);
        assertThat(exercise(a, "floor-press").loadTextDe()).isEqualTo("2 × 10 kg");
        assertThat(exercise(a, "copenhagen-plank-short").sets().getFirst().targetSeconds()).isEqualTo(20);
        assertThat(exercise(a, "goblet-squat").sets()).allSatisfy(s -> {
            assertThat(s.targetReps()).isEqualTo(10);
            assertThat(s.repRangeMin()).isEqualTo(8);
            assertThat(s.repRangeMax()).isEqualTo(15);
            assertThat(s.targetRir()).isEqualTo(2);
        });
        // legs, shoulders, then a warm-up set of the first exercise at its working load (the jumps have their block)
        assertThat(a.warmup().items()).extracting(PlannedSession.WarmupItem::exercise)
                .containsExactly("bodyweight-squat", "leg-swing", "band-pull-apart", "band-overhead-pulldown",
                        "band-external-rotation", "goblet-squat");
        assertThat(a.warmup().items().getLast()).extracting(PlannedSession.WarmupItem::reps,
                PlannedSession.WarmupItem::load, PlannedSession.WarmupItem::loadTextDe)
                .containsExactly(5, Load.dumbbell("16"), "16 kg");
        assertThat(a.notices()).isEmpty();
        assertThat(a.exercises()).filteredOn(e -> !e.exercise().equals("squat-jump-stick"))
                .allMatch(PlannedExercise::progression);
        In longer = new In();
        longer.settings = new Scheduler.Settings(3, 2, Scheduler.Settings.DEFAULT.preferredDays(), 35);
        assertThat(first(longer).blocks()).extracting(Block::rounds).containsExactly(2, 3, 3, 2, 2);
        assertThat(first(longer).estimatedMinutes()).isLessThanOrEqualTo(37);
    }

    @Test
    @DisplayName("T19 Plan B: the lead superset stays first, main before secondary (4 re-dials)")
    void planBOrder() {
        PlannedSession b = planB(new In());

        assertThat(b.blocks()).extracting(bl -> bl.exercises().getFirst().exercise())
                .containsExactly("lateral-bound-stick", "romanian-deadlift", "seated-shoulder-press",
                        "bulgarian-split-squat", "calf-raise-step");
        assertThat(b.setup()).extracting(SetupItem::textDe).first().isEqualTo("Beide Hanteln: 13,5 kg");
        assertThat(changeovers(b)).containsExactly(null, null, "Beide Hanteln auf 8 kg stellen · Platz: Matte, Stuhl",
                "Hantel 1 auf 11,5 kg stellen · Hantel 2 zurück auf 13,5 kg stellen · Platz: Stuhl", "Platz: Treppe");
        assertThat(b.estimatedMinutes()).isLessThanOrEqualTo(Scheduler.Settings.DEFAULT.sessionMinutes() + 2);
        // at 30 minutes the time cap takes the third round of both main supersets; at 35 minutes everything fits
        assertThat(b.blocks()).extracting(Block::rounds).containsExactly(2, 2, 2, 2, 2);
        In longer = new In();
        longer.settings = new Scheduler.Settings(3, 2, Scheduler.Settings.DEFAULT.preferredDays(), 35);
        assertThat(planB(longer).blocks()).extracting(Block::rounds).containsExactly(2, 3, 3, 2, 2);
        assertThat(SessionGenerator.cost(CATALOG, List.of())).isZero();
    }

    @Test
    @DisplayName("Order: fewer re-dials win after the lead superset; secondary supersets go last")
    void reorder() {
        In in = new In();
        in.templates.put("A", new Template("A", List.of(
                slot(1, 1, Priority.SECONDARY, "hip-thrust-sofa"), slot(2, 1, Priority.SECONDARY, "plank"),
                slot(3, 2, Priority.MAIN, "goblet-squat"), slot(4, 2, Priority.MAIN, "one-arm-row"),
                slot(5, 3, Priority.MAIN, "floor-press"), slot(6, 3, Priority.MAIN, "face-pull-seated"),
                slot(7, 4, Priority.MAIN, "romanian-deadlift"), slot(8, 4, Priority.MAIN, "dead-bug"))));
        in.settings = new Scheduler.Settings(3, 2, Scheduler.Settings.DEFAULT.preferredDays(), 60);

        PlannedSession a = first(in);

        assertThat(a.blocks()).extracting(b -> b.exercises().getFirst().exercise()).containsExactly(
                "squat-jump-stick", "goblet-squat", "romanian-deadlift", "floor-press", "hip-thrust-sofa");
        assertThat(changeovers(a).get(2)).startsWith("Hantel 1 auf 13,5 kg stellen");
    }

    private static Template.Slot slot(long id, int group, Priority priority, String exercise) {
        return new Template.Slot(id, group, (int) (2 - id % 2), priority, CATALOG.get(exercise).trackCode(), exercise,
                3, 2);
    }

    @Test
    @DisplayName("T18 time cap: superset 3 to 2 rounds, then superset 2; prehab stays ≥ 2")
    void timeCap() {
        In in = new In();
        Template a = in.templates.get("A");
        in.templates.put("A", new Template("A", a.slots().stream().filter(s -> s.group() != 4)
                .map(s -> s.group() == 3 ? s.withRounds(3) : s).toList()));
        in.settings = new Scheduler.Settings(3, 2, Scheduler.Settings.DEFAULT.preferredDays(), 28);

        PlannedSession capped = first(in);

        assertThat(capped.blocks()).extracting(Block::rounds).containsExactly(2, 3, 2, 2);
        assertThat(capped.estimatedMinutes()).isLessThanOrEqualTo(30);
        assertThat(exercise(capped, "face-pull-seated").sets()).hasSize(2);

        in.settings = new Scheduler.Settings(3, 2, Scheduler.Settings.DEFAULT.preferredDays(), 10);
        // the jumps are never cut
        assertThat(first(in).blocks()).extracting(Block::rounds).containsExactly(2, 2, 2, 2);
    }

    @Test
    @DisplayName("Block 1, weeks 1–2: 2 rounds at RIR 3")
    void easyStart() {
        In in = new In();
        in.block = new EngineInput.TrainingBlock(1, WEDNESDAY, 6);

        PlannedSession a = first(in);

        assertThat(a.blocks()).extracting(Block::rounds).containsExactly(2, 2, 2, 2, 2);
        assertThat(a.exercises()).flatExtracting(PlannedExercise::sets).extracting(PlannedSet::targetRir)
                .containsOnly(3);
        in.block = new EngineInput.TrainingBlock(2, WEDNESDAY, 6);
        assertThat(first(in).blocks()).extracting(Block::rounds).containsExactly(2, 3, 2, 2, 2);
    }

    @Test
    @DisplayName("T10 day before football: legs −1 round, RIR 3, no leg progression")
    void footballTomorrow() {
        In in = new In();
        in.calendar = new Calendar(Set.of(), new Football(true, DayOfWeek.THURSDAY, Map.of(), Map.of()));

        List<PlannedSession> upcoming = Engine.upcoming(in.build(), WEDNESDAY);
        PlannedSession a = upcoming.getFirst();

        assertThat(a.modifiers()).containsExactly(Modifier.FOOTBALL_TOMORROW);
        assertThat(a.suggestedDate()).isEqualTo(WEDNESDAY.plusDays(2));
        assertThat(a.notices()).extracting(Notice::kind).containsExactly(NoticeKind.FOOTBALL_TOMORROW);
        assertThat(exercise(a, "goblet-squat").sets()).hasSize(2).allMatch(s -> s.targetRir() == 3);
        assertThat(exercise(a, "goblet-squat").progression()).isFalse();
        assertThat(exercise(a, "one-arm-row").sets()).hasSize(3);
        assertThat(exercise(a, "one-arm-row").progression()).isTrue();
        assertThat(exercise(a, "hip-thrust-sofa").sets()).hasSize(1);
        assertThat(a.blocks().getFirst().rounds()).isEqualTo(1);   // the jumps
        assertThat(a.blocks().get(1).rounds()).isEqualTo(3);
        assertThat(upcoming.get(1).modifiers()).isEmpty();
    }

    @Test
    @DisplayName("Day before football: sliding leg curl and Copenhagen count as legs")
    void footballTomorrowPrehab() {
        In in = new In();
        in.calendar = new Calendar(Set.of(), new Football(true, DayOfWeek.THURSDAY, Map.of(), Map.of()));

        PlannedSession b = planB(in);

        assertThat(exercise(b, "sliding-leg-curl-eccentric").sets()).hasSize(2).allMatch(s -> s.targetRir() == 3);
        assertThat(exercise(b, "sliding-leg-curl-eccentric").progression()).isFalse();
        assertThat(exercise(b, "seated-shoulder-press").sets()).hasSize(3);

        in.history = new Scheduler.History(List.of(WEDNESDAY.minusDays(2)), 21, "B", 2);
        PlannedSession a = first(in);
        assertThat(exercise(a, "copenhagen-plank-short").sets()).hasSize(1);
        assertThat(exercise(a, "copenhagen-plank-short").progression()).isFalse();
    }

    @Test
    @DisplayName("Knee or hip pain: sliding leg curl → glute bridge, Copenhagen → side plank; severity 3 drops both")
    void footballPrehabPain() {
        In knee = new In();
        knee.painFlags.add(new PainFlag(1, PainLocation.KNEE, PainSide.LEFT, 2, null, WEDNESDAY, 0, null));
        PlannedSession b = planB(knee);
        assertThat(b.blocks().get(1).exercises()).extracting(PlannedExercise::exercise, PlannedExercise::replaces)
                .contains(org.assertj.core.groups.Tuple.tuple("glute-bridge", "sliding-leg-curl-eccentric"));
        assertThat(b.notices()).extracting(Notice::textDe)
                .contains("Knie links: Glute Bridge statt Gleit-Beincurl, nur ausrollen.");

        In hip = new In();
        hip.painFlags.add(new PainFlag(2, PainLocation.HIP, PainSide.RIGHT, 2, null, WEDNESDAY, 0, null));
        PlannedSession a = first(hip);
        assertThat(exercise(a, "side-plank").replaces()).isEqualTo("copenhagen-plank-short");
        assertThat(exercise(a, "side-plank").sets().getFirst().targetSeconds()).isEqualTo(20);
        assertThat(exercise(planB(hip), "sliding-leg-curl-eccentric").sets().getFirst().targetReps()).isEqualTo(5);

        In severe = new In();
        severe.painFlags.add(new PainFlag(3, PainLocation.HIP, PainSide.BOTH, 3, null, WEDNESDAY, 0, null));
        assertThat(first(severe).exercises()).extracting(PlannedExercise::exercise)
                .doesNotContain("copenhagen-plank-short", "hip-thrust-sofa");
        assertThat(planB(severe).exercises()).extracting(PlannedExercise::exercise)
                .doesNotContain("sliding-leg-curl-eccentric", "romanian-deadlift");
    }

    @Test
    @DisplayName("External rotation is a warm-up item only while no plan has it as an exercise")
    void rotationWarmup() {
        In in = new In();
        Template b = in.templates.get("B");
        in.templates.put("B", new Template("B", b.slots().stream().map(s -> "NORDIC".equals(s.trackCode())
                ? s.withTrackCode("SHOULDER_ROTATION").withExercise("band-external-rotation") : s).toList()));

        assertThat(SessionGenerator.warmup(in.build(), Optional.empty()).items()).extracting(PlannedSession.WarmupItem::exercise)
                .doesNotContain("band-external-rotation");
        in.trackRungs.remove("SHOULDER_ROTATION");
        in.templates.putAll(TemplateRules.defaults(CATALOG, HOME, 2));
        assertThat(SessionGenerator.warmup(in.build(), Optional.empty()).items())
                .filteredOn(i -> i.exercise().equals("band-external-rotation"))
                .extracting(PlannedSession.WarmupItem::loadTextDe).containsExactly("Grün");
    }

    @Test
    @DisplayName("T17 re-entry: one step lighter, RIR 3, no progression")
    void reentry() {
        In in = new In();
        in.history = new Scheduler.History(List.of(WEDNESDAY.minusDays(12)), 20, "B", 2);

        PlannedSession a = first(in);

        assertThat(a.kind()).isEqualTo(SessionKind.REENTRY);
        assertThat(a.titleDe()).isEqualTo("Plan A · Wiedereinstieg");
        assertThat(a.notices()).extracting(Notice::kind).containsExactly(NoticeKind.REENTRY);
        assertThat(exercise(a, "goblet-squat").load()).isEqualTo(Load.dumbbell("13.5"));
        assertThat(exercise(a, "one-arm-row").load()).isEqualTo(Load.dumbbell("11.5"));
        assertThat(exercise(a, "face-pull-seated").load()).isEqualTo(band("Grün", 1));
        assertThat(exercise(a, "copenhagen-plank-short").sets().getFirst().targetSeconds()).isEqualTo(15);
        assertThat(a.exercises()).noneMatch(PlannedExercise::progression);
        assertThat(a.exercises()).flatExtracting(PlannedExercise::sets).extracting(PlannedSet::targetRir)
                .containsOnly(3);
    }

    @Test
    @DisplayName("T12 shoulder severity 2: single-arm press one step lighter, prehab unchanged")
    void shoulderPain() {
        In in = new In();
        in.painFlags.add(new PainFlag(7, PainLocation.SHOULDER, PainSide.RIGHT, 2, "seated-shoulder-press",
                WEDNESDAY.minusDays(2), 0, null));

        PlannedSession b = planB(in);

        PlannedExercise press = b.blocks().get(2).exercises().getFirst();
        assertThat(press.exercise()).isEqualTo("single-arm-shoulder-press");
        assertThat(press.replaces()).isEqualTo("seated-shoulder-press");
        assertThat(press.load()).isEqualTo(Load.dumbbell("6.5"));
        assertThat(press.loadTextDe()).isEqualTo("6,5 kg");
        assertThat(press.progression()).isFalse();
        assertThat(exercise(b, "sliding-leg-curl-eccentric").progression()).isTrue();
        assertThat(exercise(b, "one-arm-row").progression()).isTrue();
        assertThat(b.notices()).extracting(Notice::textDe)
                .containsExactly("Schulter rechts: Schulterdrücken einarmig statt Schulterdrücken sitzend.");

        PlannedSession a = Engine.upcoming(in.build(), WEDNESDAY).get(1);
        assertThat(exercise(a, "floor-press").load()).isEqualTo(Load.dumbbell("9"));
        assertThat(exercise(a, "floor-press").sets()).allMatch(s -> s.targetRir() == 3);
        assertThat(exercise(a, "face-pull-seated").progression()).isTrue();
        assertThat(a.notices()).extracting(Notice::textDe).containsExactly("Schulter rechts: Floor Press leichter.");
    }

    @Test
    @DisplayName("Severity 2 with an own state of the alternative; resolved flags change nothing")
    void painWithState() {
        In in = new In().state(db("single-arm-shoulder-press", "10", 9));
        in.painFlags.add(new PainFlag(7, PainLocation.SHOULDER, PainSide.NONE, 2, null, WEDNESDAY, 0, null));
        in.painFlags.add(new PainFlag(8, PainLocation.KNEE, PainSide.LEFT, 3, null, WEDNESDAY, 2, WEDNESDAY));

        PlannedSession b = planB(in);

        assertThat(exercise(b, "single-arm-shoulder-press").load()).isEqualTo(Load.dumbbell("9"));
        assertThat(b.notices()).extracting(Notice::textDe).first().asString().startsWith("Schulter: ");
        assertThat(b.exercises()).extracting(PlannedExercise::exercise).contains("bulgarian-split-squat");
    }

    @Test
    @DisplayName("T14 knee severity 3: the knee slot is left out")
    void kneeSevere() {
        In in = new In();
        in.painFlags.add(new PainFlag(3, PainLocation.KNEE, PainSide.LEFT, 3, null, WEDNESDAY, 0, null));

        PlannedSession a = first(in);

        assertThat(a.exercises()).extracting(PlannedExercise::exercise).doesNotContain("goblet-squat")
                .contains("hip-thrust-sofa");
        Block single = a.blocks().getFirst();
        assertThat(single.superset()).isFalse();
        assertThat(single.labelDe()).isEqualTo("Übung 1");
        assertThat(single.restAfterRoundSeconds()).isZero();
        assertThat(single.exercises().getFirst().sets()).allMatch(s -> s.restSeconds() == 90);
        // knee pain also takes the jumps
        assertThat(a.notices()).extracting(Notice::textDe).containsExactly("Knie links: Goblet Squat fällt aus.",
                "Knie links: Strecksprung mit Landung fällt aus.");
    }

    @Test
    @DisplayName("Severe shoulder pain: prehab at the lightest band, presses left out")
    void shoulderSevere() {
        In in = new In().state(bandState("face-pull-seated", "Blau", 2, 15));
        in.painFlags.add(new PainFlag(4, PainLocation.SHOULDER, PainSide.BOTH, 3, null, WEDNESDAY, 0, null));

        PlannedSession a = first(in);

        assertThat(a.exercises()).extracting(PlannedExercise::exercise).doesNotContain("floor-press");
        assertThat(exercise(a, "face-pull-seated").load()).isEqualTo(band("Grün", 1));
        assertThat(exercise(a, "face-pull-seated").progression()).isFalse();
        assertThat(a.notices()).extracting(Notice::textDe).containsExactly("Schulter beidseitig: Floor Press fällt aus.");
    }

    @Test
    @DisplayName("Bodyweight and holds get lighter by reps and seconds")
    void lighterBodyweight() {
        In in = new In().state(bodyweight("dead-bug", 12));
        in.painFlags.add(new PainFlag(5, PainLocation.OTHER, PainSide.NONE, 1, "dead-bug", WEDNESDAY, 0, null));
        in.painFlags.add(new PainFlag(6, PainLocation.OTHER, PainSide.NONE, 1, "copenhagen-plank-short", WEDNESDAY, 0,
                null));

        assertThat(exercise(planB(in), "dead-bug").sets().getFirst().targetReps()).isEqualTo(10);
        assertThat(exercise(Engine.upcoming(in.build(), WEDNESDAY).get(1), "copenhagen-plank-short").sets().getFirst()
                .targetSeconds()).isEqualTo(15);
    }

    @Test
    @DisplayName("Calibrating exercises get a notice; exercises without state start cautiously")
    void calibrationAndMissingState() {
        In in = new In().state(db("bulgarian-split-squat", "10", 8).withCalibrating(true));
        in.states.remove("seated-shoulder-press");

        PlannedSession b = planB(in);

        assertThat(b.notices()).extracting(Notice::textDe)
                .containsExactly("Neu: Bulgarian Split Squat · Gewicht prüfen.", "Neu: Schulterdrücken sitzend · Gewicht prüfen.");
        assertThat(exercise(b, "seated-shoulder-press").load()).isEqualTo(Load.dumbbell("4.5"));
    }

    @Test
    @DisplayName("Bands used doubled and several bands are listed for setup")
    void bandSetup() {
        In in = new In().state(bandState("face-pull-seated", "2× Blau", 1, 15))
                .state(bandState("band-pull-apart", "Grün + Blau", 1, 15));

        PlannedSession a = first(in);

        assertThat(a.setup()).filteredOn(s -> s.kind() == PlannedSession.SetupKind.BAND).singleElement()
                .satisfies(s -> {
                    assertThat(s.textDe()).isEqualTo("Bänder: Grün, Blau (doppelt)");
                    assertThat(s.colours()).containsExactly("#2f9a4f", "#3567d6");
                });
    }

    @Test
    @DisplayName("Without bands and dumbbells: no band exercises in the warm-up, no setup items")
    void noBands() {
        In in = new In();
        in.gear = new Gear(Set.of("FLOOR", "BAND"), List.of(), List.of(), List.of("a", "b"));

        PlannedSession.Warmup warmup = SessionGenerator.warmup(in.build(), Optional.empty());

        assertThat(warmup.items()).extracting(PlannedSession.WarmupItem::exercise)
                .containsExactly("bodyweight-squat", "leg-swing", "pogo-jump", "lateral-bound-stick");
        assertThat(warmup.items()).extracting(PlannedSession.WarmupItem::reps).containsExactly(10, 10, 15, 5);
        // 10×2+10, 10×2×2+10, 15×2+10, 5×2×2+10
        assertThat(warmup.durationSeconds()).isEqualTo(30 + 50 + 40 + 30);
    }

    @Test
    @DisplayName("Properties: time cap, real loads, prehab, coverage, one slot per track, pairing")
    void properties() {
        Set<MovementPattern> patterns = EnumSet.noneOf(MovementPattern.class);
        for (int week = 1; week <= 6; week++) {
            for (String last : List.of("A", "B")) {
                In in = new In();
                in.block = new EngineInput.TrainingBlock(1, WEDNESDAY.minusWeeks(week - 1), 6);
                in.history = new Scheduler.History(List.of(WEDNESDAY.minusDays(2)), 5, last, 2);
                for (PlannedSession session : Engine.upcoming(in.build(), WEDNESDAY)) {
                    assertThat(session.estimatedMinutes()).isLessThanOrEqualTo(32);
                    assertThat(session.exercises()).anyMatch(e -> CATALOG.get(e.exercise()).pattern()
                            == MovementPattern.PREHAB);
                    for (PlannedExercise e : session.exercises()) {
                        patterns.add(CATALOG.get(e.exercise()).pattern());
                        if (e.load().isDumbbell()) {
                            assertThat(GEAR.dumbbellSteps()).contains(e.load().kg());
                        }
                        if (e.load().isBand()) {
                            assertThat(GEAR.level(e.load().bandLevelId())).isPresent();
                        }
                    }
                    for (Block block : session.blocks()) {
                        if (block.superset()) {
                            assertThat(TemplateRules.pairs(CATALOG.get(block.exercises().get(0).exercise()),
                                    CATALOG.get(block.exercises().get(1).exercise()))).isTrue();
                        }
                    }
                }
            }
        }
        Set<MovementPattern> missing = EnumSet.allOf(MovementPattern.class);
        missing.removeAll(patterns);
        assertThat(missing).containsExactlyInAnyOrder(MovementPattern.V_PULL, MovementPattern.WARMUP);
        for (Template t : new In().templates.values()) {
            assertThat(t.slots()).filteredOn(sl -> CATALOG.get(sl.exercise()).pattern() == MovementPattern.PREHAB)
                    .hasSizeBetween(1, 2);
            List<String> tracks = t.slots().stream().map(Template.Slot::trackCode).toList();
            assertThat(new HashSet<>(tracks)).hasSize(tracks.size());
            assertThat(TemplateRules.validate(t, CATALOG)).isEmpty();
        }
        assertThat(new In().templates.values().stream().flatMap(t -> t.slots().stream())
                .collect(Collectors.groupingBy(Template.Slot::trackCode, Collectors.counting())))
                .containsEntry("ROW", 2L);
    }

    @Test
    @DisplayName("D19 day after football: hamstring and adductor work one round less, no progression there")
    void footballYesterday() {
        In in = new In();
        in.calendar = new Calendar(Set.of(), new Football(true, DayOfWeek.TUESDAY, Map.of(), Map.of()));
        PlannedSession a = first(in);
        assertThat(a.modifiers()).containsExactly(Modifier.FOOTBALL_YESTERDAY);
        assertThat(exercise(a, "copenhagen-plank-short").sets()).hasSize(1);
        assertThat(exercise(a, "copenhagen-plank-short").progression()).isFalse();
        assertThat(exercise(a, "hip-thrust-sofa").sets()).hasSize(2);

        PlannedSession b = planB(in);
        PlannedExercise curl = exercise(b, "sliding-leg-curl-eccentric");
        assertThat(curl.sets()).hasSize(2).allMatch(s -> s.targetRir() >= 3);
        assertThat(curl.progression()).isFalse();
        assertThat(exercise(b, "romanian-deadlift").sets().getFirst().targetRir()).isEqualTo(2);
        assertThat(exercise(b, "romanian-deadlift").progression()).isTrue();
        assertThat(exercise(b, "lateral-bound-stick").sets()).hasSize(2);
        assertThat(b.notices()).extracting(Notice::textDe)
                .contains("Fußball gestern: Beinbeuger und Adduktoren heute leicht.");

        in.calendar = new Calendar(Set.of(), new Football(true, DayOfWeek.TUESDAY, Map.of(),
                Map.of(WEDNESDAY.minusDays(1), false)));
        assertThat(planB(in).modifiers()).isEmpty();
    }

    @Test
    @DisplayName("D19 football replacement: jumps, then a circuit of 30 s intervals; no progression")
    void footballReplacement() {
        In in = new In();
        java.time.LocalDate tuesday = WEDNESDAY.minusDays(1);
        in.history = new Scheduler.History(List.of(tuesday.minusDays(2)), 20, "B", 2);
        in.calendar = new Calendar(Set.of(), new Football(true, DayOfWeek.TUESDAY, Map.of(), Map.of(tuesday, false)));
        List<PlannedSession> upcoming = Engine.upcoming(in.build(), tuesday);

        PlannedSession f = upcoming.getFirst();
        assertThat(f.kind()).isEqualTo(SessionKind.REPLACEMENT);
        assertThat(f.templateCode()).isEqualTo("F");
        assertThat(f.sequenceNo()).isEqualTo(21);
        assertThat(f.suggestedDate()).isEqualTo(tuesday);
        assertThat(f.titleDe()).isEqualTo("Ersatz Fußball · Sprünge & Intervalle");
        assertThat(upcoming).hasSize(Engine.UPCOMING);
        assertThat(upcoming.get(1)).extracting(PlannedSession::templateCode, PlannedSession::sequenceNo,
                PlannedSession::suggestedDate).containsExactly("A", 22, WEDNESDAY);
        assertThat(f.blocks()).hasSize(2);
        Block jumps = f.blocks().getFirst();
        assertThat(jumps.superset()).isTrue();
        assertThat(jumps.exercises()).extracting(PlannedExercise::exercise)
                .containsExactly("squat-jump-stick", "lateral-bound-stick");
        Block circuit = f.blocks().getLast();
        assertThat(circuit.circuit()).isTrue();
        assertThat(circuit.exercises()).extracting(PlannedExercise::exercise)
                .containsExactly("high-knees", "lateral-shuffle", "mountain-climber", "burpee");
        assertThat(circuit).extracting(Block::rounds, Block::transitionSeconds, Block::restAfterRoundSeconds)
                .containsExactly(3, 30, 60);
        assertThat(circuit.exercises()).allSatisfy(e -> assertThat(e.sets()).hasSize(3)
                .allMatch(s -> s.targetSeconds() == 30));
        assertThat(f.exercises()).noneMatch(PlannedExercise::progression);
        assertThat(f.warmup().items()).noneMatch(i -> i.load().isDumbbell());
        assertThat(f.estimatedMinutes()).isBetween(22, 30);
        assertThat(f.notices()).extracting(Notice::kind).containsExactly(NoticeKind.REPLACEMENT);

        Engine.LogOutcome out = Engine.applyLog(in.build(), f, new SessionLog(tuesday, List.of(
                new SessionLog.SetResult(jumps.exercises().getFirst().slotId(), "squat-jump-stick", 1, 5, 3, null,
                        null, Load.NONE, null)), 7, 0, List.of(), List.of()));
        assertThat(out.states()).isEqualTo(in.states);
        assertThat(out.events()).isEmpty();

        // knee pain: the jumps and intervals drop out, with a notice each
        in.painFlags.add(new PainFlag(1, PainLocation.KNEE, PainSide.LEFT, 1, null, tuesday, 0, null));
        PlannedSession painful = Engine.upcoming(in.build(), tuesday).getFirst();
        assertThat(painful.exercises()).isEmpty();
        assertThat(painful.notices()).filteredOn(n -> n.kind() == NoticeKind.PAIN_REGRESSION).hasSize(6);
        assertThat(painful.warmup().items()).extracting(PlannedSession.WarmupItem::exercise)
                .doesNotContain("pogo-jump", "lateral-bound-stick");
    }
}

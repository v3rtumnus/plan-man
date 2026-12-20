package at.v3rtumnus.planman.fitness.api;

import at.v3rtumnus.planman.fitness.api.dto.Dto;
import at.v3rtumnus.planman.fitness.catalog.CatalogService;
import at.v3rtumnus.planman.fitness.catalog.entity.Exercise;
import at.v3rtumnus.planman.fitness.catalog.entity.Media;
import at.v3rtumnus.planman.fitness.engine.BandHold;
import at.v3rtumnus.planman.fitness.engine.Catalog;
import at.v3rtumnus.planman.fitness.engine.ExerciseLoadModel;
import at.v3rtumnus.planman.fitness.engine.Gear;
import at.v3rtumnus.planman.fitness.engine.Load;
import at.v3rtumnus.planman.fitness.engine.PlannedSession;
import at.v3rtumnus.planman.fitness.engine.SessionKind;
import at.v3rtumnus.planman.fitness.planning.PlanningService;
import at.v3rtumnus.planman.fitness.planning.entity.FitnessSession;
import at.v3rtumnus.planman.fitness.planning.entity.PlanBlock;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Engine sessions → API {@code Session}: adds names, images, cues and real loads (band colours, grip labels) from the
 * catalog and the person's equipment. The engine decides; this only describes.
 */
final class SessionMapper {

    static final String DUMBBELL = "DUMBBELL";
    static final String BAND = "BAND";
    static final String BODYWEIGHT = "BODYWEIGHT";

    private SessionMapper() {
    }

    static Dto.Session session(PlanningService.Context ctx, FitnessSession row) {
        PlannedSession plan = PlanningService.plan(row);
        List<Dto.Block> blocks = new ArrayList<>();
        for (int b = 0; b < plan.blocks().size(); b++) {
            blocks.add(block(ctx, plan.blocks().get(b), b));
        }
        return new Dto.Session(row.getId(), row.getPlanVersion(), plan.sequenceNo(), plan.kind().name(),
                row.getStatus().name(), plan.templateCode(), plan.titleDe(), plan.suggestedDate(),
                plan.estimatedMinutes(), blockInfo(ctx.block(), plan, ctx.today()),
                plan.notices().stream().map(n -> new Dto.Notice(n.kind().name(), n.textDe())).toList(),
                plan.setup().stream().map(s -> new Dto.SetupItem(s.kind().name(), s.textDe(), s.colours())).toList(),
                warmup(ctx, plan.warmup()), blocks);
    }

    /** "Block 2 · Woche 3 von 6"; the assessment is not part of a block. */
    static String blockInfo(PlanBlock block, PlannedSession plan, LocalDate today) {
        if (plan.kind() == SessionKind.ASSESSMENT) {
            return "Einstiegstest";
        }
        if (block == null) {
            return null;
        }
        LocalDate date = plan.suggestedDate() == null ? today : plan.suggestedDate();
        int week = Math.min(new at.v3rtumnus.planman.fitness.engine.EngineInput.TrainingBlock(block.getNumber(),
                block.getStartsOn(), block.getWeeks()).week(date), block.getWeeks());
        return "Block " + block.getNumber() + " · Woche " + week + " von " + block.getWeeks();
    }

    private static Dto.Warmup warmup(PlanningService.Context ctx, PlannedSession.Warmup warmup) {
        if (warmup == null) {
            return null;
        }
        return new Dto.Warmup(warmup.durationSeconds(), warmup.items().stream().map(i -> {
            Exercise exercise = ctx.snapshot().exercise(i.exercise());
            return new Dto.WarmupItem(i.exercise(), exercise.getNameDe(), i.reps(), i.seconds(),
                exercise.getLaterality().name(), i.loadTextDe(), images(exercise));
        }).toList());
    }

    private static Dto.Block block(PlanningService.Context ctx, PlannedSession.Block block, int index) {
        List<Dto.PlannedExercise> exercises = new ArrayList<>();
        for (int i = 0; i < block.exercises().size(); i++) {
            PlannedSession.PlannedExercise e = block.exercises().get(i);
            String label = e.labelDe() != null ? e.labelDe() : "" + (char) ('A' + index) + (i + 1);
            exercises.add(exercise(ctx, e, label));
        }
        PlannedSession.Changeover changeover = block.changeoverBefore();
        return new Dto.Block(block.id(), block.superset() ? "SUPERSET" : block.circuit() ? "CIRCUIT" : "SINGLE", block.labelDe(),
                Math.max(1, block.rounds()), block.restAfterRoundSeconds(),
                block.transitionSeconds() > 0 ? block.transitionSeconds() : null,
                changeover == null ? null : new Dto.Changeover(changeover.textDe(), changeover.actions().stream()
                        .map(a -> new Dto.ChangeAction(a.kind().name(), a.textDe(), null, null)).toList()),
                exercises);
    }

    private static Dto.PlannedExercise exercise(PlanningService.Context ctx, PlannedSession.PlannedExercise e,
                                                String label) {
        Exercise row = ctx.snapshot().exercise(e.exercise());
        Catalog.Exercise exercise = ctx.catalog().get(e.exercise());
        List<String> cues = CatalogService.cues(row);
        PlannedSession.AssessmentProtocol protocol = e.assessment();
        return new Dto.PlannedExercise(e.slotId(), e.exercise(), label, row.getNameDe(), exercise.pattern().name(),
                exercise.laterality().name(), images(row), cues.size() > 3 ? cues.subList(0, 3) : cues,
                row.getSetupDe(), e.technique() == null ? null : e.technique().name(),
                e.technique() == null ? null : e.technique().labelDe(),
                load(ctx.gear(), exercise, e.load(), e.dumbbells(), e.loadTextDe()),
                loadOptions(ctx.gear(), exercise),
                e.sets().stream().map(s -> new Dto.PlannedSet(s.setNo(), s.targetReps(), s.repRangeMin(),
                        s.repRangeMax(), s.targetSeconds(), Math.min(4, s.targetRir()), s.restSeconds())).toList(),
                protocol == null ? null : new Dto.AssessmentProtocol(protocol.mode().name(), protocol.instructionDe(),
                        protocol.targetReps(), protocol.ladder().stream()
                        .map(l -> load(ctx.gear(), exercise, l, e.dumbbells(), null)).toList(),
                        protocol.startIndex(), protocol.jump().stream()
                        .map(j -> new Dto.Jump(j.minRir(), j.steps())).toList(), protocol.maxSets(),
                        protocol.restSeconds()));
    }

    /** Start and end still and, once the user accepted the 3D figure, its animation (START is its poster). */
    static List<Dto.Image> images(Exercise exercise) {
        List<Dto.Image> images = new ArrayList<>();
        Media start = exercise.appStart();
        Media end = exercise.appEnd();
        Media animation = exercise.appAnimation();
        if (start != null) {
            images.add(new Dto.Image(start.url(), "START", exercise.getNameDe() + " – Start"));
        }
        if (end != null) {
            images.add(new Dto.Image(end.url(), "END", exercise.getNameDe() + " – Ende"));
        }
        if (animation != null) {
            images.add(new Dto.Image(animation.url(), "ANIMATION", exercise.getNameDe() + " – Bewegung"));
        }
        return images;
    }

    /** A load as the app shows it: dumbbell step, band combination with grip and hold, or bodyweight. */
    static Dto.Load load(Gear gear, Catalog.Exercise exercise, Load load, int dumbbells, String text) {
        if (load == null) {
            load = Load.NONE;
        }
        String textDe = text != null ? text : gear.loadText(load, dumbbells);
        if (load.isDumbbell()) {
            return new Dto.DumbbellLoad(DUMBBELL, load.kg(), dumbbells == 2 ? 2 : 1, textDe);
        }
        if (load.isBand()) {
            Gear.BandLevel level = gear.level(load.bandLevelId()).orElse(null);
            BandHold hold = exercise.bandHold() == null ? BandHold.HANDS : exercise.bandHold();
            int grip = Math.max(1, Math.min(3, load.grip()));
            return new Dto.BandLoad(BAND, load.bandLevelId(), gear.bands(load).stream()
                    .map(b -> new Dto.Band(b.id(), b.labelDe(), b.colourHex(), b.nominalKg(), b.strands())).toList(),
                    level == null ? BigDecimal.ZERO : level.totalKg(), hold.name(), hold.labelDe(), grip,
                    gear.gripText(grip), textDe);
        }
        return new Dto.BodyweightLoad(BODYWEIGHT, textDe);
    }

    /** The real steps and levels the log sheet may offer for ± (none for bodyweight and holds). */
    static Dto.LoadOptions loadOptions(Gear gear, Catalog.Exercise exercise) {
        if (exercise.loadModel() == ExerciseLoadModel.DUMBBELL && !gear.dumbbellSteps().isEmpty()) {
            return new Dto.LoadOptions(gear.dumbbellSteps(), null, null);
        }
        if (exercise.loadModel() == ExerciseLoadModel.BAND && !gear.bandLevels().isEmpty()) {
            return new Dto.LoadOptions(null, gear.bandLevels().stream()
                    .map(l -> new Dto.BandLevelOption(l.id(), l.labelDe(), l.totalKg())).toList(),
                    IntStream.rangeClosed(1, 3).mapToObj(g -> new Dto.GripOption(g, gear.gripText(g))).toList());
        }
        return null;
    }
}

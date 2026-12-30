package at.v3rtumnus.planman.fitness.engine;

/**
 * Progress steps (phase 2b-1): the position of a dose on an exercise's ladder, so that progress can be counted in
 * steps. One step is one rep within the catalog range at a load; the next load (dumbbell step, band grip or level)
 * starts the range again; a hold steps by {@value #HOLD_STEP} s. A load step therefore counts as the reps it
 * moves on the ladder: 16 kg × 15 → 18 kg × 9 (range 8–15) is 2 steps up. The top is the heaviest load of the
 * equipment at the top of the range (bodyweight: the top of the range; the next variation is a new ladder).
 */
public final class Ladder {

    public static final int HOLD_STEP = 5;

    private Ladder() {
    }

    /** The position of a load and target on the exercise's ladder (0 = lightest load, bottom of the range). */
    public static int position(Catalog.Exercise e, Gear gear, Load load, Integer reps, Integer seconds) {
        if (e.timed()) {
            return seconds == null ? 0 : seconds / HOLD_STEP;
        }
        int min = e.repMin() == null ? 1 : e.repMin();
        int max = e.repMax() == null ? min : e.repMax();
        int width = max - min + 1;
        int r = Math.max(min, Math.min(max, reps == null ? min : reps)) - min;
        return loadIndex(gear, load) * width + r;
    }

    /** The top of the ladder with this equipment. */
    public static int top(Catalog.Exercise e, Gear gear) {
        if (e.timed()) {
            return (e.secondsMax() == null ? 0 : e.secondsMax()) / HOLD_STEP;
        }
        int min = e.repMin() == null ? 1 : e.repMin();
        int max = e.repMax() == null ? min : e.repMax();
        int width = max - min + 1;
        int loads = switch (e.loadModel()) {
            case DUMBBELL -> gear.dumbbellSteps().size();
            case BAND -> gear.bandLevels().size() * 3;
            default -> 1;
        };
        return (loads - 1) * width + width - 1;
    }

    private static int loadIndex(Gear gear, Load load) {
        if (load == null) {
            return 0;
        }
        if (load.isDumbbell()) {
            return gear.stepIndex(load.kg());
        }
        if (load.isBand()) {
            return gear.bandPosition(load) - 1;
        }
        return 0;
    }
}

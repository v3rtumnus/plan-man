package at.v3rtumnus.planman.fitness.engine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * A person's equipment for the engine: owned capabilities, active dumbbell steps (ascending) and active band levels
 * (by rank). Load steps never interpolate: 11.5 → 13.5, not 12.5 (§ 4.3).
 */
public record Gear(Set<String> capabilities, List<BigDecimal> dumbbellSteps, List<BandLevel> bandLevels,
                   List<String> gripLabels) {

    public static final List<String> DEFAULT_GRIPS = List.of("normal", "kurz", "sehr kurz");
    /** Roughly +10 % tension per grip step. */
    static final BigDecimal GRIP_STEP = new BigDecimal("0.1");

    public record Band(long id, String labelDe, String colourHex, BigDecimal nominalKg, int strands) {
    }

    public record BandLevel(long id, int rank, String labelDe, BigDecimal totalKg, List<Band> bands) {

        public BandLevel {
            bands = List.copyOf(bands);
        }
    }

    public Gear {
        capabilities = Set.copyOf(capabilities);
        dumbbellSteps = dumbbellSteps.stream().map(BigDecimal::stripTrailingZeros).distinct().sorted().toList();
        bandLevels = bandLevels.stream().sorted(Comparator.comparingInt(BandLevel::rank)).toList();
        gripLabels = gripLabels == null || gripLabels.size() != 3 ? DEFAULT_GRIPS : List.copyOf(gripLabels);
    }

    // --- dumbbells

    /** The closest step; of two equally close ones the lighter. */
    public BigDecimal nearestStep(BigDecimal kg) {
        BigDecimal best = dumbbellSteps.getFirst();
        for (BigDecimal step : dumbbellSteps) {
            if (step.subtract(kg).abs().compareTo(best.subtract(kg).abs()) < 0) {
                best = step;
            }
        }
        return best;
    }

    public int stepIndex(BigDecimal kg) {
        return dumbbellSteps.indexOf(nearestStep(kg));
    }

    public BigDecimal topStep() {
        return dumbbellSteps.getLast();
    }

    // --- bands

    public Optional<BandLevel> level(Long id) {
        return bandLevels.stream().filter(l -> id != null && l.id() == id).findFirst();
    }

    public BandLevel lowestLevel() {
        return bandLevels.getFirst();
    }

    public String gripText(int grip) {
        return "Griff " + gripLabels.get(grip - 1);
    }

    // --- any load

    public Optional<Load> up(Load load) {
        if (load.isDumbbell()) {
            return dumbbellSteps.stream().filter(s -> s.compareTo(load.kg()) > 0).findFirst().map(Load::dumbbell);
        }
        if (load.isBand()) {
            if (load.grip() < 3) {
                return Optional.of(Load.band(load.bandLevelId(), load.grip() + 1));
            }
            int i = levelIndex(load);
            return i + 1 < bandLevels.size() ? Optional.of(Load.band(bandLevels.get(i + 1).id(), 1)) : Optional.empty();
        }
        return Optional.empty();
    }

    public Optional<Load> down(Load load) {
        if (load.isDumbbell()) {
            return dumbbellSteps.reversed().stream().filter(s -> s.compareTo(load.kg()) < 0).findFirst()
                    .map(Load::dumbbell);
        }
        if (load.isBand()) {
            if (load.grip() > 1) {
                return Optional.of(Load.band(load.bandLevelId(), load.grip() - 1));
            }
            int i = levelIndex(load);
            return i > 0 ? Optional.of(Load.band(bandLevels.get(i - 1).id(), 3)) : Optional.empty();
        }
        return Optional.empty();
    }

    /** One step down if there is one, else the same load. */
    public Load downOrSame(Load load) {
        return down(load).orElse(load);
    }

    /** Is this the heaviest load the equipment allows? */
    public boolean atTop(Load load) {
        return (load.isDumbbell() || load.isBand()) && up(load).isEmpty();
    }

    /** The load in kg used for e1RM: per dumbbell, or band level total × grip factor; null for bodyweight. */
    public BigDecimal effectiveKg(Load load) {
        if (load.isDumbbell()) {
            return load.kg();
        }
        if (load.isBand()) {
            BigDecimal total = level(load.bandLevelId()).map(BandLevel::totalKg).orElse(BigDecimal.ZERO);
            return total.multiply(BigDecimal.ONE.add(GRIP_STEP.multiply(BigDecimal.valueOf(load.grip() - 1))))
                    .setScale(2, RoundingMode.HALF_UP);
        }
        return null;
    }

    /** Position of a band load in the progression order level × grip (1-based). */
    public int bandPosition(Load load) {
        return levelIndex(load) * 3 + load.grip();
    }

    /** A dumbbell load scaled by a variation factor, on the nearest real step. */
    public Load scaled(Load load, BigDecimal factor) {
        if (!load.isDumbbell() || factor == null) {
            return load;
        }
        return Load.dumbbell(nearestStep(load.kg().multiply(factor)));
    }

    public String loadText(Load load, int dumbbells) {
        if (load.isDumbbell()) {
            return (dumbbells == 2 ? "2 × " : "") + Format.kg(load.kg()) + " kg";
        }
        if (load.isBand()) {
            String level = level(load.bandLevelId()).map(BandLevel::labelDe).orElse("Band");
            return load.grip() > 1 ? level + " · " + gripText(load.grip()) : level;
        }
        return "Körpergewicht";
    }

    public List<Band> bands(Load load) {
        return load.isBand() ? level(load.bandLevelId()).map(BandLevel::bands).orElse(List.of()) : List.of();
    }

    private int levelIndex(Load load) {
        for (int i = 0; i < bandLevels.size(); i++) {
            if (bandLevels.get(i).id() == load.bandLevelId()) {
                return i;
            }
        }
        throw new IllegalArgumentException("Unknown band level " + load.bandLevelId());
    }
}

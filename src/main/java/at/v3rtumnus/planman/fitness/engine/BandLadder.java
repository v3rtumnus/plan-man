package at.v3rtumnus.planman.fitness.engine;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Band ladder generation (§ 4.3): each band is unused, single or doubled (folded in half, two strands), at
 * most two bands are held together; total = Σ strands × nominal kg. Sorted by total, a combination becomes a
 * new level only if it is ≥ 15 % above the previous level; of two closer ones the one with fewer strands wins.
 */
public final class BandLadder {

    /** Most bands held together. */
    static final int MAX_BANDS = 2;
    /** Minimum step between two levels. */
    static final BigDecimal MIN_STEP = new BigDecimal("1.15");
    /** Levels with more strands start inactive (impractical to hold). */
    static final int MAX_ACTIVE_STRANDS = 3;

    /** A band: {@code key} identifies it in the result (database id or sort number). */
    public record BandSpec(long key, String label, BigDecimal nominalKg) {
    }

    public record Member(long key, int strands) {
    }

    public record Level(List<Member> members, BigDecimal totalKg, int strands, String label) {

        /** Default for the "aktiv" switch: up to three strands. */
        public boolean activeByDefault() {
            return strands <= MAX_ACTIVE_STRANDS;
        }

        /** Same bands and strands, whatever the order: used to keep a level's settings across regenerations. */
        public String signature() {
            return signature(members);
        }

        public static String signature(List<Member> members) {
            return members.stream().sorted(Comparator.comparingLong(Member::key))
                    .map(m -> m.key() + "x" + m.strands()).collect(Collectors.joining("+"));
        }
    }

    private BandLadder() {
    }

    public static List<Level> generate(List<BandSpec> bands) {
        int n = bands.size();
        int combinations = (int) Math.pow(3, n);
        List<Level> all = new ArrayList<>();
        for (int m = 1; m < combinations; m++) {
            int[] use = new int[n];
            int x = m;
            int used = 0;
            for (int i = 0; i < n; i++) {
                use[i] = x % 3;
                x /= 3;
                if (use[i] > 0) {
                    used++;
                }
            }
            if (used > MAX_BANDS) {
                continue;
            }
            all.add(level(bands, use));
        }
        // stable sort: ties keep generation order, like the prototype
        all.sort(Comparator.comparing(Level::totalKg).thenComparingInt(Level::strands));
        List<Level> keep = new ArrayList<>();
        for (Level c : all) {
            Level prev = keep.isEmpty() ? null : keep.getLast();
            if (prev == null || c.totalKg().compareTo(prev.totalKg().multiply(MIN_STEP)) >= 0) {
                keep.add(c);
            } else if (c.strands() < prev.strands()) {
                keep.set(keep.size() - 1, c);
            }
        }
        return keep;
    }

    private static Level level(List<BandSpec> bands, int[] use) {
        List<Member> members = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        int strands = 0;
        for (int i = 0; i < use.length; i++) {
            if (use[i] == 0) {
                continue;
            }
            BandSpec band = bands.get(i);
            members.add(new Member(band.key(), use[i]));
            labels.add((use[i] == 2 ? "2× " : "") + band.label());
            total = total.add(band.nominalKg().multiply(BigDecimal.valueOf(use[i])));
            strands += use[i];
        }
        return new Level(List.copyOf(members), total, strands, String.join(" + ", labels));
    }
}

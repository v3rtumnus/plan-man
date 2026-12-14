package at.v3rtumnus.planman.fitness.engine;

import at.v3rtumnus.planman.fitness.engine.BandLadder.BandSpec;
import at.v3rtumnus.planman.fitness.engine.BandLadder.Level;
import at.v3rtumnus.planman.fitness.engine.BandLadder.Member;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BandLadderTest {

    private static final List<BandSpec> THERABAND = List.of(
            new BandSpec(1, "Grün", new BigDecimal("2.3")),
            new BandSpec(2, "Blau", new BigDecimal("3.2")),
            new BandSpec(3, "Schwarz", new BigDecimal("4.4")));

    /** T8: bands 2.3 / 3.2 / 4.4, doubling allowed, at most two bands. */
    @Test
    void t8PlaceholderLadder() {
        List<Level> ladder = BandLadder.generate(THERABAND);

        assertThat(ladder).extracting(l -> l.totalKg().stripTrailingZeros().toPlainString())
                .containsExactly("2.3", "3.2", "4.4", "5.5", "6.4", "7.6", "8.8", "10.8", "13.4");
        assertThat(ladder).extracting(Level::label).containsExactly("Grün", "Blau", "Schwarz", "Grün + Blau",
                "2× Blau", "Blau + Schwarz", "2× Schwarz", "2× Blau + Schwarz", "2× Grün + 2× Schwarz");
        for (int i = 1; i < ladder.size(); i++) {
            assertThat(ladder.get(i).totalKg()).isGreaterThanOrEqualTo(
                    ladder.get(i - 1).totalKg().multiply(BandLadder.MIN_STEP));
        }
        assertThat(ladder.getLast().activeByDefault()).isFalse();
        assertThat(ladder.get(7).activeByDefault()).isTrue();
    }

    @Test
    void closerCombinationWithFewerStrandsWins() {
        // 2 × 2.0 = 4.0 (2 strands) and 4.1 single: 4.1 is within 15 % of 4.0 but has fewer strands
        List<Level> ladder = BandLadder.generate(List.of(
                new BandSpec(1, "A", new BigDecimal("2.0")), new BandSpec(2, "B", new BigDecimal("4.1"))));

        assertThat(ladder).extracting(Level::label).startsWith("A", "B");
        assertThat(ladder).extracting(Level::label).doesNotContain("2× A");
    }

    @Test
    void signatureIgnoresOrder() {
        assertThat(Level.signature(List.of(new Member(3, 1), new Member(2, 2))))
                .isEqualTo(Level.signature(List.of(new Member(2, 2), new Member(3, 1))))
                .isEqualTo("2x2+3x1");
    }

    @Test
    void noBandsNoLevels() {
        assertThat(BandLadder.generate(List.of())).isEmpty();
    }
}

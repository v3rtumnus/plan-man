package at.v3rtumnus.planman.fitness.norms;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Period;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Places a test result in its sex and age group (D21). Push-ups: CSEP-PATH rating (men: standard push-ups; the
 * women's table is for knee push-ups, so women get no push-up rating). Sit-to-stand: percentile, linear between the
 * published percentiles.
 */
@Service
@RequiredArgsConstructor
public class NormService {

    static final Map<String, String> CATEGORIES = Map.of("EXCELLENT", "Ausgezeichnet", "VERY_GOOD", "Sehr gut",
            "GOOD", "Gut", "FAIR", "Mittel", "NEEDS_IMPROVEMENT", "Ausbaufähig");

    private final FitnessNormRepository repository;

    /** {@code groupDe} e.g. "Männer 40–44", {@code ratingDe} e.g. "Gut" or "ca. 50. Perzentil". */
    public record Result(NormTest test, int value, String groupDe, String ratingDe, String sourceDe) {

        public String textDe() {
            return test.labelDe() + ": " + value + " · " + ratingDe + " (" + groupDe + ", " + sourceDe + ")";
        }
    }

    @Transactional(readOnly = true)
    public Optional<Result> compare(NormTest test, Sex sex, LocalDate birthDate, LocalDate testedOn, int value) {
        if (sex == null || birthDate == null || testedOn == null || test == NormTest.PUSH_UPS && sex == Sex.FEMALE) {
            return Optional.empty();
        }
        int age = Period.between(birthDate, testedOn).getYears();
        List<FitnessNorm> rows = repository.findByTestAndSexAndAgeFromLessThanEqualAndAgeToGreaterThanEqual(test, sex,
                age, age);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        String group = sex.groupDe() + " " + rows.getFirst().getAgeFrom() + "–" + rows.getFirst().getAgeTo();
        String rating = test == NormTest.PUSH_UPS ? category(rows, value) : percentile(rows, value);
        return Optional.of(new Result(test, value, group, rating, test.sourceDe()));
    }

    static String category(List<FitnessNorm> rows, int value) {
        return rows.stream().filter(r -> value >= r.getMinValue())
                .max(Comparator.comparingInt(FitnessNorm::getMinValue))
                .map(r -> CATEGORIES.getOrDefault(r.getCategory(), r.getCategory())).orElse("–");
    }

    static String percentile(List<FitnessNorm> rows, int value) {
        List<FitnessNorm> sorted = rows.stream().sorted(Comparator.comparing(FitnessNorm::getPercentile)).toList();
        FitnessNorm lowest = sorted.getFirst();
        FitnessNorm highest = sorted.getLast();
        if (value < lowest.getMinValue()) {
            return "unter " + format(lowest.getPercentile()) + ". Perzentil";
        }
        if (value > highest.getMinValue()) {
            return "über " + format(highest.getPercentile()) + ". Perzentil";
        }
        for (int i = sorted.size() - 1; i > 0; i--) {
            FitnessNorm upper = sorted.get(i);
            FitnessNorm lower = sorted.get(i - 1);
            if (value >= lower.getMinValue() && value <= upper.getMinValue()) {
                double p = upper.getMinValue() == lower.getMinValue() ? upper.getPercentile().doubleValue()
                        : lower.getPercentile().doubleValue() + (value - lower.getMinValue())
                        * (upper.getPercentile().doubleValue() - lower.getPercentile().doubleValue())
                        / (upper.getMinValue() - lower.getMinValue());
                return "ca. " + Math.round(p) + ". Perzentil";
            }
        }
        return "–";
    }

    private static String format(BigDecimal percentile) {
        BigDecimal p = percentile.stripTrailingZeros();
        return (p.scale() <= 0 ? p.setScale(0, RoundingMode.UNNECESSARY) : p).toPlainString().replace('.', ',');
    }
}

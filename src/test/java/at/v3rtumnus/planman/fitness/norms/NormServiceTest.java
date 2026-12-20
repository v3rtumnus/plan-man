package at.v3rtumnus.planman.fitness.norms;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class NormServiceTest {

    private static final LocalDate BORN = LocalDate.of(1983, 5, 1);
    private static final LocalDate TESTED = LocalDate.of(2027, 1, 10);   // 43 years

    private final FitnessNormRepository repository = mock(FitnessNormRepository.class);
    private final NormService service = new NormService(repository);

    @Test
    @DisplayName("Push-ups: the highest category the result reaches, in the 10-year group")
    void pushUpCategory() {
        when(repository.findByTestAndSexAndAgeFromLessThanEqualAndAgeToGreaterThanEqual(NormTest.PUSH_UPS, Sex.MALE,
                43, 43)).thenReturn(pushUps());
        assertThat(service.compare(NormTest.PUSH_UPS, Sex.MALE, BORN, TESTED, 16)).hasValueSatisfying(r -> {
            assertThat(r.ratingDe()).isEqualTo("Gut");
            assertThat(r.groupDe()).isEqualTo("Männer 40–49");
            assertThat(r.textDe()).isEqualTo("Liegestütze am Stück: 16 · Gut (Männer 40–49, CSEP Kanada)");
        });
        assertThat(service.compare(NormTest.PUSH_UPS, Sex.MALE, BORN, TESTED, 25).orElseThrow().ratingDe())
                .isEqualTo("Ausgezeichnet");
        assertThat(service.compare(NormTest.PUSH_UPS, Sex.MALE, BORN, TESTED, 9).orElseThrow().ratingDe())
                .isEqualTo("Ausbaufähig");
    }

    @Test
    @DisplayName("Sit-to-stand: percentile linear between the published ones, open below 2.5 and above 97.5")
    void sitToStandPercentile() {
        when(repository.findByTestAndSexAndAgeFromLessThanEqualAndAgeToGreaterThanEqual(NormTest.SIT_TO_STAND,
                Sex.MALE, 43, 43)).thenReturn(sitToStand());
        assertThat(service.compare(NormTest.SIT_TO_STAND, Sex.MALE, BORN, TESTED, 45).orElseThrow().textDe())
                .isEqualTo("Aufstehen in 1 Minute: 45 · ca. 50. Perzentil (Männer 40–44, Schweiz, Strassmann 2013)");
        assertThat(rating(41)).isEqualTo("ca. 38. Perzentil");     // 25 + 4/8 × 25 = 37.5
        assertThat(rating(53)).isEqualTo("ca. 75. Perzentil");
        assertThat(rating(24)).isEqualTo("unter 2,5. Perzentil");
        assertThat(rating(70)).isEqualTo("über 97,5. Perzentil");
    }

    @Test
    @DisplayName("No comparison without birth date or sex, outside the age groups, or for women's push-ups")
    void noComparison() {
        when(repository.findByTestAndSexAndAgeFromLessThanEqualAndAgeToGreaterThanEqual(any(), any(), anyInt(),
                anyInt())).thenReturn(List.of());
        assertThat(service.compare(NormTest.PUSH_UPS, null, BORN, TESTED, 20)).isEmpty();
        assertThat(service.compare(NormTest.PUSH_UPS, Sex.MALE, null, TESTED, 20)).isEmpty();
        assertThat(service.compare(NormTest.PUSH_UPS, Sex.FEMALE, BORN, TESTED, 20)).isEmpty();
        assertThat(service.compare(NormTest.SIT_TO_STAND, Sex.MALE, LocalDate.of(1940, 1, 1), TESTED, 20)).isEmpty();
    }

    private String rating(int value) {
        return service.compare(NormTest.SIT_TO_STAND, Sex.MALE, BORN, TESTED, value).orElseThrow().ratingDe();
    }

    private static List<FitnessNorm> pushUps() {
        return List.of(push("EXCELLENT", 25), push("VERY_GOOD", 17), push("GOOD", 13), push("FAIR", 10),
                push("NEEDS_IMPROVEMENT", 0));
    }

    private static FitnessNorm push(String category, int min) {
        FitnessNorm n = norm(NormTest.PUSH_UPS, 40, 49, min);
        n.setCategory(category);
        return n;
    }

    private static List<FitnessNorm> sitToStand() {
        return List.of(sts("97.5", 69), sts("2.5", 25), sts("50", 45), sts("25", 37), sts("75", 53));
    }

    private static FitnessNorm sts(String percentile, int min) {
        FitnessNorm n = norm(NormTest.SIT_TO_STAND, 40, 44, min);
        n.setPercentile(new BigDecimal(percentile));
        return n;
    }

    private static FitnessNorm norm(NormTest test, int from, int to, int min) {
        FitnessNorm n = new FitnessNorm();
        n.setTest(test);
        n.setSex(Sex.MALE);
        n.setAgeFrom(from);
        n.setAgeTo(to);
        n.setMinValue(min);
        return n;
    }
}

package at.v3rtumnus.planman.fitness.catalog.figure;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Golden files: {@code src/test/resources/fitness/figures/<slug>/0.svg|1.svg} are the output of the
 * prototype renderer {@code doc/fitness/prototypes/tools/figures.mjs} with its band colours.
 */
class FigureRendererTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** The prototype's colours: 1 = green, 2 = blue, 3 = black. */
    private static final List<String> PROTOTYPE_BANDS = List.of("#2f9a4f", "#3567d6", "#222");

    static Stream<String> figures() throws IOException {
        Resource[] files = new PathMatchingResourcePatternResolver().getResources("classpath:fitness-seed/figures/*.json");
        assertThat(files).hasSize(21);
        return Arrays.stream(files).map(r -> r.getFilename().replace(".json", "")).sorted();
    }

    @ParameterizedTest
    @MethodSource("figures")
    void matchesThePrototype(String slug) throws IOException {
        List<String> images = FigureRenderer.renderAll(figure(slug), n -> PROTOTYPE_BANDS.get(n - 1));

        assertThat(images).hasSize(2);
        assertThat(images.get(0)).isEqualTo(golden(slug, 0));
        assertThat(images.get(1)).isEqualTo(golden(slug, 1));
    }

    @Test
    void bandColourComesFromTheResolver() throws IOException {
        String svg = FigureRenderer.renderAll(figure("band-row-seated"), n -> n == 2 ? "#123456" : "#000000").get(0);

        assertThat(svg).contains("stroke=\"#123456\"").doesNotContain("#3567d6");
    }

    @Test
    void unknownJointFails() {
        JsonNode figure = JSON.readTree("""
                {"props":[{"t":"db","at":"nose"}],"poses":[{"pelvis":[150,102],
                 "leg":{"thigh":-90,"shin":-90},"arm":{"upper":-90,"fore":-90}}]}""");

        assertThatThrownBy(() -> FigureRenderer.renderAll(figure, n -> "#000"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("nose");
    }

    @Test
    void stepAndUnknownPropsAndSharedLimbs() {
        JsonNode figure = JSON.readTree("""
                {"props":[{"t":"step","x":10,"w":40,"top":160},{"t":"kettlebell"},
                          {"t":"db","at":[["handN"],1,2],"deg":90,"mode":"side"}],
                 "poses":[{"pelvis":[150,102],"leg":{"thigh":-90,"shin":-90},"arm":{"upper":-90,"fore":-90}}]}""");

        String svg = FigureRenderer.renderAll(figure, n -> "#000").get(0);

        assertThat(svg).contains("<rect x=\"10\" y=\"160\" width=\"40\" height=\"26\" fill=\"#c8b08a\"/>")
                .contains("transform=\"rotate(-90 ");
    }

    @Test
    void chairWithBackrestOnEitherSide() {
        JsonNode figure = JSON.readTree("""
                {"props":[{"t":"chair","x":10,"w":40,"top":146,"back":"left"},{"t":"chair","x":100,"w":40,"top":146}],
                 "poses":[{"pelvis":[150,102],"leg":{"thigh":-90,"shin":-90},"arm":{"upper":-90,"fore":-90}}]}""");

        String svg = FigureRenderer.renderAll(figure, n -> "#000").get(0);

        assertThat(svg).contains("<rect x=\"10\" y=\"106\" width=\"5\" height=\"40\" rx=\"2\" fill=\"#c8b08a\"/>")
                .contains("<rect x=\"100\" y=\"146\" width=\"40\" height=\"6\"")
                .doesNotContain("x=\"100\" y=\"106\"");
    }

    @Test
    void numbersAreFormattedLikeJavaScript() {
        assertThat(FigureRenderer.f1(-0.04)).isEqualTo("0");
        assertThat(FigureRenderer.f1(12.25)).isEqualTo("12.3");
        assertThat(FigureRenderer.f1(150.0)).isEqualTo("150");
        assertThat(FigureRenderer.num(3.2)).isEqualTo("3.2");
    }

    private static JsonNode figure(String slug) throws IOException {
        try (InputStream in = FigureRendererTest.class.getResourceAsStream("/fitness-seed/figures/" + slug + ".json")) {
            return JSON.readTree(in);
        }
    }

    private static String golden(String slug, int n) throws IOException {
        try (InputStream in = FigureRendererTest.class.getResourceAsStream("/fitness/figures/" + slug + "/" + n + ".svg")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}

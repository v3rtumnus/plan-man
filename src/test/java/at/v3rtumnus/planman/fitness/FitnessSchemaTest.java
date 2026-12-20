package at.v3rtumnus.planman.fitness;

import at.v3rtumnus.planman.fitness.catalog.entity.Exercise;
import at.v3rtumnus.planman.fitness.catalog.repo.ExerciseRepository;
import at.v3rtumnus.planman.fitness.catalog.repo.VariationRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the fitness entities to changelogs 1_43, 1_46, 1_48, 1_49, 1_55, 1_56 and 1_57 (memory: H2 with Hibernate's own schema hides column-name
 * mismatches such as modelB → "modelb"). Hibernate runs with {@code update} on top of Liquibase's tables, so
 * an entity column the changelog lacks shows up as an extra column here. Also checks the catalog seed.
 */
@FitnessJpaTest
class FitnessSchemaTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    /**
     * Catalog (1a), planning and logging (1c), devices (1c), 3D figures (1d), plan versions and booking (D20),
     * population comparison (D21), stall range (phase 2a).
     */
    private static final List<String> CHANGELOGS = List.of("db.changelog_1_43.xml", "db.changelog_1_46.xml",
            "db.changelog_1_48.xml", "db.changelog_1_49.xml", "db.changelog_1_55.xml", "db.changelog_1_56.xml",
            "db.changelog_1_57.xml");

    @MockitoBean
    private CacheManager cacheManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ExerciseRepository exerciseRepository;

    @Autowired
    private VariationRepository variationRepository;

    @Test
    void entityColumnsMatchTheChangelog() throws Exception {
        Map<String, Set<String>> changelog = changelogColumns();
        assertThat(changelog).hasSize(32);
        changelog.forEach((table, expected) -> {
            Set<String> actual = jdbc.queryForList(
                            "SELECT COLUMN_NAME FROM INFORMATION_SCHEMA.COLUMNS WHERE LOWER(TABLE_NAME) = ?",
                            String.class, table).stream().map(c -> c.toLowerCase(Locale.ROOT))
                    .collect(Collectors.toCollection(TreeSet::new));
            assertThat(actual).as(table).isEqualTo(expected);
        });
    }

    @Test
    void seedCatalog() {
        List<Exercise> all = exerciseRepository.findAllByOrderById();
        assertThat(all).hasSize(63);
        assertThat(all.stream().filter(e -> e.getPattern().name().equals("WARMUP"))).hasSize(3);
        assertThat(all.stream().filter(e -> e.getPattern().name().equals("PLYO"))).hasSize(7);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM fitness_track", Integer.class)).isEqualTo(18);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM fitness_capability", Integer.class)).isEqualTo(9);
        // D13: 3 locked with the ordered equipment (2 need a pull-up bar, 1 a door anchor)
        Set<String> owned = Set.of("DUMBBELL", "BAND", "FLOOR", "CHAIR", "SOFA_EDGE", "STAIR_STEP");
        assertThat(all.stream().filter(e -> !owned.containsAll(e.getRequirements())).map(Exercise::getSlug))
                .containsExactlyInAnyOrder("chin-up", "pull-up", "pallof-press");
        assertThat(variationRepository.findAllByOrderById()).hasSize(81);
    }

    @Test
    @DisplayName("1_56: norm tables as published (CSEP-PATH push-ups, Strassmann 2013 sit-to-stand)")
    void normTables() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM fitness_norm WHERE test = 'PUSH_UPS'", Integer.class))
                .isEqualTo(60);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM fitness_norm WHERE test = 'SIT_TO_STAND'", Integer.class))
                .isEqualTo(120);
        assertThat(jdbc.queryForList("SELECT min_value FROM fitness_norm WHERE test = 'PUSH_UPS' AND sex = 'MALE' "
                + "AND age_from = 40 ORDER BY min_value DESC", Integer.class)).containsExactly(25, 17, 13, 10, 0);
        assertThat(jdbc.queryForList("SELECT min_value FROM fitness_norm WHERE test = 'SIT_TO_STAND' AND sex = 'MALE' "
                + "AND age_from = 40 ORDER BY percentile", Integer.class)).containsExactly(25, 37, 45, 53, 69);
        assertThat(jdbc.queryForList("SELECT min_value FROM fitness_norm WHERE test = 'SIT_TO_STAND' AND sex = 'FEMALE' "
                + "AND age_from = 75 ORDER BY percentile", Integer.class)).containsExactly(13, 22, 27, 30, 43);
        Exercise sitToStand = exerciseRepository.findAllByOrderById().stream()
                .filter(e -> e.getSlug().equals("sit-to-stand")).findFirst().orElseThrow();
        assertThat(sitToStand.getRequirements()).containsExactly("CHAIR");
        assertThat(sitToStand.getTrack()).isNull();
    }

    @Test
    @DisplayName("1_51: seven exercises on the chair, sliding leg curls before the switched-off Nordic curls")
    void chairAndSlidingLegCurl() {
        Map<String, Exercise> bySlug = new HashMap<>();
        exerciseRepository.findAllByOrderById().forEach(e -> bySlug.put(e.getSlug(), e));
        for (String slug : List.of("bulgarian-split-squat", "single-leg-box-squat", "incline-push-up",
                "pike-push-up-elevated", "copenhagen-plank-short", "copenhagen-plank", "copenhagen-adduction")) {
            assertThat(bySlug.get(slug).getRequirements()).as(slug).contains("CHAIR").doesNotContain("SOFA_EDGE");
        }
        assertThat(bySlug.get("hip-thrust-sofa").getRequirements()).contains("SOFA_EDGE");
        assertThat(bySlug.get("single-leg-box-squat").getNameDe()).isEqualTo("Einbeinige Kniebeuge zum Stuhl");
        assertThat(List.of("sliding-leg-curl-eccentric", "sliding-leg-curl", "sliding-leg-curl-single", "nordic-curl-partial",
                "nordic-curl", "nordic-curl-full")).extracting(s -> bySlug.get(s).getTrackRank())
                .containsExactly(1, 2, 3, 4, 5, 6);
        assertThat(List.of("nordic-curl-partial", "nordic-curl", "nordic-curl-full"))
                .allMatch(s -> !bySlug.get(s).isActive());
        assertThat(bySlug.get("sliding-leg-curl-eccentric").isActive()).isTrue();
        assertThat(jdbc.queryForList("SELECT DISTINCT movement FROM fitness_track WHERE code IN ('NORDIC', 'ADDUCTOR')",
                String.class)).containsExactly("Verletzungsschutz");
    }

    @Test
    void seedRulesAndCuesAreValid() {
        List<Exercise> all = exerciseRepository.findAllByOrderById();
        Set<String> slugs = all.stream().map(Exercise::getSlug).collect(Collectors.toSet());
        for (Exercise e : all) {
            List<?> cues = JSON.readValue(e.getCuesDe(), List.class);
            assertThat(cues).as(e.getSlug()).hasSizeBetween(2, 3);
            assertThat(e.timed() ? e.getSecondsMin() : e.getRepMin()).as(e.getSlug()).isNotNull();
            assertThat(e.getBandHold() != null).as(e.getSlug()).isEqualTo(e.getLoadModel().name().equals("BAND"));
            if (e.getUnlockRuleJson() != null) {
                JsonNode rule = JSON.readTree(e.getUnlockRuleJson());
                if (rule.has("from") && !rule.get("from").asString().equals("push-up-test")) {
                    assertThat(slugs).as(e.getSlug()).contains(rule.get("from").asString());
                }
            }
            if (e.getTrack() != null) {
                assertThat(e.getTrackRank()).as(e.getSlug()).isNotNull();
            }
            String figure = "fitness-seed/animations/" + e.getSlug();
            assertThat(new ClassPathResource(figure + "-start.jpg").exists()).as(e.getSlug() + ": 3D figure").isTrue();
            // a hold is one still; everything else moves
            assertThat(new ClassPathResource(figure + ".webm").exists()).as(e.getSlug() + ": animation")
                    .isEqualTo(new ClassPathResource(figure + "-end.jpg").exists());
        }
    }

    /** Table → columns after every createTable, addColumn and dropColumn in the fitness changelogs. */
    private static Map<String, Set<String>> changelogColumns() throws Exception {
        Map<String, Set<String>> tables = new LinkedHashMap<>();
        for (String changelog : CHANGELOGS) {
            try (InputStream in = new ClassPathResource("db/changelog/" + changelog).getInputStream()) {
                NodeList changes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in)
                        .getElementsByTagName("*");
                for (int i = 0; i < changes.getLength(); i++) {
                    Element change = (Element) changes.item(i);
                    String table = change.getAttribute("tableName");
                    if (!table.startsWith("fitness_")) {
                        continue;
                    }
                    switch (change.getTagName()) {
                        case "createTable", "addColumn" -> {
                            NodeList columns = change.getElementsByTagName("column");
                            Set<String> names = tables.computeIfAbsent(table, t -> new TreeSet<>());
                            for (int c = 0; c < columns.getLength(); c++) {
                                names.add(((Element) columns.item(c)).getAttribute("name"));
                            }
                        }
                        case "dropColumn" -> tables.get(table).remove(change.getAttribute("columnName"));
                        default -> {
                        }
                    }
                }
            }
        }
        return tables;
    }
}

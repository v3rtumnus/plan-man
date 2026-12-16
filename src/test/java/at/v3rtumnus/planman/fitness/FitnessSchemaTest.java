package at.v3rtumnus.planman.fitness;

import at.v3rtumnus.planman.fitness.catalog.MediaSeeder;
import at.v3rtumnus.planman.fitness.catalog.entity.Exercise;
import at.v3rtumnus.planman.fitness.catalog.repo.ExerciseRepository;
import at.v3rtumnus.planman.fitness.catalog.repo.VariationRepository;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the fitness entities to changelogs 1_43, 1_46 and 1_48 (memory: H2 with Hibernate's own schema hides column-name
 * mismatches such as modelB → "modelb"). Hibernate runs with {@code update} on top of Liquibase's tables, so
 * an entity column the changelog lacks shows up as an extra column here. Also checks the catalog seed.
 */
@FitnessJpaTest
class FitnessSchemaTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** Catalog (1a), planning and logging (1c), devices (1c). */
    private static final List<String> CHANGELOGS = List.of("db.changelog_1_43.xml", "db.changelog_1_46.xml",
            "db.changelog_1_48.xml");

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
        assertThat(changelog).hasSize(30);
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
        assertThat(all).hasSize(45);
        assertThat(all.stream().filter(e -> e.getPattern().name().equals("WARMUP"))).hasSize(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM fitness_track", Integer.class)).isEqualTo(16);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM fitness_capability", Integer.class)).isEqualTo(9);
        // D13: 3 locked with the ordered equipment (2 need a pull-up bar, 1 a door anchor)
        Set<String> owned = Set.of("DUMBBELL", "BAND", "FLOOR", "CHAIR", "SOFA_EDGE", "STAIR_STEP");
        assertThat(all.stream().filter(e -> !owned.containsAll(e.getRequirements())).map(Exercise::getSlug))
                .containsExactlyInAnyOrder("chin-up", "pull-up", "pallof-press");
        assertThat(variationRepository.findAllByOrderById()).hasSize(64);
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
            boolean photo = MediaSeeder.photoMapping().containsKey(e.getSlug());
            boolean figure = new ClassPathResource("fitness-seed/figures/" + e.getSlug() + ".json").exists();
            assertThat(photo ^ figure).as(e.getSlug() + ": exactly one image source").isTrue();
        }
    }

    /** Table → columns of every createTable in the fitness changelogs. */
    private static Map<String, Set<String>> changelogColumns() throws Exception {
        Map<String, Set<String>> tables = new LinkedHashMap<>();
        for (String changelog : CHANGELOGS) {
            try (InputStream in = new ClassPathResource("db/changelog/" + changelog).getInputStream()) {
                NodeList creates = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in)
                        .getElementsByTagName("createTable");
                for (int i = 0; i < creates.getLength(); i++) {
                    Element table = (Element) creates.item(i);
                    NodeList columns = table.getElementsByTagName("column");
                    Set<String> names = new TreeSet<>();
                    for (int c = 0; c < columns.getLength(); c++) {
                        names.add(((Element) columns.item(c)).getAttribute("name"));
                    }
                    tables.put(table.getAttribute("tableName"), names);
                }
            }
        }
        return tables;
    }
}

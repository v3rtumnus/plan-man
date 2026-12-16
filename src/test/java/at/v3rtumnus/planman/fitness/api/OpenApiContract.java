package at.v3rtumnus.planman.fitness.api;

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.dialect.OpenApi31;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The contract: {@code static/fitness/openapi.yaml}. Validates bodies against its schemas (JSON Schema 2020-12 with
 * the OpenAPI 3.1 vocabulary), so the yaml the app generates its types from and what plan-man sends cannot drift.
 */
final class OpenApiContract {

    static final String FILE = "static/fitness/openapi.yaml";
    private static final SchemaRegistry REGISTRY = SchemaRegistry.withDialect(OpenApi31.getInstance());
    static final JsonNode SPEC = read();

    private OpenApiContract() {
    }

    private static JsonNode read() {
        try (InputStream in = new ClassPathResource(FILE).getInputStream()) {
            return YAMLMapper.builder().build().readTree(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A component schema, e.g. {@code Session}. */
    static void assertSchema(String component, String json) {
        assertValid("/components/schemas/" + component, json);
    }

    /** The response schema of an operation, e.g. {@code /api/fitness/sessions/upcoming}, get, 200. */
    static void assertResponse(String path, String method, int status, String json) {
        assertValid(responsePointer(path, method, status), json);
    }

    /** The request body schema of an operation. */
    static void assertRequest(String path, String method, String json) {
        assertValid("/paths/" + escape(path) + "/" + method + "/requestBody/content/application~1json/schema", json);
    }

    static String responsePointer(String path, String method, int status) {
        String base = "/paths/" + escape(path) + "/" + method + "/responses/" + status;
        JsonNode response = SPEC.at(base);
        assertThat(response.isMissingNode()).as("documented: " + method + " " + path + " " + status).isFalse();
        if (response.has("$ref")) {
            base = response.get("$ref").asString().substring(1);
            response = SPEC.at(base);
        }
        String type = response.get("content").propertyNames().iterator().next();
        return base + "/content/" + escape(type) + "/schema";
    }

    static void assertValid(String pointer, String json) {
        Schema schema = REGISTRY.getSchema(SchemaLocation.of("classpath:" + FILE + "#" + pointer));
        List<Error> errors = schema.validate(json, InputFormat.JSON);
        List<String> messages = new ArrayList<>();
        errors.forEach(e -> messages.add(e.getInstanceLocation() + ": " + e.getMessage()));
        assertThat(messages).as(pointer + " ← " + json).isEmpty();
    }

    /** JSON pointer escaping: {@code /} → {@code ~1}. */
    static String escape(String token) {
        return token.replace("~", "~0").replace("/", "~1");
    }
}

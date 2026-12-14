package org.infosmid.event.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.io.UnsupportedEncodingException;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SpanProcessor;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.infosmid.event.TestcontainersConfiguration;
import org.infosmid.event.model.EventRegistry;
import org.infosmid.event.usecase.UseCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * UC-001 Load Event Registry, through the API: the list of the event types and its
 * observability records. The tests of the start without the API are in the module
 * {@code core}.
 */
@SpringBootTest(properties = { "event.registry.resource=classpath:uc001/event-types.json",
        "management.tracing.sampling.probability=1.0" })
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, UC001LoadEventRegistryApiIT.Records.class })
class UC001LoadEventRegistryApiIT {

    private static final Set<String> KEYS = Set.of("name", "version", "topic", "owner",
            "retention", "maxAge", "maxRetry", "ackTimeout");

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private EventRegistry registry;

    @Autowired
    private Recorder recorder;

    @Autowired
    private InMemorySpanExporter spans;

    // ----- Main success scenario and success postconditions -----

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-001", "BR-004", "BR-013", "BR-024" })
    void lists_each_event_type_with_its_values_in_force_and_the_short_topic() {
        var result = mvc.get().uri("/api/event-types").exchange();

        assertThat(result).hasStatus(200);
        assertThat(result).bodyJson().extractingPath("$").asArray().hasSize(3);
        // The keys of each element are exactly these. No schema, and no null value.
        for (var i = 0; i < 3; i++) {
            assertThat(result).bodyJson().extractingPath("$[" + i + "]").asMap()
                    .containsOnlyKeys(KEYS);
        }
        assertThat(result).bodyJson().extractingPath("$[0].name").isEqualTo("shop.order.created");
        assertThat(result).bodyJson().extractingPath("$[0].version").isEqualTo(1);
        // The topic is the short name, without a tenant and a namespace.
        assertThat(result).bodyJson().extractingPath("$[0].topic").isEqualTo("uc001-orders");
        assertThat(result).bodyJson().extractingPath("$[0].owner").isEqualTo("shop");
        assertThat(result).bodyJson().extractingPath("$[1].name")
                .isEqualTo("shop.order.cancelled");
        assertThat(result).bodyJson().extractingPath("$[1].topic").isEqualTo("uc001-orders");
        assertThat(result).bodyJson().extractingPath("$[2].name").isEqualTo("uc001-heartbeat");
        assertThat(result).bodyJson().extractingPath("$[2].topic")
                .isEqualTo("uc001-heartbeat");
        assertThat(result).bodyJson().extractingPath("$[2].owner").isEqualTo("ops");
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-002", "BR-012", "BR-023", "BR-024" })
    void gives_the_overrides_and_the_global_values_as_iso_8601_durations() {
        var list = json(mvc.get().uri("/api/event-types").exchange().getResponse());

        // shop.order.created: retention override only. Other values are global.
        assertThat(duration(list.get(0), "retention")).isEqualTo(Duration.ofDays(7));
        assertThat(duration(list.get(0), "maxAge")).isEqualTo(Duration.ofDays(30));
        assertThat(list.get(0).get("maxRetry").asInt()).isEqualTo(3);
        assertThat(duration(list.get(0), "ackTimeout")).isEqualTo(Duration.ofSeconds(30));
        // shop.order.cancelled: every override.
        assertThat(duration(list.get(1), "retention")).isEqualTo(Duration.ofDays(14));
        assertThat(duration(list.get(1), "maxAge")).isEqualTo(Duration.ofDays(1));
        assertThat(list.get(1).get("maxRetry").asInt()).isEqualTo(5);
        assertThat(duration(list.get(1), "ackTimeout")).isEqualTo(Duration.ofSeconds(10));
        // uc001-heartbeat: global values only.
        assertThat(duration(list.get(2), "retention")).isEqualTo(Duration.ofDays(30));
        assertThat(list.get(2).get("maxRetry").asInt()).isEqualTo(3);
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-024" })
    void never_gives_the_schema_in_the_list_also_with_schema_true() {
        for (var uri : List.of("/api/event-types", "/api/event-types?schema=true",
                "/api/event-types?versions=all&schema=true")) {
            var list = json(mvc.get().uri(uri).exchange().getResponse());
            assertThat(list).hasSize(3);
            list.forEach(e -> assertThat(e.has("schema")).as(uri).isFalse());
        }
    }

    // ----- A7: Event Owner Asks for All Versions -----

    @Test
    @UseCase(id = "UC-001", scenario = "A7: Event Owner Asks for All Versions",
            businessRules = { "BR-024" })
    void lists_each_version_of_each_event_type_with_versions_all() {
        var result = mvc.get().uri("/api/event-types?versions=all").exchange();

        assertThat(result).hasStatus(200);
        // The resource gives one version of each event type, so the version is 1.
        assertThat(result).bodyJson().extractingPath("$").asArray().hasSize(3);
        assertThat(result).bodyJson().extractingPath("$[0].version").isEqualTo(1);
        assertThat(result).bodyJson().extractingPath("$[0]").asMap().containsOnlyKeys(KEYS);
    }

    // ----- A8: Event Owner Asks for One Event Type -----

    @Test
    @UseCase(id = "UC-001", scenario = "A8: Event Owner Asks for One Event Type",
            businessRules = { "BR-024" })
    void gives_the_latest_version_of_one_event_type_without_the_schema() {
        var result = mvc.get().uri("/api/event-types/shop.order.cancelled").exchange();

        assertThat(result).hasStatus(200);
        assertThat(result).bodyJson().extractingPath("$").asMap().containsOnlyKeys(KEYS);
        assertThat(result).bodyJson().extractingPath("$.name").isEqualTo("shop.order.cancelled");
        assertThat(result).bodyJson().extractingPath("$.version").isEqualTo(1);
        assertThat(result).bodyJson().extractingPath("$.topic").isEqualTo("uc001-orders");
        assertThat(result).bodyJson().extractingPath("$.owner").isEqualTo("shop");
        assertThat(result).bodyJson().extractingPath("$.maxRetry").isEqualTo(5);
    }

    @Test
    @UseCase(id = "UC-001", scenario = "A8: Event Owner Asks for One Event Type",
            businessRules = { "BR-024" })
    void gives_the_version_that_the_request_names() {
        var result = mvc.get().uri("/api/event-types/uc001-heartbeat?version=1").exchange();

        assertThat(result).hasStatus(200);
        assertThat(result).bodyJson().extractingPath("$.name").isEqualTo("uc001-heartbeat");
        assertThat(result).bodyJson().extractingPath("$.version").isEqualTo(1);
    }

    @Test
    @UseCase(id = "UC-001", scenario = "A8: Event Owner Asks for One Event Type",
            businessRules = { "BR-024" })
    void gives_a_list_of_each_version_of_one_event_type_with_versions_all() {
        var result = mvc.get().uri("/api/event-types/shop.order.cancelled?versions=all")
                .exchange();

        assertThat(result).hasStatus(200);
        assertThat(result).bodyJson().extractingPath("$").asArray().hasSize(1);
        assertThat(result).bodyJson().extractingPath("$[0].name")
                .isEqualTo("shop.order.cancelled");
        assertThat(result).bodyJson().extractingPath("$[0]").asMap().containsOnlyKeys(KEYS);
    }

    @ParameterizedTest
    @ValueSource(strings = { "true", "TRUE", "True", "tRuE" })
    @UseCase(id = "UC-001", scenario = "A8: Event Owner Asks for One Event Type",
            businessRules = { "BR-024" })
    void gives_the_schema_as_a_json_object_with_schema_true_in_any_case(String value) {
        var result = mvc.get().uri("/api/event-types/shop.order.cancelled?schema=" + value)
                .exchange();

        assertThat(result).hasStatus(200);
        // A JSON object, as the registry parsed it, and not text.
        assertThat(result).bodyJson().extractingPath("$.schema")
                .asMap().containsEntry("type", "object")
                .containsEntry("required", List.of("order"));
    }

    @Test
    @UseCase(id = "UC-001", scenario = "A8: Event Owner Asks for One Event Type",
            businessRules = { "BR-024" })
    void gives_the_schema_of_each_version_with_versions_all_and_schema_true() {
        var result = mvc.get()
                .uri("/api/event-types/shop.order.cancelled?versions=all&schema=true")
                .exchange();

        assertThat(result).hasStatus(200);
        assertThat(result).bodyJson().extractingPath("$").asArray().hasSize(1);
        assertThat(result).bodyJson().extractingPath("$[0].schema.type").isEqualTo("object");
    }

    @ParameterizedTest
    @ValueSource(strings = { "false", "FALSE", "False" })
    @UseCase(id = "UC-001", scenario = "A8: Event Owner Asks for One Event Type",
            businessRules = { "BR-024" })
    void gives_no_schema_with_schema_false(String value) {
        var json = json(mvc.get().uri("/api/event-types/shop.order.cancelled?schema=" + value)
                .exchange().getResponse());

        assertThat(json.has("schema")).isFalse();
    }

    @Test
    @UseCase(id = "UC-001", scenario = "A8: Event Owner Asks for One Event Type",
            businessRules = { "BR-024" })
    void gives_no_schema_property_when_the_event_type_has_no_schema() {
        var json = json(mvc.get().uri("/api/event-types/uc001-heartbeat?schema=true")
                .exchange().getResponse());

        // The response omits a null value, so it has no property schema.
        assertThat(json.has("schema")).isFalse();
        assertThat(json.get("name").asString()).isEqualTo("uc001-heartbeat");
    }

    // ----- A9: Event Type or Version Is Unknown -----

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "/api/event-types/uc001-unknown|uc001-unknown",
            "/api/event-types/uc001-heartbeat?version=2|uc001-heartbeat",
            "/api/event-types/uc001-unknown?versions=all|uc001-unknown" })
    @UseCase(id = "UC-001", scenario = "A9: Event Type or Version Is Unknown",
            businessRules = { "BR-018", "BR-024" })
    void answers_404_and_names_the_event_type_that_is_unknown(String uri, String name) {
        var before = recorder.count("event.registry.get");

        var result = mvc.get().uri(uri).exchange();

        assertThat(result).hasStatus(404);
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains(name);
        if (uri.contains("version=2")) {
            assertThat(result).bodyJson().extractingPath("$.detail").asString()
                    .contains("version 2");
        }
        assertThat(recorder.count("event.registry.get")).isEqualTo(before + 1);
        assertThat(recorder.records.getLast().outcome()).isEqualTo("INVALID_INPUT");
    }

    // ----- A10: Request Parameter Is Not Valid -----

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "/api/event-types/uc001-heartbeat?version=0|version|0",
            "/api/event-types/uc001-heartbeat?version=-1|version|-1",
            "/api/event-types/uc001-heartbeat?version=abc|version|abc",
            "/api/event-types/uc001-heartbeat?version=1.5|version|1.5",
            "/api/event-types/uc001-heartbeat?versions=latest|versions|latest",
            "/api/event-types/uc001-heartbeat?versions=ALL|versions|ALL",
            "/api/event-types/uc001-heartbeat?schema=yes|schema|yes",
            "/api/event-types/uc001-heartbeat?schema=1|schema|1",
            "/api/event-types?versions=latest|versions|latest",
            "/api/event-types?versions=ALL|versions|ALL" })
    @UseCase(id = "UC-001", scenario = "A10: Request Parameter Is Not Valid",
            businessRules = { "BR-018", "BR-024" })
    void answers_400_and_names_the_parameter_and_its_value(String uri, String parameter,
            String value) {
        var before = recorder.records.size();

        var result = mvc.get().uri(uri).exchange();

        assertThat(result).hasStatus(400);
        assertThat(result).bodyJson().extractingPath("$.detail").asString()
                .contains(parameter).contains(value);
        assertThat(recorder.records).hasSizeGreaterThan(before);
        assertThat(recorder.records.getLast().outcome()).isEqualTo("INVALID_INPUT");
    }

    @Test
    @UseCase(id = "UC-001", scenario = "A10: Request Parameter Is Not Valid",
            businessRules = { "BR-018", "BR-024" })
    void answers_400_when_the_request_gives_version_and_versions_together() {
        var result = mvc.get()
                .uri("/api/event-types/uc001-heartbeat?version=1&versions=all").exchange();

        assertThat(result).hasStatus(400);
        assertThat(result).bodyJson().extractingPath("$.detail").asString()
                .contains("version").contains("versions");
        assertThat(recorder.records.getLast().outcome()).isEqualTo("INVALID_INPUT");
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-018" }, requirements = { "C-020" })
    void records_each_request_for_one_event_type() {
        var before = recorder.count("event.registry.get");

        assertThat(mvc.get().uri("/api/event-types/uc001-heartbeat")).hasStatus(200);

        assertThat(recorder.count("event.registry.get")).isEqualTo(before + 1);
        assertThat(recorder.records.getLast().outcome()).isEqualTo("SUCCESS");
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-018" }, requirements = { "C-020" })
    void records_the_start_and_each_request_for_the_list() {
        assertThat(recorder.records).filteredOn(r -> r.name().equals("event.registry.load"))
                .singleElement()
                .satisfies(r -> assertThat(r.outcome()).isEqualTo("SUCCESS"));
        var before = recorder.count("event.registry.list");

        assertThat(mvc.get().uri("/api/event-types")).hasStatus(200);

        assertThat(recorder.count("event.registry.list")).isEqualTo(before + 1);
        assertThat(recorder.records.getLast().outcome()).isEqualTo("SUCCESS");
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-018" }, requirements = { "C-020" })
    void exports_a_span_with_the_time_the_duration_and_the_outcome() {
        assertThat(mvc.get().uri("/api/event-types")).hasStatus(200);

        // OpenTelemetry receives the observation through the Micrometer bridge.
        for (var name : List.of("event.registry.load", "event.registry.list")) {
            var span = spans.getFinishedSpanItems().stream()
                    .filter(item -> item.getName().equals(name)).findFirst().orElseThrow();
            assertThat(span.getStartEpochNanos()).isPositive();
            assertThat(span.getEndEpochNanos()).isGreaterThan(span.getStartEpochNanos());
            assertThat(span.getAttributes().asMap().values().stream().map(Object::toString))
                    .contains("SUCCESS");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "POST", "PUT", "PATCH", "DELETE" })
    @UseCase(id = "UC-001", businessRules = { "BR-013" })
    void has_no_operation_that_changes_an_event_type(String method) {
        var before = registry.eventTypes(true);

        for (var uri : List.of("/api/event-types", "/api/event-types/uc001-heartbeat")) {
            assertThat(mvc.method(HttpMethod.valueOf(method)).uri(uri)
                    .contentType("application/json")
                    .content("{\"name\":\"uc001-new\",\"owner\":\"ops\"}"))
                    .hasStatus4xxClientError();
        }

        assertThat(registry.eventTypes(true)).isEqualTo(before);
    }

    private static JsonNode json(MockHttpServletResponse response) {
        try {
            return MAPPER.readTree(response.getContentAsString());
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Duration duration(JsonNode node, String field) {
        return Duration.parse(node.get(field).asString());
    }

    record Recorded(String name, String outcome) {
    }

    /** Keeps each observability record of the use case. */
    static class Recorder implements ObservationHandler<Observation.Context> {

        final List<Recorded> records = new CopyOnWriteArrayList<>();

        @Override
        public boolean supportsContext(Observation.Context context) {
            return context.getName() != null
                    && context.getName().startsWith("event.registry.");
        }

        @Override
        public void onStop(Observation.Context context) {
            var outcome = context.getLowCardinalityKeyValue("outcome");
            records.add(new Recorded(context.getName(),
                    outcome == null ? null : outcome.getValue()));
        }

        long count(String name) {
            return records.stream().filter(r -> r.name().equals(name)).count();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Records {

        @Bean
        Recorder recorder() {
            return new Recorder();
        }

        @Bean
        InMemorySpanExporter spanExporter() {
            return InMemorySpanExporter.create();
        }

        @Bean
        SpanProcessor spanProcessor(InMemorySpanExporter exporter) {
            return SimpleSpanProcessor.create(exporter);
        }
    }
}

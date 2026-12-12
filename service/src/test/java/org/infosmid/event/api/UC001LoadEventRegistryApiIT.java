package org.infosmid.event.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.mapping.DynamicMapping;
import co.elastic.clients.elasticsearch._types.mapping.Property;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SpanProcessor;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.apache.pulsar.client.admin.PulsarAdmin;
import org.apache.pulsar.client.api.PulsarClient;
import org.apache.pulsar.client.api.Schema;
import org.apache.pulsar.common.policies.data.RetentionPolicies;
import org.infosmid.event.EventServiceApplication;
import org.infosmid.event.TestcontainersConfiguration;
import org.infosmid.event.core.registry.EventRegistry;
import org.infosmid.event.usecase.UseCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * UC-001 Load Event Registry. A successful start of the shared context loads the test data
 * {@code uc001/event-types.json}. Each other test starts its own application, because the
 * trigger of the use case is the start.
 */
@SpringBootTest(properties = { "event.registry.resource=classpath:uc001/event-types.json",
        "management.tracing.sampling.probability=1.0" })
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, UC001LoadEventRegistryApiIT.Records.class })
class UC001LoadEventRegistryApiIT {

    private static final String NS = "persistent://public/default/";
    private static final int DAY = 24 * 60;

    @TempDir
    static Path resources;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private EventRegistry registry;

    @Autowired
    private ElasticsearchClient elasticsearch;

    @Autowired
    private Recorder recorder;

    @Autowired
    private InMemorySpanExporter spans;

    // ----- Main success scenario and success postconditions -----

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-001", "BR-004", "BR-013" })
    void lists_each_event_type_with_its_version_topic_and_owner() {
        var result = mvc.get().uri("/api/event-types").exchange();

        assertThat(result).hasStatus(200);
        var topic = "persistent://public/default/";
        // A map holds exactly the fields of one element, so no other field can pass.
        assertThat(result).bodyJson().extractingPath("$").asArray().containsExactly(
                Map.of("name", "shop.order.created", "version", 1,
                        "topic", topic + "uc001-orders", "owner", "shop"),
                Map.of("name", "shop.order.cancelled", "version", 1,
                        "topic", topic + "uc001-orders", "owner", "shop"),
                Map.of("name", "uc001-heartbeat", "version", 1,
                        "topic", topic + "uc001-heartbeat", "owner", "ops"));
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-002", "BR-012", "BR-023" })
    void holds_the_overrides_and_applies_the_global_values() {
        var cancelled = registry.find("shop.order.cancelled").orElseThrow();
        assertThat(cancelled.retention()).isEqualTo(Duration.ofDays(14));
        assertThat(cancelled.maxAge()).isEqualTo(Duration.ofDays(1));
        assertThat(cancelled.maxRetry()).isEqualTo(5);
        assertThat(cancelled.ackTimeout()).isEqualTo(Duration.ofSeconds(10));

        var heartbeat = registry.find("uc001-heartbeat").orElseThrow();
        assertThat(heartbeat.retention()).isEqualTo(Duration.ofDays(30));
        assertThat(heartbeat.maxAge()).isEqualTo(Duration.ofDays(30));
        assertThat(heartbeat.maxRetry()).isEqualTo(3);
        assertThat(heartbeat.ackTimeout()).isEqualTo(Duration.ofSeconds(30));
        assertThat(heartbeat.version()).isEqualTo(1);
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-007", "BR-020", "BR-023" })
    void creates_the_topics_without_partitions() throws Exception {
        try (var admin = admin()) {
            assertThat(admin.topics().getList("public/default")).contains(
                    NS + "uc001-orders", NS + "uc001-orders:status",
                    NS + "uc001-orders:dlq", NS + "uc001-heartbeat",
                    NS + "uc001-heartbeat:status", NS + "uc001-heartbeat:dlq",
                    NS + "subscription:audit");
            assertThat(admin.topics()
                    .getPartitionedTopicMetadata(NS + "uc001-orders").partitions).isZero();
        }
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-007", "BR-010", "BR-020" })
    void gives_each_topic_a_limited_retention() throws Exception {
        try (var admin = admin()) {
            // The shared topic has the largest retention of its two event types.
            for (var topic : List.of("uc001-orders", "uc001-orders:status",
                    "uc001-orders:dlq")) {
                awaitRetention(admin, NS + topic, 14 * DAY);
            }
            awaitRetention(admin, NS + "uc001-heartbeat", 30 * DAY);
            awaitRetention(admin, NS + "subscription:audit", 30 * DAY);
        }
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-007", "BR-020" })
    void creates_a_sink_for_each_topic_status_topic_and_audit_topic() throws Exception {
        try (var admin = admin()) {
            var targets = sinkTargets(admin, "public", "default");

            assertThat(targets)
                    .containsEntry(NS + "uc001-orders", "events")
                    .containsEntry(NS + "uc001-orders:status", "event-deliveries")
                    .containsEntry(NS + "uc001-heartbeat", "events")
                    .containsEntry(NS + "uc001-heartbeat:status", "event-deliveries")
                    .containsEntry(NS + "subscription:audit", "subscription-changes")
                    .doesNotContainKeys(NS + "uc001-orders:dlq",
                            NS + "uc001-heartbeat:dlq");
            for (var sink : admin.sinks().listSinks("public", "default")) {
                await().atMost(Duration.ofSeconds(90)).untilAsserted(() -> assertThat(admin
                        .sinks().getSinkStatus("public", "default", sink).getNumRunning())
                        .as(sink).isEqualTo(1));
            }
        }
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-022" })
    void creates_the_indexes_with_strict_mappings() throws IOException {
        for (var index : List.of("events", "event-deliveries", "subscription-changes")) {
            var mapping = elasticsearch.indices().getMapping(r -> r.index(index))
                    .get(index).mappings();
            assertThat(mapping.dynamic()).as(index).isEqualTo(DynamicMapping.Strict);
            assertThat(mapping.properties()).as(index).containsKey("ingested_at");
        }
        var events = elasticsearch.indices().getMapping(r -> r.index("events"))
                .get("events").mappings().properties();
        assertThat(events.get("properties")._kind()).isEqualTo(Property.Kind.Flattened);
        assertThat(events.get("payload").object().enabled()).isFalse();
        var changes = elasticsearch.indices()
                .getMapping(r -> r.index("subscription-changes"))
                .get("subscription-changes").mappings().properties();
        assertThat(changes.get("event-subscription")._kind())
                .isEqualTo(Property.Kind.Object);
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-022" })
    void refuses_a_document_with_an_unknown_field() {
        assertThatThrownBy(() -> elasticsearch.index(r -> r.index("events")
                        .id("uc001-unknown").document(Map.of("surprise", "value"))))
                .hasMessageContaining("strict_dynamic_mapping_exception");
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-007", "BR-022" })
    void copies_an_event_through_the_sink_with_its_identity_and_ingest_time()
            throws Exception {
        var eventId = "uc001-event-1";
        try (var client = PulsarClient.builder().serviceUrl(TestcontainersConfiguration
                .properties().get("spring.pulsar.client.service-url")).build();
                var producer = client.newProducer(Schema.JSON(Probe.class))
                        .topic(NS + "uc001-heartbeat").create()) {
            // The same event two times gives one document (FR-015).
            producer.send(new Probe(eventId, "uc001-heartbeat"));
            producer.send(new Probe(eventId, "uc001-heartbeat"));
        }

        await().atMost(Duration.ofSeconds(90)).ignoreExceptions().untilAsserted(() -> {
            var found = elasticsearch.get(r -> r.index("events").id(eventId), Map.class);
            assertThat(found.found()).isTrue();
            assertThat(found.source()).containsKey("ingested_at");
        });
        elasticsearch.indices().refresh(r -> r.index("events"));
        assertThat(elasticsearch.count(r -> r.index("events")
                .query(q -> q.term(t -> t.field("event_id").value(eventId)))).count())
                .isEqualTo(1);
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
        var before = registry.eventTypes();

        for (var uri : List.of("/api/event-types", "/api/event-types/uc001-heartbeat")) {
            assertThat(mvc.method(HttpMethod.valueOf(method)).uri(uri)
                    .contentType("application/json")
                    .content("{\"name\":\"uc001-new\",\"owner\":\"ops\"}"))
                    .hasStatus4xxClientError();
        }

        assertThat(registry.eventTypes()).isEqualTo(before);
    }

    // ----- Allowed cases at the boundaries -----

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-002", "BR-004", "BR-012", "BR-014",
            "BR-015", "BR-019" })
    void starts_with_values_at_the_limits() {
        var name = "uc001ok." + "n".repeat(92);
        var owner = "o".repeat(100);
        var schema = "{\"description\":\"" + "d".repeat(65535 - 18) + "\"}";
        assertThat(schema).hasSize(65535);
        var file = resource(
                entry(name, owner, """
                        "retention": "P30D", "max_age": "P30D", "max_retry": 0,
                        "ack_timeout": "PT0.001S" """),
                entry("uc001ok.A-z_0", owner, "\"schema\": " + schema),
                // A reference inside the schema is allowed.
                entry("uc001ok.internal-ref", owner, """
                        "schema": {"$defs": {"id": {"type": "string"}},
                                   "properties": {"id": {"$ref": "#/$defs/id"}}} """),
                entry("uc001ok.draft7", owner, """
                        "schema": {"$schema": "http://json-schema.org/draft-07/schema#",
                                   "type": "object"} """),
                // Names of one word have no prefix. Similar prefixes do not overlap.
                entry("uc001word", "first", ""),
                entry("uc001other", "second", ""),
                entry("uc001ab.x", "first", ""),
                entry("uc001a.x", "second", ""));

        try (var application = start(file, new Recorder())) {
            var loaded = application.getBean(EventRegistry.class);
            assertThat(loaded.eventTypes()).hasSize(8);
            assertThat(loaded.find(name).orElseThrow().maxRetry()).isZero();
        }
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-007", "BR-019" })
    void starts_with_a_full_topic_name_of_300_characters() throws Exception {
        var topic = "uc001long" + "t".repeat(300 - NS.length() - "uc001long".length());
        assertThat(NS + topic).hasSize(300);
        var file = resource(entry("uc001-long", "ops", "\"topic\": \"" + topic + "\""));

        try (var application = start(file, new Recorder()); var admin = admin()) {
            assertThat(sinkTargets(admin, "public", "default"))
                    .containsKeys(NS + topic, NS + topic + ":status");
        }
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-023" })
    void uses_the_global_values_that_the_operator_changes() throws Exception {
        var ns = "persistent://public/uc001-ops/";
        try (var admin = admin()) {
            admin.namespaces().createNamespace("public/uc001-ops");
            var file = resource(entry("uc001-ops-event", "ops", ""));

            try (var application = start(file, new Recorder(),
                    "--event.log.namespace=public/uc001-ops",
                    "--event.log.max-retention=10d", "--event.log.max-age=5d",
                    "--event.log.max-retry=7", "--event.log.ack-timeout=45s",
                    "--event.log.partitions=2")) {
                var type = application.getBean(EventRegistry.class)
                        .find("uc001-ops-event").orElseThrow();
                assertThat(type.topic()).isEqualTo(ns + "uc001-ops-event");
                assertThat(type.retention()).isEqualTo(Duration.ofDays(10));
                assertThat(type.maxAge()).isEqualTo(Duration.ofDays(5));
                assertThat(type.maxRetry()).isEqualTo(7);
                assertThat(type.ackTimeout()).isEqualTo(Duration.ofSeconds(45));
                assertThat(admin.topics()
                        .getPartitionedTopicMetadata(type.topic()).partitions).isEqualTo(2);
                awaitRetention(admin, ns + "subscription:audit", 10 * DAY);
            }
        }
    }

    // ----- Restarts -----

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-007", "BR-010" })
    void raises_a_retention_at_a_restart_and_never_shortens_it() throws Exception {
        var topic = NS + "uc001-restart";
        try (var admin = admin()) {
            for (var step : List.of(Map.entry("P7D", 7), Map.entry("P1D", 7),
                    Map.entry("P21D", 21))) {
                var file = resource(entry("uc001-restart", "ops",
                        "\"retention\": \"" + step.getKey() + "\""));
                try (var application = start(file, new Recorder())) {
                    for (var name : List.of(topic, topic + ":status", topic + ":dlq")) {
                        awaitRetention(admin, name, step.getValue() * DAY);
                    }
                }
            }
        }
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-021" })
    void uses_the_new_topic_of_a_new_release_and_keeps_the_old_topic() throws Exception {
        try (var application = start(resource(entry("uc001-moved", "ops",
                "\"topic\": \"uc001-before\"")), new Recorder())) {
            assertThat(application.isRunning()).isTrue();
        }
        try (var application = start(resource(entry("uc001-moved", "ops",
                "\"topic\": \"uc001-after\"")), new Recorder()); var admin = admin()) {
            assertThat(application.getBean(EventRegistry.class).find("uc001-moved")
                    .orElseThrow().topic()).isEqualTo(NS + "uc001-after");
            assertThat(admin.topics().getList("public/default"))
                    .contains(NS + "uc001-before", NS + "uc001-after");
        }
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-022" })
    void does_not_change_an_index_that_exists() throws IOException {
        var index = "uc001-existing";
        elasticsearch.indices().create(r -> r.index(index)
                .mappings(m -> m.properties("mine", p -> p.keyword(k -> k))));
        elasticsearch.index(r -> r.index(index).id("kept")
                .document(Map.of("mine", "value")));

        try (var application = start(resource(entry("uc001-keep", "ops", "")),
                new Recorder(), "--event.index.events=" + index)) {
            assertThat(application.isRunning()).isTrue();
        }

        assertThat(elasticsearch.indices().getMapping(r -> r.index(index)).get(index)
                .mappings().properties()).containsOnlyKeys("mine");
        assertThat(elasticsearch.get(r -> r.index(index).id("kept"), Map.class).found())
                .isTrue();
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-010", "BR-019" })
    void counts_a_week_a_month_and_a_year_with_fixed_lengths() throws Exception {
        namespace("uc001-periods");
        var file = resource(
                entry("uc001per.a", "ops", "\"retention\": \"P1W\", \"max_age\": \"P1M\","
                        + " \"ack_timeout\": \"PT5S\""),
                entry("uc001per.b", "ops", "\"retention\": \"P4W2D\", \"ack_timeout\": \"P1DT12H\""),
                entry("uc001per.c", "ops", "\"retention\": \"P1DT12H\""));

        try (var application = start(file, new Recorder(), "--event.log.namespace=public/uc001-periods",
                "--event.log.max-retention=400d")) {
            var loaded = application.getBean(EventRegistry.class);
            assertThat(loaded.find("uc001per.a").orElseThrow().retention())
                    .isEqualTo(Duration.ofDays(7));
            assertThat(loaded.find("uc001per.a").orElseThrow().maxAge())
                    .isEqualTo(Duration.ofDays(30));
            assertThat(loaded.find("uc001per.a").orElseThrow().ackTimeout())
                    .isEqualTo(Duration.ofSeconds(5));
            assertThat(loaded.find("uc001per.b").orElseThrow().retention())
                    .isEqualTo(Duration.ofDays(30));
            assertThat(loaded.find("uc001per.b").orElseThrow().ackTimeout())
                    .isEqualTo(Duration.ofHours(36));
            assertThat(loaded.find("uc001per.c").orElseThrow().retention())
                    .isEqualTo(Duration.ofHours(36));
        }
        try (var application = start(resource(entry("uc001per.d", "ops",
                "\"retention\": \"P1Y\"")), new Recorder(), "--event.log.namespace=public/uc001-periods",
                "--event.log.max-retention=400d")) {
            assertThat(application.getBean(EventRegistry.class).find("uc001per.d")
                    .orElseThrow().retention()).isEqualTo(Duration.ofDays(365));
        }
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-010" })
    void rounds_a_retention_up_to_whole_minutes() throws Exception {
        var file = resource(
                entry("uc001round-a", "ops", "\"retention\": \"PT30S\""),
                entry("uc001round-b", "ops", "\"retention\": \"PT60S\""),
                entry("uc001round-c", "ops", "\"retention\": \"PT61S\""));

        try (var application = start(file, new Recorder()); var admin = admin()) {
            awaitRetention(admin, NS + "uc001round-a", 1);
            awaitRetention(admin, NS + "uc001round-b", 1);
            awaitRetention(admin, NS + "uc001round-c", 2);
        }
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-007", "BR-010" })
    void leaves_an_unlimited_retention_as_it_is() throws Exception {
        var topic = NS + "uc001-unlimited";
        try (var admin = admin()) {
            admin.topics().createNonPartitionedTopic(topic);
            admin.topicPolicies().setRetention(topic, new RetentionPolicies(-1, -1));
            await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(admin
                    .topicPolicies().getRetention(topic, true)).isNotNull());

            try (var application = start(resource(entry("uc001-unlimited", "ops",
                    "\"retention\": \"P1D\"")), new Recorder())) {
                assertThat(application.isRunning()).isTrue();
            }

            var retention = admin.topicPolicies().getRetention(topic, true);
            assertThat(retention.getRetentionTimeInMinutes()).isEqualTo(-1);
            assertThat(retention.getRetentionSizeInMB()).isEqualTo(-1);
        }
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-007" }, requirements = { "NFR-016" })
    void gives_the_index_user_of_the_operator_to_each_sink() throws Exception {
        var file = resource(entry("uc001-user", "ops", ""));

        try (var application = start(file, new Recorder(),
                "--event.sink.username=uc001-index-user"); var admin = admin()) {
            var sink = admin.sinks().getSink("public", "default", "uc001-user-sink");
            assertThat(sink.getSecrets()).containsKey("username");
        }
    }

    @Test
    @UseCase(id = "UC-001", businessRules = { "BR-022" })
    void gives_each_index_the_fields_of_its_entity() throws IOException {
        assertThat(fields("events")).containsExactlyInAnyOrder("event_id", "event_type",
                "event_version", "producer", "correlation_id", "occurred_at", "published_at",
                "properties", "payload", "ingested_at");
        assertThat(fields("event-deliveries")).containsExactlyInAnyOrder("id", "event_id",
                "status_topic", "subscriber_id", "subscription", "status", "acknowledged",
                "attempt", "reason", "status_at", "ingested_at");
        assertThat(fields("subscription-changes")).containsExactlyInAnyOrder("id",
                "timestamp", "change-type", "event-subscription", "ingested_at");
        var subscription = elasticsearch.indices()
                .getMapping(r -> r.index("subscription-changes")).get("subscription-changes")
                .mappings().properties().get("event-subscription").object().properties();
        assertThat(subscription.keySet()).containsExactlyInAnyOrder("name", "topic",
                "event-types", "age", "correlation-id", "properties", "expressions");
    }

    private java.util.Set<String> fields(String index) throws IOException {
        return elasticsearch.indices().getMapping(r -> r.index(index)).get(index).mappings()
                .properties().keySet();
    }

    @Test
    @UseCase(id = "UC-001", scenario = "A5: Topic or Sink Cannot Be Set Up",
            businessRules = { "BR-007", "BR-010", "BR-022", "BR-018" })
    void keeps_what_exists_when_the_start_fails() throws Exception {
        var topic = NS + "uc001-keep-fail";
        try (var application = start(resource(entry("uc001-keep-fail", "ops",
                "\"retention\": \"P21D\"")), new Recorder())) {
            assertThat(application.isRunning()).isTrue();
        }

        failure(resource(entry("uc001-keep-fail", "ops", "\"retention\": \"P1D\""),
                entry("uc001-keep-fail-new", "ops", "")), "FAILED",
                "--event.sink.archive=builtin://uc001-missing");

        try (var admin = admin()) {
            awaitRetention(admin, topic, 21 * DAY);
            assertThat(admin.topics().getList("public/default"))
                    .contains(topic, topic + ":status", NS + "uc001-keep-fail-new");
        }
        assertThat(elasticsearch.indices().exists(r -> r.index("events")).value()).isTrue();
    }

    // ----- A1: Entry Is Not Valid -----

    @ParameterizedTest
    @ValueSource(strings = { "\"\"", "\"a..b\"", "\".a\"", "\"a.\"", "\"a:b\"", "\"a/b\"",
            "\"a b\"", "\"caf\\u00e9\"", "7", "null" })
    @UseCase(id = "UC-001", scenario = "A1: Entry Is Not Valid", businessRules = { "BR-015",
            "BR-018" })
    void does_not_start_with_a_name_that_is_not_valid(String name) {
        rejects("{\"name\": " + name + ", \"owner\": \"ops\"}", "name");
    }

    @ParameterizedTest
    @ValueSource(strings = { "\"\"", "\"a:b\"", "\"a/b\"", "\"a b\"", "\"a\\tb\"",
            "\"a\\u00a0b\"", "7", "null" })
    @UseCase(id = "UC-001", scenario = "A1: Entry Is Not Valid", businessRules = { "BR-014",
            "BR-018" })
    void does_not_start_with_an_owner_that_is_not_valid(String owner) {
        rejects("{\"name\": \"uc001bad\", \"owner\": " + owner + "}", "uc001bad", "owner");
    }

    @Test
    @UseCase(id = "UC-001", scenario = "A1: Entry Is Not Valid", businessRules = { "BR-019",
            "BR-018" })
    void does_not_start_with_a_name_or_an_owner_of_101_characters() {
        rejects(entry("n".repeat(101), "ops", ""), "name", "100");
        rejects(entry("uc001bad", "o".repeat(101), ""), "uc001bad", "owner", "100");
    }

    @ParameterizedTest
    @ValueSource(strings = { "public/default/x", "persistent://public/default/x", "a:b",
            "a b", "a..b" })
    @UseCase(id = "UC-001", scenario = "A1: Entry Is Not Valid", businessRules = { "BR-004",
            "BR-018" })
    void does_not_start_with_a_topic_that_is_not_a_short_name(String topic) {
        rejects(entry("uc001bad", "ops", "\"topic\": \"" + topic + "\""),
                "uc001bad", "topic");
    }

    @Test
    @UseCase(id = "UC-001", scenario = "A1: Entry Is Not Valid", businessRules = { "BR-019",
            "BR-018" })
    void does_not_start_with_a_full_topic_name_of_301_characters() {
        var topic = "t".repeat(301 - NS.length());
        rejects(entry("uc001bad", "ops", "\"topic\": \"" + topic + "\""),
                "uc001bad", "topic", "300");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "retention|\"7 days\"", "retention|\"PT0S\"", "retention|\"-P1D\"",
            "max_age|\"PT0S\"", "max_age|\"P1M2\"",
            "ack_timeout|\"30s\"", "ack_timeout|\"PT0S\"",
            "max_retry|-1", "max_retry|1.5", "max_retry|\"3\"" })
    @UseCase(id = "UC-001", scenario = "A1: Entry Is Not Valid", businessRules = { "BR-012",
            "BR-019", "BR-018" })
    void does_not_start_with_an_override_that_is_not_valid(String pair) {
        var parts = pair.split("\\|");
        rejects(entry("uc001bad", "ops", "\"" + parts[0] + "\": " + parts[1]),
                "uc001bad", parts[0]);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"type\": 12}",
            "\"text\"",
            "{\"$ref\": \"https://example.com/other.json\"}",
            "{\"$ref\": \"classpath:uc001/event-types.json\"}",
            "{\"$ref\": \"#/$defs/missing\"}",
            "{\"$defs\": {\"x\": {\"$ref\": \"https://example.com/x.json\"}}}" })
    @UseCase(id = "UC-001", scenario = "A1: Entry Is Not Valid", businessRules = { "BR-019",
            "BR-018" })
    void does_not_start_with_a_schema_that_is_not_valid(String schema) {
        rejects(entry("uc001bad", "ops", "\"schema\": " + schema), "uc001bad", "schema");
    }

    @Test
    @UseCase(id = "UC-001", scenario = "A1: Entry Is Not Valid", businessRules = { "BR-019",
            "BR-018" })
    void does_not_start_with_a_schema_of_65536_characters() {
        var schema = "{\"description\":\"" + "d".repeat(65536 - 18) + "\"}";
        rejects(entry("uc001bad", "ops", "\"schema\": " + schema), "uc001bad", "schema");
    }

    @ParameterizedTest
    @ValueSource(strings = { "schema_name", "schema_version", "colour" })
    @UseCase(id = "UC-001", scenario = "A1: Entry Is Not Valid", businessRules = { "BR-019",
            "BR-018" })
    void does_not_start_with_an_unknown_property(String property) {
        rejects(entry("uc001bad", "ops", "\"" + property + "\": \"x\""),
                "uc001bad", property);
    }

    @Test
    @UseCase(id = "UC-001", scenario = "A1: Entry Is Not Valid", businessRules = { "BR-019",
            "BR-018" })
    void does_not_start_with_a_property_that_an_entry_gives_two_times() {
        rejects("{\"name\": \"uc001bad\", \"owner\": \"ops\", \"owner\": \"other\"}",
                "uc001bad", "owner");
        rejects("{\"name\": \"uc001bad\", \"owner\": \"ops\","
                + " \"schema\": {\"type\": \"object\", \"type\": \"string\"}}",
                "uc001bad", "schema");
    }

    @Test
    @UseCase(id = "UC-001", scenario = "A1: Entry Is Not Valid", businessRules = { "BR-009",
            "BR-018" })
    void does_not_start_with_a_regulated_payload() {
        rejects(entry("uc001bad", "ops", "\"regulated-payload\": true"),
                "uc001bad", "regulated-payload");
    }

    @Test
    @UseCase(id = "UC-001", scenario = "A1: Entry Is Not Valid", businessRules = { "BR-007",
            "BR-018" })
    void reports_each_entry_that_is_not_valid_and_creates_nothing() throws Exception {
        var message = failure(resource(
                entry("uc001-good-entry", "ops", ""),
                entry("uc001-twice", "ops", ""),
                entry("uc001-twice", "ops", ""),
                entry("uc001-first-bad", "ops", "\"max_retry\": -1"),
                entry("uc001-second-bad", "ops", "\"topic\": \"a:b\"")), "INVALID_INPUT");

        assertThat(message).contains("uc001-twice", "uc001-first-bad", "max_retry",
                "uc001-second-bad", "topic");
        try (var admin = admin()) {
            assertThat(admin.topics().getList("public/default"))
                    .doesNotContain(NS + "uc001-good-entry", NS + "uc001-twice");
        }
    }

    // ----- A2: Retention or Age Longer Than the Maximum -----

    @ParameterizedTest
    @ValueSource(strings = { "retention|P30DT1S", "max_age|P30DT1S", "retention|P5W",
            "max_age|P1M1D", "retention|P1Y" })
    @UseCase(id = "UC-001", scenario = "A2: Retention or Age Longer Than the Maximum",
            businessRules = { "BR-002", "BR-012", "BR-018", "BR-019" })
    void does_not_start_with_a_period_above_the_maximum(String pair) {
        var parts = pair.split("\\|");
        // A week has 7 days, a month 30 days and a year 365 days (BR-019).
        var value = switch (parts[1]) {
            case "P30DT1S" -> Duration.ofDays(30).plusSeconds(1);
            case "P5W" -> Duration.ofDays(35);
            case "P1M1D" -> Duration.ofDays(31);
            default -> Duration.ofDays(365);
        };

        var message = failure(resource(entry("uc001bad", "ops",
                "\"" + parts[0] + "\": \"" + parts[1] + "\"")), "INVALID_INPUT");

        assertThat(message).contains("uc001bad");
        // The report names the value and the maximum. The specification fixes no format.
        var periods = Pattern.compile("P(?=[0-9T])[0-9DTHMS.]*[DHMS]").matcher(message)
                .results().map(match -> Duration.parse(match.group())).toList();
        assertThat(periods).contains(value, Duration.ofDays(30));
    }

    // ----- A4: Prefix Overlaps the Prefix of Another Owner -----

    @ParameterizedTest
    @ValueSource(strings = { "uc001p.a|uc001p.b", "uc001p.a|uc001p.sub.b",
            "uc001p.sub.a|uc001p.b" })
    @UseCase(id = "UC-001",
            scenario = "A4: Prefix Overlaps the Prefix of Another Owner",
            businessRules = { "BR-015", "BR-018" })
    void does_not_start_when_two_owners_have_overlapping_prefixes(String pair) {
        var names = pair.split("\\|");

        var message = failure(resource(entry(names[0], "first-owner", ""),
                entry(names[1], "second-owner", "")), "INVALID_INPUT");

        assertThat(message).contains(names[0], names[1], "first-owner", "second-owner",
                "'uc001p");
    }

    // ----- A5: Topic or Sink Cannot Be Set Up -----

    @Test
    @UseCase(id = "UC-001", scenario = "A5: Topic or Sink Cannot Be Set Up",
            businessRules = { "BR-018" })
    void does_not_start_without_the_ingest_pipeline() {
        var message = failure(resource(entry("uc001-nopipeline", "ops", "")), "FAILED",
                "--spring.elasticsearch.uris=http://localhost:1");

        assertThat(message).containsIgnoringCase("ingest pipeline")
                .contains("event-ingested-at");
    }

    @Test
    @UseCase(id = "UC-001", scenario = "A5: Topic or Sink Cannot Be Set Up",
            businessRules = { "BR-018", "BR-022" })
    void does_not_start_without_an_index_and_creates_no_sink() throws Exception {
        var message = failure(resource(entry("uc001-noindex", "ops", "")), "FAILED",
                "--event.index.events=NotAllowed");

        assertThat(message).contains("index", "NotAllowed");
        try (var admin = admin()) {
            assertThat(sinkTargets(admin, "public", "default"))
                    .doesNotContainKey(NS + "uc001-noindex");
        }
    }

    @Test
    @UseCase(id = "UC-001", scenario = "A5: Topic or Sink Cannot Be Set Up",
            businessRules = { "BR-018" })
    void does_not_start_without_a_topic() {
        var message = failure(resource(entry("uc001-notopic", "ops", "")), "FAILED",
                "--event.log.namespace=public/uc001-missing");

        assertThat(message).contains("topic",
                "persistent://public/uc001-missing/uc001-notopic");
    }

    @Test
    @UseCase(id = "UC-001", scenario = "A5: Topic or Sink Cannot Be Set Up",
            businessRules = { "BR-018" })
    void does_not_start_without_a_sink_and_keeps_the_topic() throws Exception {
        var message = failure(resource(entry("uc001-nosink", "ops", "")), "FAILED",
                "--event.sink.archive=builtin://uc001-missing");

        assertThat(message).contains("sink", "uc001-nosink");
        try (var admin = admin()) {
            assertThat(admin.topics().getList("public/default"))
                    .contains(NS + "uc001-nosink");
        }
    }

    // ----- A6: Resource Cannot Be Read -----

    @ParameterizedTest
    @ValueSource(strings = { "this is not JSON", "{\"name\": \"a\"}", "" })
    @UseCase(id = "UC-001", scenario = "A6: Resource Cannot Be Read",
            businessRules = { "BR-018", "BR-019" })
    void does_not_start_with_a_resource_that_is_not_a_json_array(String content) {
        var file = write(content);

        assertThat(failure(file, "FAILED")).contains(file.getFileName().toString());
    }

    @Test
    @UseCase(id = "UC-001", scenario = "A6: Resource Cannot Be Read",
            businessRules = { "BR-018" })
    void does_not_start_without_the_resource() {
        assertThat(failure(resources.resolve("uc001-absent.json"), "FAILED"))
                .contains("uc001-absent.json");
    }

    // ----- Helpers -----

    private static void namespace(String name) throws Exception {
        try (var admin = admin()) {
            if (!admin.namespaces().getNamespaces("public").contains("public/" + name)) {
                admin.namespaces().createNamespace("public/" + name);
            }
        }
    }

    private static String entry(String name, String owner, String more) {
        return "{\"name\": \"" + name + "\", \"owner\": \"" + owner + "\""
                + (more.isBlank() ? "" : ", " + more) + "}";
    }

    private static Path resource(String... entries) {
        return write("[" + String.join(",", entries) + "]");
    }

    private static Path write(String content) {
        try {
            return Files.writeString(Files.createTempFile(resources, "types", ".json"),
                    content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ConfigurableApplicationContext start(Path file, Recorder recorder,
            String... more) {
        var args = new ArrayList<String>();
        var properties = new java.util.HashMap<>(TestcontainersConfiguration.properties());
        properties.put("event.registry.resource", file.toUri().toString());
        properties.put("server.port", "0");
        for (var override : more) {
            var parts = override.substring(2).split("=", 2);
            properties.put(parts[0], parts[1]);
        }
        properties.forEach((name, value) -> args.add("--" + name + "=" + value));
        return new SpringApplicationBuilder(EventServiceApplication.class)
                .initializers(context -> context.getBeanFactory()
                        .registerSingleton("uc001Recorder", recorder))
                .run(args.toArray(String[]::new));
    }

    /** Starts the application, expects no start and gives the report of the system. */
    private static String failure(Path file, String outcome, String... more) {
        var recorder = new Recorder();
        Throwable thrown;
        try (var application = start(file, recorder, more)) {
            throw new AssertionError("The application started with " + file);
        } catch (RuntimeException e) {
            thrown = e;
        }
        assertThat(recorder.records).filteredOn(r -> r.name().equals("event.registry.load"))
                .singleElement()
                .satisfies(r -> assertThat(r.outcome()).isEqualTo(outcome));
        while (!thrown.getClass().getName().startsWith("org.infosmid.")) {
            assertThat(thrown.getCause()).as("a report of the system in %s", thrown)
                    .isNotNull();
            thrown = thrown.getCause();
        }
        return thrown.getMessage();
    }

    private static void rejects(String entry, String... reported) {
        assertThat(failure(resource(entry), "INVALID_INPUT")).contains(reported);
    }

    private static PulsarAdmin admin() {
        try {
            return PulsarAdmin.builder().serviceHttpUrl(TestcontainersConfiguration
                    .properties().get("spring.pulsar.admin.service-url")).build();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void awaitRetention(PulsarAdmin admin, String topic, int minutes) {
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            var retention = admin.topicPolicies().getRetention(topic, true);
            assertThat(retention).as(topic).isNotNull();
            assertThat(retention.getRetentionTimeInMinutes()).as(topic).isEqualTo(minutes);
        });
    }

    /** Gives the index of each topic that a sink reads. */
    private static Map<String, Object> sinkTargets(PulsarAdmin admin, String tenant,
            String namespace) throws Exception {
        return admin.sinks().listSinks(tenant, namespace).stream().map(name -> {
            try {
                return admin.sinks().getSink(tenant, namespace, name);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }).collect(Collectors.toMap(sink -> sink.getInputSpecs() != null
                ? sink.getInputSpecs().keySet().iterator().next()
                : sink.getInputs().iterator().next(),
                sink -> sink.getConfigs().get("indexName")));
    }

    /** A part of an event, for the check of the sink. */
    public static class Probe {
        public String event_id;
        public String event_type;

        public Probe() {
        }

        Probe(String eventId, String eventType) {
            this.event_id = eventId;
            this.event_type = eventType;
        }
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

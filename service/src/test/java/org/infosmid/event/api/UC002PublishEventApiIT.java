package org.infosmid.event.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import org.apache.pulsar.client.admin.PulsarAdmin;
import org.apache.pulsar.client.api.MessageId;
import org.apache.pulsar.client.api.PulsarClient;
import org.apache.pulsar.client.api.Schema;
import org.apache.pulsar.common.policies.data.BacklogQuota;
import org.apache.pulsar.common.schema.SchemaInfo;
import org.apache.pulsar.common.schema.SchemaType;
import org.infosmid.event.TestcontainersConfiguration;
import org.infosmid.event.model.EventRegistry;
import org.infosmid.event.service.LastEvents;
import org.infosmid.event.service.PropertyNames;
import org.infosmid.event.usecase.UseCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * UC-002 Publish Event, through the API and the real event log. The test data
 * {@code uc002/event-types.json} gives each event type that a test publishes. The send
 * timeout is 10 s, so A6 and A7 run in a short time (BR-014).
 */
@SpringBootTest(properties = { "event.registry.resource=classpath:uc002/event-types.json",
        "spring.pulsar.producer.send-timeout=10s" })
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, UC002PublishEventApiIT.Records.class })
class UC002PublishEventApiIT {

    private static final Duration SEND_TIMEOUT = Duration.ofSeconds(10);

    /** The default message size limit of the event log (C-008). */
    private static final int MESSAGE_SIZE_LIMIT = 5 * 1024 * 1024;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private EventRegistry registry;

    @Autowired
    private LastEvents lastEvents;

    @Autowired
    private Recorder recorder;

    @BeforeEach
    void clearRecords() {
        recorder.records.clear();
    }

    // ----- Main success scenario and success postconditions -----

    @Test
    @UseCase(id = "UC-002", businessRules = { "BR-001", "BR-004", "BR-007", "BR-008",
            "BR-012", "BR-014", "BR-017", "BR-018", "BR-019" }, requirements = { "C-009" })
    void places_the_event_with_all_its_fields_and_returns_the_complete_event() throws Exception {
        var before = Instant.now();

        var result = publish(query("event-type", "shop.order.placed", "producer", "shop",
                "correlation-id", "uc002-order-1", "occurred-at", "2026-03-01T10:15:30+02:00",
                "region", "eu", "subject", "order-1"), "{\"order\": \"A-1\"}");

        assertThat(result).hasStatus(201).hasContentType(MediaType.APPLICATION_JSON);
        var body = JSON.readTree(result.getResponse().getContentAsString());
        // UC-002 BR-019: The response holds the fields of the event, and not ingested_at.
        assertThat(body.propertyNames()).containsExactlyInAnyOrder("event_id", "event_type",
                "event_version", "producer", "correlation_id", "occurred_at", "published_at",
                "properties", "payload");
        var eventId = body.get("event_id").asString();
        assertThat(eventId).isNotBlank();

        var topic = registry.find("shop.order.placed").getLast().topic();
        var logged = logged(topic, eventId);
        assertThat(logged.key()).isEqualTo("uc002-order-1");
        // C-009: the system gives at-least-once delivery, so the event log holds the
        // acknowledged event at least one time. A duplicate is allowed.
        assertThat(log(topic)).filteredOn(message -> eventId
                .equals(message.value().get("event_id").asString())).hasSizeGreaterThanOrEqualTo(1);
        var event = logged.value();
        // UC-002 BR-019: The response holds the values that the system placed in the event log.
        assertThat(body).isEqualTo(event);
        assertThat(event.get("event_type").asString()).isEqualTo("shop.order.placed");
        assertThat(event.get("event_version").asInt()).isEqualTo(1);
        assertThat(event.get("producer").asString()).isEqualTo("shop");
        assertThat(event.get("correlation_id").asString()).isEqualTo("uc002-order-1");
        assertThat(Instant.parse(event.get("occurred_at").asString()))
                .isEqualTo(Instant.parse("2026-03-01T08:15:30Z"));
        assertThat(Instant.parse(event.get("published_at").asString()))
                .isBetween(before, Instant.now());
        assertThat(JSON.convertValue(event.get("properties"), Map.class))
                .isEqualTo(Map.of("region", "eu", "subject", "order-1"));
        assertThat(event.get("payload")).isEqualTo(JSON.readTree("{\"order\": \"A-1\"}"));
        // The event does not carry a topic (BR-008).
        assertThat(event.has("topic")).isFalse();
        assertThat(recorder.outcomes()).containsExactly("SUCCESS");
        assertTimestampAndDuration(before);
    }

    @Test
    @UseCase(id = "UC-002", businessRules = { "BR-002" })
    void sets_the_time_of_receipt_and_the_event_identity_when_the_producer_gives_none()
            throws Exception {
        var before = Instant.now();

        var eventId = published(query("event-type", "uc002.note", "producer", "ops"), "");

        var event = logged(topic("uc002.note"), eventId).value();
        assertThat(event.get("correlation_id").asString()).isEqualTo(eventId);
        var occurredAt = Instant.parse(event.get("occurred_at").asString());
        var publishedAt = Instant.parse(event.get("published_at").asString());
        assertThat(occurredAt).isBetween(before, publishedAt);
        assertThat(JSON.convertValue(event.get("properties"), Map.class)).isEmpty();
        assertThat(event.has("payload")).isFalse();
    }

    @Test
    @UseCase(id = "UC-002", businessRules = { "BR-002", "BR-017", "BR-019" })
    void the_response_of_an_event_without_payload_has_the_values_the_system_set()
            throws Exception {
        var result = publish(query("event-type", "uc002.note", "producer", "ops"), "");

        assertThat(result).hasStatus(201);
        var body = JSON.readTree(result.getResponse().getContentAsString());
        // UC-002 BR-019: No payload field without a payload, and no ingested_at.
        assertThat(body.propertyNames()).containsExactlyInAnyOrder("event_id", "event_type",
                "event_version", "producer", "correlation_id", "occurred_at", "published_at",
                "properties");
        assertThat(body.get("correlation_id").asString()).isEqualTo(body.get("event_id").asString());
        assertThat(body.get("properties").size()).isZero();
        assertThat(body).isEqualTo(logged(topic("uc002.note"), body.get("event_id").asString())
                .value());
    }

    @Test
    @UseCase(id = "UC-002", businessRules = { "BR-002" })
    void reads_an_occurred_time_without_a_time_zone_as_utc() throws Exception {
        var eventId = published(query("event-type", "uc002.note", "producer", "ops",
                "occurred-at", "2026-03-01T10:15:30"), "");

        var event = logged(topic("uc002.note"), eventId).value();
        assertThat(Instant.parse(event.get("occurred_at").asString()))
                .isEqualTo(Instant.parse("2026-03-01T10:15:30Z"));
    }

    @Test
    @UseCase(id = "UC-002", businessRules = { "BR-003", "BR-018" })
    void joins_the_values_of_a_repeated_property_with_commas()
            throws Exception {
        var eventId = published(query("event-type", "uc002.note", "producer", "ops",
                "region", "eu", "zone", "a,b", "region", "us", "region", "af"), "");

        var event = logged(topic("uc002.note"), eventId).value();
        // A property that occurs one time keeps a comma in its value.
        var properties = JSON.convertValue(event.get("properties"), Map.class);
        assertThat(properties).containsOnlyKeys("region", "zone");
        assertThat(properties.get("zone")).isEqualTo("a,b");
        // The order of the values is not defined (BR-003).
        assertThat(((String) properties.get("region")).split(","))
                .containsExactlyInAnyOrder("eu", "us", "af");
    }

    @Test
    @UseCase(id = "UC-002", businessRules = { "BR-001", "BR-004", "BR-010" },
            requirements = { "C-010" })
    void gives_each_publish_a_new_identity_that_sorts_by_time_and_keeps_the_order()
            throws Exception {
        var request = query("event-type", "uc002.note", "producer", "ops",
                "correlation-id", "uc002-same");

        var first = published(request, "{\"n\": 1}");
        var second = published(request, "{\"n\": 1}");

        // The same request two times is two events (BR-010).
        assertThat(second).isNotEqualTo(first);
        assertThat(second).isGreaterThan(first);
        var log = log(topic("uc002.note")).stream().map(m -> m.value().get("event_id")
                .asString()).toList();
        assertThat(log.indexOf(first)).isNotNegative().isLessThan(log.indexOf(second));
    }

    @Test
    @UseCase(id = "UC-002", businessRules = { "BR-014" })
    void keeps_the_retention_of_the_topic_and_deletes_no_event_when_it_publishes()
            throws Exception {
        var topic = topic("uc002.note");
        var minutes = (int) Math.ceil(
                registry.find("uc002.note").getLast().retention().toSeconds() / 60.0);

        var first = published(query("event-type", "uc002.note", "producer", "ops"), "");
        var second = published(query("event-type", "uc002.note", "producer", "ops"), "");

        try (var admin = admin()) {
            var retention = admin.topicPolicies().getRetention(topic, true);
            // UC-001 sets the retention. A publish does not shorten or unset it.
            assertThat(retention).isNotNull();
            assertThat(retention.getRetentionTimeInMinutes()).isGreaterThanOrEqualTo(minutes);
        }
        assertThat(log(topic)).extracting(message -> message.value().get("event_id").asString())
                .contains(first, second);
    }

    @Test
    @UseCase(id = "UC-002", businessRules = { "BR-013" })
    void keeps_the_last_two_events_of_the_topic_in_the_map() {
        var request = query("event-type", "uc002.note", "producer", "ops");

        published(request, "");
        var second = published(request, "");
        var third = published(request, "");

        assertThat(lastEvents.of(topic("uc002.note")))
                .extracting(LastEvents.LastEvent::eventId).containsExactly(second, third);
    }

    @Test
    @UseCase(id = "UC-002", businessRules = { "BR-017" })
    void accepts_any_json_payload_and_no_payload_when_the_event_type_has_no_schema()
            throws Exception {
        for (var payload : List.of("[1, 2]", "\"text\"", "7", "{\"a\": {\"b\": 1}}")) {
            var eventId = published(query("event-type", "uc002.note", "producer", "ops"),
                    payload);
            assertThat(logged(topic("uc002.note"), eventId).value().get("payload"))
                    .as(payload).isEqualTo(JSON.readTree(payload));
        }
    }

    @Test
    @UseCase(id = "UC-002", businessRules = { "BR-017" })
    void treats_a_null_payload_as_no_payload_when_the_event_type_has_no_schema()
            throws Exception {
        var eventId = published(query("event-type", "uc002.note", "producer", "ops"), "null");

        var payload = logged(topic("uc002.note"), eventId).value().get("payload");
        assertThat(payload == null || payload.isNull()).as("the event has no payload").isTrue();
    }

    @Test
    @UseCase(id = "UC-002", businessRules = { "BR-002", "BR-016" })
    void accepts_a_producer_name_and_a_correlation_identity_of_100_characters()
            throws Exception {
        var owner = "o".repeat(100);
        var correlationId = "c".repeat(100);

        var eventId = published(query("event-type", "uc002long", "producer", owner,
                "correlation-id", correlationId), "");

        var event = logged(topic("uc002long"), eventId).value();
        assertThat(event.get("producer").asString()).isEqualTo(owner);
        assertThat(event.get("correlation_id").asString()).isEqualTo(correlationId);
    }

    @Test
    @UseCase(id = "UC-002", businessRules = { "BR-005" }, requirements = { "C-008" })
    void accepts_an_event_below_the_message_size_limit() {
        var payload = "\"" + "a".repeat(MESSAGE_SIZE_LIMIT - 64 * 1024) + "\"";

        assertThat(publish(query("event-type", "uc002.large", "producer", "ops"), payload))
                .hasStatus(201);
    }

    // ----- A1: Event Type Is Unknown -----

    @Test
    @UseCase(id = "UC-002", scenario = "A1: Event Type Is Unknown",
            businessRules = { "BR-015" })
    void rejects_an_event_type_that_the_registry_does_not_hold() {
        var result = publish(query("event-type", "uc002.nothing", "producer", "ops"), "");

        rejected(result, 400, "uc002.nothing");
        assertThat(recorder.outcomes()).containsExactly("INVALID_INPUT");
    }

    // ----- A2: Required Field Is Missing -----

    @Test
    @UseCase(id = "UC-002", scenario = "A2: Required Field Is Missing",
            businessRules = { "BR-008", "BR-015", "BR-016" })
    void rejects_a_request_without_an_event_type() {
        rejected(publish(query("producer", "ops"), ""), 400, "event-type");
        assertThat(recorder.outcomes()).containsExactly("INVALID_INPUT");
    }

    @Test
    @UseCase(id = "UC-002", scenario = "A2: Required Field Is Missing",
            businessRules = { "BR-008", "BR-016" })
    void rejects_a_request_without_a_producer() {
        rejected(publish(query("event-type", "uc002.note"), ""), 400, "producer");
        rejected(publish(query("event-type", "uc002.note", "producer", ""), ""), 400,
                "producer");
    }

    // ----- A4: Property Name Is Reserved -----

    @ParameterizedTest
    @ValueSource(strings = { "event_id", "event_type", "event_version", "correlation_id",
            "occurred_at", "published_at", "ingested_at", "properties", "payload", "eventId",
            "eventType", "eventVersion", "correlationId", "occurredAt", "publishedAt",
            "ingestedAt" })
    @UseCase(id = "UC-002", scenario = "A4: Property Name Is Reserved",
            businessRules = { "BR-009", "BR-015" })
    void rejects_a_property_with_the_name_of_an_event_field(String name) {
        var result = publish(query("event-type", "uc002.note", "producer", "ops", name, "x"),
                "");

        rejected(result, 400, name);
        assertThat(recorder.outcomes()).containsExactly("INVALID_INPUT");
    }

    @ParameterizedTest
    @ValueSource(strings = { "event-id", "event-version", "published-at", "ingested-at",
            "properties", "payload" })
    @UseCase(id = "UC-002", scenario = "A4: Property Name Is Reserved",
            businessRules = { "BR-018", "BR-015" })
    void rejects_a_request_parameter_that_gives_an_event_field_the_producer_cannot_set(
            String name) {
        var result = publish(query("event-type", "uc002.note", "producer", "ops", name, "x"),
                "");

        // The specification says the system names the property. It fixes no text, so the
        // report may name the parameter or its converted form.
        assertThat(result).hasStatus(400).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(detail(result)).containsAnyOf(name, PropertyNames.lowerCamelCase(name));
        assertThat(recorder.outcomes()).containsExactly("INVALID_INPUT");
    }

    // ----- BR-018: Conversion of the request parameter names -----

    @Test
    @UseCase(id = "UC-002", businessRules = { "BR-018", "BR-009" })
    void converts_a_kebab_case_parameter_name_to_a_lower_camel_case_property()
            throws Exception {
        var eventId = published(query("event-type", "uc002.note", "producer", "ops",
                "order-number", "42", "ship-to-city", "Oslo", "region", "eu"), "");

        var event = logged(topic("uc002.note"), eventId).value();
        assertThat(JSON.convertValue(event.get("properties"), Map.class)).isEqualTo(
                Map.of("orderNumber", "42", "shipToCity", "Oslo", "region", "eu"));
        // The four fields of the request are not properties.
        assertThat(event.get("producer").asString()).isEqualTo("ops");
    }

    @Test
    @UseCase(id = "UC-002", businessRules = { "BR-018", "BR-003" })
    void merges_two_parameters_that_give_the_same_name_after_the_conversion()
            throws Exception {
        var eventId = published(query("event-type", "uc002.note", "producer", "ops",
                "a-b", "1", "aB", "2", "a-b", "3"), "");

        var event = logged(topic("uc002.note"), eventId).value();
        var properties = JSON.convertValue(event.get("properties"), Map.class);
        assertThat(properties).containsOnlyKeys("aB");
        // The order of the values is not defined (BR-003).
        assertThat(((String) properties.get("aB")).split(","))
                .containsExactlyInAnyOrder("1", "2", "3");
    }

    @Test
    @UseCase(id = "UC-002", scenario = "A12: Field Is Not Valid",
            businessRules = { "BR-018", "BR-003", "BR-015" })
    void rejects_two_parameters_that_merge_when_one_value_has_a_comma() {
        var result = publish(query("event-type", "uc002.note", "producer", "ops",
                "a-b", "1", "aB", "2,3"), "");

        assertThat(result).hasStatus(400).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(detail(result)).containsAnyOf("aB", "a-b");
        assertThat(recorder.outcomes()).containsExactly("INVALID_INPUT");
    }

    @ParameterizedTest
    @ValueSource(strings = { "-", "--" })
    @UseCase(id = "UC-002", scenario = "A12: Field Is Not Valid",
            businessRules = { "BR-018", "BR-015" })
    void rejects_a_parameter_whose_name_is_empty_after_the_conversion(String name) {
        var result = publish(query("event-type", "uc002.note", "producer", "ops", name, "x"),
                "");

        assertThat(result).hasStatus(400).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(recorder.outcomes()).containsExactly("INVALID_INPUT");
    }

    // ----- A5: Event Is Too Large -----

    @Test
    @UseCase(id = "UC-002", scenario = "A5: Event Is Too Large",
            businessRules = { "BR-005", "BR-015" }, requirements = { "C-008" })
    void rejects_an_event_above_the_message_size_limit_and_names_the_limit() throws Exception {
        var payload = "\"" + "a".repeat(MESSAGE_SIZE_LIMIT) + "\"";

        var result = publish(query("event-type", "uc002.large", "producer", "ops"), payload);

        rejected(result, 400, String.valueOf(MESSAGE_SIZE_LIMIT));
        assertThat(recorder.outcomes()).containsExactly("INVALID_INPUT");
        // Post-F-1: the event log holds no event of this request.
        assertThat(log(topic("uc002.large"))).noneSatisfy(message -> assertThat(
                message.value().path("payload").asString("").length())
                .isGreaterThanOrEqualTo(MESSAGE_SIZE_LIMIT));
    }

    @Test
    @UseCase(id = "UC-002", scenario = "A5: Event Is Too Large",
            businessRules = { "BR-005" }, requirements = { "C-008" })
    void counts_the_properties_toward_the_message_size() {
        // The payload alone is below the limit (see the accepted case above).
        var payload = "\"" + "a".repeat(MESSAGE_SIZE_LIMIT - 64 * 1024) + "\"";

        var result = publish(query("event-type", "uc002.large", "producer", "ops",
                "notes", "n".repeat(128 * 1024)), payload);

        rejected(result, 400, String.valueOf(MESSAGE_SIZE_LIMIT));
    }

    // ----- A6: Event Log Is Full, and A7: Event Log Does Not Acknowledge -----

    @Test
    @UseCase(id = "UC-002", scenario = "A6: Event Log Is Full",
            businessRules = { "BR-007", "BR-014", "BR-015" })
    void holds_the_producer_while_the_event_log_is_full_and_places_the_event_when_space_is_free()
            throws Exception {
        var topic = topic("uc002.held");
        fill(topic);

        var request = CompletableFuture.supplyAsync(
                () -> publish(query("event-type", "uc002.held", "producer", "ops"), ""));
        // The system holds the event producer and does not reject the event.
        Thread.sleep(3_000);
        assertThat(request).isNotDone();
        try (var admin = admin()) {
            for (var subscription : admin.topics().getSubscriptions(topic)) {
                admin.topics().skipAllMessages(topic, subscription);
            }
        }

        var result = request.get(SEND_TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        assertThat(result).hasStatus(201);
        var eventId = JSON.readTree(result.getResponse().getContentAsString())
                .get("event_id").asString();
        assertThat(logged(topic, eventId).value().get("event_type").asString())
                .isEqualTo("uc002.held");
        assertThat(lastEvents.of(topic)).extracting(LastEvents.LastEvent::eventId)
                .contains(eventId);
        assertThat(recorder.outcomes()).containsExactly("SUCCESS");
    }

    @Test
    @UseCase(id = "UC-002", scenario = "A7: Event Log Does Not Acknowledge",
            businessRules = { "BR-007", "BR-014", "BR-015" })
    void tells_the_producer_that_the_placement_is_not_confirmed_after_the_send_timeout()
            throws Exception {
        var topic = topic("uc002.timeout");
        fill(topic);
        var before = lastEvents.of(topic);
        var start = System.nanoTime();

        var result = publish(query("event-type", "uc002.timeout", "producer", "ops"), "");

        var waited = Duration.ofNanos(System.nanoTime() - start);
        assertThat(waited).isBetween(SEND_TIMEOUT, SEND_TIMEOUT.multipliedBy(2));
        assertThat(result).hasStatus(503)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(detail(result)).contains("not confirmed");
        // The map holds no event that the event log did not acknowledge.
        assertThat(lastEvents.of(topic)).isEqualTo(before);
        // The event log holds no event of the request.
        assertThat(log(topic)).extracting(message -> message.value().get("event_type").asString())
                .doesNotContain("uc002.timeout");
        assertThat(recorder.outcomes()).containsExactly("FAILED");
        assertTimestampAndDuration(Instant.now().minus(SEND_TIMEOUT.multipliedBy(3)));
    }

    @Test
    @UseCase(id = "UC-002", scenario = "Failure Postcondition Post-F-2",
            businessRules = { "BR-007" })
    void keeps_an_acknowledged_event_after_a_later_event_of_the_topic_fails() throws Exception {
        var topic = topic("uc002.survivor");
        var first = publish(query("event-type", "uc002.survivor", "producer", "ops"), "");
        assertThat(first).hasStatus(201);
        var eventId = JSON.readTree(first.getResponse().getContentAsString())
                .get("event_id").asString();

        // A5 applies to the later event: the event log refuses it on the same topic.
        var payload = "\"" + "a".repeat(MESSAGE_SIZE_LIMIT) + "\"";
        var second = publish(query("event-type", "uc002.survivor", "producer", "ops"), payload);

        rejected(second, 400, String.valueOf(MESSAGE_SIZE_LIMIT));
        // No event that the event log acknowledged is lost.
        assertThat(logged(topic, eventId).value().get("event_type").asString())
                .isEqualTo("uc002.survivor");
    }

    // ----- A9: Event Producer Is Not the Owner -----

    @Test
    @UseCase(id = "UC-002", scenario = "A9: Event Producer Is Not the Owner",
            businessRules = { "BR-012", "BR-015" })
    void rejects_a_producer_that_is_not_the_owner_with_a_permission_error() throws Exception {
        var topic = topic("uc002.note");
        var before = lastEvents.of(topic);

        var result = publish(query("event-type", "uc002.note", "producer", "shop",
                "correlation-id", "uc002-not-owner"), "");

        rejected(result, 403, "uc002.note");
        assertThat(recorder.outcomes()).containsExactly("INVALID_INPUT");
        assertThat(lastEvents.of(topic)).isEqualTo(before);
        // The event log holds no event of a producer that is not the owner.
        assertThat(log(topic)).noneSatisfy(message -> assertThat(message.value()
                .get("correlation_id").asString()).isEqualTo("uc002-not-owner"));
    }

    // ----- A11: Payload Does Not Match the Schema -----

    @ParameterizedTest
    @ValueSource(strings = { "{not json", "{\"order\": \"A-1\"} trailing" })
    @UseCase(id = "UC-002", scenario = "A11: Payload Does Not Match the Schema",
            businessRules = { "BR-015", "BR-017" })
    void rejects_a_payload_that_is_not_json(String payload) {
        rejected(publish(query("event-type", "uc002.note", "producer", "ops"), payload), 400,
                "uc002.note");
        assertThat(recorder.outcomes()).containsExactly("INVALID_INPUT");
    }

    @Test
    @UseCase(id = "UC-002", scenario = "A11: Payload Does Not Match the Schema",
            businessRules = { "BR-017" })
    void rejects_a_payload_that_does_not_match_the_schema_and_names_each_violation() {
        var result = publish(query("event-type", "shop.order.placed", "producer", "shop"),
                "{\"order\": 7}");

        rejected(result, 400, "shop.order.placed", "order");
    }

    @Test
    @UseCase(id = "UC-002", scenario = "A11: Payload Does Not Match the Schema",
            businessRules = { "BR-017" })
    void rejects_an_event_without_a_payload_when_the_event_type_has_a_schema() {
        rejected(publish(query("event-type", "shop.order.placed", "producer", "shop"), ""),
                400, "shop.order.placed");
    }

    // ----- A12: Field Is Not Valid -----

    @ParameterizedTest
    @ValueSource(strings = { "o:ps", "o/ps", "o ps", "o\tps" })
    @UseCase(id = "UC-002", scenario = "A12: Field Is Not Valid",
            businessRules = { "BR-015", "BR-016" })
    void rejects_a_producer_name_with_a_forbidden_character(String producer) {
        rejected(publish(query("event-type", "uc002.note", "producer", producer), ""), 400,
                "producer");
        assertThat(recorder.outcomes()).containsExactly("INVALID_INPUT");
    }

    @Test
    @UseCase(id = "UC-002", scenario = "A12: Field Is Not Valid",
            businessRules = { "BR-016" })
    void rejects_a_producer_name_of_101_characters() {
        rejected(publish(query("event-type", "uc002long", "producer", "o".repeat(101)), ""),
                400, "producer");
    }

    @Test
    @UseCase(id = "UC-002", scenario = "A12: Field Is Not Valid",
            businessRules = { "BR-002" })
    void rejects_a_correlation_identity_that_is_empty_or_has_101_characters() {
        rejected(publish(query("event-type", "uc002.note", "producer", "ops",
                "correlation-id", ""), ""), 400, "correlation-id");
        rejected(publish(query("event-type", "uc002.note", "producer", "ops",
                "correlation-id", "c".repeat(101)), ""), 400, "correlation-id");
    }

    @ParameterizedTest
    @ValueSource(strings = { "yesterday", "2026-13-01T10:15:30Z", "2026-03-01",
            "10:15:30" })
    @UseCase(id = "UC-002", scenario = "A12: Field Is Not Valid",
            businessRules = { "BR-002" })
    void rejects_an_occurred_time_that_is_not_an_iso_8601_date_and_time(String value) {
        rejected(publish(query("event-type", "uc002.note", "producer", "ops",
                "occurred-at", value), ""), 400, "occurred-at");
    }

    @ParameterizedTest
    @ValueSource(strings = { "event-type", "producer", "correlation-id", "occurred-at" })
    @UseCase(id = "UC-002", scenario = "A12: Field Is Not Valid",
            businessRules = { "BR-018" })
    void rejects_a_request_that_gives_a_field_two_times(String field) {
        var values = new ArrayList<>(List.of("event-type", "uc002.note", "producer", "ops",
                "correlation-id", "uc002-twice", "occurred-at", "2026-03-01T10:15:30Z"));
        values.add(field);
        values.add(values.get(values.indexOf(field) + 1));

        rejected(publish(query(values.toArray(String[]::new)), ""), 400, field);
    }

    @Test
    @UseCase(id = "UC-002", scenario = "A12: Field Is Not Valid",
            businessRules = { "BR-003", "BR-015" })
    void rejects_a_repeated_property_that_has_a_value_with_a_comma() {
        var result = publish(query("event-type", "uc002.note", "producer", "ops",
                "region", "eu", "region", "us,west"), "");

        rejected(result, 400, "region");
        assertThat(recorder.outcomes()).containsExactly("INVALID_INPUT");
    }

    // ----- BR-016: Order of the checks -----

    @Test
    @UseCase(id = "UC-002", scenario = "A2: Required Field Is Missing",
            businessRules = { "BR-016" })
    void reports_a_missing_field_before_the_form_of_a_field() {
        var result = publish(query("producer", "o:ps"), "");

        rejected(result, 400, "event-type");
        assertThat(detail(result)).doesNotContain("o:ps");
    }

    @Test
    @UseCase(id = "UC-002", scenario = "A12: Field Is Not Valid",
            businessRules = { "BR-016" })
    void reports_the_form_of_a_field_before_the_event_type() {
        var result = publish(query("event-type", "uc002.nothing", "producer", "o:ps"), "");

        rejected(result, 400, "producer");
        assertThat(detail(result)).doesNotContain("uc002.nothing");
    }

    @Test
    @UseCase(id = "UC-002", scenario = "A1: Event Type Is Unknown",
            businessRules = { "BR-016" })
    void reports_the_event_type_before_the_owner() {
        rejected(publish(query("event-type", "uc002.nothing", "producer", "shop"), ""), 400,
                "uc002.nothing");
    }

    // ----- A12: BR-016 order, BR-002 year, BR-017 duplicates -----

    @Test
    @UseCase(id = "UC-002", scenario = "A12: Field Is Not Valid",
            businessRules = { "BR-016", "BR-003" })
    void reports_a_repeated_property_with_a_comma_before_an_unknown_event_type() {
        var result = publish(query("event-type", "uc002.nothing", "producer", "ops",
                "region", "eu", "region", "us,west"), "");

        rejected(result, 400, "region");
        assertThat(detail(result)).doesNotContain("uc002.nothing");
        assertThat(recorder.outcomes()).containsExactly("INVALID_INPUT");
    }

    @Test
    @UseCase(id = "UC-002", scenario = "A12: Field Is Not Valid",
            businessRules = { "BR-016", "BR-018" })
    void reports_an_empty_property_name_before_an_unknown_event_type() {
        var result = publish(query("event-type", "uc002.nothing", "producer", "ops", "-", "x"),
                "");

        assertThat(result).hasStatus(400).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(detail(result)).doesNotContain("uc002.nothing");
    }

    @Test
    @UseCase(id = "UC-002", scenario = "A9: Event Producer Is Not the Owner",
            businessRules = { "BR-016", "BR-012" })
    void reports_the_owner_before_a_reserved_property_name() {
        var result = publish(query("event-type", "uc002.note", "producer", "shop",
                "event_id", "x"), "");

        rejected(result, 403, "uc002.note");
        assertThat(detail(result)).doesNotContain("event_id");
    }

    @Test
    @UseCase(id = "UC-002", scenario = "A4: Property Name Is Reserved",
            businessRules = { "BR-016" })
    void reports_a_reserved_property_name_before_the_payload() {
        var result = publish(query("event-type", "shop.order.placed", "producer", "shop",
                "event_id", "x"), "{not json");

        rejected(result, 400, "event_id");
    }

    @ParameterizedTest
    @ValueSource(strings = { "0000-01-01T00:00:00Z", "9999-12-31T23:59:59Z",
            "0000-06-15T12:00:00", "9999-01-01T00:00:00+02:00" })
    @UseCase(id = "UC-002", businessRules = { "BR-002" })
    void accepts_an_occurred_time_with_a_year_from_0_to_9999(String value) throws Exception {
        var eventId = published(query("event-type", "uc002.note", "producer", "ops",
                "occurred-at", value), "");

        var event = logged(topic("uc002.note"), eventId).value();
        var expected = value.endsWith("Z") || value.contains("+")
                ? java.time.OffsetDateTime.parse(value).toInstant()
                : java.time.LocalDateTime.parse(value).toInstant(java.time.ZoneOffset.UTC);
        assertThat(Instant.parse(event.get("occurred_at").asString())).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = { "10000-01-01T00:00:00Z", "+10000-01-01T00:00:00Z",
            "-0001-01-01T00:00:00Z", "-2026-01-01T00:00:00Z" })
    @UseCase(id = "UC-002", scenario = "A12: Field Is Not Valid",
            businessRules = { "BR-002", "BR-015" })
    void rejects_an_occurred_time_with_a_year_outside_0_to_9999(String value)
            throws Exception {
        var counts = counts();

        var result = publish(query("event-type", "uc002.note", "producer", "ops",
                "occurred-at", value), "");

        rejected(result, 400, "occurred-at");
        assertThat(recorder.outcomes()).containsExactly("INVALID_INPUT");
        assertThat(counts()).isEqualTo(counts);
    }

    @ParameterizedTest
    @ValueSource(strings = { "{\"a\":1,\"a\":2}", "{\"o\":{\"b\":1,\"b\":1}}",
            "[{\"a\":1,\"a\":2}]" })
    @UseCase(id = "UC-002", scenario = "A11: Payload Does Not Match the Schema",
            businessRules = { "BR-017", "BR-015" })
    void rejects_a_payload_that_gives_a_member_name_two_times_in_one_object(String payload)
            throws Exception {
        var counts = counts();

        rejected(publish(query("event-type", "uc002.note", "producer", "ops"), payload), 400,
                "uc002.note");
        assertThat(recorder.outcomes()).containsExactly("INVALID_INPUT");
        assertTimestampAndDuration(Instant.now().minusSeconds(60));
        assertThat(counts()).isEqualTo(counts);
    }

    @Test
    @UseCase(id = "UC-002", businessRules = { "BR-017" })
    void accepts_the_same_member_name_in_two_different_objects() throws Exception {
        var payload = "{\"a\":{\"x\":1},\"b\":{\"x\":2}}";

        var eventId = published(query("event-type", "uc002.note", "producer", "ops"), payload);

        assertThat(logged(topic("uc002.note"), eventId).value().get("payload"))
                .isEqualTo(JSON.readTree(payload));
    }

    @Test
    @UseCase(id = "UC-002", scenario = "A11: Payload Does Not Match the Schema",
            businessRules = { "BR-017" })
    void rejects_a_null_payload_when_the_event_type_has_a_schema() {
        rejected(publish(query("event-type", "shop.order.placed", "producer", "shop"),
                "null"), 400, "shop.order.placed");
    }

    @Test
    @UseCase(id = "UC-002", scenario = "A11: Payload Does Not Match the Schema",
            businessRules = { "BR-017" })
    void rejects_a_null_payload_also_when_the_schema_allows_null() throws Exception {
        var counts = counts();

        rejected(publish(query("event-type", "uc002.nullable", "producer", "ops"), "null"),
                400, "uc002.nullable", "no payload");
        assertThat(recorder.outcomes()).containsExactly("INVALID_INPUT");
        assertTimestampAndDuration(Instant.now().minusSeconds(60));
        assertThat(counts()).isEqualTo(counts);
    }

    // ----- Failure postconditions: the event log holds no event of a rejected request -----

    @Test
    @UseCase(id = "UC-002", businessRules = { "BR-015" })
    void places_no_event_in_the_event_log_for_a_rejected_request() throws Exception {
        var counts = counts();
        var note = topic("uc002.note");
        var lastBefore = lastEvents.of(note);
        var requests = List.of(
                // A1
                query("event-type", "uc002.nothing", "producer", "ops",
                        "correlation-id", "uc002-rejected"),
                // A4
                query("event-type", "uc002.note", "producer", "ops", "event_id", "x",
                        "correlation-id", "uc002-rejected"),
                // A9
                query("event-type", "uc002.note", "producer", "shop",
                        "correlation-id", "uc002-rejected"),
                // A11
                query("event-type", "uc002.note", "producer", "ops",
                        "correlation-id", "uc002-rejected"),
                // A12
                query("event-type", "uc002.note", "producer", "o:ps",
                        "correlation-id", "uc002-rejected"));
        var payloads = List.of("", "", "", "{\"a\":1,\"a\":2}", "");

        for (int i = 0; i < requests.size(); i++) {
            assertThat(publish(requests.get(i), payloads.get(i))).as(requests.get(i))
                    .hasStatus(i == 2 ? 403 : 400);
        }

        assertThat(recorder.outcomes()).containsOnly("INVALID_INPUT").hasSize(5);
        assertThat(counts()).isEqualTo(counts);
        assertThat(log(note)).noneSatisfy(message -> assertThat(message.value()
                .get("correlation_id").asString()).isEqualTo("uc002-rejected"));
        assertThat(lastEvents.of(note)).isEqualTo(lastBefore);
    }

    // ----- Success postcondition Post-S-2: no way to change or delete an event -----

    @Test
    @UseCase(id = "UC-002", scenario = "Success Postcondition Post-S-2",
            businessRules = { "BR-014" })
    void offers_no_route_to_change_or_delete_a_published_event() throws Exception {
        var eventId = published(query("event-type", "uc002.note", "producer", "ops",
                "correlation-id", "uc002-immutable"), "{\"n\": 1}");
        var counts = counts();
        var topic = topic("uc002.note");
        var before = logged(topic, eventId);
        var lastBefore = lastEvents.of(topic);

        for (var method : List.of(HttpMethod.DELETE, HttpMethod.PUT, HttpMethod.PATCH)) {
            for (var path : List.of("/api/events", "/api/events/" + eventId)) {
                var query = query("event-type", "uc002.note", "producer", "ops",
                        "correlation-id", "uc002-immutable");
                var result = mvc.method(method).uri(URI.create(path + "?" + query))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"n\": 2}".getBytes(StandardCharsets.UTF_8)).exchange();
                // The route does not exist: the status is not a success status.
                assertThat(result.getResponse().getStatus()).as(method + " " + path)
                        .isGreaterThanOrEqualTo(400);
            }
        }

        assertThat(counts()).isEqualTo(counts);
        var after = logged(topic, eventId);
        assertThat(after.value()).isEqualTo(before.value());
        assertThat(after.key()).isEqualTo(before.key());
        assertThat(lastEvents.of(topic)).isEqualTo(lastBefore);
    }

    // ----- Helpers -----

    // MockMvc does not decode a plus sign as a space, so a space gets the code %20.
    private static String encoded(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String query(String... pairs) {
        var parts = new ArrayList<String>();
        for (int i = 0; i < pairs.length; i += 2) {
            parts.add(encoded(pairs[i]) + "=" + encoded(pairs[i + 1]));
        }
        return String.join("&", parts);
    }

    private MvcTestResult publish(String query, String payload) {
        return mvc.post().uri(URI.create("/api/events?" + query))
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload.getBytes(StandardCharsets.UTF_8))
                .exchange();
    }

    /** Sends a request with a query string that the system reads without a change. */

    /** Counts the events in the topic of each event type that the test data holds. */
    private Map<String, Integer> counts() throws Exception {
        var counts = new java.util.TreeMap<String, Integer>();
        for (var type : List.of("shop.order.placed", "uc002.note", "uc002long", "uc002.large",
                "uc002.held", "uc002.timeout")) {
            var topic = topic(type);
            counts.put(topic, log(topic).size());
        }
        return counts;
    }

    /** Publishes an event that the system must accept, and gives its identity. */
    private String published(String query, String payload) {
        var result = publish(query, payload);
        assertThat(result).hasStatus(201);
        try {
            return JSON.readTree(result.getResponse().getContentAsString()).get("event_id")
                    .asString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void rejected(MvcTestResult result, int status, String... named) {
        assertThat(result).hasStatus(status)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        // The specification says what the report names. It fixes no text.
        assertThat(detail(result)).contains(named);
    }

    private static String detail(MvcTestResult result) {
        try {
            return JSON.readTree(result.getResponse().getContentAsString()).get("detail")
                    .asString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** BR-015: the record holds a timestamp and a duration. */
    private void assertTimestampAndDuration(Instant notBefore) {
        var record = recorder.records.getFirst();
        assertThat(record.timestamp()).isNotNull().isBetween(notBefore, Instant.now());
        assertThat(record.duration()).isNotNull().isGreaterThanOrEqualTo(Duration.ZERO);
    }

    private String topic(String eventType) {
        return registry.find(eventType).getLast().topic();
    }

    record Logged(String key, JsonNode value) {
    }

    /** Reads the whole topic from the event log. */
    private static List<Logged> log(String topic) throws Exception {
        var messages = new ArrayList<Logged>();
        try (var client = client();
                var reader = client.newReader(Schema.BYTES).topic(topic)
                        .startMessageId(MessageId.earliest).create()) {
            while (reader.hasMessageAvailable()) {
                var message = reader.readNext(5, TimeUnit.SECONDS);
                if (message == null) {
                    break;
                }
                messages.add(new Logged(message.getKey(), JSON.readTree(message.getValue())));
            }
        }
        return messages;
    }

    /** Gives the event with this identity from the event log. */
    private static Logged logged(String topic, String eventId) throws Exception {
        return log(topic).stream()
                .filter(message -> eventId.equals(message.value().get("event_id").asString()))
                .findFirst().orElseThrow(() -> new AssertionError(
                        "The event log of " + topic + " holds no event " + eventId));
    }

    /**
     * Fills the event log of the topic: a subscription keeps a backlog that is larger than
     * the backlog quota, and the quota holds each new producer.
     */
    private static void fill(String topic) throws Exception {
        try (var admin = admin()) {
            admin.topics().createSubscription(topic, "uc002-backlog", MessageId.latest);
            try (var client = client();
                    var producer = client.newProducer(new EventSchema()).topic(topic)
                            .create()) {
                for (int i = 0; i < 5; i++) {
                    producer.send(fillEvent(topic, i));
                }
            }
            admin.topicPolicies().setBacklogQuota(topic, BacklogQuota.builder()
                    .limitSize(1024)
                    .retentionPolicy(BacklogQuota.RetentionPolicy.producer_request_hold)
                    .build(), BacklogQuota.BacklogQuotaType.destination_storage);
            await().atMost(Duration.ofSeconds(30)).until(() -> admin.topicPolicies()
                    .getBacklogQuotaMap(topic)
                    .containsKey(BacklogQuota.BacklogQuotaType.destination_storage));
            await().atMost(Duration.ofSeconds(30)).until(
                    () -> admin.topics().getStats(topic).getBacklogSize() > 1024);
        }
    }

    private static byte[] fillEvent(String topic, int number) {
        ObjectNode event = JSON.createObjectNode()
                .put("event_id", "uc002-fill-" + topic.hashCode() + "-" + number)
                .put("event_type", "uc002.fill")
                .put("event_version", 1)
                .put("producer", "ops")
                .put("correlation_id", "uc002-fill")
                .put("occurred_at", Instant.now().toString())
                .put("published_at", Instant.now().toString());
        event.putObject("properties");
        event.putObject("payload").put("fill", "f".repeat(2048));
        return JSON.writeValueAsBytes(event);
    }

    private static PulsarClient client() throws Exception {
        return PulsarClient.builder().serviceUrl(TestcontainersConfiguration.properties()
                .get("spring.pulsar.client.service-url")).build();
    }

    private static PulsarAdmin admin() throws Exception {
        return PulsarAdmin.builder().serviceHttpUrl(TestcontainersConfiguration.properties()
                .get("spring.pulsar.admin.service-url")).build();
    }

    /** The schema of an event in the event log, so a fill event is like a real event. */
    private static final class EventSchema implements Schema<byte[]> {

        private static final String DEFINITION = """
                {"type":"record","name":"Event","namespace":"org.infosmid.event","fields":[
                  {"name":"event_id","type":"string"},
                  {"name":"event_type","type":"string"},
                  {"name":"event_version","type":"int"},
                  {"name":"producer","type":"string"},
                  {"name":"correlation_id","type":"string"},
                  {"name":"occurred_at","type":"string"},
                  {"name":"published_at","type":"string"},
                  {"name":"properties","type":{"type":"map","values":"string"}}
                ]}""";

        private static final SchemaInfo INFO = SchemaInfo.builder().name("Event")
                .type(SchemaType.JSON)
                .schema(DEFINITION.getBytes(StandardCharsets.UTF_8)).build();

        @Override
        public byte[] encode(byte[] message) {
            return message;
        }

        @Override
        public byte[] decode(byte[] bytes) {
            return bytes;
        }

        @Override
        public SchemaInfo getSchemaInfo() {
            return INFO;
        }

        @Override
        public Schema<byte[]> clone() {
            return this;
        }
    }

    /** Keeps the outcome of each observability record of a publish. */
    static class Recorder implements ObservationHandler<Observation.Context> {

        /** The observability record: the outcome, the start timestamp and the duration. */
        record Record(String outcome, Instant timestamp, Duration duration) {
        }

        final List<Record> records = new CopyOnWriteArrayList<>();

        @Override
        public boolean supportsContext(Observation.Context context) {
            return "event.publish".equals(context.getName());
        }

        @Override
        public void onStart(Observation.Context context) {
            context.put(Instant.class, Instant.now());
            context.put(Long.class, System.nanoTime());
        }

        @Override
        public void onStop(Observation.Context context) {
            var outcome = context.getLowCardinalityKeyValue("outcome");
            records.add(new Record(outcome == null ? "none" : outcome.getValue(),
                    context.get(Instant.class),
                    Duration.ofNanos(System.nanoTime() - context.<Long>get(Long.class))));
        }

        List<String> outcomes() {
            return records.stream().map(Record::outcome).toList();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Records {

        @Bean
        Recorder uc002Recorder() {
            return new Recorder();
        }
    }
}

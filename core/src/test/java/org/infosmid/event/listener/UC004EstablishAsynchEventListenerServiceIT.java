package org.infosmid.event.listener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.SortOrder;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import org.apache.pulsar.client.api.MessageId;
import org.apache.pulsar.client.api.PulsarClient;
import org.apache.pulsar.client.api.Schema;
import org.infosmid.event.TestcontainersConfiguration;
import org.infosmid.event.model.Event;
import org.infosmid.event.model.EventListener;
import org.infosmid.event.model.EventResult;
import org.infosmid.event.model.EventService;
import org.infosmid.event.model.InvalidListenerException;
import org.infosmid.event.model.Listener;
import org.infosmid.event.model.PropertyCriterion;
import org.infosmid.event.model.PropertyOperator;
import org.infosmid.event.pulsar.EventLog;
import org.infosmid.event.usecase.UseCase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.pulsar.core.PulsarAdministration;

/**
 * UC-004 Establish Asynch Event Listener, through the service {@link EventListenerService}
 * with a real Pulsar and a real Elasticsearch. The test data is {@code uc001/event-types.json}:
 * the types {@code shop.order.created} (retry limit 3, timeout 30 s) and
 * {@code shop.order.cancelled} (retry limit 5, timeout 10 s, maximum age 1 day) share the topic
 * {@code uc001-orders}. Each test uses its own subscriber name and correlation identity.
 *
 * <p>Not covered: A2 and A6 need a Pulsar that fails, and the containers are shared.
 */
@SpringBootTest
@Import({ TestcontainersConfiguration.class, UC004EstablishAsynchEventListenerServiceIT.Records.class,
        UC004EstablishAsynchEventListenerServiceIT.MarkedFunctions.class,
        UC004EstablishAsynchEventListenerServiceIT.ListenerBean.class })
class UC004EstablishAsynchEventListenerServiceIT {

    private static final String NS = "persistent://public/default/";
    private static final String ORDERS = NS + "uc001-orders";
    private static final String CREATED = "shop.order.created";
    private static final String CANCELLED = "shop.order.cancelled";
    private static final String HEARTBEAT = "uc001-heartbeat";
    private static final Duration WAIT = Duration.ofSeconds(90);

    private static boolean sinksReady;

    @Autowired
    private EventListenerService service;

    @Autowired
    private EventService events;

    @Autowired
    private EventLog eventLog;

    @Autowired
    private ElasticsearchClient elasticsearch;

    @Autowired
    private PulsarAdministration pulsarAdministration;

    @Autowired
    private PulsarClient pulsar;

    @Autowired
    private Recorder recorder;

    private final List<EventListener> started = new ArrayList<>();

    private String subscriber;

    private String correlation;

    @BeforeEach
    void prepare() throws Exception {
        subscriber = "t" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        correlation = "c-" + subscriber;
        if (!sinksReady) {
            try (var admin = pulsarAdministration.createAdminClient()) {
                // The sinks of the topic and its status topic, and of the audit topic.
                for (var sink : List.of("uc001-orders-sink", "uc001-orders:status-sink",
                        "subscription:audit-sink")) {
                    await().atMost(WAIT).untilAsserted(() -> assertThat(admin.sinks()
                            .getSinkStatus("public", "default", sink).getNumRunning())
                            .as(sink).isEqualTo(1));
                }
            }
            sinksReady = true;
        }
    }

    @AfterEach
    void stopListeners() {
        started.forEach(service::stopListener);
    }

    // ----- Main success scenario -----

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-001", "BR-003", "BR-005", "BR-011", "BR-012",
            "BR-023" })
    void passes_the_matching_events_in_order_and_records_the_deliveries() throws Exception {
        var probe = start(probe().types(CREATED));
        var ids = List.of(publish(CREATED, Map.of()), publish(CREATED, Map.of()),
                publish(CREATED, Map.of()));

        await().atMost(WAIT).untilAsserted(() -> assertThat(probe.ids()).isEqualTo(ids));
        await().atMost(WAIT).untilAsserted(() -> assertThat(deliveries("DELIVERED")).hasSize(3));

        for (var row : deliveries("DELIVERED")) {
            assertThat(row).containsEntry("subscriber_id", subscriber)
                    .containsEntry("status_topic", ORDERS + ":status")
                    .containsEntry("attempt", 1).containsEntry("acknowledged", true);
            assertThat((String) row.get("subscription")).startsWith(subscriber + "-")
                    .doesNotContain(":", "/", " ");
        }
        var audit = auditRows();
        assertThat(audit).hasSize(1);
        assertThat(audit.getFirst()).containsEntry("change-type", "CREATE");
        assertThat(((String) audit.getFirst().get("id")).charAt(14)).as("UUIDv7").isEqualTo('7');
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-003", "BR-023" })
    void audit_record_holds_the_parts_of_the_query() throws Exception {
        start(probe().types(CREATED, CANCELLED).age(Duration.ofHours(1))
                .properties(new PropertyCriterion("region", PropertyOperator.GREATER_OR_EQUAL, "e"),
                        new PropertyCriterion("tier", "a"))
                .expressions("properties['region'] != null"));

        await().atMost(WAIT).untilAsserted(() -> assertThat(auditRows()).hasSize(1));
        var record = auditRows().getFirst();
        @SuppressWarnings("unchecked")
        var subscription = (Map<String, Object>) record.get("event-subscription");
        assertThat((String) subscription.get("name")).startsWith(subscriber + "-");
        assertThat(subscription).containsEntry("topic", "uc001-orders")
                .containsEntry("correlation-id", correlation).containsKey("age")
                .containsEntry("expressions", List.of("properties['region'] != null"));
        assertThat(subscription.get("event-types")).asList()
                .containsExactlyInAnyOrder(CREATED, CANCELLED);
        assertThat(subscription.get("properties")).asList().hasSize(2);
    }

    @Test
    @UseCase(id = "UC-004", scenario = "Main Success Scenario", businessRules = { "BR-007" })
    void a_batch_holds_at_most_the_batch_size_and_defaults_to_one() throws Exception {
        var batched = start(probe().types(CREATED).batch(3));
        var ids = new ArrayList<String>();
        for (int i = 0; i < 7; i++) {
            ids.add(publish(CREATED, Map.of()));
        }
        await().atMost(WAIT).untilAsserted(() -> assertThat(batched.ids()).isEqualTo(ids));
        assertThat(batched.batches).allSatisfy(size -> assertThat(size).isBetween(1, 3));
        assertThat(batched.batches.stream().mapToInt(Integer::intValue).sum()).isEqualTo(7);
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-007" })
    void without_a_batch_size_a_batch_holds_one_event() throws Exception {
        var probe = start(probe().types(CREATED));
        for (int i = 0; i < 4; i++) {
            publish(CREATED, Map.of());
        }
        await().atMost(WAIT).untilAsserted(() -> assertThat(probe.received).hasSize(4));
        assertThat(probe.batches).containsOnly(1);
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-006" })
    void ignores_and_acknowledges_a_message_that_does_not_pass() throws Exception {
        var probe = start(probe().types(CREATED));
        var other = publish(CANCELLED, Map.of(), "{\"order\":\"1\"}");
        var match = publish(CREATED, Map.of());

        await().atMost(WAIT).untilAsserted(() -> assertThat(probe.ids()).containsExactly(match));
        await().atMost(WAIT).untilAsserted(() -> assertThat(deliveries("IGNORED")).hasSize(1));
        assertThat(deliveries("IGNORED").getFirst()).containsEntry("event_id", other)
                .containsEntry("acknowledged", true);
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-006", "BR-019" })
    void an_event_type_list_is_an_or_condition() throws Exception {
        var probe = start(probe().types(CREATED, CANCELLED));
        var first = publish(CREATED, Map.of());
        var second = publish(CANCELLED, Map.of(), "{\"order\":\"1\"}");
        await().atMost(WAIT).untilAsserted(() -> assertThat(probe.ids())
                .containsExactly(first, second));
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-006", "BR-019" })
    void a_correlation_identity_must_be_equal() throws Exception {
        var probe = start(probe().types(CREATED));
        eventsWith("other-" + correlation);
        var match = publish(CREATED, Map.of());
        await().atMost(WAIT).untilAsserted(() -> assertThat(probe.ids()).containsExactly(match));
    }

    private void eventsWith(String otherCorrelation) {
        events.publish(CREATED, "shop", otherCorrelation, null, Map.of(), null);
    }

    static List<Arguments> criteria() {
        var eq = PropertyOperator.EQUAL;
        return List.of(
                // events: 0 eu/a, 1 us/b, 2 eu/c, 3 no region/a, 4 af/a
                Arguments.of("equal", List.of(new PropertyCriterion("region", "eu")), List.<String>of(),
                        List.of(0, 2)),
                Arguments.of("or on one name", List.of(new PropertyCriterion("region", eq, "eu"),
                        new PropertyCriterion("region", eq, "us")), List.<String>of(), List.of(0, 1, 2)),
                Arguments.of("and on two names", List.of(new PropertyCriterion("region", "eu"),
                        new PropertyCriterion("tier", "a")), List.<String>of(), List.of(0)),
                Arguments.of("not equal", List.of(new PropertyCriterion("region",
                        PropertyOperator.NOT_EQUAL, "eu")), List.<String>of(), List.of(1, 4)),
                Arguments.of("greater than", List.of(new PropertyCriterion("tier",
                        PropertyOperator.GREATER, "b")), List.<String>of(), List.of(2)),
                Arguments.of("greater or equal", List.of(new PropertyCriterion("tier",
                        PropertyOperator.GREATER_OR_EQUAL, "b")), List.<String>of(), List.of(1, 2)),
                Arguments.of("less than", List.of(new PropertyCriterion("tier",
                        PropertyOperator.LESS, "b")), List.<String>of(), List.of(0, 3, 4)),
                Arguments.of("less or equal", List.of(new PropertyCriterion("tier",
                        PropertyOperator.LESS_OR_EQUAL, "b")), List.<String>of(), List.of(0, 1, 3, 4)),
                Arguments.of("matches the whole value", List.of(new PropertyCriterion("region",
                        PropertyOperator.MATCHES, "e.")), List.<String>of(), List.of(0, 2)),
                Arguments.of("does not match a part", List.of(new PropertyCriterion("region",
                        PropertyOperator.MATCHES, "e")), List.<String>of(), List.<Integer>of()),
                Arguments.of("expression", List.<PropertyCriterion>of(),
                        List.of("properties['region'] == 'eu'"), List.of(0, 2)),
                Arguments.of("expression on the payload", List.<PropertyCriterion>of(),
                        List.of("payload['total'] > 3"), List.of(0, 1, 2, 3, 4)),
                Arguments.of("expressions are an and condition", List.<PropertyCriterion>of(),
                        List.of("properties['region'] == 'eu'", "properties['tier'] == 'c'"),
                        List.of(2)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("criteria")
    @UseCase(id = "UC-004", businessRules = { "BR-006", "BR-019" })
    void checks_the_property_criteria_and_expressions(String name,
            List<PropertyCriterion> properties, List<String> expressions, List<Integer> expected)
            throws Exception {
        var probe = start(probe().types(CREATED)
                .properties(properties.toArray(new PropertyCriterion[0]))
                .expressions(expressions.toArray(new String[0])));
        var ids = List.of(
                publish(CREATED, Map.of("region", "eu", "tier", "a"), "{\"total\":5}"),
                publish(CREATED, Map.of("region", "us", "tier", "b"), "{\"total\":5}"),
                publish(CREATED, Map.of("region", "eu", "tier", "c"), "{\"total\":5}"),
                publish(CREATED, Map.of("tier", "a"), "{\"total\":5}"),
                publish(CREATED, Map.of("region", "af", "tier", "a"), "{\"total\":5}"));

        await().atMost(WAIT).untilAsserted(() -> assertThat(
                deliveries("DELIVERED").size() + deliveries("IGNORED").size()).isEqualTo(5));
        assertThat(probe.ids()).isEqualTo(expected.stream().map(ids::get).toList());
    }

    // ----- Alternative flows -----

    static List<Arguments> invalidRegistrations() {
        var longName = "x".repeat(101);
        return List.of(
                Arguments.of("an empty subscriber name", "", Set.of(CREATED), "subscriber name"),
                Arguments.of("a colon in the name", "a:b", Set.of(CREATED), "subscriber name"),
                Arguments.of("a slash in the name", "a/b", Set.of(CREATED), "subscriber name"),
                Arguments.of("a space in the name", "a b", Set.of(CREATED), "subscriber name"),
                Arguments.of("a name of 101 characters", longName, Set.of(CREATED), "100"),
                Arguments.of("an unknown event type", "ok", Set.of("shop.unknown"),
                        "shop.unknown"),
                Arguments.of("event types on two topics", "ok", Set.of(CREATED, HEARTBEAT),
                        "more than one topic"),
                Arguments.of("no topic and no event type", "ok", Set.<String>of(), "no topic"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidRegistrations")
    @UseCase(id = "UC-004", scenario = "A1: Query Is Not Valid", businessRules = { "BR-018",
            "BR-020", "BR-017" })
    void rejects_a_registration_that_is_not_valid(String name, String subscriberName,
            Set<String> types, String part) {
        var invalid = probe().types(types.toArray(new String[0]));
        invalid.subscriber = subscriberName.equals("ok") ? subscriber : subscriberName;
        var before = recorder.count("event.listener.register", "INVALID_INPUT");

        assertThatThrownBy(() -> service.addListener(invalid))
                .isInstanceOf(InvalidListenerException.class).hasMessageContaining(part);

        assertThat(recorder.count("event.listener.register", "INVALID_INPUT"))
                .isEqualTo(before + 1);
        assertThat(subscriptions(invalid.subscriber)).isEmpty();
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A1: Query Is Not Valid", businessRules = { "BR-018",
            "BR-020", "BR-021" })
    void rejects_a_query_with_a_batch_size_a_topic_or_a_criterion_that_is_not_valid() {
        assertThatThrownBy(() -> service.addListener(probe().types(CREATED).batch(0)))
                .isInstanceOf(InvalidListenerException.class).hasMessageContaining("batch size");
        var wrongTopic = probe().types(CREATED);
        wrongTopic.topic = "uc001-heartbeat";
        assertThatThrownBy(() -> service.addListener(wrongTopic))
                .isInstanceOf(InvalidListenerException.class)
                .hasMessageContaining(CREATED);
        assertThatThrownBy(() -> service.addListener(probe().types(CREATED)
                .properties(new PropertyCriterion("region", PropertyOperator.MATCHES, "["))))
                .isInstanceOf(InvalidListenerException.class).hasMessageContaining("pattern");
        assertThatThrownBy(() -> service.addListener(probe().types(CREATED)
                .expressions("1 +")))
                .isInstanceOf(InvalidListenerException.class).hasMessageContaining("expression");
        assertThat(subscriptions(subscriber)).isEmpty();
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A1: Query Is Not Valid", businessRules = { "BR-018" })
    void accepts_a_subscriber_name_of_100_characters() {
        var edge = probe().types(CREATED);
        edge.subscriber = "x".repeat(100);
        start(edge);
        assertThat(subscriptions(edge.subscriber)).hasSize(1);
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A1: Query Is Not Valid", businessRules = { "BR-019" })
    void an_expression_has_at_most_1024_characters() {
        var allowed = "true" + " ".repeat(1020);
        var tooLong = "true" + " ".repeat(1021);
        start(probe().types(CREATED).expressions(allowed));
        assertThatThrownBy(() -> service.addListener(probe().types(CREATED).expressions(tooLong)))
                .isInstanceOf(InvalidListenerException.class).hasMessageContaining("1024");
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A1: Query Is Not Valid", businessRules = { "BR-021" })
    void the_age_is_limited_by_the_permitted_age_of_the_event_types() {
        start(probe().types(CANCELLED).age(Duration.ofDays(1)));
        assertThatThrownBy(() -> service.addListener(
                probe().types(CANCELLED).age(Duration.ofDays(1).plusSeconds(1))))
                .isInstanceOf(InvalidListenerException.class)
                .hasMessageContaining(Duration.ofDays(1).toString());
        // A query with several event types takes the largest permitted age.
        start(probe().types(CREATED, CANCELLED).age(Duration.ofDays(2)));
        assertThatThrownBy(() -> service.addListener(probe().types(CREATED, CANCELLED)
                .age(Duration.ofDays(30).plusSeconds(1))))
                .isInstanceOf(InvalidListenerException.class);
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A4: Registered Function Discards a Message",
            businessRules = { "BR-015" })
    void a_discard_acknowledges_the_message_with_the_status_discarded() throws Exception {
        var probe = start(probe().types(CREATED).behaviour(e -> EventResult.DISCARD));
        var id = publish(CREATED, Map.of());

        await().atMost(WAIT).untilAsserted(() -> assertThat(deliveries("DISCARDED")).hasSize(1));
        assertThat(deliveries("DISCARDED").getFirst()).containsEntry("event_id", id)
                .containsEntry("acknowledged", true);
        assertThat(probe.received).hasSize(1);
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A3: Registered Function Fails",
            businessRules = { "BR-008", "BR-015", "BR-024", "BR-017" })
    void retries_a_failed_event_and_moves_it_to_the_dead_letter_topic() throws Exception {
        var probe = start(probe().types(CREATED).behaviour(
                e -> "true".equals(e.properties().get("poison")) ? EventResult.FAIL
                        : EventResult.CONFIRM));
        var poison = publish(CREATED, Map.of("poison", "true"));
        var next = publish(CREATED, Map.of());

        await().atMost(WAIT).untilAsserted(() -> assertThat(deliveries("DEAD_LETTERED")).hasSize(1));
        await().atMost(WAIT).untilAsserted(() -> assertThat(probe.ids()).contains(next));
        var calls = probe.ids().stream().filter(poison::equals).count();
        var failed = deliveries("FAILED");
        assertThat(calls).isGreaterThanOrEqualTo(2);
        assertThat(failed).hasSize((int) calls);
        assertThat(failed.stream().map(r -> (Integer) r.get("attempt")).toList())
                .isSorted().doesNotHaveDuplicates();
        assertThat(deliveries("DEAD_LETTERED").getFirst()).containsEntry("event_id", poison);
        assertThat(deadLetters()).anyMatch(text -> text.contains(poison));
        assertThat(recorder.count("event.listener.delivery", "FAILED")).isPositive();
        // One message does not block the listener (BR-008).
        assertThat(deliveries("DELIVERED")).extracting(r -> r.get("event_id")).contains(next);
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A3: Registered Function Fails", businessRules = { "BR-008" })
    void a_function_that_throws_is_a_failure() throws Exception {
        start(probe().types(CREATED).behaviour(e -> {
            throw new IllegalStateException("broken");
        }));
        publish(CREATED, Map.of());
        await().atMost(WAIT).untilAsserted(() -> assertThat(deliveries("DEAD_LETTERED")).hasSize(1));
        assertThat(deliveries("FAILED")).isNotEmpty();
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A3: Registered Function Fails", businessRules = { "BR-008" })
    void the_retry_limit_comes_from_the_event_type() throws Exception {
        start(probe().types(CREATED, CANCELLED).behaviour(e -> EventResult.FAIL));
        var created = publish(CREATED, Map.of());
        var cancelled = publish(CANCELLED, Map.of(), "{\"order\":\"1\"}");

        await().atMost(WAIT).untilAsserted(() -> assertThat(deliveries("DEAD_LETTERED")).hasSize(2));
        var failures = deliveries("FAILED");
        long forCreated = failures.stream().filter(r -> created.equals(r.get("event_id"))).count();
        long forCancelled = failures.stream().filter(r -> cancelled.equals(r.get("event_id"))).count();
        assertThat(forCancelled).as("limit 5 against limit 3").isGreaterThan(forCreated);
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A3: Registered Function Fails", businessRules = { "BR-015" })
    void no_answer_within_the_acknowledgement_timeout_is_a_failure() throws Exception {
        var calls = new AtomicInteger();
        var finished = new AtomicInteger();
        var probe = start(probe().types(CANCELLED).behaviour(e -> {
            if (calls.incrementAndGet() == 1) {
                try {
                    Thread.sleep(Duration.ofSeconds(25));
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                finished.incrementAndGet();
            }
            return EventResult.CONFIRM;
        }));
        publish(CANCELLED, Map.of(), "{\"order\":\"1\"}");

        // The timeout of the type is 10 s. The first call still runs when the failure shows.
        await().atMost(WAIT).untilAsserted(() -> assertThat(deliveries("FAILED")).hasSize(1));
        assertThat(finished.get()).isZero();
        await().atMost(WAIT).untilAsserted(() -> assertThat(deliveries("DELIVERED")).hasSize(1));
        assertThat(probe.received.size()).isGreaterThanOrEqualTo(2);
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A5: Registered Function Is Slow", businessRules = { "BR-005" })
    void gives_the_function_no_more_events_than_it_can_take() throws Exception {
        var release = new CountDownLatch(1);
        var probe = start(probe().types(CREATED).behaviour(e -> {
            if (release.getCount() > 0) {
                try {
                    release.await();
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            return EventResult.CONFIRM;
        }));
        var first = publish(CREATED, Map.of());
        var second = publish(CREATED, Map.of());

        Thread.sleep(3000);
        assertThat(probe.ids()).containsExactly(first);
        assertThat(deliveries("DELIVERED")).isEmpty();
        release.countDown();
        await().atMost(WAIT).untilAsserted(() -> assertThat(probe.ids())
                .containsExactly(first, second));
        assertThat(probe.maxRunning.get()).isEqualTo(1);
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A9: Subscription Exists",
            businessRules = { "BR-002", "BR-004", "BR-021", "BR-022", "BR-023" })
    void uses_an_existing_subscription_at_its_position() throws Exception {
        var one = start(probe().types(CREATED));
        var first = publish(CREATED, Map.of());
        await().atMost(WAIT).untilAsserted(() -> assertThat(one.ids()).containsExactly(first));
        awaitNoBacklog();
        service.stopListener(one);
        assertThat(subscriptions(subscriber)).hasSize(1);
        var second = publish(CREATED, Map.of());

        var begin = Instant.now();
        var two = start(probe().types(CREATED).age(Duration.ofHours(1)));
        await().atMost(WAIT).untilAsserted(() -> assertThat(two.ids()).containsExactly(second));
        assertThat(Duration.between(begin, Instant.now())).isLessThan(Duration.ofSeconds(60));

        await().atMost(WAIT).untilAsserted(() -> assertThat(auditTypes())
                .containsExactly("CREATE", "RE-ESTABLISH"));
        assertThat(subscriptions(subscriber)).hasSize(1);
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A12: Subscriber Asks to Recreate the Subscription",
            businessRules = { "BR-004", "BR-021", "BR-023" })
    void recreates_the_subscription_and_sends_delete_then_create() throws Exception {
        var one = start(probe().types(CREATED));
        var first = publish(CREATED, Map.of());
        await().atMost(WAIT).untilAsserted(() -> assertThat(one.ids()).containsExactly(first));
        service.stopListener(one);

        var two = start(probe().types(CREATED).age(Duration.ofHours(1)).replay());
        await().atMost(WAIT).untilAsserted(() -> assertThat(two.ids()).containsExactly(first));
        await().atMost(WAIT).untilAsserted(() -> assertThat(auditTypes())
                .containsExactly("CREATE", "DELETE", "CREATE"));
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A12: Subscriber Asks to Recreate the Subscription",
            businessRules = { "BR-004" })
    void the_replay_indication_has_no_effect_without_a_subscription() {
        start(probe().types(CREATED).replay());
        await().atMost(WAIT).untilAsserted(() -> assertThat(auditTypes()).containsExactly("CREATE"));
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-003", "BR-010" })
    void listeners_with_the_same_name_and_query_share_one_subscription() throws Exception {
        var one = start(probe().types(CREATED, CANCELLED));
        var two = start(probe().types(CANCELLED, CREATED).age(Duration.ofHours(1)));
        assertThat(subscriptions(subscriber)).hasSize(1);
        var ids = new ArrayList<String>();
        for (int i = 0; i < 3; i++) {
            ids.add(publish(CREATED, Map.of()));
        }
        await().atMost(WAIT).untilAsserted(() -> {
            var all = new ArrayList<>(one.ids());
            all.addAll(two.ids());
            assertThat(all).containsAll(ids);
        });

        start(probe().types(CREATED, CANCELLED).expressions("true"));
        assertThat(subscriptions(subscriber)).hasSize(2);
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-018", "BR-021" })
    void the_age_applies_to_the_publish_time_when_the_subscription_is_created() throws Exception {
        var old = publish(CREATED, Map.of());
        Thread.sleep(3000);
        var short_ = start(probe().types(CREATED).age(Duration.ofSeconds(1)));
        var long_ = start(probe().types(CREATED).age(Duration.ofHours(1)), subscriber + "l");
        var none = start(probe().types(CREATED), subscriber + "n");
        var fresh = publish(CREATED, Map.of());

        await().atMost(WAIT).untilAsserted(() -> assertThat(long_.ids()).containsExactly(old, fresh));
        await().atMost(WAIT).untilAsserted(() -> assertThat(short_.ids()).containsExactly(fresh));
        await().atMost(WAIT).untilAsserted(() -> assertThat(none.ids()).containsExactly(fresh));
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A11: Event Type Is Unknown", businessRules = { "BR-006" })
    void an_unknown_event_type_gets_the_status_unknown() throws Exception {
        var probe = start(probe().topic("uc001-orders"));
        var now = Instant.now();
        var id = UUID.randomUUID().toString();
        eventLog.append("uc001-orders", new Event(id, "unknown.type", 1, "nobody", correlation,
                now, now, Map.of(), null));
        var next = publish(CREATED, Map.of());

        await().atMost(WAIT).untilAsserted(() -> assertThat(deliveries("UNKNOWN")).hasSize(1));
        assertThat(deliveries("UNKNOWN").getFirst()).containsEntry("event_id", id)
                .containsEntry("acknowledged", true);
        await().atMost(WAIT).untilAsserted(() -> assertThat(probe.ids()).containsExactly(next));
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A10: Expression Cannot Be Evaluated",
            businessRules = { "BR-026", "BR-008" })
    void an_expression_error_fails_the_delivery_and_ends_in_the_dead_letter_topic()
            throws Exception {
        var probe = start(probe().types(CREATED)
                .expressions("properties['missing'].length() > 0"));
        var id = publish(CREATED, Map.of());

        await().atMost(WAIT).untilAsserted(() -> assertThat(deliveries("DEAD_LETTERED")).hasSize(1));
        assertThat(probe.received).isEmpty();
        var failed = deliveries("FAILED");
        assertThat(failed).hasSizeGreaterThanOrEqualTo(2);
        assertThat(failed).allSatisfy(row -> assertThat(row.get("reason")).isNotNull());
        assertThat(recorder.count("event.listener.expression", "FAILED")).isPositive();
        assertThat(deadLetters()).anyMatch(text -> text.contains(id));
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-009" })
    void a_new_event_reaches_the_function_within_2000_ms_at_the_95th_percentile()
            throws Exception {
        var probe = start(probe().types(CREATED));
        for (int i = 0; i < 20; i++) {
            publish(CREATED, Map.of());
            Thread.sleep(100);
        }
        await().atMost(WAIT).untilAsserted(() -> assertThat(probe.received).hasSize(20));
        var latencies = new ArrayList<Long>();
        for (int i = 0; i < probe.received.size(); i++) {
            latencies.add(Duration.between(probe.received.get(i).publishedAt(),
                    probe.receivedAt.get(i)).toMillis());
        }
        latencies.sort(null);
        assertThat(latencies.get((int) Math.ceil(0.95 * latencies.size()) - 1))
                .isLessThanOrEqualTo(2000L);
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-017" })
    void publishes_an_observability_record_for_the_registration_and_the_processing()
            throws Exception {
        var registered = recorder.count("event.listener.register", "SUCCESS");
        var processed = recorder.count("event.listener.process", "SUCCESS");
        var probe = start(probe().types(CREATED));
        publish(CREATED, Map.of());
        await().atMost(WAIT).untilAsserted(() -> assertThat(probe.received).hasSize(1));
        await().atMost(WAIT).untilAsserted(() -> assertThat(
                recorder.count("event.listener.process", "SUCCESS")).isGreaterThan(processed));
        assertThat(recorder.count("event.listener.register", "SUCCESS")).isEqualTo(registered + 1);
        assertThat(recorder.count("event.listener.call", "SUCCESS")).isPositive();
    }

    // ----- Registration by marker and at start (BR-027, BR-028) -----

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-027", "BR-028" })
    void registers_a_function_with_the_marker_at_start() {
        var id = publish(CREATED, Map.of());

        await().atMost(WAIT).untilAsserted(() -> assertThat(MarkedFunctions.ids).contains(id));
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-027", "BR-003", "BR-023" })
    void the_audit_record_holds_the_values_of_the_marker() throws Exception {
        var listener = marked("auditedTypes");
        service.addListener(listener);
        started.add(listener);

        await().atMost(WAIT).untilAsserted(() -> assertThat(auditRows("audited-types-")).isNotEmpty());
        @SuppressWarnings("unchecked")
        var subscription = (Map<String, Object>) auditRows("audited-types-").getFirst()
                .get("event-subscription");
        assertThat(subscription).containsEntry("topic", "uc001-orders");
        assertThat(subscription.get("event-types")).asList().containsExactly(CREATED);
        assertThat(subscription).doesNotContainKeys("correlation-id", "properties", "expressions");
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-027", "BR-021" })
    void gives_the_age_of_the_marker_to_the_subscription() throws Exception {
        var listener = marked("auditedAge");
        service.addListener(listener);
        started.add(listener);

        await().atMost(WAIT).untilAsserted(() -> assertThat(auditRows("audited-age-")).isNotEmpty());
        @SuppressWarnings("unchecked")
        var subscription = (Map<String, Object>) auditRows("audited-age-").getFirst()
                .get("event-subscription");
        assertThat(subscription).containsEntry("topic", "uc001-orders").containsKey("age");
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-028" })
    void registers_a_bean_that_is_a_listener_at_start() throws Exception {
        var id = publish(CREATED, Map.of());

        await().atMost(WAIT).untilAsserted(() -> assertThat(ListenerBean.ids).contains(id));
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-027", "BR-007" })
    void a_marked_function_has_the_defaults_of_the_registration() throws Exception {
        var listener = marked("everything");

        assertThat(listener.subscriber()).isEqualTo("name");
        assertThat(listener.topic()).contains("uc001-orders");
        assertThat(listener.eventTypes()).containsExactlyInAnyOrder(CREATED, CANCELLED);
        assertThat(listener.age()).isEqualTo(Duration.ofMinutes(5));
        assertThat(listener.replaySubscription()).isTrue();
        var minimal = marked("minimal");
        assertThat(minimal.topic()).isEmpty();
        assertThat(minimal.eventTypes()).isEmpty();
        assertThat(minimal.age()).isEqualTo(Duration.ZERO);
        assertThat(minimal.replaySubscription()).isFalse();
        assertThat(minimal.batchSize()).isEqualTo(1);
        assertThat(minimal.correlationId()).isEmpty();
        assertThat(minimal.properties()).isEmpty();
        assertThat(minimal.expressions()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({ "30s,PT30S", "5m,PT5M", "2h,PT2H", "1d,PT24H", "PT30S,PT30S", "250,PT0.25S" })
    @UseCase(id = "UC-004", businessRules = { "BR-027" })
    void reads_the_age_as_a_simple_duration_or_an_iso_duration(String text, String expected)
            throws Exception {
        assertThat(markedWithAge(text).age()).isEqualTo(Duration.parse(expected));
    }

    @ParameterizedTest
    @ValueSource(strings = { "soon", "5 minutes", "PT", "-" })
    @UseCase(id = "UC-004", scenario = "A1: Query Is Not Valid", businessRules = { "BR-027" })
    void rejects_an_age_that_has_neither_form(String text) {
        assertThatThrownBy(() -> markedWithAge(text)).isInstanceOf(InvalidListenerException.class)
                .hasMessageContaining(text).hasMessageContaining("markedWithAge");
    }

    @ParameterizedTest
    @ValueSource(strings = { "noParameter", "wrongParameter", "twoParameters", "noResult",
            "wrongResult", "staticFunction" })
    @UseCase(id = "UC-004", scenario = "A1: Query Is Not Valid", businessRules = { "BR-027" })
    void rejects_a_marked_function_with_another_signature(String name) {
        assertThatThrownBy(() -> marked(name)).isInstanceOf(InvalidListenerException.class)
                .hasMessageContaining(name);
    }

    @ParameterizedTest
    @ValueSource(strings = { "withoutSubscriber", "twoSubscribers" })
    @UseCase(id = "UC-004", scenario = "A1: Query Is Not Valid", businessRules = { "BR-027" })
    void rejects_a_marker_without_one_subscriber_name(String name) {
        assertThatThrownBy(() -> marked(name)).isInstanceOf(InvalidListenerException.class)
                .hasMessageContaining(name);
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-027" })
    void accepts_the_subscriber_name_as_value_and_as_subscriber() throws Exception {
        assertThat(marked("sameName").subscriber()).isEqualTo("same");
        assertThat(marked("namedSubscriber").subscriber()).isEqualTo("named");
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A3: Registered Function Fails", businessRules = { "BR-027" })
    void passes_the_result_and_the_exception_of_a_marked_function() throws Exception {
        var event = new Event("e1", CREATED, 1, "shop", "c1", Instant.now(), Instant.now(),
                Map.of(), null);

        assertThat(marked("minimal").processEvent(event)).isEqualTo(EventResult.DISCARD);
        assertThatThrownBy(() -> marked("failing").processEvent(event))
                .isInstanceOf(IllegalStateException.class).hasMessage("the function fails");
    }

    private static SimpleEventListener marked(String name) throws Exception {
        return fromMethod(Samples.class.getDeclaredMethod(name, parameters(name)));
    }

    private static SimpleEventListener markedWithAge(String text) throws Exception {
        var method = Samples.class.getDeclaredMethod("markedWithAge", Event.class);
        var marker = method.getAnnotation(Listener.class);
        return SimpleEventListener.of(new Samples(), method, new Listener() {
            @Override
            public Class<? extends java.lang.annotation.Annotation> annotationType() {
                return Listener.class;
            }

            @Override
            public String value() {
                return marker.value();
            }

            @Override
            public String subscriber() {
                return "";
            }

            @Override
            public String topic() {
                return "";
            }

            @Override
            public String[] eventTypes() {
                return new String[0];
            }

            @Override
            public String age() {
                return text;
            }

            @Override
            public boolean replaySubscription() {
                return false;
            }
        });
    }

    private static SimpleEventListener fromMethod(Method method) {
        return SimpleEventListener.of(new Samples(), method, method.getAnnotation(Listener.class));
    }

    private static Class<?>[] parameters(String name) {
        return switch (name) {
            case "noParameter" -> new Class<?>[0];
            case "wrongParameter" -> new Class<?>[] { String.class };
            case "twoParameters" -> new Class<?>[] { Event.class, String.class };
            default -> new Class<?>[] { Event.class };
        };
    }

    // ----- Helpers -----

    private Probe probe() {
        var probe = new Probe();
        probe.subscriber = subscriber;
        probe.correlation = correlation;
        return probe;
    }

    private Probe start(Probe probe) {
        service.addListener(probe);
        started.add(probe);
        return probe;
    }

    private Probe start(Probe probe, String name) {
        probe.subscriber = name;
        return start(probe);
    }

    private String publish(String type, Map<String, String> properties) {
        return publish(type, properties, null);
    }

    private String publish(String type, Map<String, String> properties, String payload) {
        return events.publish(type, "shop", correlation, null, properties,
                payload == null ? null : payload.getBytes(StandardCharsets.UTF_8)).eventId();
    }

    private List<String> auditTypes() throws Exception {
        return auditRows().stream().map(r -> (String) r.get("change-type")).toList();
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private List<Map<String, Object>> auditRows() throws Exception {
        return auditRows(subscriber + "-");
    }

    private List<Map<String, Object>> auditRows(String prefix) throws Exception {
        elasticsearch.indices().refresh(r -> r.index("subscription-changes"));
        var response = elasticsearch.search(s -> s.index("subscription-changes").size(50)
                .sort(o -> o.field(f -> f.field("id").order(SortOrder.Asc)))
                .query(q -> q.prefix(p -> p.field("event-subscription.name")
                        .value(prefix))), Map.class);
        return response.hits().hits().stream().map(h -> (Map<String, Object>) h.source())
                .toList();
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private List<Map<String, Object>> deliveries(String status) {
        try {
            elasticsearch.indices().refresh(r -> r.index("event-deliveries"));
            var response = elasticsearch.search(s -> s.index("event-deliveries").size(100)
                    .sort(o -> o.field(f -> f.field("attempt").order(SortOrder.Asc)))
                    .query(q -> q.bool(b -> b
                            .filter(f -> f.term(t -> t.field("subscriber_id").value(subscriber)))
                            .filter(f -> f.term(t -> t.field("status").value(status))))),
                    Map.class);
            return response.hits().hits().stream().map(h -> (Map<String, Object>) h.source())
                    .toList();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Waits until Pulsar holds the acknowledgement of each message of the subscription. */
    private void awaitNoBacklog() {
        await().atMost(WAIT).untilAsserted(() -> {
            try (var admin = pulsarAdministration.createAdminClient()) {
                var stats = admin.topics().getStats(ORDERS).getSubscriptions();
                var name = subscriptions(subscriber).getFirst();
                assertThat(stats.get(name).getMsgBacklog()).isZero();
            }
        });
    }

    private List<String> subscriptions(String name) {
        try (var admin = pulsarAdministration.createAdminClient()) {
            return admin.topics().getSubscriptions(ORDERS).stream()
                    .filter(s -> s.startsWith(name + "-")).toList();
        } catch (Exception e) {
            return List.of();
        }
    }

    private List<String> deadLetters() throws Exception {
        var found = new ArrayList<String>();
        try (var reader = pulsar.newReader(Schema.BYTES).topic(ORDERS + ":dlq")
                .startMessageId(MessageId.earliest).create()) {
            while (reader.hasMessageAvailable()) {
                found.add(new String(reader.readNext().getValue()));
            }
        }
        return found;
    }

    /** The registered function of a test. */
    static final class Probe implements EventListener {

        String subscriber;
        String correlation;
        String topic;
        Duration age = Duration.ZERO;
        boolean replay;
        Set<String> types = Set.of();
        List<PropertyCriterion> properties = List.of();
        List<String> expressions = List.of();
        int batch = 1;
        volatile Function<Event, EventResult> behaviour = e -> EventResult.CONFIRM;
        final List<Event> received = new CopyOnWriteArrayList<>();
        final List<Instant> receivedAt = new CopyOnWriteArrayList<>();
        final List<Integer> batches = new CopyOnWriteArrayList<>();
        final AtomicInteger running = new AtomicInteger();
        final AtomicInteger maxRunning = new AtomicInteger();

        Probe types(String... names) {
            types = new LinkedHashSet<>(List.of(names));
            return this;
        }

        Probe topic(String name) {
            topic = name;
            return this;
        }

        Probe age(Duration value) {
            age = value;
            return this;
        }

        Probe replay() {
            replay = true;
            return this;
        }

        Probe batch(int size) {
            batch = size;
            return this;
        }

        Probe properties(PropertyCriterion... criteria) {
            properties = List.of(criteria);
            return this;
        }

        Probe expressions(String... values) {
            expressions = List.of(values);
            return this;
        }

        Probe behaviour(Function<Event, EventResult> value) {
            behaviour = value;
            return this;
        }

        List<String> ids() {
            return received.stream().map(Event::eventId).toList();
        }

        @Override
        public String subscriber() {
            return subscriber;
        }

        @Override
        public Duration age() {
            return age;
        }

        @Override
        public boolean replaySubscription() {
            return replay;
        }

        @Override
        public java.util.Optional<String> topic() {
            return java.util.Optional.ofNullable(topic);
        }

        @Override
        public Set<String> eventTypes() {
            return types;
        }

        @Override
        public java.util.Optional<String> correlationId() {
            return java.util.Optional.ofNullable(correlation);
        }

        @Override
        public List<PropertyCriterion> properties() {
            return properties;
        }

        @Override
        public List<String> expressions() {
            return expressions;
        }

        @Override
        public int batchSize() {
            return batch;
        }

        @Override
        public EventResult processEvent(Event event) {
            var now = running.incrementAndGet();
            maxRunning.accumulateAndGet(now, Math::max);
            try {
                received.add(event);
                receivedAt.add(Instant.now());
                return behaviour.apply(event);
            } finally {
                running.decrementAndGet();
            }
        }

        @Override
        public List<EventResult> processEvents(List<Event> events) {
            batches.add(events.size());
            return EventListener.super.processEvents(events);
        }
    }

    /** Keeps the observability records of the listener. */
    static class Recorder implements ObservationHandler<Observation.Context> {

        private final List<String[]> records = new CopyOnWriteArrayList<>();

        @Override
        public boolean supportsContext(Observation.Context context) {
            return context.getName() != null && context.getName().startsWith("event.listener.");
        }

        @Override
        public void onStop(Observation.Context context) {
            var outcome = context.getLowCardinalityKeyValue("outcome");
            records.add(new String[] { context.getName(),
                    outcome == null ? "" : outcome.getValue() });
        }

        long count(String name, String outcome) {
            return records.stream().filter(r -> r[0].equals(name) && r[1].equals(outcome)).count();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Records {

        @Bean
        Recorder uc004Recorder() {
            return new Recorder();
        }
    }

    /** Functions with the marker, which the system registers at start (UC-004 BR-028). */
    @TestConfiguration(proxyBeanMethods = false)
    static class MarkedFunctions {

        static final List<String> ids = new CopyOnWriteArrayList<>();

        @Bean
        MarkedFunctions uc004MarkedFunctions() {
            return new MarkedFunctions();
        }

        @Listener(value = "marked-fn", eventTypes = CREATED)
        EventResult onCreated(Event event) {
            ids.add(event.eventId());
            return EventResult.CONFIRM;
        }
    }

    /** A bean that is a listener (UC-004 BR-028). */
    @TestConfiguration(proxyBeanMethods = false)
    static class ListenerBean {

        static final List<String> ids = new CopyOnWriteArrayList<>();

        @Bean
        EventListener uc004BeanListener() {
            return new EventListener() {
                @Override
                public String subscriber() {
                    return "bean-fn";
                }

                @Override
                public java.util.Set<String> eventTypes() {
                    return java.util.Set.of(CREATED);
                }

                @Override
                public EventResult processEvent(Event event) {
                    ids.add(event.eventId());
                    return EventResult.CONFIRM;
                }
            };
        }
    }

    /** Functions for the checks of the marker. The system does not register this class. */
    static final class Samples {

        @Listener(value = "name", topic = "uc001-orders", eventTypes = { CREATED, CANCELLED },
                age = "5m", replaySubscription = true)
        EventResult everything(Event event) {
            return EventResult.CONFIRM;
        }

        @Listener("minimal")
        EventResult minimal(Event event) {
            return EventResult.DISCARD;
        }

        @Listener(value = "audited-types", eventTypes = CREATED)
        EventResult auditedTypes(Event event) {
            return EventResult.CONFIRM;
        }

        @Listener(subscriber = "audited-age", topic = "uc001-orders", age = "1h")
        EventResult auditedAge(Event event) {
            return EventResult.CONFIRM;
        }

        @Listener("failing")
        EventResult failing(Event event) {
            throw new IllegalStateException("the function fails");
        }

        @Listener("same")
        EventResult sameName(Event event) {
            return EventResult.CONFIRM;
        }

        @Listener(subscriber = "named")
        EventResult namedSubscriber(Event event) {
            return EventResult.CONFIRM;
        }

        @Listener("x")
        EventResult markedWithAge(Event event) {
            return EventResult.CONFIRM;
        }

        @Listener("x")
        EventResult noParameter() {
            return EventResult.CONFIRM;
        }

        @Listener("x")
        EventResult wrongParameter(String event) {
            return EventResult.CONFIRM;
        }

        @Listener("x")
        EventResult twoParameters(Event event, String other) {
            return EventResult.CONFIRM;
        }

        @Listener("x")
        void noResult(Event event) {
        }

        @Listener("x")
        String wrongResult(Event event) {
            return "";
        }

        @Listener("x")
        static EventResult staticFunction(Event event) {
            return EventResult.CONFIRM;
        }

        @Listener
        EventResult withoutSubscriber(Event event) {
            return EventResult.CONFIRM;
        }

        @Listener(value = "a", subscriber = "b")
        EventResult twoSubscribers(Event event) {
            return EventResult.CONFIRM;
        }
    }
}

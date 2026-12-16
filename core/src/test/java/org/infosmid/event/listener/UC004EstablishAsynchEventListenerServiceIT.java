package org.infosmid.event.listener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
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
import io.micrometer.observation.ObservationRegistry;
import eu.rekawek.toxiproxy.Proxy;
import eu.rekawek.toxiproxy.ToxiproxyClient;
import org.apache.pulsar.client.api.MessageId;
import org.apache.pulsar.client.api.PulsarClient;
import org.apache.pulsar.client.api.Schema;
import org.apache.pulsar.common.schema.SchemaInfo;
import org.infosmid.event.TestcontainersConfiguration;
import org.infosmid.event.config.EventProperties;
import org.infosmid.event.model.Event;
import org.infosmid.event.model.EventListener;
import org.infosmid.event.model.EventResult;
import org.infosmid.event.model.EventRegistry;
import org.infosmid.event.model.EventService;
import org.infosmid.event.model.InvalidListenerException;
import org.infosmid.event.model.Listener;
import org.infosmid.event.model.PropertyCriterion;
import org.infosmid.event.model.PropertyOperator;
import org.infosmid.event.model.SubscriptionNotCreatedException;
import org.infosmid.event.elasticsearch.IndexSetup;
import org.infosmid.event.pulsar.EventLog;
import org.infosmid.event.pulsar.TopicSetup;
import org.infosmid.event.service.EventIdentities;
import org.infosmid.event.usecase.UseCase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.pulsar.core.DefaultPulsarProducerFactory;
import org.springframework.pulsar.core.PulsarAdministration;
import org.springframework.pulsar.core.PulsarTemplate;
import org.testcontainers.toxiproxy.ToxiproxyContainer;

/**
 * UC-004 Establish Asynch Event Listener, through the service {@link EventListenerService}
 * with a real Pulsar and a real Elasticsearch. The test data is {@code uc001/event-types.json}:
 * the types {@code shop.order.created} (retry limit 3, timeout 30 s) and
 * {@code shop.order.cancelled} (retry limit 5, timeout 10 s, maximum age 1 day) share the topic
 * {@code uc001-orders}. Each test uses its own subscriber name and correlation identity.
 * A Toxiproxy between the library and Pulsar gives the broker failures of A2 and A6.
 */
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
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

    @Autowired
    private EventRegistry registry;

    @Autowired
    private EventProperties eventProperties;

    @Autowired
    private EventIdentities identities;

    @Autowired
    private Clock clock;

    @Autowired
    private ObservationRegistry observationRegistry;

    @Autowired
    private PulsarTemplate<byte[]> template;

    @Autowired
    private ApplicationContext applicationContext;

    /** The listeners of a service that a test creates, which the test stops at its end. */
    private final List<Runnable> stops = new ArrayList<>();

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
    void stopListeners() throws Exception {
        started.forEach(service::stopListener);
        stops.forEach(Runnable::run);
        Broker.enable();
    }

    // ----- Main success scenario -----

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-025", "BR-014" })
    void a_subscriber_application_without_the_setup_creates_no_topics_or_indexes()
            throws ClassNotFoundException {
        // A Subscriber Application has only its registry copy, without Pulsar or index
        // administration. The registry configuration is package-private, so the test loads it
        // by its name.
        var registryConfiguration = Class
            .forName("org.infosmid.event.service.RegistryConfiguration");
        new ApplicationContextRunner().withUserConfiguration(registryConfiguration)
            .withBean(ObservationRegistry.class, ObservationRegistry::create)
            .withPropertyValues("event.registry.resource=classpath:uc001/event-types.json",
                    "event.log.namespace=public/default", "event.log.max-retention=30d",
                    "event.log.max-age=30d", "event.log.max-retry=3",
                    "event.log.ack-timeout=30s", "event.log.partitions=0")
            .run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(context).hasSingleBean(EventRegistry.class);
                assertThat(context.getBean(EventRegistry.class).find(CREATED)).isNotEmpty();
                assertThat(context).doesNotHaveBean(TopicSetup.class);
                assertThat(context).doesNotHaveBean(IndexSetup.class);
            });
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-001", "BR-003", "BR-005", "BR-011", "BR-012",
            "BR-023" }, requirements = { "C-010" })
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
        assertThat(audit.getFirst()).containsEntry("change_type", "CREATE");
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
        var subscription = (Map<String, Object>) record.get("event_subscription");
        assertThat((String) subscription.get("name")).startsWith(subscriber + "-");
        assertThat(subscription).containsEntry("topic", "uc001-orders")
                .containsEntry("correlation_id", correlation).containsKey("age")
                .containsEntry("expressions", List.of("properties['region'] != null"));
        assertThat(subscription.get("event_types")).asList()
                .containsExactlyInAnyOrder(CREATED, CANCELLED);
        assertThat(subscription.get("properties")).asList().hasSize(2);
    }

    @Test
    @UseCase(id = "UC-004", scenario = "Main Success Scenario", businessRules = { "BR-007" })
    void passes_the_next_event_only_after_each_kind_of_result() throws Exception {
        var calls = new AtomicInteger();
        var probe = start(probe().types(CREATED).behaviour(e -> switch (calls.incrementAndGet()) {
            case 1 -> EventResult.DISCARD;
            case 2 -> EventResult.FAIL;
            default -> EventResult.CONFIRM;
        }));
        var first = publish(CREATED, Map.of());
        var second = publish(CREATED, Map.of());
        var third = publish(CREATED, Map.of());

        await().atMost(WAIT).untilAsserted(() -> assertThat(deliveries("DELIVERED")).hasSize(2));
        // A discard and a failure give a result. The retry of the failure comes before the
        // next event, and the function never has two events at the same time.
        assertThat(probe.ids()).containsExactly(first, second, second, third);
        assertThat(probe.maxRunning.get()).isEqualTo(1);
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
    void rejects_a_query_with_a_topic_or_a_criterion_that_is_not_valid() {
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
    @UseCase(id = "UC-004", scenario = "A1: Query Is Not Valid", businessRules = { "BR-021" },
            requirements = { "C-019" })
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
    @UseCase(id = "UC-004", scenario = "A1: Query Is Not Valid", businessRules = { "BR-021" },
            requirements = { "C-019" })
    void a_query_with_a_topic_only_takes_the_permitted_age_of_all_types_of_the_topic() {
        // The types of the topic permit 30 days (the global value) and 1 day.
        start(probe().topic("uc001-orders").age(Duration.ofDays(30)));
        assertThatThrownBy(() -> service.addListener(probe().topic("uc001-orders")
                .age(Duration.ofDays(30).plusSeconds(1))))
                .isInstanceOf(InvalidListenerException.class)
                .hasMessageContaining(Duration.ofDays(30).toString());
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A1: Query Is Not Valid", businessRules = { "BR-020" })
    void rejects_a_topic_that_no_registered_event_type_uses() {
        assertThatThrownBy(() -> service.addListener(probe().topic("uc004-no-type")))
                .isInstanceOf(InvalidListenerException.class)
                .hasMessageContaining("uc004-no-type");
        assertThat(subscriptions(subscriber)).isEmpty();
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
    @UseCase(id = "UC-004", scenario = "A5: Registered Function Is Slow", businessRules = { "BR-007" })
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
            businessRules = { "BR-002", "BR-004", "BR-021", "BR-022", "BR-023" },
            requirements = { "NFR-012" })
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
    @UseCase(id = "UC-004", businessRules = { "BR-003", "BR-005", "BR-010" },
            requirements = { "C-009" })
    void listeners_with_the_same_name_and_query_share_one_subscription() throws Exception {
        var one = start(probe().types(CREATED, CANCELLED));
        var two = start(probe().types(CANCELLED, CREATED).age(Duration.ofHours(1)));
        assertThat(subscriptions(subscriber)).hasSize(1);
        var ids = new ArrayList<String>();
        for (int i = 0; i < 10; i++) {
            ids.add(publish(CREATED, Map.of()));
        }
        await().atMost(WAIT).untilAsserted(() -> {
            var all = new ArrayList<>(one.ids());
            all.addAll(two.ids());
            assertThat(all).containsExactlyInAnyOrderElementsOf(ids);
        });
        // The shared subscription splits the events: each event goes to one listener.
        assertThat(one.ids()).isNotEmpty().doesNotContainAnyElementsOf(two.ids());
        assertThat(two.ids()).isNotEmpty();

        start(probe().types(CREATED, CANCELLED).expressions("true"));
        assertThat(subscriptions(subscriber)).hasSize(2);
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-003" })
    void the_order_of_the_criteria_and_the_expressions_does_not_change_the_subscription() {
        var region = new PropertyCriterion("region", "e");
        var tier = new PropertyCriterion("tier", PropertyOperator.GREATER_OR_EQUAL, "a");
        start(probe().types(CREATED).properties(region, tier).expressions("true", "1 == 1"));
        start(probe().types(CREATED).properties(tier, region).expressions("1 == 1", "true"));
        assertThat(subscriptions(subscriber)).hasSize(1);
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
    void an_expression_error_fails_the_delivery_and_ends_in_the_dead_letter_topic(
            CapturedOutput output) throws Exception {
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
        // BR-026: Each attempt logs the expression, the message as JSON and the error.
        var logged = output.getAll().lines().filter(line -> line.contains("ERROR")
                && line.contains("The expression 'properties['missing'].length() > 0' failed on")
                && line.contains(id)).toList();
        assertThat(logged).hasSize(failed.size());
        assertThat(logged).allSatisfy(line -> assertThat(line.substring(line.lastIndexOf("}:") + 2))
                .isNotBlank());
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-009" }, requirements = { "NFR-002" })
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
    @UseCase(id = "UC-004", businessRules = { "BR-017" }, requirements = { "C-020" })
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

    @Test
    @UseCase(id = "UC-004", scenario = "A3: Registered Function Fails",
            businessRules = { "BR-008", "BR-017", "BR-024" }, requirements = { "NFR-021" })
    void a_failed_delivery_gives_failed_records_that_name_the_subscriber() throws Exception {
        var probe = start(probe().types(CREATED).behaviour(e -> EventResult.FAIL));
        var id = publish(CREATED, Map.of());

        await().atMost(WAIT).untilAsserted(() -> assertThat(deliveries("DEAD_LETTERED")).hasSize(1));
        // The retry limit of the type is 3, so the function gets 4 calls.
        assertThat(probe.ids()).containsExactly(id, id, id, id);
        assertThat(deliveries("FAILED")).extracting(r -> r.get("attempt"))
                .containsExactly(1, 2, 3, 4);
        assertThat(deliveries("DEAD_LETTERED").getFirst()).containsEntry("event_id", id)
                .containsEntry("attempt", 4);
        await().atMost(WAIT).untilAsserted(() -> assertThat(
                recorder.count("event.listener.process", "FAILED", subscriber)).isEqualTo(1));
        assertThat(recorder.count("event.listener.call", "FAILED", subscriber)).isEqualTo(4);
        assertThat(recorder.count("event.listener.call", "SUCCESS", subscriber)).isZero();
        assertThat(recorder.count("event.listener.process", "SUCCESS", subscriber)).isZero();
        // One record for each failed call, and one for the move to the dead-letter topic.
        assertThat(recorder.count("event.listener.delivery", "FAILED", subscriber)).isEqualTo(5);
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-017" }, requirements = { "NFR-021" })
    void the_records_of_a_delivery_name_the_subscriber() throws Exception {
        var probe = start(probe().types(CREATED));
        publish(CREATED, Map.of());

        await().atMost(WAIT).untilAsserted(() -> assertThat(
                recorder.count("event.listener.process", "SUCCESS", subscriber)).isEqualTo(1));
        assertThat(probe.received).hasSize(1);
        assertThat(recorder.count("event.listener.register", "SUCCESS", subscriber)).isEqualTo(1);
        assertThat(recorder.count("event.listener.call", "SUCCESS", subscriber)).isEqualTo(1);
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-012" })
    void each_event_delivery_has_the_fields_of_the_entity() throws Exception {
        var before = Instant.now();
        start(probe().types(CREATED));
        var id = publish(CREATED, Map.of());

        await().atMost(WAIT).untilAsserted(() -> assertThat(deliveries("DELIVERED")).hasSize(1));
        var row = deliveries("DELIVERED").getFirst();
        assertThat(row).containsEntry("event_id", id).containsEntry("subscriber_id", subscriber)
                .containsEntry("status_topic", ORDERS + ":status").containsEntry("attempt", 1)
                .containsEntry("acknowledged", true).containsKey("id");
        assertThat(Instant.parse((String) row.get("status_at"))).isBetween(before, Instant.now());
    }

    // ----- Group 1: flows and guarantees without a broker failure -----

    @Test
    @UseCase(id = "UC-004", scenario = "A7: Subscriber Does Not Unregister")
    void keeps_the_subscription_and_its_position_when_the_service_stops() throws Exception {
        try {
            var one = start(probe().types(CREATED));
            var first = publish(CREATED, Map.of());
            await().atMost(WAIT).untilAsserted(() -> assertThat(one.ids()).containsExactly(first));
            awaitNoBacklog();

            service.handleShutdownEvent();
            var second = publish(CREATED, Map.of());

            assertThat(subscriptions(subscriber)).hasSize(1);
            await().atMost(WAIT).untilAsserted(() -> assertThat(backlog(subscriber)).isEqualTo(1));
            var two = start(probe().types(CREATED));
            await().atMost(WAIT).untilAsserted(() -> assertThat(two.ids()).containsExactly(second));
            assertThat(one.ids()).containsExactly(first);
        } finally {
            // The shutdown stopped the listeners of the start too. Register them again.
            service.configure();
        }
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A13: Message Is Not an Event", businessRules = { "BR-017" })
    void moves_a_message_that_is_not_an_event_to_the_dead_letter_topic() throws Exception {
        var probe = start(probe().types(CREATED));
        var failed = recorder.count("event.listener.delivery", "FAILED");
        var text = "not an event " + subscriber;
        // The first event gives the topic its schema, which the raw message uses.
        var before = publish(CREATED, Map.of());
        publishRaw(text);
        var next = publish(CREATED, Map.of());

        await().atMost(WAIT).untilAsserted(() -> assertThat(deadLetters()).contains(text));
        await().atMost(WAIT).untilAsserted(() -> assertThat(probe.ids())
                .containsExactly(before, next));
        awaitNoBacklog();
        assertThat(recorder.count("event.listener.delivery", "FAILED")).isGreaterThan(failed);
        await().atMost(WAIT).untilAsserted(() -> assertThat(deliveries("DELIVERED")).hasSize(2));
        for (var status : List.of("IGNORED", "FAILED", "DEAD_LETTERED", "UNKNOWN", "DISCARDED")) {
            assertThat(deliveries(status)).as(status).isEmpty();
        }
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A5: Registered Function Is Slow", businessRules = { "BR-015" })
    void acknowledges_a_message_only_after_the_confirmation() throws Exception {
        var release = new CountDownLatch(1);
        var probe = start(probe().types(CREATED).behaviour(e -> {
            try {
                release.await();
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            return EventResult.CONFIRM;
        }));
        var id = publish(CREATED, Map.of());

        await().atMost(WAIT).untilAsserted(() -> assertThat(probe.ids()).containsExactly(id));
        Thread.sleep(2000);
        assertThat(backlog(subscriber)).isEqualTo(1);
        release.countDown();
        awaitNoBacklog();
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-011", "BR-014" })
    void a_listener_with_another_subscription_name_does_not_move_this_position() throws Exception {
        var release = new CountDownLatch(1);
        var other = subscriber + "o";
        var slow = start(probe().types(CREATED).behaviour(e -> {
            try {
                release.await();
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            return EventResult.CONFIRM;
        }));
        var fast = start(probe().types(CREATED), other);
        var first = publish(CREATED, Map.of());
        var second = publish(CREATED, Map.of());

        await().atMost(WAIT).untilAsserted(() -> assertThat(fast.ids()).containsExactly(first, second));
        await().atMost(WAIT).untilAsserted(() -> assertThat(backlog(other)).isZero());
        assertThat(backlog(subscriber)).isEqualTo(2);
        assertThat(slow.ids()).containsExactly(first);
        release.countDown();
        awaitNoBacklog();
    }

    @Test
    @UseCase(id = "UC-004", businessRules = { "BR-008", "BR-015" })
    void the_listener_does_not_change_the_event_log() throws Exception {
        start(probe().types(CREATED, CANCELLED).behaviour(e -> switch (e.properties().get("do")) {
            case "discard" -> EventResult.DISCARD;
            case "fail" -> EventResult.FAIL;
            default -> EventResult.CONFIRM;
        }));
        var ids = List.of(publish(CREATED, Map.of("do", "confirm")),
                publish(CREATED, Map.of("do", "discard")), publish(CREATED, Map.of("do", "fail")));

        await().atMost(WAIT).untilAsserted(() -> assertThat(deliveries("DEAD_LETTERED")).hasSize(1));
        awaitNoBacklog();
        var log = eventLogMessages(correlation);
        assertThat(log).hasSize(3);
        for (int i = 0; i < ids.size(); i++) {
            assertThat(log.get(i)).contains(ids.get(i));
        }
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A12: Subscriber Asks to Recreate the Subscription",
            businessRules = { "BR-003", "BR-004" })
    void a_listener_with_the_same_name_continues_on_the_recreated_subscription()
            throws Exception {
        var one = start(probe().types(CREATED));
        var first = publish(CREATED, Map.of());
        await().atMost(WAIT).untilAsserted(() -> assertThat(one.ids()).containsExactly(first));

        var two = start(probe().types(CREATED).replay());
        await().atMost(WAIT).untilAsserted(() -> assertThat(auditTypes())
                .containsExactly("CREATE", "DELETE", "CREATE"));
        assertThat(subscriptions(subscriber)).hasSize(1);
        service.stopListener(two);
        var second = publish(CREATED, Map.of());

        await().atMost(WAIT).untilAsserted(() -> assertThat(one.ids()).contains(second));
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A3: Registered Function Fails", businessRules = { "BR-015" })
    void each_event_has_the_acknowledgement_timeout_of_its_own_type() throws Exception {
        var calls = new AtomicInteger();
        var created = publish(CREATED, Map.of());
        var cancelled = publish(CANCELLED, Map.of(), "{\"order\":\"1\"}");
        start(probe().types(CREATED, CANCELLED).age(Duration.ofHours(1)).behaviour(e -> {
            if (calls.incrementAndGet() <= 2) {
                try {
                    Thread.sleep(Duration.ofSeconds(15));
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            return EventResult.CONFIRM;
        }));

        // The timeouts are 30 s (global) and 10 s. A call of 15 s fails only with 10 s.
        await().atMost(Duration.ofSeconds(90)).untilAsserted(() -> assertThat(
                deliveries("DELIVERED")).extracting(r -> r.get("event_id"))
                .containsExactlyInAnyOrder(created, cancelled));
        assertThat(deliveries("FAILED")).extracting(r -> r.get("event_id"))
                .containsExactly(cancelled);
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A3: Registered Function Fails", businessRules = { "BR-024" })
    void logs_an_error_for_each_delivery_failure(CapturedOutput output) throws Exception {
        start(probe().types(CREATED).behaviour(e -> EventResult.FAIL));
        var id = publish(CREATED, Map.of());

        await().atMost(WAIT).untilAsserted(() -> assertThat(deliveries("DEAD_LETTERED")).hasSize(1));
        var errors = output.getAll().lines()
                .filter(line -> line.contains("ERROR") && line.contains(id)).toList();
        // One error for each failed call and one for the move to the dead-letter topic.
        assertThat(errors).hasSize(deliveries("FAILED").size() + 1);
    }

    // ----- Group 2: a registration that is not valid at start (BR-028, A1) -----

    @ParameterizedTest
    @CsvSource({ "badAge, BadAge, badAgeFunction", "badType, BadType, badTypeFunction",
            "badBean, , " })
    @UseCase(id = "UC-004", scenario = "A1: Query Is Not Valid",
            businessRules = { "BR-017", "BR-027", "BR-028" })
    void a_registration_that_is_not_valid_stops_the_start_and_names_it(String bean,
            String type, String function) {
        var invalid = recorder.count("event.listener.register", "INVALID_INPUT");
        var child = new AnnotationConfigApplicationContext();
        child.setParent(applicationContext);
        child.registerBean(EventListenerService.class);
        switch (bean) {
            case "badAge" -> child.registerBean(bean, BadAge.class);
            case "badType" -> child.registerBean(bean, BadType.class);
            default -> child.registerBean(bean, EventListener.class, BadBean::new);
        }

        assertThatThrownBy(child::refresh).satisfies(thrown -> {
            var cause = thrown;
            while (cause != null && !(cause instanceof InvalidListenerException)) {
                cause = cause.getCause();
            }
            assertThat(cause).as("the start stops with A1").isNotNull();
            assertThat(cause.getMessage()).contains("'" + bean + "'");
            if (function != null) {
                assertThat(cause.getMessage()).contains(function);
            }
        });
        assertThat(recorder.count("event.listener.register", "INVALID_INPUT"))
                .isEqualTo(invalid + 1);
    }

    // ----- Group 3: Pulsar fails (A2, A6, BR-016, Post-F-4) -----

    @Test
    @UseCase(id = "UC-004", scenario = "A2: Subscription Cannot Be Created",
            businessRules = { "BR-017" })
    void rejects_the_registration_when_the_subscription_cannot_be_created() throws Exception {
        var failed = recorder.count("event.listener.register", "FAILED");
        var broken = service(Broker.admin(), pulsar, template);
        var probe = probe().types(CREATED);
        Broker.admin.disable();

        assertThatThrownBy(() -> broken.addListener(probe))
                .isInstanceOf(SubscriptionNotCreatedException.class)
                .hasMessageContaining("uc001-orders");
        assertThat(recorder.count("event.listener.register", "FAILED")).isEqualTo(failed + 1);
        assertThat(subscriptions(subscriber)).isEmpty();
        assertThat(auditRows()).isEmpty();

        // The error permits a new attempt.
        Broker.admin.enable();
        broken.addListener(probe);
        stops.add(() -> broken.stopListener(probe));
        var id = publish(CREATED, Map.of());
        await().atMost(WAIT).untilAsserted(() -> assertThat(probe.ids()).containsExactly(id));
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A2: Subscription Cannot Be Created",
            businessRules = { "BR-023" })
    void removes_the_subscription_when_the_audit_record_cannot_be_sent() throws Exception {
        var broken = service(pulsarAdministration, pulsar, Broker.template());
        var probe = probe().types(CREATED);
        Broker.broker.disable();

        assertThatThrownBy(() -> broken.addListener(probe))
                .isInstanceOf(SubscriptionNotCreatedException.class)
                .hasMessageContaining("uc001-orders");
        assertThat(subscriptions(subscriber)).isEmpty();
        Thread.sleep(2000);
        assertThat(auditRows()).isEmpty();
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A6: Pulsar Fails or Is Not Reachable",
            businessRules = { "BR-002", "BR-016" })
    void continues_from_the_position_when_pulsar_answers_again() throws Exception {
        var broken = service(pulsarAdministration, Broker.client(), template);
        var probe = probe().types(CREATED);
        broken.addListener(probe);
        stops.add(() -> broken.stopListener(probe));
        var first = publish(CREATED, Map.of());
        await().atMost(WAIT).untilAsserted(() -> assertThat(probe.ids()).containsExactly(first));
        awaitNoBacklog();

        Broker.broker.disable();
        var second = publish(CREATED, Map.of());
        Thread.sleep(3000);
        assertThat(probe.ids()).containsExactly(first);
        Broker.broker.enable();

        await().atMost(WAIT).untilAsserted(() -> assertThat(probe.ids())
                .containsExactly(first, second));
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A6: Pulsar Fails or Is Not Reachable",
            businessRules = { "BR-016", "BR-017" })
    void reports_the_problem_after_the_permitted_retries() throws Exception {
        var broken = service(pulsarAdministration, Broker.client(), template);
        var probe = probe().types(CREATED);
        broken.addListener(probe);
        stops.add(() -> broken.stopListener(probe));
        var first = publish(CREATED, Map.of());
        await().atMost(WAIT).untilAsserted(() -> assertThat(probe.ids()).containsExactly(first));
        var reported = recorder.count("event.listener.broker", "FAILED");

        Broker.broker.disable();
        // 2 retries with a delay of 200 ms that doubles up to 1 s take less than 2 s.
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(
                recorder.count("event.listener.broker", "FAILED")).isGreaterThan(reported));
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A6: Pulsar Fails or Is Not Reachable",
            businessRules = { "BR-016", "BR-017" })
    void a_connection_that_comes_back_resets_the_count_of_failed_retries() throws Exception {
        var broken = service(pulsarAdministration, Broker.client(), template);
        var probe = probe().types(CREATED);
        broken.addListener(probe);
        stops.add(() -> broken.stopListener(probe));
        var first = publish(CREATED, Map.of());
        await().atMost(WAIT).untilAsserted(() -> assertThat(probe.ids()).containsExactly(first));
        var reported = recorder.count("event.listener.broker", "FAILED");

        // Each short failure gives fewer failed retries than the permitted 2. Two of them
        // together give more. The connection comes back between them, so no report shows.
        for (int i = 0; i < 2; i++) {
            Broker.broker.disable();
            Thread.sleep(2000);
            Broker.broker.enable();
            Thread.sleep(8000);
        }
        assertThat(recorder.count("event.listener.broker", "FAILED")).isEqualTo(reported);

        // A longer failure gives the report after the permitted retries.
        Broker.broker.disable();
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(
                recorder.count("event.listener.broker", "FAILED")).isGreaterThan(reported));
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A6: Pulsar Fails or Is Not Reachable",
            businessRules = { "BR-016", "BR-017" })
    void reports_the_problem_again_after_each_further_set_of_retries() throws Exception {
        var broken = service(pulsarAdministration, Broker.client(), template);
        var probe = probe().types(CREATED);
        broken.addListener(probe);
        stops.add(() -> broken.stopListener(probe));
        var first = publish(CREATED, Map.of());
        await().atMost(WAIT).untilAsserted(() -> assertThat(probe.ids()).containsExactly(first));
        var reported = recorder.count("event.listener.broker", "FAILED");

        Broker.broker.disable();
        // The report resets the count, so a second report follows the next set of retries.
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(
                recorder.count("event.listener.broker", "FAILED")).isGreaterThanOrEqualTo(
                        reported + 2));
        Broker.broker.enable();
        var second = publish(CREATED, Map.of());
        await().atMost(WAIT).untilAsserted(() -> assertThat(probe.ids())
                .containsExactly(first, second));
    }

    @Test
    @UseCase(id = "UC-004", scenario = "A6: Pulsar Fails or Is Not Reachable",
            businessRules = { "BR-016", "BR-010" })
    void sends_the_event_delivery_when_pulsar_answers_again() throws Exception {
        // The event deliveries go through the proxy. The consumer does not.
        var broken = service(pulsarAdministration, pulsar, Broker.template());
        var cut = new AtomicInteger();
        var probe = probe().types(CREATED).behaviour(e -> {
            if (cut.getAndIncrement() == 0) {
                try {
                    Broker.broker.disable();
                } catch (Exception problem) {
                    throw new IllegalStateException(problem);
                }
                Thread.ofVirtual().start(() -> {
                    try {
                        Thread.sleep(3000);
                        Broker.broker.enable();
                    } catch (Exception ignored) {
                        // The test fails on the missing event delivery.
                    }
                });
            }
            return EventResult.CONFIRM;
        });
        broken.addListener(probe);
        stops.add(() -> broken.stopListener(probe));
        var id = publish(CREATED, Map.of());

        await().atMost(Duration.ofSeconds(90)).untilAsserted(() -> assertThat(
                deliveries("DELIVERED")).extracting(r -> r.get("event_id")).containsExactly(id));
        // The library acknowledged the message after the event delivery, so no repeat follows.
        Thread.sleep(2000);
        assertThat(probe.ids()).containsExactly(id);
    }

    /** A service with its own connections to Pulsar and short delays (UC-004 BR-016). */
    private EventListenerService service(PulsarAdministration admin, PulsarClient client,
            PulsarTemplate<byte[]> sender) {
        var properties = new ListenerProperties(2, Duration.ofMillis(200), Duration.ofSeconds(1));
        return new EventListenerService(registry, eventProperties, properties, admin, client,
                sender, identities, clock, observationRegistry, applicationContext);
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
                .get("event_subscription");
        assertThat(subscription).containsEntry("topic", "uc001-orders");
        assertThat(subscription.get("event_types")).asList().containsExactly(CREATED);
        assertThat(subscription).doesNotContainKeys("correlation_id", "properties", "expressions");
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
                .get("event_subscription");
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
        return auditRows().stream().map(r -> (String) r.get("change_type")).toList();
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private List<Map<String, Object>> auditRows() throws Exception {
        return auditRows(subscriber + "-");
    }

    private List<Map<String, Object>> auditRows(String prefix) throws Exception {
        elasticsearch.indices().refresh(r -> r.index("subscription-changes"));
        var response = elasticsearch.search(s -> s.index("subscription-changes").size(50)
                .sort(o -> o.field(f -> f.field("id").order(SortOrder.Asc)))
                .query(q -> q.prefix(p -> p.field("event_subscription.name")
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

    private long backlog(String name) throws Exception {
        try (var admin = pulsarAdministration.createAdminClient()) {
            var stats = admin.topics().getStats(ORDERS).getSubscriptions();
            return stats.get(subscriptions(name).getFirst()).getMsgBacklog();
        }
    }

    /** Sends bytes that are not an event, with the schema of the event log. */
    private void publishRaw(String text) throws Exception {
        SchemaInfo info;
        try (var admin = pulsarAdministration.createAdminClient()) {
            info = admin.schemas().getSchemaInfo(ORDERS);
        }
        try (var producer = pulsar.newProducer(new RawSchema(info)).topic(ORDERS).create()) {
            producer.newMessage().key(correlation).value(text.getBytes(StandardCharsets.UTF_8))
                    .send();
        }
    }

    /** Reads the messages of the event log with the correlation identity as key. */
    private List<String> eventLogMessages(String key) throws Exception {
        var found = new ArrayList<String>();
        try (var reader = pulsar.newReader(Schema.BYTES).topic(ORDERS)
                .startMessageId(MessageId.earliest).create()) {
            while (reader.hasMessageAvailable()) {
                var message = reader.readNext();
                if (key.equals(message.getKey())) {
                    found.add(new String(message.getValue(), StandardCharsets.UTF_8));
                }
            }
        }
        return found;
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
        volatile Function<Event, EventResult> behaviour = e -> EventResult.CONFIRM;
        final List<Event> received = new CopyOnWriteArrayList<>();
        final List<Instant> receivedAt = new CopyOnWriteArrayList<>();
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
            var subscriber = context.getLowCardinalityKeyValue("subscriber");
            records.add(new String[] { context.getName(),
                    outcome == null ? "" : outcome.getValue(),
                    subscriber == null ? "" : subscriber.getValue() });
        }

        long count(String name, String outcome) {
            return records.stream().filter(r -> r[0].equals(name) && r[1].equals(outcome)).count();
        }

        long count(String name, String outcome, String subscriber) {
            return records.stream().filter(r -> r[0].equals(name) && r[1].equals(outcome)
                    && r[2].equals(subscriber)).count();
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

    /** Sends the bytes as they are, with a schema that the topic accepts. */
    record RawSchema(SchemaInfo info) implements Schema<byte[]> {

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
            return info;
        }

        @Override
        public Schema<byte[]> clone() {
            return this;
        }
    }

    /** A marker with an age that is not a duration. */
    static class BadAge {

        @Listener(value = "bad-age", eventTypes = CREATED, age = "soon")
        EventResult badAgeFunction(Event event) {
            return EventResult.CONFIRM;
        }
    }

    /** A marker with an event type that the registry does not hold. */
    static class BadType {

        @Listener(value = "bad-type", eventTypes = "no.such.type")
        EventResult badTypeFunction(Event event) {
            return EventResult.CONFIRM;
        }
    }

    /** A bean that is a listener with an event type that the registry does not hold. */
    static class BadBean implements EventListener {

        @Override
        public String subscriber() {
            return "bad-bean";
        }

        @Override
        public Set<String> eventTypes() {
            return Set.of("no.such.type");
        }

        @Override
        public EventResult processEvent(Event event) {
            return EventResult.CONFIRM;
        }
    }

    /**
     * A Toxiproxy between the library and Pulsar. The proxy {@code broker} carries the binary
     * protocol and the proxy {@code admin} carries the administration over HTTP.
     */
    static final class Broker {

        static Proxy broker;
        static Proxy admin;
        private static ToxiproxyContainer container;
        private static PulsarClient client;

        private static synchronized void start() throws Exception {
            if (container != null) {
                return;
            }
            container = new ToxiproxyContainer("ghcr.io/shopify/toxiproxy:2.12.0")
                    .withNetwork(TestcontainersConfiguration.network());
            container.start();
            var control = new ToxiproxyClient(container.getHost(), container.getControlPort());
            broker = control.createProxy("broker", "0.0.0.0:8666", "pulsar:6650");
            admin = control.createProxy("admin", "0.0.0.0:8667", "pulsar:8080");
        }

        static void enable() throws Exception {
            if (container != null) {
                broker.enable();
                admin.enable();
            }
        }

        static synchronized PulsarClient client() throws Exception {
            start();
            if (client == null) {
                client = PulsarClient.builder()
                        .serviceUrl("pulsar://" + container.getHost() + ":"
                                + container.getMappedPort(8666))
                        .operationTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
                        .connectionTimeout(2, java.util.concurrent.TimeUnit.SECONDS)
                        .build();
            }
            return client;
        }

        static PulsarTemplate<byte[]> template() throws Exception {
            return new PulsarTemplate<>(new DefaultPulsarProducerFactory<>(client()));
        }

        static PulsarAdministration admin() throws Exception {
            start();
            var url = "http://" + container.getHost() + ":" + container.getMappedPort(8667);
            return new PulsarAdministration(builder -> builder.serviceHttpUrl(url)
                    .connectionTimeout(2, java.util.concurrent.TimeUnit.SECONDS)
                    .requestTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(3, java.util.concurrent.TimeUnit.SECONDS));
        }
    }
}

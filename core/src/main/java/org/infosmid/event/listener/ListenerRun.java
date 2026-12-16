package org.infosmid.event.listener;

import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;

import io.micrometer.observation.ObservationRegistry;
import org.apache.pulsar.client.api.Consumer;
import org.apache.pulsar.client.api.Message;
import org.apache.pulsar.client.api.PulsarClient;
import org.apache.pulsar.client.api.PulsarClientException;
import org.apache.pulsar.client.api.Schema;
import org.apache.pulsar.client.api.SubscriptionType;
import org.infosmid.event.model.Event;
import org.infosmid.event.model.EventListener;
import org.infosmid.event.model.EventRegistry;
import org.infosmid.event.model.EventType;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The thread of one listener (UC-004 steps 5 to 10). It reads the messages of the
 * subscription in order, checks the criteria, passes each event to the registered function
 * and publishes the event deliveries.
 */
final class ListenerRun implements Runnable {

    private static final Logger log = LoggerFactory.getLogger(ListenerRun.class);

    private final EventListener listener;
    private final ListenerQuery query;
    private final String subscription;
    private final PulsarClient client;
    private final EventRegistry registry;
    private final Deliveries deliveries;
    private final ObservationRegistry observations;
    private final EventReader reader = new EventReader();
    private final BrokerRetry broker;
    private final FunctionCall function;

    private volatile boolean running = true;
    private volatile @Nullable Thread thread;

    private enum Verdict { PASS, NO, DEAD_LETTERED }

    ListenerRun(EventListener listener, ListenerQuery query, String subscription,
            PulsarClient client, EventRegistry registry, Deliveries deliveries,
            ListenerProperties properties, ObservationRegistry observations) {
        this.listener = listener;
        this.query = query;
        this.subscription = subscription;
        this.client = client;
        this.registry = registry;
        this.deliveries = deliveries;
        this.observations = observations;
        this.broker = new BrokerRetry(subscription, listener.subscriber(), properties,
                observations, () -> running);
        this.function = new FunctionCall(listener, subscription, observations);
    }

    void start() {
        var started = Thread.ofVirtual().name("listener-" + subscription).unstarted(this);
        thread = started;
        started.start();
    }

    /** UC-004 step 12: stops the listener. The durable subscription stays. */
    void stop() {
        running = false;
        var current = thread;
        if (current != null) {
            current.interrupt();
        }
    }

    @Override
    public void run() {
        long lost = 0;
        while (running) {
            Consumer<byte[]> consumer = null;
            try {
                consumer = broker.run("connect to the subscription " + subscription, this::connect);
                // UC-004 BR-016: A connection that comes back resets the count.
                lost = 0;
                consume(consumer);
            } catch (BrokerRetry.Stopped e) {
                break;
            } catch (Exception e) {
                // UC-004 A6: The system continues from the position of the subscription.
                // UC-004 BR-016: A new connection or a report resets the count.
                log.warn("The listener {} lost its consumer: {}", subscription, e.toString());
                lost = broker.failed("receive from the subscription " + subscription, e,
                        lost + 1);
            } finally {
                close(consumer);
            }
        }
    }

    // UC-004 BR-001: The subscription exists before the first read.
    // UC-004 BR-002: One subscription gives the events before and after the registration.
    // UC-004 BR-003: Listeners that share the subscription split its events.
    // UC-004 BR-005: The order holds for one listener; shared listeners have no order.
    // UC-004 BR-013: The Pulsar client pushes the messages to the library.
    // UC-004 BR-014: The consumer uses the subscription of its own query only.
    // UC-004 BR-022: A listener that registers again continues at the position.
    private Consumer<byte[]> connect() throws PulsarClientException {
        return client.newConsumer(Schema.BYTES).topic(query.fullTopic())
                .subscriptionName(subscription).subscriptionType(SubscriptionType.Shared)
                .subscribe();
    }

    // UC-004 BR-007: The listener takes one message and handles it before the next one.
    // UC-004 BR-009: A received event goes to the function at once, with no wait.
    private void consume(Consumer<byte[]> consumer) throws PulsarClientException {
        long disconnected = 0;
        while (running) {
            var message = consumer.receive(1, TimeUnit.SECONDS);
            if (message != null) {
                // UC-004 BR-016: A received message resets the count of failed retries.
                disconnected = 0;
                accept(consumer, message);
            }
            else if (!consumer.isConnected()) {
                // UC-004 BR-016: A consumer without a connection is a failed retrieval.
                // The Pulsar client connects again. The delay doubles until it does.
                disconnected = broker.failed("receive from the subscription " + subscription,
                        new PulsarClientException("The consumer has no connection to Pulsar"),
                        disconnected + 1);
            }
            else if (disconnected > 0) {
                // UC-004 BR-016: The connection came back, so the count resets.
                disconnected = 0;
            }
        }
    }

    // UC-004 steps 6 and 7, A10, A11 and A13.
    private void accept(Consumer<byte[]> consumer, Message<byte[]> message) {
        Event event;
        try {
            event = reader.read(message.getValue());
        } catch (RuntimeException e) {
            unreadable(consumer, message, e);
            return;
        }
        var type = typeOf(event);
        if (type == null) {
            // UC-004 A11: The registry copy does not hold the event type.
            status(event, DeliveryStatus.UNKNOWN, 1, true, "The event type is not known");
            acknowledge(consumer, message);
            return;
        }
        switch (verdict(consumer, message, event, type)) {
            case PASS -> {
                var pending = new Pending(message, event, type);
                // UC-004 BR-017: A dead-lettered event gives the outcome FAILED.
                ListenerObservations.observe(observations, ListenerObservations.PROCESS,
                        listener.subscriber(), () -> deliver(consumer, pending),
                        delivered -> !delivered);
            }
            case NO -> {
                // UC-004 step 7: A message that does not pass is IGNORED and acknowledged.
                status(event, DeliveryStatus.IGNORED, 1, true, "The criteria of the query exclude the event");
                acknowledge(consumer, message);
            }
            case DEAD_LETTERED -> {
            }
        }
    }

    /** Gives the event type of the event, or the latest version when its version is unknown. */
    private @Nullable EventType typeOf(Event event) {
        var types = registry.find(event.eventType());
        return types.stream().filter(t -> t.version() == event.eventVersion()).findFirst()
                .or(() -> types.stream().max(Comparator.comparingInt(EventType::version)))
                .orElse(null);
    }

    // UC-004 BR-006: The system checks the criteria on each received message.
    private Verdict verdict(Consumer<byte[]> consumer, Message<byte[]> message, Event event,
            EventType type) {
        for (int attempt = 1;; attempt++) {
            try {
                return query.criteria().matches(event) ? Verdict.PASS : Verdict.NO;
            } catch (ExpressionFailure failure) {
                // UC-004 BR-026: The library logs the expression, the message, the error.
                log.error("The expression '{}' failed on the message {}: {}",
                        failure.expression(), new String(message.getValue(),
                                StandardCharsets.UTF_8), failure.getMessage());
                ListenerObservations.failed(observations, ListenerObservations.EXPRESSION,
                        listener.subscriber(), failure);
                // UC-004 A10: The delivery fails and the system tries the message again.
                var reason = "The expression '" + failure.expression() + "' failed: "
                        + failure.getMessage();
                status(event, DeliveryStatus.FAILED, attempt, false, reason);
                if (attempt > type.maxRetry()) {
                    deadLetter(consumer, message, event, attempt, reason);
                    return Verdict.DEAD_LETTERED;
                }
            }
        }
    }

    /** UC-004 steps 8 to 10, A3 and A4. Returns false when the event went to the dead letter. */
    private Boolean deliver(Consumer<byte[]> consumer, Pending item) {
        while (running) {
            var outcome = function.call(item);
            switch (outcome.result()) {
                case CONFIRM -> {
                    confirm(consumer, item);
                    return true;
                }
                case DISCARD -> {
                    discard(consumer, item);
                    return true;
                }
                case FAIL -> {
                    if (fail(consumer, item, outcome.reason())) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private void confirm(Consumer<byte[]> consumer, Pending item) {
        status(item.event, DeliveryStatus.DELIVERED, item.attempt, true, null);
        acknowledge(consumer, item.message);
    }

    // UC-004 A4: A discard acknowledges the message with DISCARDED.
    private void discard(Consumer<byte[]> consumer, Pending item) {
        status(item.event, DeliveryStatus.DISCARDED, item.attempt, true,
                "The registered function discards the event");
        acknowledge(consumer, item.message);
    }

    /** Handles a failure. Returns true when the message went to the dead-letter topic. */
    private boolean fail(Consumer<byte[]> consumer, Pending item, @Nullable String reason) {
        status(item.event, DeliveryStatus.FAILED, item.attempt, false, reason);
        // UC-004 BR-024: Each failure logs an error and publishes a record.
        log.error("The delivery of the event {} failed in the attempt {}: {}",
                item.event.eventId(), item.attempt, reason);
        ListenerObservations.failed(observations, ListenerObservations.DELIVERY,
                listener.subscriber(), new IllegalStateException(reason));
        // UC-004 BR-008: A message at the retry limit goes to the dead letter.
        if (item.atRetryLimit()) {
            deadLetter(consumer, item.message, item.event, item.attempt, reason);
            return true;
        }
        item.attempt++;
        return false;
    }

    // UC-004 BR-008: The message goes to the dead-letter topic of its topic.
    private void deadLetter(Consumer<byte[]> consumer, Message<byte[]> message, Event event,
            int attempt, String reason) {
        sendDeadLetter(message);
        status(event, DeliveryStatus.DEAD_LETTERED, attempt, true, reason);
        acknowledge(consumer, message);
        log.error("The event {} is in the dead-letter topic of {} after {} attempts: {}",
                event.eventId(), query.topic(), attempt, reason);
        ListenerObservations.failed(observations, ListenerObservations.DELIVERY,
                listener.subscriber(), new IllegalStateException(reason));
    }

    // UC-004 A13: A message that is not an event goes to the dead-letter topic.
    private void unreadable(Consumer<byte[]> consumer, Message<byte[]> message,
            RuntimeException problem) {
        log.error("The message {} on {} is not an event: {}", message.getMessageId(),
                query.topic(), problem.getMessage());
        ListenerObservations.failed(observations, ListenerObservations.DELIVERY,
                listener.subscriber(), problem);
        sendDeadLetter(message);
        acknowledge(consumer, message);
    }

    private void sendDeadLetter(Message<byte[]> message) {
        broker.run("send to the dead-letter topic",
                () -> deliveries.deadLetter(query.fullTopic(), message));
    }

    // UC-004 BR-010: The event delivery comes first. A crash repeats it.
    // UC-004 BR-012: The system publishes the event delivery to the status topic.
    private void status(Event event, DeliveryStatus status, int attempt, boolean acknowledged,
            @Nullable String reason) {
        broker.run("publish the event delivery", () -> deliveries.status(query.fullTopic(),
                listener.subscriber(), subscription, event.eventId(), status, attempt,
                acknowledged, reason));
    }

    private void acknowledge(Consumer<byte[]> consumer, Message<byte[]> message) {
        broker.run("acknowledge the message", () -> consumer.acknowledge(message));
    }

    private static void close(@Nullable Consumer<byte[]> consumer) {
        if (consumer != null) {
            try {
                consumer.close();
            } catch (PulsarClientException e) {
                log.debug("The consumer did not close: {}", e.toString());
            }
        }
    }
}

package org.infosmid.event.listener;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.infosmid.event.config.EventProperties;
import org.infosmid.event.model.EventListener;
import org.infosmid.event.model.EventRegistry;
import org.infosmid.event.model.EventType;
import org.infosmid.event.model.InvalidListenerException;
import org.infosmid.event.registry.Names;

/** Checks the registration of a listener and determines the topic of its query (UC-004 steps 2 and 3). */
final class QueryResolver {

    private static final int MAX_SUBSCRIBER = 100;

    private final EventRegistry registry;
    private final EventProperties properties;

    QueryResolver(EventRegistry registry, EventProperties properties) {
        this.registry = registry;
        this.properties = properties;
    }

    /**
     * Checks the registration and gives its query.
     *
     * @throws InvalidListenerException when a part is not permitted (UC-004 A1)
     */
    ListenerQuery resolve(EventListener listener) {
        checkRegistration(listener);
        var names = new TreeSet<>(listener.eventTypes());
        var types = names.stream().map(this::latest).toList();
        var topic = topicOf(listener, types);
        var candidates = types.isEmpty() ? onTopic(topic) : types;
        checkAge(listener.age(), candidates);
        var properties = List.copyOf(listener.properties());
        var expressions = List.copyOf(listener.expressions());
        var criteria = Criteria.compile(names, listener.correlationId().orElse(null),
                properties, expressions);
        return new ListenerQuery(topic, this.properties.registryDefaults().topicName(topic),
                names, listener.correlationId().orElse(null), properties, expressions,
                listener.age(), criteria);
    }

    // UC-004 BR-018: A registration has a subscriber name, a function and a batch size.
    private static void checkRegistration(EventListener listener) {
        var subscriber = listener.subscriber();
        if (subscriber == null || subscriber.isBlank()) {
            throw new InvalidListenerException("The subscriber name is missing.");
        }
        // UC-004 BR-018: A subscriber name has no ':', no '/' and no whitespace.
        if (Names.hasForbiddenCharacter(subscriber)) {
            throw new InvalidListenerException("The subscriber name '" + subscriber
                    + "' contains ':', '/' or whitespace.");
        }
        // UC-004 BR-018: A subscriber name has a maximum of 100 characters.
        if (subscriber.length() > MAX_SUBSCRIBER) {
            throw new InvalidListenerException("The subscriber name has "
                    + subscriber.length() + " characters. The maximum is " + MAX_SUBSCRIBER
                    + ".");
        }
        // UC-004 BR-018: A batch size is 1 or more.
        if (listener.batchSize() < 1) {
            throw new InvalidListenerException("The batch size " + listener.batchSize()
                    + " is not valid. A batch size is 1 or more.");
        }
        if (listener.age().isNegative()) {
            throw new InvalidListenerException("The age " + listener.age()
                    + " is not valid. An age is zero or more.");
        }
    }

    // UC-004 BR-020: The system rejects an unknown event type and names it.
    private EventType latest(String name) {
        return registry.find(name).stream().max(Comparator.comparingInt(EventType::version))
                .orElseThrow(() -> new InvalidListenerException(
                        "The event type '" + name + "' is not known."));
    }

    private List<EventType> onTopic(String topic) {
        return registry.eventTypes(false).stream().filter(e -> e.topic().equals(topic))
                .toList();
    }

    // UC-004 BR-020: All event types of one query share one topic.
    private String topicOf(EventListener listener, List<EventType> types) {
        var named = listener.topic().filter(t -> !t.isBlank()).orElse(null);
        var topics = types.stream().map(EventType::topic)
                .collect(Collectors.toCollection(TreeSet::new));
        if (topics.size() > 1) {
            throw new InvalidListenerException(
                    "The event types are on more than one topic: " + String.join(", ", topics)
                            + ".");
        }
        if (named == null) {
            if (topics.isEmpty()) {
                throw new InvalidListenerException("The query has no topic and no event type.");
            }
            return topics.first();
        }
        if (!topics.isEmpty() && !topics.first().equals(named)) {
            var wrong = types.stream().filter(t -> !t.topic().equals(named))
                    .map(EventType::name).collect(Collectors.joining(", "));
            throw new InvalidListenerException("The event types " + wrong
                    + " are not on the topic '" + named + "'.");
        }
        // UC-004 BR-020: A query names a topic only when a registered event type uses it.
        if (topics.isEmpty() && onTopic(named).isEmpty()) {
            throw new InvalidListenerException("No registered event type uses the topic '"
                    + named + "'.");
        }
        return named;
    }

    // UC-004 BR-021: The age is not longer than the largest permitted age.
    private static void checkAge(Duration age, List<EventType> types) {
        var permitted = types.stream().map(EventType::maxAge).max(Comparator.naturalOrder())
                .orElse(Duration.ZERO);
        if (age.compareTo(permitted) > 0) {
            throw new InvalidListenerException("The age " + age
                    + " is longer than the permitted age " + permitted + ".");
        }
    }
}

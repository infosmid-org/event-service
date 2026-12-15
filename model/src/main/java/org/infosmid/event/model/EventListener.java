package org.infosmid.event.model;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * A listener that a Subscriber registers for a query (UC-004). The listener gives the parts of
 * the query and is the registered function that receives the events that pass the query.
 */
public interface EventListener {

    /** Gives the subscriber name (UC-004 BR-018). It has no {@code :}, no {@code /} and no whitespace. */
    String subscriber();

    /** Gives the age of the query, on the publish time. The default is zero (UC-004 BR-018). */
    default Duration age() {
        return Duration.ZERO;
    }

    /**
     * Tells the system to delete the subscription of the query and to create it again at the age
     * (UC-004 BR-004). The default is {@code false}: the system uses an existing subscription as
     * it is.
     */
    default boolean replaySubscription() {
        return false;
    }

    /** Gives the short name of the topic of the query. It can be empty when the event types give it. */
    default Optional<String> topic() {
        return Optional.empty();
    }

    /** Gives the names of the event types of the query. The set can be empty when the query names a topic. */
    default Set<String> eventTypes() {
        return Set.of();
    }

    /** Gives the correlation identity of the query, which compares equality (UC-004 BR-019). */
    default Optional<String> correlationId() {
        return Optional.empty();
    }

    /** Gives the property criteria of the query (UC-004 BR-019). */
    default List<PropertyCriterion> properties() {
        return List.of();
    }

    /** Gives the SpEL expressions of the query. Each gives true or false (UC-004 BR-019). */
    default List<String> expressions() {
        return List.of();
    }

    /** Gives the largest number of events in one batch, 1 or more (UC-004 BR-007). */
    default int batchSize() {
        return 1;
    }

    /**
     * Processes one event that passed the query.
     *
     * @return the result. {@link EventResult#FAIL} and an exception both start a retry (UC-004 A3)
     */
    EventResult processEvent(Event event);

    /**
     * Processes one batch of events in the order of the subscription (UC-004 BR-005).
     *
     * @return one result for each event, in the same order. The default calls
     *         {@link #processEvent(Event)} for each event
     */
    default List<EventResult> processEvents(List<Event> events) {
        return events.stream().map(this::processEvent).toList();
    }
}

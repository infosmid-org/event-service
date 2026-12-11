package org.infosmid.event.model;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

/**
 * One event of the event log. See the entity {@code EVENT} in the entity model.
 *
 * @param eventId       the event identity that the service creates
 * @param eventType     the name of the event type
 * @param eventVersion  the version of the event type
 * @param producer      the name of the event producer
 * @param correlationId the correlation identity. It is the event identity when the producer gives none
 * @param occurredAt    the time when the event occurred
 * @param publishedAt   the publish time
 * @param properties    the properties. The map is empty when the event has none
 * @param payload       the payload, or {@code null} when the event has none
 */
public record Event(
        String eventId,
        String eventType,
        int eventVersion,
        String producer,
        String correlationId,
        Instant occurredAt,
        Instant publishedAt,
        Map<String, String> properties,
        @Nullable Object payload) {

    public Event {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(producer, "producer");
        Objects.requireNonNull(correlationId, "correlationId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(publishedAt, "publishedAt");
        properties = Map.copyOf(Objects.requireNonNull(properties, "properties"));
    }
}

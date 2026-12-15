package org.infosmid.event.model;

import java.time.Instant;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/** The operations on events that the client and the service share. */
public interface EventService {

    /**
     * Publishes an event to the event log (UC-002).
     *
     * @param eventTypeName the name of a registered event type
     * @param producer      the name of the event producer. It must be the owner of the event type
     * @param correlationId the correlation identity, or {@code null} to use the event identity
     * @param occurredAt    the time when the event occurred, or {@code null} to use the time of receipt
     * @param properties    the properties, or {@code null} when the event has none
     * @param payload       the bytes of the payload, or {@code null} or an empty array when the
     *                      event has none
     * @return the event as the event log holds it
     */
    Event publish(
            String eventTypeName,
            String producer,
            @Nullable String correlationId,
            @Nullable Instant occurredAt,
            @Nullable Map<String, String> properties,
            byte @Nullable [] payload
    );
}

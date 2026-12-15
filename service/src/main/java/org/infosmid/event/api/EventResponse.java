package org.infosmid.event.api;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.infosmid.event.model.Event;
import org.jspecify.annotations.Nullable;

/**
 * The confirmation of a publish. The event log has acknowledged the event. The response holds
 * the complete event as the system published it, with the same field names as the message in
 * the event log. A field of the payload is absent when the event has no payload.
 */
public record EventResponse(
        @JsonProperty("event_id") String eventId,
        @JsonProperty("event_type") String eventType,
        @JsonProperty("event_version") int eventVersion,
        @JsonProperty("producer") String producer,
        @JsonProperty("correlation_id") String correlationId,
        @JsonProperty("occurred_at") String occurredAt,
        @JsonProperty("published_at") String publishedAt,
        @JsonProperty("properties") Map<String, String> properties,
        @JsonProperty("payload") @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Object payload) {

    /** Creates the response from the event that the system published. */
    // UC-002 BR-019: The confirmation holds the complete event, not only its identity.
    public static EventResponse from(Event event) {
        return new EventResponse(event.eventId(), event.eventType(), event.eventVersion(),
                event.producer(), event.correlationId(), event.occurredAt().toString(),
                event.publishedAt().toString(), event.properties(), event.payload());
    }
}

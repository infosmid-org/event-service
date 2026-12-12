package org.infosmid.event.api;

import com.fasterxml.jackson.annotation.JsonProperty;

/** The confirmation of a publish. The event log has acknowledged the event. */
public record EventResponse(@JsonProperty("event_id") String eventId) {
}

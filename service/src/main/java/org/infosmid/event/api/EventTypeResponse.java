package org.infosmid.event.api;

import org.infosmid.event.core.registry.EventType;

/** One event type of the list. */
public record EventTypeResponse(String name, int version, String topic, String owner) {

    static EventTypeResponse of(EventType eventType) {
        return new EventTypeResponse(eventType.name(), eventType.version(), eventType.topic(),
                eventType.owner());
    }
}

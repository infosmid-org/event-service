package org.infosmid.event.model;

import org.jspecify.annotations.Nullable;

/** UC-001 A9: the registry holds no such event type or version. */
public class EventTypeNotFoundException extends EventRejectedException {

    public EventTypeNotFoundException(String eventType, @Nullable Integer version) {
        super("The registry does not hold the event type '" + eventType + "'"
                + (version == null ? "" : " with the version " + version) + ".");
    }
}

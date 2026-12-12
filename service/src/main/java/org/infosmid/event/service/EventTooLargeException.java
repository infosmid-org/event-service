package org.infosmid.event.service;

import org.jspecify.annotations.Nullable;

/** UC-002 A5: the event is larger than the message size limit. */
public class EventTooLargeException extends EventRejectedException {

    public EventTooLargeException(@Nullable Long limit, Throwable cause) {
        super(limit == null ? "The event is larger than the message size limit."
                : "The event is larger than the message size limit of " + limit
                        + " bytes.", cause);
    }
}

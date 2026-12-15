package org.infosmid.event.listener;

import org.apache.pulsar.client.api.Message;
import org.infosmid.event.model.Event;
import org.infosmid.event.model.EventType;

/** An event that passed the criteria and waits for the registered function (UC-004 step 8). */
final class Pending {

    final Message<byte[]> message;
    final Event event;
    final EventType type;
    int attempt = 1;

    Pending(Message<byte[]> message, Event event, EventType type) {
        this.message = message;
        this.event = event;
        this.type = type;
    }

    /** True when the message is at the retry limit of its event type (UC-004 BR-008). */
    boolean atRetryLimit() {
        return attempt > type.maxRetry();
    }
}

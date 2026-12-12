package org.infosmid.event.pulsar;

import org.jspecify.annotations.Nullable;

/** The event log refuses a message above its size limit. */
public class MessageTooLargeException extends RuntimeException {

    private final transient @Nullable Long limit;

    public MessageTooLargeException(@Nullable Long limit, Throwable cause) {
        super(cause.getMessage(), cause);
        this.limit = limit;
    }

    /** Gives the size limit in bytes, or {@code null} when the event log gives none. */
    public @Nullable Long limit() {
        return limit;
    }
}

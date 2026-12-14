package org.infosmid.event.pulsar;

/** The event log did not acknowledge a message. */
public class NotAcknowledgedException extends RuntimeException {

    public NotAcknowledgedException(Throwable cause) {
        super(cause.getMessage(), cause);
    }
}

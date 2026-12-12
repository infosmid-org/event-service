package org.infosmid.event.service;

/** The system rejects an event because its input is missing or not valid. */
public abstract class EventRejectedException extends RuntimeException {

    protected EventRejectedException(String message) {
        super(message);
    }

    protected EventRejectedException(String message, Throwable cause) {
        super(message, cause);
    }
}

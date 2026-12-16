package org.infosmid.event.model;

/** UC-004 A1: the registration of a listener is not valid. */
public class InvalidListenerException extends RuntimeException {

    public InvalidListenerException(String message) {
        super(message);
    }

    public InvalidListenerException(String message, Throwable cause) {
        super(message, cause);
    }
}

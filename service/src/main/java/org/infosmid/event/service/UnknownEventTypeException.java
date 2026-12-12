package org.infosmid.event.service;

/** UC-002 A1: the registry holds no entry for the event type. */
public class UnknownEventTypeException extends EventRejectedException {

    public UnknownEventTypeException(String eventType) {
        super("The event type '" + eventType + "' is unknown.");
    }
}

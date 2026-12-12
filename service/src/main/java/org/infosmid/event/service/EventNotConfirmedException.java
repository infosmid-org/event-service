package org.infosmid.event.service;

/** UC-002 A7: the event log did not confirm the placement of the event. */
public class EventNotConfirmedException extends RuntimeException {

    public EventNotConfirmedException(Throwable cause) {
        super("The placement of the event is not confirmed.", cause);
    }
}

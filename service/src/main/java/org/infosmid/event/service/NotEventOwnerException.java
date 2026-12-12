package org.infosmid.event.service;

/** UC-002 A9: the event producer is not the owner of the event type. */
public class NotEventOwnerException extends EventRejectedException {

    public NotEventOwnerException(String eventType) {
        super("The producer is not the owner of the event type '" + eventType + "'.");
    }
}

package org.infosmid.event.service;

/** UC-002 A4: a property has the name of an event field. */
public class ReservedPropertyException extends EventRejectedException {

    public ReservedPropertyException(String property) {
        super("The property name '" + property + "' is reserved.");
    }
}

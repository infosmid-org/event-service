package org.infosmid.event.service;

/** UC-002 A3: a property does not have one string value. */
public class PropertyNotStringException extends EventRejectedException {

    public PropertyNotStringException(String property) {
        super("The property '" + property + "' does not have one string value.");
    }
}

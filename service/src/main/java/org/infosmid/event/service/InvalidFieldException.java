package org.infosmid.event.service;

/** UC-002 A12: a field is not valid. */
public class InvalidFieldException extends EventRejectedException {

    public InvalidFieldException(String field, String reason) {
        super("The field '" + field + "' " + reason + ".");
    }
}

package org.infosmid.event.model;

/** UC-002 A12: a field or a property is not valid. */
public class InvalidFieldException extends EventRejectedException {

    public InvalidFieldException(String field, String reason) {
        this("The field '" + field + "' " + reason + ".");
    }

    private InvalidFieldException(String message) {
        super(message);
    }

    /** UC-002 A12: the property with this name is not valid. */
    public static InvalidFieldException property(String property, String reason) {
        return new InvalidFieldException("The property '" + property + "' " + reason + ".");
    }
}

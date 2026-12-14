package org.infosmid.event.model;

/** UC-001 A10: a request parameter is not valid. */
public class InvalidRequestParameterException extends EventRejectedException {

    public InvalidRequestParameterException(String parameter, String value, String reason) {
        super("The request parameter '" + parameter + "' with the value '" + value + "' "
                + reason + ".");
    }

    public InvalidRequestParameterException(String message) {
        super(message);
    }
}

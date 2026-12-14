package org.infosmid.event.model;

import java.util.List;

/** UC-002 A2: a required field is missing. */
public class MissingFieldException extends EventRejectedException {

    public MissingFieldException(List<String> fields) {
        super("Missing: " + String.join(", ", fields) + ".");
    }
}

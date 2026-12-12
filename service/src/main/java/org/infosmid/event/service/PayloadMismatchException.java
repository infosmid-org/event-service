package org.infosmid.event.service;

import java.util.List;

/** UC-002 A11: the payload is not JSON or does not match the schema. */
public class PayloadMismatchException extends EventRejectedException {

    public PayloadMismatchException(String eventType, List<String> reasons) {
        super("The payload of the event type '" + eventType + "' is not valid: "
                + String.join("; ", reasons));
    }
}

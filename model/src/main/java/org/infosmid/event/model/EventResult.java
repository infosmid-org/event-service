package org.infosmid.event.model;

/** The result that a registered function gives for one event (UC-004 BR-015). */
public enum EventResult {

    /** The function processed the event. The system acknowledges the message. */
    CONFIRM,

    /** The function discards the event (UC-004 A4). The system acknowledges the message. */
    DISCARD,

    /** The function fails to process the event. The system tries again (UC-004 A3). */
    FAIL
}

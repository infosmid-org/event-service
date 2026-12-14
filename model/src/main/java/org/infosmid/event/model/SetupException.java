package org.infosmid.event.model;

/** The system cannot set up an index, a topic, a sink or the ingest pipeline (UC-001 A5). */
public class SetupException extends RuntimeException {

    public SetupException(String target, Throwable cause) {
        super("Cannot set up " + target + ": " + cause.getMessage(), cause);
    }
}

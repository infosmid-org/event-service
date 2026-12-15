package org.infosmid.event.model;

/**
 * UC-004 A2: the system cannot create the subscription or send its audit record. The
 * Subscriber can register the listener again.
 */
public class SubscriptionNotCreatedException extends RuntimeException {

    public SubscriptionNotCreatedException(String topic, Throwable cause) {
        super("Cannot create the subscription on the topic '" + topic
                + "'. Register the listener again: " + cause.getMessage(), cause);
    }
}

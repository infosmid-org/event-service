package org.infosmid.event.core.registry;

import java.time.Duration;
import java.util.Objects;

/**
 * The global values of the registry.
 *
 * @param namespace    the event log namespace, as {@code tenant/namespace}
 * @param maxRetention the maximum retention of the event log namespace
 * @param maxAge       the maximum age of the event log namespace
 * @param maxRetry     the retry limit of an event type that sets none
 * @param ackTimeout   the acknowledgement timeout of an event type that sets none
 */
public record RegistryDefaults(
        String namespace,
        Duration maxRetention,
        Duration maxAge,
        int maxRetry,
        Duration ackTimeout) {

    public RegistryDefaults {
        Objects.requireNonNull(namespace, "namespace");
        requirePositive(maxRetention, "maxRetention");
        requirePositive(maxAge, "maxAge");
        requirePositive(ackTimeout, "ackTimeout");
        if (maxRetry < 0) {
            throw new IllegalArgumentException("maxRetry must be 0 or more");
        }
    }

    /** Gives the full name of a topic in the event log namespace. */
    public String topicName(String shortName) {
        return "persistent://" + namespace + "/" + shortName;
    }

    private static void requirePositive(Duration value, String name) {
        if (!Objects.requireNonNull(value, name).isPositive()) {
            throw new IllegalArgumentException(name + " must be above zero");
        }
    }
}

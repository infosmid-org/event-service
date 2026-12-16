package org.infosmid.event.listener;

import java.util.function.Predicate;
import java.util.function.Supplier;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.infosmid.event.model.InvalidListenerException;
import org.jspecify.annotations.Nullable;

/** Publishes the observability records of the library (UC-004 BR-017, FR-128). */
final class ListenerObservations {

    static final String REGISTER = "event.listener.register";
    static final String PROCESS = "event.listener.process";
    static final String CALL = "event.listener.call";
    static final String DELIVERY = "event.listener.delivery";
    static final String EXPRESSION = "event.listener.expression";
    static final String BROKER = "event.listener.broker";

    private ListenerObservations() {
    }

    /** The key of the subscriber name. Monitoring groups the failures by it (NFR-021). */
    static final String SUBSCRIBER = "subscriber";

    // UC-004 BR-017: The record holds the timestamp, the duration and the outcome.
    static <T> T observe(ObservationRegistry registry, String name, @Nullable String subscriber,
            Supplier<T> operation) {
        return observe(registry, name, subscriber, operation, result -> false);
    }

    /**
     * UC-004 BR-017: observes an operation. The outcome is FAILED when the operation throws an
     * exception, or when {@code failed} is true for its result (BR-024).
     */
    static <T> T observe(ObservationRegistry registry, String name, @Nullable String subscriber,
            Supplier<T> operation, Predicate<T> failed) {
        var observation = start(registry, name, subscriber);
        var outcome = "FAILED";
        try (var scope = observation.openScope()) {
            T result = operation.get();
            outcome = failed.test(result) ? "FAILED" : "SUCCESS";
            return result;
        } catch (InvalidListenerException e) {
            // UC-004 BR-017: The outcome is INVALID_INPUT for a query that is not valid.
            outcome = "INVALID_INPUT";
            observation.error(e);
            throw e;
        } catch (RuntimeException e) {
            observation.error(e);
            throw e;
        } finally {
            observation.lowCardinalityKeyValue("outcome", outcome).stop();
        }
    }

    // UC-004 BR-017: A rejected query publishes a record with the outcome INVALID_INPUT.
    static void invalid(ObservationRegistry registry, String name, @Nullable String subscriber,
            Throwable problem) {
        var observation = start(registry, name, subscriber);
        observation.error(problem);
        observation.lowCardinalityKeyValue("outcome", "INVALID_INPUT").stop();
    }

    // UC-004 BR-024: A failed delivery publishes a record with the outcome FAILED.
    static void failed(ObservationRegistry registry, String name, @Nullable String subscriber,
            Throwable problem) {
        var observation = start(registry, name, subscriber);
        observation.error(problem);
        observation.lowCardinalityKeyValue("outcome", "FAILED").stop();
    }

    /** Starts a record that carries the subscriber name (NFR-021). */
    static Observation start(ObservationRegistry registry, String name,
            @Nullable String subscriber) {
        return Observation.createNotStarted(name, registry)
                .lowCardinalityKeyValue(SUBSCRIBER, subscriber == null || subscriber.isBlank()
                        ? "unknown" : subscriber)
                .start();
    }
}

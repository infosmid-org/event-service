package org.infosmid.event.listener;

import java.util.function.Supplier;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.infosmid.event.model.InvalidListenerException;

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

    // UC-004 BR-017: The record holds the timestamp, the duration and the outcome.
    static <T> T observe(ObservationRegistry registry, String name, Supplier<T> operation) {
        var observation = Observation.createNotStarted(name, registry).start();
        var outcome = "FAILED";
        try (var scope = observation.openScope()) {
            T result = operation.get();
            outcome = "SUCCESS";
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

    // UC-004 BR-024: A failed delivery publishes a record with the outcome FAILED.
    static void failed(ObservationRegistry registry, String name, Throwable problem) {
        var observation = Observation.createNotStarted(name, registry).start();
        observation.error(problem);
        observation.lowCardinalityKeyValue("outcome", "FAILED").stop();
    }
}

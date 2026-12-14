package org.infosmid.event.service;

import java.util.function.Supplier;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.infosmid.event.model.EventRejectedException;
import org.infosmid.event.model.InvalidRegistryException;

/** Publishes the observability record of one operation (FR-128). */
final class Outcome {

    private Outcome() {
    }

    // UC-001 BR-018: The record holds the timestamp, the duration and the outcome.
    // UC-002 BR-015: A rejected event has the outcome INVALID_INPUT.
    static <T> T observe(ObservationRegistry registry, String name, Supplier<T> operation) {
        var observation = Observation.createNotStarted(name, registry).start();
        var outcome = "FAILED";
        try (var scope = observation.openScope()) {
            T result = operation.get();
            outcome = "SUCCESS";
            return result;
        } catch (InvalidRegistryException | EventRejectedException e) {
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
}

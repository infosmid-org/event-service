package org.infosmid.event.api;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;

/** Publishes the observability record of a request that a controller rejects itself. */
final class RejectedRequests {

    private RejectedRequests() {
    }

    // UC-001 BR-018, UC-002 BR-015: A rejected request has one record with INVALID_INPUT.
    static void record(ObservationRegistry observations, String operation,
            RuntimeException rejection) {
        var observation = Observation.createNotStarted(operation, observations).start();
        observation.error(rejection);
        observation.lowCardinalityKeyValue("outcome", "INVALID_INPUT").stop();
    }
}

package org.infosmid.event.listener;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.infosmid.event.model.EventListener;
import org.infosmid.event.model.EventResult;
import org.jspecify.annotations.Nullable;

/** Calls the registered function for one event and limits the time of the call. */
final class FunctionCall {

    /** The result of one call, and the reason of a failure. */
    record Result(EventResult result, @Nullable String reason) {
    }

    private final EventListener listener;
    private final String subscription;
    private final ObservationRegistry observations;

    FunctionCall(EventListener listener, String subscription,
            ObservationRegistry observations) {
        this.listener = listener;
        this.subscription = subscription;
        this.observations = observations;
    }

    // UC-004 BR-007: The function gets one event, and the call waits for its result.
    // UC-004 BR-015: The event type gives the acknowledgement timeout of the call.
    Result call(Pending pending) {
        var timeout = pending.type.ackTimeout();
        // UC-004 BR-017: Each call of the registered function has its own record.
        var observation = ListenerObservations.start(observations, ListenerObservations.CALL,
                listener.subscriber());
        var outcome = "FAILED";
        var future = CompletableFuture.supplyAsync(() -> listener.processEvent(pending.event),
                task -> Thread.ofVirtual().name("function-" + subscription).start(task));
        try {
            var result = future.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
            if (result == null) {
                return failure("The registered function gives no result", observation);
            }
            // UC-004 BR-017: A failure that the function reports is the outcome FAILED.
            if (result == EventResult.FAIL) {
                return failure("The registered function reports a failure", observation);
            }
            outcome = "SUCCESS";
            return new Result(result, null);
        } catch (TimeoutException e) {
            // UC-004 A3: No answer within the acknowledgement timeout is a failure.
            future.cancel(true);
            return failure("The registered function does not answer within " + timeout,
                    observation);
        } catch (ExecutionException e) {
            observation.error(e.getCause());
            return failure("The registered function fails: " + e.getCause(), null);
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new BrokerRetry.Stopped();
        } finally {
            observation.lowCardinalityKeyValue("outcome", outcome).stop();
        }
    }

    private static Result failure(String reason, @Nullable Observation observation) {
        if (observation != null) {
            observation.error(new IllegalStateException(reason));
        }
        return new Result(EventResult.FAIL, reason);
    }
}

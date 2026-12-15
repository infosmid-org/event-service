package org.infosmid.event.listener;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.infosmid.event.model.EventListener;
import org.infosmid.event.model.EventResult;
import org.jspecify.annotations.Nullable;

/** Calls the registered function for a batch and limits the time of the call. */
final class FunctionCall {

    /** The results of one call, one for each event, and the reason of a failure. */
    record Result(List<EventResult> results, @Nullable String reason) {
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

    // UC-004 BR-015: A batch uses the shortest acknowledgement timeout of its events.
    Result call(List<Pending> pending) {
        var events = pending.stream().map(p -> p.event).toList();
        var timeout = pending.stream().map(p -> p.type.ackTimeout())
                .min(Comparator.naturalOrder()).orElseThrow();
        // UC-004 BR-017: Each call of the registered function has its own record.
        var observation = Observation.createNotStarted(ListenerObservations.CALL, observations)
                .start();
        var outcome = "FAILED";
        var future = CompletableFuture.supplyAsync(() -> listener.processEvents(events),
                task -> Thread.ofVirtual().name("function-" + subscription).start(task));
        try {
            var results = future.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
            if (results == null || results.size() != events.size()) {
                return failure(events.size(), "The registered function gives "
                        + (results == null ? "no" : results.size()) + " results for "
                        + events.size() + " events", observation);
            }
            outcome = "SUCCESS";
            return new Result(List.copyOf(results), "The registered function reports a failure");
        } catch (TimeoutException e) {
            // UC-004 A3: No answer within the acknowledgement timeout is a failure.
            future.cancel(true);
            return failure(events.size(), "The registered function does not answer within "
                    + timeout, observation);
        } catch (ExecutionException e) {
            observation.error(e.getCause());
            return failure(events.size(), "The registered function fails: " + e.getCause(),
                    null);
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new BrokerRetry.Stopped();
        } finally {
            observation.lowCardinalityKeyValue("outcome", outcome).stop();
        }
    }

    private static Result failure(int count, String reason, @Nullable Observation observation) {
        if (observation != null) {
            observation.error(new IllegalStateException(reason));
        }
        return new Result(Collections.nCopies(count, EventResult.FAIL), reason);
    }
}

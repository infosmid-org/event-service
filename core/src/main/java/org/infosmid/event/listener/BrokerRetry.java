package org.infosmid.event.listener;

import java.time.Duration;
import java.util.function.BooleanSupplier;

import io.micrometer.observation.ObservationRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Tries an operation on Pulsar again (UC-004 A6 and BR-016). The delay doubles after each
 * failure, up to the longest delay. After the permitted retries, it reports the problem and
 * goes on at the longest delay, while the listener runs.
 */
final class BrokerRetry {

    private static final Logger log = LoggerFactory.getLogger(BrokerRetry.class);

    /** The thread of the listener must stop. */
    static final class Stopped extends RuntimeException {
        Stopped() {
            super(null, null, false, false);
        }
    }

    @FunctionalInterface
    interface Operation<T> {
        T run() throws Exception;
    }

    @FunctionalInterface
    interface VoidOperation {
        void run() throws Exception;
    }

    private final String subscription;
    private final ListenerProperties properties;
    private final ObservationRegistry observations;
    private final BooleanSupplier running;

    BrokerRetry(String subscription, ListenerProperties properties,
            ObservationRegistry observations, BooleanSupplier running) {
        this.subscription = subscription;
        this.properties = properties;
        this.observations = observations;
        this.running = running;
    }

    <T> T run(String operation, Operation<T> call) {
        long failures = 0;
        while (running.getAsBoolean()) {
            try {
                return call.run();
            } catch (Exception e) {
                if (!running.getAsBoolean() || e instanceof InterruptedException) {
                    throw new Stopped();
                }
                failures++;
                if (failures == properties.messageBusMaxRetries() + 1L) {
                    log.error("The listener {} cannot {} after {} retries: {}", subscription,
                            operation, properties.messageBusMaxRetries(), e.toString());
                    ListenerObservations.failed(observations,
                            ListenerObservations.BROKER, e);
                }
                pause(delay(failures));
            }
        }
        throw new Stopped();
    }

    void run(String operation, VoidOperation call) {
        run(operation, () -> {
            call.run();
            return null;
        });
    }

    void pause(Duration time) {
        try {
            Thread.sleep(time);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Stopped();
        }
    }

    private Duration delay(long failures) {
        var delay = properties.retryDelay();
        var longest = properties.maxRetryDelay();
        for (long i = 1; i < failures && delay.compareTo(longest) < 0; i++) {
            delay = delay.multipliedBy(2);
        }
        return delay.compareTo(longest) > 0 ? longest : delay;
    }
}

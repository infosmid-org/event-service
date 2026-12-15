package org.infosmid.event.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.UUID;

import org.springframework.stereotype.Component;

/** Creates event identities as UUID version 7, which sorts by time. */
@Component
public class EventIdentities {

    private final SecureRandom random = new SecureRandom();
    private final Clock clock;
    private long millis;
    private int counter;

    EventIdentities(Clock clock) {
        this.clock = clock;
    }

    // UC-002 BR-001: An event identity is unique, permanent and sorts by time.
    // UC-002 BR-006: The identity is the key. It does not come from the log position.
    public synchronized String next() {
        long now = clock.millis();
        if (now > millis) {
            millis = now;
            counter = random.nextInt(0x800);
        } else if (++counter > 0xfff) {
            // The counter keeps the order within one millisecond.
            millis++;
            counter = 0;
        }
        long high = millis << 16 | 0x7000L | counter;
        long low = random.nextLong() >>> 2 | 0x8000000000000000L;
        return new UUID(high, low).toString();
    }
}

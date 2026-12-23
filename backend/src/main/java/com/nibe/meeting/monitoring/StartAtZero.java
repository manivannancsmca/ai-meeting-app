package com.nibe.meeting.monitoring;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

/**
 * Creates measurements before the first event. Prometheus only sees changes, so without this
 * the first failure after a start would not be counted.
 */
public final class StartAtZero {

    private StartAtZero() {
    }

    /** The timer that an observation with this name and these low cardinality values will use. */
    public static void observation(MeterRegistry meters, String name, String... tags) {
        Timer.builder(name).tags(tags).tag("error", "none").register(meters);
    }
}

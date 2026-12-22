package com.wakalrm.core.alarm;

import java.time.Duration;
import java.util.Objects;

/**
 * Configurable timing thresholds for the alarm wake-up lifecycle.
 * Supports both production defaults and shortened Demo / Time-Warp intervals.
 */
public record AlarmTimingPolicy(
        Duration gracePeriod,
        Duration idleTimeout,
        Duration criticalOversleepThreshold
) {

    public static final AlarmTimingPolicy DEFAULT = new AlarmTimingPolicy(
            Duration.ofSeconds(60),
            Duration.ofMinutes(2),
            Duration.ofMinutes(5)
    );

    public AlarmTimingPolicy {
        Objects.requireNonNull(gracePeriod, "gracePeriod must not be null");
        Objects.requireNonNull(idleTimeout, "idleTimeout must not be null");
        Objects.requireNonNull(criticalOversleepThreshold, "criticalOversleepThreshold must not be null");

        if (gracePeriod.isNegative() || gracePeriod.isZero()) {
            throw new IllegalArgumentException("gracePeriod must be positive");
        }
        if (idleTimeout.isNegative() || idleTimeout.isZero()) {
            throw new IllegalArgumentException("idleTimeout must be positive");
        }
        if (criticalOversleepThreshold.isNegative() || criticalOversleepThreshold.isZero()) {
            throw new IllegalArgumentException("criticalOversleepThreshold must be positive");
        }
    }

    public static AlarmTimingPolicy demo() {
        return new AlarmTimingPolicy(
                Duration.ofSeconds(5),
                Duration.ofSeconds(10),
                Duration.ofSeconds(20)
        );
    }
}

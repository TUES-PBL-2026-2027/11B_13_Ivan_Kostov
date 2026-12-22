package com.wakalrm.core.alarm;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * User clicked Start Solving: alarm sound is muted while solving a wake-up challenge.
 * Enforces the 2-minute idle trap: inactivity reverts to OVERSLEEPING or CRITICAL_OVERSLEEP.
 */
public final class SolvingState implements AlarmState {

    public static final SolvingState INSTANCE = new SolvingState();

    private SolvingState() {
    }

    @Override
    public AlarmStatus status() {
        return AlarmStatus.SOLVING;
    }

    @Override
    public AlarmState onIdleTimeout(Instant now, Instant oversleepStartedAt, Duration criticalThreshold) {
        Objects.requireNonNull(now, "now must not be null");
        Objects.requireNonNull(oversleepStartedAt, "oversleepStartedAt must not be null");
        Objects.requireNonNull(criticalThreshold, "criticalThreshold must not be null");

        Duration totalOversleep = Duration.between(oversleepStartedAt, now);
        if (totalOversleep.compareTo(criticalThreshold) >= 0) {
            return CriticalOversleepState.INSTANCE;
        }
        return OversleepingState.INSTANCE;
    }

    @Override
    public AlarmState markAwake(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        return AwakeState.INSTANCE;
    }
}

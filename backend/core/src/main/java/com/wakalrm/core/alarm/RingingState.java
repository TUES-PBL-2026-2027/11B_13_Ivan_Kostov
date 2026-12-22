package com.wakalrm.core.alarm;

import java.time.Instant;
import java.util.Objects;

/**
 * Alarm is actively ringing during the initial grace period.
 * Still prank-proof: friends cannot nudge or call until the grace period expires.
 */
public final class RingingState implements AlarmState {

    public static final RingingState INSTANCE = new RingingState();

    private RingingState() {
    }

    @Override
    public AlarmStatus status() {
        return AlarmStatus.RINGING;
    }

    @Override
    public AlarmState expireGracePeriod(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        return OversleepingState.INSTANCE;
    }

    @Override
    public AlarmState startSolving(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        return SolvingState.INSTANCE;
    }
}

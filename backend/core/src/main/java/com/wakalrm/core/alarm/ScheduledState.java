package com.wakalrm.core.alarm;

import java.time.Instant;
import java.util.Objects;

/**
 * Initial state before the alarm's scheduled time is reached.
 * Prank-proof: rejects both audio nudges and phone calls.
 */
public final class ScheduledState implements AlarmState {

    public static final ScheduledState INSTANCE = new ScheduledState();

    private ScheduledState() {
    }

    @Override
    public AlarmStatus status() {
        return AlarmStatus.SCHEDULED;
    }

    @Override
    public AlarmState trigger(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        return RingingState.INSTANCE;
    }
}

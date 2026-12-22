package com.wakalrm.core.alarm;

import java.time.Instant;
import java.util.Objects;

/**
 * User failed to respond within the grace period (or timed out while solving under 5 minutes).
 * Custom audio nudges are allowed; emergency phone calls remain locked until >5 minutes.
 */
public final class OversleepingState implements AlarmState {

    public static final OversleepingState INSTANCE = new OversleepingState();

    private OversleepingState() {
    }

    @Override
    public AlarmStatus status() {
        return AlarmStatus.OVERSLEEPING;
    }

    @Override
    public boolean allowsAudioNudge() {
        return true;
    }

    @Override
    public AlarmState escalateToCritical(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        return CriticalOversleepState.INSTANCE;
    }

    @Override
    public AlarmState startSolving(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        return SolvingState.INSTANCE;
    }
}

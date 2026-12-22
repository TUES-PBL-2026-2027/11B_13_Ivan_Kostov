package com.wakalrm.core.alarm;

import java.time.Instant;
import java.util.Objects;

/**
 * User has been oversleeping for more than the critical threshold (default >5 minutes).
 * Unlocks both custom audio nudges and gated emergency phone call escalation.
 */
public final class CriticalOversleepState implements AlarmState {

    public static final CriticalOversleepState INSTANCE = new CriticalOversleepState();

    private CriticalOversleepState() {
    }

    @Override
    public AlarmStatus status() {
        return AlarmStatus.CRITICAL_OVERSLEEP;
    }

    @Override
    public boolean allowsAudioNudge() {
        return true;
    }

    @Override
    public boolean allowsPhoneCall() {
        return true;
    }

    @Override
    public AlarmState startSolving(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        return SolvingState.INSTANCE;
    }
}

package com.wakalrm.core.alarm;

import com.wakalrm.core.exception.IllegalAlarmTransitionException;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * State Pattern for the WakAlrm alarm instance lifecycle.
 * Enforces prank protection, >5-minute emergency call escalation, and 2-minute idle fallback.
 */
public sealed interface AlarmState
        permits ScheduledState,
                RingingState,
                OversleepingState,
                CriticalOversleepState,
                SolvingState,
                AwakeState {

    AlarmStatus status();

    /**
     * Prank-proof invariant: only OVERSLEEPING and CRITICAL_OVERSLEEP allow custom audio nudges.
     */
    default boolean allowsAudioNudge() {
        return false;
    }

    /**
     * Call escalation invariant: only CRITICAL_OVERSLEEP (>5 min oversleeping) unlocks emergency calls.
     */
    default boolean allowsPhoneCall() {
        return false;
    }

    default boolean isTerminal() {
        return false;
    }

    default AlarmState trigger(Instant now) {
        throw new IllegalAlarmTransitionException(status(), "trigger", "only SCHEDULED alarms can be triggered");
    }

    default AlarmState expireGracePeriod(Instant now) {
        throw new IllegalAlarmTransitionException(status(), "expireGracePeriod", "only RINGING alarms can expire their grace period");
    }

    default AlarmState escalateToCritical(Instant now) {
        throw new IllegalAlarmTransitionException(status(), "escalateToCritical", "only OVERSLEEPING alarms can escalate to CRITICAL_OVERSLEEP");
    }

    default AlarmState startSolving(Instant now) {
        throw new IllegalAlarmTransitionException(status(), "startSolving", "cannot start solving from this state");
    }

    default AlarmState onIdleTimeout(Instant now, Instant oversleepStartedAt, Duration criticalThreshold) {
        throw new IllegalAlarmTransitionException(status(), "onIdleTimeout", "idle timeout only applies while SOLVING");
    }

    default AlarmState markAwake(Instant now) {
        throw new IllegalAlarmTransitionException(status(), "markAwake", "user must be SOLVING a wake-up challenge to become AWAKE");
    }

    static AlarmState fromStatus(AlarmStatus status) {
        Objects.requireNonNull(status, "status must not be null");
        return switch (status) {
            case SCHEDULED -> ScheduledState.INSTANCE;
            case RINGING -> RingingState.INSTANCE;
            case OVERSLEEPING -> OversleepingState.INSTANCE;
            case CRITICAL_OVERSLEEP -> CriticalOversleepState.INSTANCE;
            case SOLVING -> SolvingState.INSTANCE;
            case AWAKE -> AwakeState.INSTANCE;
        };
    }
}

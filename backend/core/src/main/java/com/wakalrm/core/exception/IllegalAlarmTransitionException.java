package com.wakalrm.core.exception;

import com.wakalrm.core.alarm.AlarmStatus;

/**
 * Thrown when an alarm instance attempts an illegal state transition or violates timing preconditions.
 */
public final class IllegalAlarmTransitionException extends DomainException {

    private final AlarmStatus currentStatus;
    private final String action;

    public IllegalAlarmTransitionException(AlarmStatus currentStatus, String action, String reason) {
        super("Cannot perform '%s' while alarm is in status %s: %s".formatted(action, currentStatus, reason));
        this.currentStatus = currentStatus;
        this.action = action;
    }

    public AlarmStatus currentStatus() {
        return currentStatus;
    }

    public String action() {
        return action;
    }
}

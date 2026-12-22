package com.wakalrm.core.alarm;

/**
 * Persistent lifecycle statuses of an alarm instance, matching the PostgreSQL CHECK constraint.
 */
public enum AlarmStatus {
    SCHEDULED,
    RINGING,
    OVERSLEEPING,
    CRITICAL_OVERSLEEP,
    SOLVING,
    AWAKE
}

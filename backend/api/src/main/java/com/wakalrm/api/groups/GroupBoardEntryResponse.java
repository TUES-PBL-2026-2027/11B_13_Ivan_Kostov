package com.wakalrm.api.groups;

import com.wakalrm.core.alarm.AlarmStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * Single member row from the v_group_live_status PostgreSQL view.
 * Explicitly excludes phone_number to enforce the WakAlrm privacy rule.
 */
public record GroupBoardEntryResponse(
        UUID userId,
        String username,
        UUID alarmId,
        UUID alarmInstanceId,
        Instant scheduledFor,
        AlarmStatus status,
        Instant oversleepStartedAt,
        Instant wokenUpAt,
        boolean allowEmergencyCalls
) {
}

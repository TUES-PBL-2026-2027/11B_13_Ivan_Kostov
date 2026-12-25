package com.wakalrm.core.realtime;

import com.wakalrm.core.alarm.AlarmStatus;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Real-time group board status event published over Redis Pub/Sub and fanned out
 * to WebSocket STOMP subscribers on {@code /topic/groups/{groupId}}.
 * Explicitly excludes {@code phoneNumber} to uphold the WakAlrm privacy invariant.
 */
public record GroupEventMessage(
        GroupEventType eventType,
        UUID groupId,
        UUID alarmInstanceId,
        UUID alarmId,
        UUID userId,
        String username,
        AlarmStatus status,
        Instant scheduledFor,
        Instant ringStartedAt,
        Instant oversleepStartedAt,
        Instant lastActivityAt,
        Instant wokenUpAt,
        Instant occurredAt,
        AudioNudgePayload nudge,
        CallEscalationPayload callEscalation
) {

    public GroupEventMessage {
        Objects.requireNonNull(eventType, "eventType must not be null");
        Objects.requireNonNull(groupId, "groupId must not be null");
        Objects.requireNonNull(alarmInstanceId, "alarmInstanceId must not be null");
        Objects.requireNonNull(alarmId, "alarmId must not be null");
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(username, "username must not be null");
        Objects.requireNonNull(status, "status must not be null");
        Objects.requireNonNull(scheduledFor, "scheduledFor must not be null");
        Objects.requireNonNull(occurredAt, "occurredAt must not be null");
    }

    public GroupEventMessage(
            GroupEventType eventType,
            UUID groupId,
            UUID alarmInstanceId,
            UUID alarmId,
            UUID userId,
            String username,
            AlarmStatus status,
            Instant scheduledFor,
            Instant ringStartedAt,
            Instant oversleepStartedAt,
            Instant lastActivityAt,
            Instant wokenUpAt,
            Instant occurredAt
    ) {
        this(
                eventType,
                groupId,
                alarmInstanceId,
                alarmId,
                userId,
                username,
                status,
                scheduledFor,
                ringStartedAt,
                oversleepStartedAt,
                lastActivityAt,
                wokenUpAt,
                occurredAt,
                null,
                null
        );
    }

    public GroupEventMessage(
            GroupEventType eventType,
            UUID groupId,
            UUID alarmInstanceId,
            UUID alarmId,
            UUID userId,
            String username,
            AlarmStatus status,
            Instant scheduledFor,
            Instant ringStartedAt,
            Instant oversleepStartedAt,
            Instant lastActivityAt,
            Instant wokenUpAt,
            Instant occurredAt,
            AudioNudgePayload nudge
    ) {
        this(
                eventType,
                groupId,
                alarmInstanceId,
                alarmId,
                userId,
                username,
                status,
                scheduledFor,
                ringStartedAt,
                oversleepStartedAt,
                lastActivityAt,
                wokenUpAt,
                occurredAt,
                nudge,
                null
        );
    }
}

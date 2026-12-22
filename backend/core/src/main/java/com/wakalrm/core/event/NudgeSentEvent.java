package com.wakalrm.core.event;

import com.wakalrm.core.alarm.NudgeType;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Emitted when a group member sends a custom AUDIO nudge or triggers an escalated CALL nudge.
 */
public record NudgeSentEvent(
        UUID alarmInstanceId,
        UUID groupId,
        UUID targetUserId,
        UUID senderId,
        NudgeType nudgeType,
        UUID soundId,
        Instant occurredAt
) implements DomainEvent {

    public NudgeSentEvent {
        Objects.requireNonNull(alarmInstanceId, "alarmInstanceId must not be null");
        Objects.requireNonNull(groupId, "groupId must not be null");
        Objects.requireNonNull(targetUserId, "targetUserId must not be null");
        Objects.requireNonNull(senderId, "senderId must not be null");
        Objects.requireNonNull(nudgeType, "nudgeType must not be null");
        Objects.requireNonNull(occurredAt, "occurredAt must not be null");

        if (nudgeType == NudgeType.AUDIO && soundId == null) {
            throw new IllegalArgumentException("AUDIO nudge requires a non-null soundId");
        }
        if (nudgeType == NudgeType.CALL && soundId != null) {
            throw new IllegalArgumentException("CALL nudge must have a null soundId");
        }
    }
}

package com.wakalrm.core.event;

import com.wakalrm.core.alarm.AlarmStatus;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Emitted when a user stays idle while SOLVING past the idle timeout and is reverted to oversleeping.
 */
public record ChallengeTimedOutEvent(
        UUID alarmInstanceId,
        UUID groupId,
        UUID ownerUserId,
        AlarmStatus revertedToStatus,
        Instant occurredAt
) implements DomainEvent {

    public ChallengeTimedOutEvent {
        Objects.requireNonNull(alarmInstanceId, "alarmInstanceId must not be null");
        Objects.requireNonNull(groupId, "groupId must not be null");
        Objects.requireNonNull(ownerUserId, "ownerUserId must not be null");
        Objects.requireNonNull(revertedToStatus, "revertedToStatus must not be null");
        Objects.requireNonNull(occurredAt, "occurredAt must not be null");

        if (revertedToStatus != AlarmStatus.OVERSLEEPING && revertedToStatus != AlarmStatus.CRITICAL_OVERSLEEP) {
            throw new IllegalArgumentException("revertedToStatus must be OVERSLEEPING or CRITICAL_OVERSLEEP");
        }
    }
}

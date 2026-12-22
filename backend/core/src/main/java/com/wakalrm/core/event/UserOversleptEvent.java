package com.wakalrm.core.event;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Emitted when an alarm enters OVERSLEEPING or escalates to CRITICAL_OVERSLEEP.
 */
public record UserOversleptEvent(
        UUID alarmInstanceId,
        UUID groupId,
        UUID ownerUserId,
        boolean critical,
        Instant oversleepStartedAt,
        Instant occurredAt
) implements DomainEvent {

    public UserOversleptEvent {
        Objects.requireNonNull(alarmInstanceId, "alarmInstanceId must not be null");
        Objects.requireNonNull(groupId, "groupId must not be null");
        Objects.requireNonNull(ownerUserId, "ownerUserId must not be null");
        Objects.requireNonNull(oversleepStartedAt, "oversleepStartedAt must not be null");
        Objects.requireNonNull(occurredAt, "occurredAt must not be null");
    }
}

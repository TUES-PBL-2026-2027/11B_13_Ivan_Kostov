package com.wakalrm.core.event;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Emitted when a user solves their wake-up challenge and transitions to the terminal AWAKE state.
 */
public record UserWokeUpEvent(
        UUID alarmInstanceId,
        UUID groupId,
        UUID ownerUserId,
        Instant scheduledFor,
        Instant occurredAt
) implements DomainEvent {

    public UserWokeUpEvent {
        Objects.requireNonNull(alarmInstanceId, "alarmInstanceId must not be null");
        Objects.requireNonNull(groupId, "groupId must not be null");
        Objects.requireNonNull(ownerUserId, "ownerUserId must not be null");
        Objects.requireNonNull(scheduledFor, "scheduledFor must not be null");
        Objects.requireNonNull(occurredAt, "occurredAt must not be null");
    }
}

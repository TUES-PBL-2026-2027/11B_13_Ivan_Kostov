package com.wakalrm.core.event;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Emitted when a scheduled alarm reaches its target time and transitions to RINGING.
 */
public record AlarmTriggeredEvent(
        UUID alarmInstanceId,
        UUID alarmId,
        UUID groupId,
        UUID ownerUserId,
        Instant occurredAt
) implements DomainEvent {

    public AlarmTriggeredEvent {
        Objects.requireNonNull(alarmInstanceId, "alarmInstanceId must not be null");
        Objects.requireNonNull(alarmId, "alarmId must not be null");
        Objects.requireNonNull(groupId, "groupId must not be null");
        Objects.requireNonNull(ownerUserId, "ownerUserId must not be null");
        Objects.requireNonNull(occurredAt, "occurredAt must not be null");
    }
}

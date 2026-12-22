package com.wakalrm.core.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Sealed hierarchy of domain events emitted by AlarmInstanceDomain.
 * Decouples pure domain state transitions from WebSocket broadcasting and metrics.
 */
public sealed interface DomainEvent
        permits AlarmTriggeredEvent,
                UserOversleptEvent,
                NudgeSentEvent,
                ChallengeTimedOutEvent,
                UserWokeUpEvent {

    UUID alarmInstanceId();

    UUID groupId();

    Instant occurredAt();
}

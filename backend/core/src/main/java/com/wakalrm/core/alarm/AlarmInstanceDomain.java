package com.wakalrm.core.alarm;

import com.wakalrm.core.event.AlarmTriggeredEvent;
import com.wakalrm.core.event.ChallengeTimedOutEvent;
import com.wakalrm.core.event.DomainEvent;
import com.wakalrm.core.event.NudgeSentEvent;
import com.wakalrm.core.event.UserOversleptEvent;
import com.wakalrm.core.event.UserWokeUpEvent;
import com.wakalrm.core.exception.EmergencyCallNotAllowedException;
import com.wakalrm.core.exception.IllegalAlarmTransitionException;
import com.wakalrm.core.exception.NudgeNotAllowedException;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Pure-Java domain aggregate representing a single scheduled alarm occurrence.
 * Delegates lifecycle transition and permission checks to its current {@link AlarmState}
 * and records {@link DomainEvent}s for downstream listeners (WebSockets, metrics, audit logs).
 */
public final class AlarmInstanceDomain {

    private final UUID id;
    private final UUID alarmId;
    private final UUID groupId;
    private final UUID ownerUserId;
    private final Instant scheduledFor;

    private AlarmState state;
    private Instant ringStartedAt;
    private Instant oversleepStartedAt;
    private Instant lastActivityAt;
    private Instant wokenUpAt;

    private final List<DomainEvent> domainEvents = new ArrayList<>();

    private AlarmInstanceDomain(
            UUID id,
            UUID alarmId,
            UUID groupId,
            UUID ownerUserId,
            Instant scheduledFor,
            AlarmState state,
            Instant ringStartedAt,
            Instant oversleepStartedAt,
            Instant lastActivityAt,
            Instant wokenUpAt
    ) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.alarmId = Objects.requireNonNull(alarmId, "alarmId must not be null");
        this.groupId = Objects.requireNonNull(groupId, "groupId must not be null");
        this.ownerUserId = Objects.requireNonNull(ownerUserId, "ownerUserId must not be null");
        this.scheduledFor = Objects.requireNonNull(scheduledFor, "scheduledFor must not be null");
        this.state = Objects.requireNonNull(state, "state must not be null");
        this.ringStartedAt = ringStartedAt;
        this.oversleepStartedAt = oversleepStartedAt;
        this.lastActivityAt = lastActivityAt;
        this.wokenUpAt = wokenUpAt;

        validateInvariants();
    }

    public static AlarmInstanceDomain schedule(
            UUID id,
            UUID alarmId,
            UUID groupId,
            UUID ownerUserId,
            Instant scheduledFor
    ) {
        return new AlarmInstanceDomain(
                id,
                alarmId,
                groupId,
                ownerUserId,
                scheduledFor,
                ScheduledState.INSTANCE,
                null,
                null,
                null,
                null
        );
    }

    public static AlarmInstanceDomain rehydrate(
            UUID id,
            UUID alarmId,
            UUID groupId,
            UUID ownerUserId,
            Instant scheduledFor,
            AlarmStatus status,
            Instant ringStartedAt,
            Instant oversleepStartedAt,
            Instant lastActivityAt,
            Instant wokenUpAt
    ) {
        return new AlarmInstanceDomain(
                id,
                alarmId,
                groupId,
                ownerUserId,
                scheduledFor,
                AlarmState.fromStatus(status),
                ringStartedAt,
                oversleepStartedAt,
                lastActivityAt,
                wokenUpAt
        );
    }

    private void validateInvariants() {
        boolean isAwake = state.status() == AlarmStatus.AWAKE;
        if (isAwake != (wokenUpAt != null)) {
            throw new IllegalArgumentException("wokenUpAt must be non-null if and only if status is AWAKE");
        }
        if (wokenUpAt != null && wokenUpAt.isBefore(scheduledFor)) {
            throw new IllegalArgumentException("wokenUpAt cannot be before scheduledFor");
        }
    }

    public void trigger(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        AlarmState nextState = state.trigger(now);
        if (now.isBefore(scheduledFor)) {
            throw new IllegalAlarmTransitionException(
                    state.status(),
                    "trigger",
                    "cannot trigger alarm before scheduledFor (" + scheduledFor + ")"
            );
        }
        this.state = nextState;
        this.ringStartedAt = now;
        domainEvents.add(new AlarmTriggeredEvent(id, alarmId, groupId, ownerUserId, now));
    }

    public void expireGracePeriod(Instant now, AlarmTimingPolicy policy) {
        Objects.requireNonNull(now, "now must not be null");
        Objects.requireNonNull(policy, "policy must not be null");
        AlarmState nextState = state.expireGracePeriod(now);

        if (ringStartedAt == null) {
            throw new IllegalAlarmTransitionException(state.status(), "expireGracePeriod", "ringStartedAt is missing");
        }
        Duration elapsed = Duration.between(ringStartedAt, now);
        if (elapsed.compareTo(policy.gracePeriod()) < 0) {
            throw new IllegalAlarmTransitionException(
                    state.status(),
                    "expireGracePeriod",
                    "grace period of " + policy.gracePeriod() + " has not elapsed yet"
            );
        }

        this.state = nextState;
        this.oversleepStartedAt = now;
        domainEvents.add(new UserOversleptEvent(id, groupId, ownerUserId, false, oversleepStartedAt, now));
    }

    public void escalateToCritical(Instant now, AlarmTimingPolicy policy) {
        Objects.requireNonNull(now, "now must not be null");
        Objects.requireNonNull(policy, "policy must not be null");
        AlarmState nextState = state.escalateToCritical(now);

        if (oversleepStartedAt == null) {
            throw new IllegalAlarmTransitionException(state.status(), "escalateToCritical", "oversleepStartedAt is missing");
        }
        Duration elapsed = Duration.between(oversleepStartedAt, now);
        if (elapsed.compareTo(policy.criticalOversleepThreshold()) < 0) {
            throw new IllegalAlarmTransitionException(
                    state.status(),
                    "escalateToCritical",
                    "critical oversleep threshold of " + policy.criticalOversleepThreshold() + " has not elapsed yet"
            );
        }

        this.state = nextState;
        domainEvents.add(new UserOversleptEvent(id, groupId, ownerUserId, true, oversleepStartedAt, now));
    }

    public void startSolving(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        this.state = state.startSolving(now);
        this.lastActivityAt = now;
    }

    public void recordSolvingHeartbeat(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        if (state.status() != AlarmStatus.SOLVING) {
            throw new IllegalAlarmTransitionException(
                    state.status(),
                    "recordSolvingHeartbeat",
                    "heartbeat is only accepted while SOLVING"
            );
        }
        if (lastActivityAt != null && now.isBefore(lastActivityAt)) {
            throw new IllegalAlarmTransitionException(
                    state.status(),
                    "recordSolvingHeartbeat",
                    "heartbeat timestamp cannot be earlier than lastActivityAt"
            );
        }
        this.lastActivityAt = now;
    }

    public void onIdleTimeout(Instant now, AlarmTimingPolicy policy) {
        Objects.requireNonNull(now, "now must not be null");
        Objects.requireNonNull(policy, "policy must not be null");

        Instant effectiveOversleepStart = (oversleepStartedAt != null) ? oversleepStartedAt : now;
        AlarmState nextState = state.onIdleTimeout(now, effectiveOversleepStart, policy.criticalOversleepThreshold());

        if (lastActivityAt == null) {
            throw new IllegalAlarmTransitionException(state.status(), "onIdleTimeout", "lastActivityAt is missing");
        }
        Duration idleDuration = Duration.between(lastActivityAt, now);
        if (idleDuration.compareTo(policy.idleTimeout()) < 0) {
            throw new IllegalAlarmTransitionException(
                    state.status(),
                    "onIdleTimeout",
                    "idle timeout of " + policy.idleTimeout() + " has not elapsed yet"
            );
        }

        this.oversleepStartedAt = effectiveOversleepStart;
        this.state = nextState;
        this.lastActivityAt = now;

        boolean isCritical = nextState.status() == AlarmStatus.CRITICAL_OVERSLEEP;
        domainEvents.add(new ChallengeTimedOutEvent(id, groupId, ownerUserId, nextState.status(), now));
        domainEvents.add(new UserOversleptEvent(id, groupId, ownerUserId, isCritical, effectiveOversleepStart, now));
    }

    public void completeChallenge(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        AlarmState nextState = state.markAwake(now);
        if (now.isBefore(scheduledFor)) {
            throw new IllegalAlarmTransitionException(
                    state.status(),
                    "completeChallenge",
                    "cannot mark AWAKE before scheduledFor (" + scheduledFor + ")"
            );
        }
        this.state = nextState;
        this.wokenUpAt = now;
        this.lastActivityAt = now;
        domainEvents.add(new UserWokeUpEvent(id, groupId, ownerUserId, scheduledFor, now));
    }

    public void sendAudioNudge(UUID senderId, UUID soundId, Instant now) {
        Objects.requireNonNull(senderId, "senderId must not be null");
        Objects.requireNonNull(soundId, "soundId must not be null");
        Objects.requireNonNull(now, "now must not be null");

        if (senderId.equals(ownerUserId)) {
            throw new NudgeNotAllowedException("Users cannot send audio nudges to themselves");
        }
        if (!state.allowsAudioNudge()) {
            throw new NudgeNotAllowedException(
                    "Audio nudges are not allowed while alarm is in status " + state.status()
            );
        }
        domainEvents.add(new NudgeSentEvent(id, groupId, ownerUserId, senderId, NudgeType.AUDIO, soundId, now));
    }

    public void requestEmergencyCall(
            UUID callerId,
            boolean callerIsAwakeToday,
            boolean targetOptedIn,
            boolean targetHasPhoneNumber,
            Instant now
    ) {
        Objects.requireNonNull(callerId, "callerId must not be null");
        Objects.requireNonNull(now, "now must not be null");

        if (callerId.equals(ownerUserId)) {
            throw new EmergencyCallNotAllowedException("Users cannot trigger an emergency call to themselves");
        }
        if (!state.allowsPhoneCall()) {
            throw new EmergencyCallNotAllowedException(
                    "Emergency calls are only allowed in CRITICAL_OVERSLEEP (current status: " + state.status() + ")"
            );
        }
        if (!callerIsAwakeToday) {
            throw new EmergencyCallNotAllowedException("Caller must already be AWAKE today to place an emergency call");
        }
        if (!targetOptedIn || !targetHasPhoneNumber) {
            throw new EmergencyCallNotAllowedException("Target user has not opted in to emergency calls with a valid phone number");
        }
        domainEvents.add(new NudgeSentEvent(id, groupId, ownerUserId, callerId, NudgeType.CALL, null, now));
    }

    public boolean allowsAudioNudge() {
        return state.allowsAudioNudge();
    }

    public boolean allowsPhoneCall() {
        return state.allowsPhoneCall();
    }

    public boolean isTerminal() {
        return state.isTerminal();
    }

    /**
     * Returns and clears all pending domain events accumulated by this aggregate.
     */
    public List<DomainEvent> pullDomainEvents() {
        List<DomainEvent> copy = List.copyOf(domainEvents);
        domainEvents.clear();
        return copy;
    }

    public List<DomainEvent> peekDomainEvents() {
        return List.copyOf(domainEvents);
    }

    public UUID id() {
        return id;
    }

    public UUID alarmId() {
        return alarmId;
    }

    public UUID groupId() {
        return groupId;
    }

    public UUID ownerUserId() {
        return ownerUserId;
    }

    public Instant scheduledFor() {
        return scheduledFor;
    }

    public AlarmState state() {
        return state;
    }

    public AlarmStatus status() {
        return state.status();
    }

    public Instant ringStartedAt() {
        return ringStartedAt;
    }

    public Instant oversleepStartedAt() {
        return oversleepStartedAt;
    }

    public Instant lastActivityAt() {
        return lastActivityAt;
    }

    public Instant wokenUpAt() {
        return wokenUpAt;
    }
}

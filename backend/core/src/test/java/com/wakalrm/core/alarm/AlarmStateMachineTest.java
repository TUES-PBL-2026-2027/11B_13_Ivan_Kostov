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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AlarmStateMachineTest {

    private static final Instant T0 = Instant.parse("2026-12-27T07:00:00Z");
    private static final AlarmTimingPolicy DEFAULT_POLICY = AlarmTimingPolicy.DEFAULT;

    private final UUID instanceId = UUID.randomUUID();
    private final UUID alarmId = UUID.randomUUID();
    private final UUID groupId = UUID.randomUUID();
    private final UUID ownerId = UUID.randomUUID();
    private final UUID friendId = UUID.randomUUID();
    private final UUID soundId = UUID.randomUUID();

    private AlarmInstanceDomain newScheduledAlarm() {
        return AlarmInstanceDomain.schedule(instanceId, alarmId, groupId, ownerId, T0);
    }

    @ParameterizedTest
    @EnumSource(AlarmStatus.class)
    void statePermissionsMatchDomainInvariants(AlarmStatus status) {
        AlarmState state = AlarmState.fromStatus(status);
        assertEquals(status, state.status());

        boolean expectedNudge = (status == AlarmStatus.OVERSLEEPING || status == AlarmStatus.CRITICAL_OVERSLEEP);
        boolean expectedCall = (status == AlarmStatus.CRITICAL_OVERSLEEP);
        boolean expectedTerminal = (status == AlarmStatus.AWAKE);

        assertEquals(expectedNudge, state.allowsAudioNudge());
        assertEquals(expectedCall, state.allowsPhoneCall());
        assertEquals(expectedTerminal, state.isTerminal());
    }

    @Test
    void happyPathScheduledToRingingToSolvingToAwake() {
        AlarmInstanceDomain alarm = newScheduledAlarm();
        assertEquals(AlarmStatus.SCHEDULED, alarm.status());

        alarm.trigger(T0);
        assertEquals(AlarmStatus.RINGING, alarm.status());
        assertEquals(T0, alarm.ringStartedAt());

        Instant solveStart = T0.plusSeconds(15);
        alarm.startSolving(solveStart);
        assertEquals(AlarmStatus.SOLVING, alarm.status());
        assertEquals(solveStart, alarm.lastActivityAt());

        Instant wakeTime = T0.plusSeconds(35);
        alarm.completeChallenge(wakeTime);
        assertEquals(AlarmStatus.AWAKE, alarm.status());
        assertEquals(wakeTime, alarm.wokenUpAt());
        assertTrue(alarm.isTerminal());

        List<DomainEvent> events = alarm.pullDomainEvents();
        assertEquals(2, events.size());
        assertInstanceOf(AlarmTriggeredEvent.class, events.get(0));
        UserWokeUpEvent wokeUp = assertInstanceOf(UserWokeUpEvent.class, events.get(1));
        assertEquals(wakeTime, wokeUp.occurredAt());
        assertTrue(alarm.pullDomainEvents().isEmpty(), "pullDomainEvents must drain the queue");
    }

    @Test
    void fullEscalationPathScheduledToRingingToOversleepingToCriticalToSolvingToAwake() {
        AlarmInstanceDomain alarm = newScheduledAlarm();

        alarm.trigger(T0);
        Instant oversleepStart = T0.plusSeconds(60);
        alarm.expireGracePeriod(oversleepStart, DEFAULT_POLICY);
        assertEquals(AlarmStatus.OVERSLEEPING, alarm.status());
        assertEquals(oversleepStart, alarm.oversleepStartedAt());

        Instant criticalTime = oversleepStart.plusSeconds(300);
        alarm.escalateToCritical(criticalTime, DEFAULT_POLICY);
        assertEquals(AlarmStatus.CRITICAL_OVERSLEEP, alarm.status());
        assertEquals(oversleepStart, alarm.oversleepStartedAt());

        alarm.startSolving(criticalTime.plusSeconds(10));
        assertEquals(AlarmStatus.SOLVING, alarm.status());

        alarm.completeChallenge(criticalTime.plusSeconds(40));
        assertEquals(AlarmStatus.AWAKE, alarm.status());

        List<DomainEvent> events = alarm.pullDomainEvents();
        assertEquals(4, events.size());
        assertInstanceOf(AlarmTriggeredEvent.class, events.get(0));
        UserOversleptEvent firstOversleep = assertInstanceOf(UserOversleptEvent.class, events.get(1));
        assertFalse(firstOversleep.critical());
        UserOversleptEvent criticalOversleep = assertInstanceOf(UserOversleptEvent.class, events.get(2));
        assertTrue(criticalOversleep.critical());
        assertInstanceOf(UserWokeUpEvent.class, events.get(3));
    }

    @Test
    void illegalTransitionsFromScheduledAreRejected() {
        AlarmInstanceDomain alarm = newScheduledAlarm();

        // Triggering before scheduledFor is rejected
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.trigger(T0.minusSeconds(1)));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.expireGracePeriod(T0, DEFAULT_POLICY));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.escalateToCritical(T0, DEFAULT_POLICY));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.startSolving(T0));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.recordSolvingHeartbeat(T0));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.onIdleTimeout(T0, DEFAULT_POLICY));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.completeChallenge(T0));
        assertEquals(AlarmStatus.SCHEDULED, alarm.status());
    }

    @Test
    void illegalTransitionsFromRingingAreRejected() {
        AlarmInstanceDomain alarm = newScheduledAlarm();
        alarm.trigger(T0);

        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.trigger(T0.plusSeconds(5)));
        // Premature grace period expiry (59s < 60s)
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.expireGracePeriod(T0.plusSeconds(59), DEFAULT_POLICY));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.escalateToCritical(T0.plusSeconds(600), DEFAULT_POLICY));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.recordSolvingHeartbeat(T0.plusSeconds(10)));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.onIdleTimeout(T0.plusSeconds(180), DEFAULT_POLICY));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.completeChallenge(T0.plusSeconds(10)));
        assertEquals(AlarmStatus.RINGING, alarm.status());
    }

    @Test
    void illegalTransitionsFromOversleepingAreRejected() {
        AlarmInstanceDomain alarm = newScheduledAlarm();
        alarm.trigger(T0);
        Instant oversleepStart = T0.plusSeconds(60);
        alarm.expireGracePeriod(oversleepStart, DEFAULT_POLICY);

        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.trigger(oversleepStart.plusSeconds(1)));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.expireGracePeriod(oversleepStart.plusSeconds(60), DEFAULT_POLICY));
        // Premature critical escalation (299s < 300s)
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.escalateToCritical(oversleepStart.plusSeconds(299), DEFAULT_POLICY));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.recordSolvingHeartbeat(oversleepStart.plusSeconds(5)));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.onIdleTimeout(oversleepStart.plusSeconds(200), DEFAULT_POLICY));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.completeChallenge(oversleepStart.plusSeconds(10)));
        assertEquals(AlarmStatus.OVERSLEEPING, alarm.status());
    }

    @Test
    void illegalTransitionsFromCriticalOversleepAreRejected() {
        AlarmInstanceDomain alarm = newScheduledAlarm();
        alarm.trigger(T0);
        alarm.expireGracePeriod(T0.plusSeconds(60), DEFAULT_POLICY);
        Instant criticalAt = T0.plusSeconds(360);
        alarm.escalateToCritical(criticalAt, DEFAULT_POLICY);

        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.trigger(criticalAt.plusSeconds(1)));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.expireGracePeriod(criticalAt.plusSeconds(60), DEFAULT_POLICY));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.escalateToCritical(criticalAt.plusSeconds(60), DEFAULT_POLICY));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.recordSolvingHeartbeat(criticalAt.plusSeconds(5)));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.onIdleTimeout(criticalAt.plusSeconds(200), DEFAULT_POLICY));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.completeChallenge(criticalAt.plusSeconds(10)));
        assertEquals(AlarmStatus.CRITICAL_OVERSLEEP, alarm.status());
    }

    @Test
    void illegalTransitionsFromSolvingAreRejected() {
        AlarmInstanceDomain alarm = newScheduledAlarm();
        alarm.trigger(T0);
        alarm.startSolving(T0.plusSeconds(10));

        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.trigger(T0.plusSeconds(15)));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.expireGracePeriod(T0.plusSeconds(90), DEFAULT_POLICY));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.escalateToCritical(T0.plusSeconds(400), DEFAULT_POLICY));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.startSolving(T0.plusSeconds(15)));
        // Idle timeout too early (119s < 120s)
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.onIdleTimeout(T0.plusSeconds(129), DEFAULT_POLICY));
        // Backwards heartbeat rejected
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.recordSolvingHeartbeat(T0.plusSeconds(5)));
        assertEquals(AlarmStatus.SOLVING, alarm.status());
    }

    @Test
    void awakeIsTerminalAndRejectsAllFurtherTransitions() {
        AlarmInstanceDomain alarm = newScheduledAlarm();
        alarm.trigger(T0);
        alarm.startSolving(T0.plusSeconds(5));
        alarm.completeChallenge(T0.plusSeconds(20));

        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.trigger(T0.plusSeconds(25)));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.expireGracePeriod(T0.plusSeconds(90), DEFAULT_POLICY));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.escalateToCritical(T0.plusSeconds(400), DEFAULT_POLICY));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.startSolving(T0.plusSeconds(25)));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.recordSolvingHeartbeat(T0.plusSeconds(25)));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.onIdleTimeout(T0.plusSeconds(200), DEFAULT_POLICY));
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.completeChallenge(T0.plusSeconds(25)));
        assertEquals(AlarmStatus.AWAKE, alarm.status());
    }

    @Test
    void idleTimeoutFromRingingSolvingRevertsToOversleepingAndSetsOversleepStartedAt() {
        AlarmInstanceDomain alarm = newScheduledAlarm();
        alarm.trigger(T0);
        alarm.startSolving(T0.plusSeconds(10));
        alarm.pullDomainEvents();

        assertNull(alarm.oversleepStartedAt());

        Instant timeoutAt = T0.plusSeconds(130); // 120s idle
        alarm.onIdleTimeout(timeoutAt, DEFAULT_POLICY);

        assertEquals(AlarmStatus.OVERSLEEPING, alarm.status());
        assertEquals(timeoutAt, alarm.oversleepStartedAt());

        List<DomainEvent> events = alarm.pullDomainEvents();
        assertEquals(2, events.size());
        ChallengeTimedOutEvent timedOut = assertInstanceOf(ChallengeTimedOutEvent.class, events.get(0));
        assertEquals(AlarmStatus.OVERSLEEPING, timedOut.revertedToStatus());
        UserOversleptEvent overslept = assertInstanceOf(UserOversleptEvent.class, events.get(1));
        assertFalse(overslept.critical());
        assertEquals(timeoutAt, overslept.oversleepStartedAt());
    }

    @Test
    void idleTimeoutPreservesOriginalOversleepStartAndEscalatesToCriticalAfter5Minutes() {
        AlarmInstanceDomain alarm = newScheduledAlarm();
        alarm.trigger(T0);

        Instant oversleepStart = T0.plusSeconds(60); // 07:01:00
        alarm.expireGracePeriod(oversleepStart, DEFAULT_POLICY);

        // User starts solving at 07:02:00 and goes idle for 2 min -> 07:04:00 (3m total < 5m) -> OVERSLEEPING
        alarm.startSolving(oversleepStart.plusSeconds(60));
        alarm.onIdleTimeout(oversleepStart.plusSeconds(180), DEFAULT_POLICY);
        assertEquals(AlarmStatus.OVERSLEEPING, alarm.status());
        assertEquals(oversleepStart, alarm.oversleepStartedAt());

        // User starts solving again at 07:04:30 and goes idle for 2 min -> 07:06:30 (5m30s total >= 5m) -> CRITICAL_OVERSLEEP
        alarm.startSolving(oversleepStart.plusSeconds(210));
        alarm.pullDomainEvents();
        alarm.onIdleTimeout(oversleepStart.plusSeconds(330), DEFAULT_POLICY);

        assertEquals(AlarmStatus.CRITICAL_OVERSLEEP, alarm.status());
        assertEquals(oversleepStart, alarm.oversleepStartedAt());

        List<DomainEvent> events = alarm.pullDomainEvents();
        assertEquals(2, events.size());
        ChallengeTimedOutEvent timedOut = assertInstanceOf(ChallengeTimedOutEvent.class, events.get(0));
        assertEquals(AlarmStatus.CRITICAL_OVERSLEEP, timedOut.revertedToStatus());
        UserOversleptEvent overslept = assertInstanceOf(UserOversleptEvent.class, events.get(1));
        assertTrue(overslept.critical());
        assertEquals(oversleepStart, overslept.oversleepStartedAt());
    }

    @Test
    void solvingHeartbeatExtendsIdleTimeoutWindow() {
        AlarmInstanceDomain alarm = newScheduledAlarm();
        alarm.trigger(T0);
        alarm.startSolving(T0.plusSeconds(10));

        // Heartbeat at +100s resets the 120s idle window
        alarm.recordSolvingHeartbeat(T0.plusSeconds(110));

        // At +140s (130s since startSolving, but only 30s since heartbeat), idle timeout must NOT fire
        assertThrows(IllegalAlarmTransitionException.class, () -> alarm.onIdleTimeout(T0.plusSeconds(140), DEFAULT_POLICY));

        // At +230s (120s since heartbeat), idle timeout fires
        alarm.onIdleTimeout(T0.plusSeconds(230), DEFAULT_POLICY);
        assertEquals(AlarmStatus.OVERSLEEPING, alarm.status());
    }

    @Test
    void prankProtectionBlocksAudioNudgesBeforeOversleepingAndWhileSolvingOrAwake() {
        AlarmInstanceDomain alarm = newScheduledAlarm();

        // SCHEDULED -> blocked
        assertThrows(NudgeNotAllowedException.class, () -> alarm.sendAudioNudge(friendId, soundId, T0.minusSeconds(60)));

        // RINGING -> blocked
        alarm.trigger(T0);
        assertThrows(NudgeNotAllowedException.class, () -> alarm.sendAudioNudge(friendId, soundId, T0.plusSeconds(10)));

        // OVERSLEEPING -> allowed for friend, blocked for self
        alarm.expireGracePeriod(T0.plusSeconds(60), DEFAULT_POLICY);
        assertThrows(NudgeNotAllowedException.class, () -> alarm.sendAudioNudge(ownerId, soundId, T0.plusSeconds(70)));

        alarm.pullDomainEvents();
        alarm.sendAudioNudge(friendId, soundId, T0.plusSeconds(70));
        List<DomainEvent> nudgeEvents = alarm.pullDomainEvents();
        assertEquals(1, nudgeEvents.size());
        NudgeSentEvent audioEvent = assertInstanceOf(NudgeSentEvent.class, nudgeEvents.get(0));
        assertEquals(NudgeType.AUDIO, audioEvent.nudgeType());
        assertEquals(soundId, audioEvent.soundId());
        assertEquals(friendId, audioEvent.senderId());

        // CRITICAL_OVERSLEEP -> allowed
        alarm.escalateToCritical(T0.plusSeconds(360), DEFAULT_POLICY);
        alarm.sendAudioNudge(friendId, soundId, T0.plusSeconds(370));

        // SOLVING -> blocked
        alarm.startSolving(T0.plusSeconds(380));
        assertThrows(NudgeNotAllowedException.class, () -> alarm.sendAudioNudge(friendId, soundId, T0.plusSeconds(390)));

        // AWAKE -> blocked
        alarm.completeChallenge(T0.plusSeconds(400));
        assertThrows(NudgeNotAllowedException.class, () -> alarm.sendAudioNudge(friendId, soundId, T0.plusSeconds(410)));
    }

    @Test
    void emergencyCallEscalationEnforcesCriticalStateAwakeCallerAndOptInPrivacy() {
        AlarmInstanceDomain alarm = newScheduledAlarm();

        // Blocked in SCHEDULED, RINGING, and OVERSLEEPING (<5 min)
        assertThrows(EmergencyCallNotAllowedException.class,
                () -> alarm.requestEmergencyCall(friendId, true, true, true, T0.minusSeconds(10)));

        alarm.trigger(T0);
        assertThrows(EmergencyCallNotAllowedException.class,
                () -> alarm.requestEmergencyCall(friendId, true, true, true, T0.plusSeconds(10)));

        alarm.expireGracePeriod(T0.plusSeconds(60), DEFAULT_POLICY);
        assertThrows(EmergencyCallNotAllowedException.class,
                () -> alarm.requestEmergencyCall(friendId, true, true, true, T0.plusSeconds(200)));

        // Escalate to CRITICAL_OVERSLEEP (>5 min)
        alarm.escalateToCritical(T0.plusSeconds(360), DEFAULT_POLICY);

        // Self-call blocked
        assertThrows(EmergencyCallNotAllowedException.class,
                () -> alarm.requestEmergencyCall(ownerId, true, true, true, T0.plusSeconds(370)));

        // Sleeping caller blocked
        assertThrows(EmergencyCallNotAllowedException.class,
                () -> alarm.requestEmergencyCall(friendId, false, true, true, T0.plusSeconds(370)));

        // Target not opted in blocked
        assertThrows(EmergencyCallNotAllowedException.class,
                () -> alarm.requestEmergencyCall(friendId, true, false, true, T0.plusSeconds(370)));

        // Target missing phone number blocked
        assertThrows(EmergencyCallNotAllowedException.class,
                () -> alarm.requestEmergencyCall(friendId, true, true, false, T0.plusSeconds(370)));

        // All invariants satisfied -> allowed and logs CALL nudge event
        alarm.pullDomainEvents();
        alarm.requestEmergencyCall(friendId, true, true, true, T0.plusSeconds(370));
        List<DomainEvent> events = alarm.pullDomainEvents();
        assertEquals(1, events.size());
        NudgeSentEvent callEvent = assertInstanceOf(NudgeSentEvent.class, events.get(0));
        assertEquals(NudgeType.CALL, callEvent.nudgeType());
        assertNull(callEvent.soundId());
        assertEquals(friendId, callEvent.senderId());

        // Once SOLVING or AWAKE, calls are blocked again
        alarm.startSolving(T0.plusSeconds(380));
        assertThrows(EmergencyCallNotAllowedException.class,
                () -> alarm.requestEmergencyCall(friendId, true, true, true, T0.plusSeconds(385)));

        alarm.completeChallenge(T0.plusSeconds(395));
        assertThrows(EmergencyCallNotAllowedException.class,
                () -> alarm.requestEmergencyCall(friendId, true, true, true, T0.plusSeconds(400)));
    }

    @Test
    void demoTimingPolicySupportsShortenedTimeWarpLifecycle() {
        AlarmTimingPolicy demoPolicy = AlarmTimingPolicy.demo(); // 5s grace, 10s idle, 20s critical
        AlarmInstanceDomain alarm = newScheduledAlarm();

        alarm.trigger(T0);
        alarm.expireGracePeriod(T0.plusSeconds(5), demoPolicy);
        assertEquals(AlarmStatus.OVERSLEEPING, alarm.status());

        alarm.startSolving(T0.plusSeconds(8));
        alarm.onIdleTimeout(T0.plusSeconds(18), demoPolicy); // 10s idle, 13s total oversleep -> still OVERSLEEPING
        assertEquals(AlarmStatus.OVERSLEEPING, alarm.status());

        alarm.escalateToCritical(T0.plusSeconds(25), demoPolicy); // 20s total oversleep -> CRITICAL_OVERSLEEP
        assertEquals(AlarmStatus.CRITICAL_OVERSLEEP, alarm.status());
    }

    @Test
    void rehydrateValidatesAwakeTimestampInvariants() {
        AlarmInstanceDomain rehydrated = AlarmInstanceDomain.rehydrate(
                instanceId, alarmId, groupId, ownerId, T0,
                AlarmStatus.AWAKE, T0, null, T0.plusSeconds(20), T0.plusSeconds(20)
        );
        assertNotNull(rehydrated.wokenUpAt());
        assertEquals(AlarmStatus.AWAKE, rehydrated.status());

        // AWAKE without wokenUpAt violates DB/domain invariant
        assertThrows(IllegalArgumentException.class, () -> AlarmInstanceDomain.rehydrate(
                instanceId, alarmId, groupId, ownerId, T0,
                AlarmStatus.AWAKE, T0, null, null, null
        ));

        // Non-AWAKE with wokenUpAt violates DB/domain invariant
        assertThrows(IllegalArgumentException.class, () -> AlarmInstanceDomain.rehydrate(
                instanceId, alarmId, groupId, ownerId, T0,
                AlarmStatus.RINGING, T0, null, null, T0.plusSeconds(5)
        ));

        // wokenUpAt before scheduledFor violates DB/domain invariant
        assertThrows(IllegalArgumentException.class, () -> AlarmInstanceDomain.rehydrate(
                instanceId, alarmId, groupId, ownerId, T0,
                AlarmStatus.AWAKE, T0, null, null, T0.minusSeconds(1)
        ));
    }
}

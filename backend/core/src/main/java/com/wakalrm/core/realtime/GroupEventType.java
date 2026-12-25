package com.wakalrm.core.realtime;

/**
 * Event types broadcast over Redis Pub/Sub and WebSocket STOMP {@code /topic/groups/{groupId}}.
 */
public enum GroupEventType {
    ALARM_TRIGGERED,
    USER_OVERSLEPT,
    USER_CRITICAL_OVERSLEEP,
    SOLVING_STARTED,
    CHALLENGE_TIMED_OUT,
    USER_WOKE_UP,
    AUDIO_NUDGE_SENT,
    EMERGENCY_CALL_ESCALATED
}

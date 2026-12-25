package com.wakalrm.core.realtime;

/**
 * Shared channel, destination, and Redis key constants used across api and scheduler modules.
 */
public final class RealtimeChannels {

    /**
     * Redis Pub/Sub channel carrying serialized {@link GroupEventMessage} JSON payloads
     * from scheduler and api replicas to all api WebSocket brokers.
     */
    public static final String REDIS_GROUP_EVENTS_CHANNEL = "wakalrm:events:group";

    /**
     * Redis string key storing the active {@link TimingPolicySnapshot} JSON for Demo / Time-Warp mode.
     */
    public static final String REDIS_TIMING_POLICY_KEY = "wakalrm:config:timers";

    /**
     * Redis key prefix storing per-(alarmInstance, sender) audio nudge cooldown locks with TTL.
     */
    public static final String REDIS_NUDGE_COOLDOWN_PREFIX = "wakalrm:nudge:cooldown:";

    /**
     * STOMP topic prefix for live group status updates: {@code /topic/groups/{groupId}}.
     */
    public static final String GROUP_TOPIC_PREFIX = "/topic/groups/";

    private RealtimeChannels() {
    }

    public static String groupTopic(java.util.UUID groupId) {
        return GROUP_TOPIC_PREFIX + java.util.Objects.requireNonNull(groupId, "groupId must not be null");
    }

    public static String nudgeCooldownKey(java.util.UUID alarmInstanceId, java.util.UUID senderUserId) {
        return REDIS_NUDGE_COOLDOWN_PREFIX
                + java.util.Objects.requireNonNull(alarmInstanceId, "alarmInstanceId must not be null")
                + ":"
                + java.util.Objects.requireNonNull(senderUserId, "senderUserId must not be null");
    }
}

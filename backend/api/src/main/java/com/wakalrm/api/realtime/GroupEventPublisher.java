package com.wakalrm.api.realtime;

import com.wakalrm.core.realtime.GroupEventMessage;
import com.wakalrm.core.realtime.RealtimeChannels;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

/**
 * Publishes {@link GroupEventMessage}s after transaction commit.
 * In normal mode, publishes to Redis Pub/Sub so every {@code wakalrm-api} replica fans out
 * the update over STOMP. When Redis realtime is disabled (isolated DB tests), broadcasts
 * directly through {@link SimpMessagingTemplate}.
 */
@Component
public class GroupEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(GroupEventPublisher.class);

    private final StringRedisTemplate redisTemplate;
    private final SimpMessagingTemplate messagingTemplate;
    private final ObjectMapper objectMapper;
    private final boolean redisEnabled;

    public GroupEventPublisher(
            StringRedisTemplate redisTemplate,
            SimpMessagingTemplate messagingTemplate,
            ObjectMapper objectMapper,
            @Value("${wakalrm.realtime.redis-enabled:true}") boolean redisEnabled
    ) {
        this.redisTemplate = redisTemplate;
        this.messagingTemplate = messagingTemplate;
        this.objectMapper = objectMapper;
        this.redisEnabled = redisEnabled;
    }

    public void publishAfterCommit(GroupEventMessage event) {
        if (event == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    publishNow(event);
                }
            });
        } else {
            publishNow(event);
        }
    }

    private void publishNow(GroupEventMessage event) {
        if (redisEnabled) {
            try {
                String json = objectMapper.writeValueAsString(event);
                redisTemplate.convertAndSend(RealtimeChannels.REDIS_GROUP_EVENTS_CHANNEL, json);
                log.debug("Published {} for instance {} to Redis channel {}",
                        event.eventType(), event.alarmInstanceId(), RealtimeChannels.REDIS_GROUP_EVENTS_CHANNEL);
            } catch (Exception ex) {
                log.error("Failed to publish {} to Redis, falling back to local WebSocket broadcast: {}",
                        event.eventType(), ex.getMessage(), ex);
                messagingTemplate.convertAndSend(RealtimeChannels.groupTopic(event.groupId()), event);
            }
        } else {
            messagingTemplate.convertAndSend(RealtimeChannels.groupTopic(event.groupId()), event);
        }
    }
}

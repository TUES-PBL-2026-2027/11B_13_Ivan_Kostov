package com.wakalrm.scheduler.sweep;

import com.wakalrm.core.realtime.GroupEventMessage;
import com.wakalrm.core.realtime.RealtimeChannels;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

/**
 * Publishes {@link GroupEventMessage} JSON payloads to Redis Pub/Sub after PostgreSQL
 * transactions commit so {@code wakalrm-api} replicas never broadcast uncommitted state.
 */
@Component
public class SchedulerEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(SchedulerEventPublisher.class);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public SchedulerEventPublisher(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public void publishAllAfterCommit(List<GroupEventMessage> events) {
        if (events == null || events.isEmpty()) {
            return;
        }
        List<GroupEventMessage> snapshot = List.copyOf(events);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    publishNow(snapshot);
                }
            });
        } else {
            publishNow(snapshot);
        }
    }

    private void publishNow(List<GroupEventMessage> events) {
        for (GroupEventMessage event : events) {
            try {
                String payload = objectMapper.writeValueAsString(event);
                redisTemplate.convertAndSend(RealtimeChannels.REDIS_GROUP_EVENTS_CHANNEL, payload);
                log.debug("Published {} for instance {} (group {}) to Redis",
                        event.eventType(), event.alarmInstanceId(), event.groupId());
            } catch (Exception ex) {
                log.error("Failed to publish {} for instance {} to Redis: {}",
                        event.eventType(), event.alarmInstanceId(), ex.getMessage(), ex);
            }
        }
    }
}

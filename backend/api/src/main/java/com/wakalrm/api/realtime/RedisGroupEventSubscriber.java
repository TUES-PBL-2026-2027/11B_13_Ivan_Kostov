package com.wakalrm.api.realtime;

import com.wakalrm.core.realtime.GroupEventMessage;
import com.wakalrm.core.realtime.RealtimeChannels;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;

/**
 * Listens on the Redis Pub/Sub channel {@code wakalrm:events:group} and fans out every
 * {@link GroupEventMessage} to local WebSocket STOMP subscribers on {@code /topic/groups/{groupId}}.
 */
@Component
public class RedisGroupEventSubscriber implements MessageListener {

    private static final Logger log = LoggerFactory.getLogger(RedisGroupEventSubscriber.class);

    private final ObjectMapper objectMapper;
    private final SimpMessagingTemplate messagingTemplate;

    public RedisGroupEventSubscriber(
            ObjectMapper objectMapper,
            SimpMessagingTemplate messagingTemplate
    ) {
        this.objectMapper = objectMapper;
        this.messagingTemplate = messagingTemplate;
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        String rawJson = new String(message.getBody(), StandardCharsets.UTF_8);
        try {
            GroupEventMessage event = objectMapper.readValue(rawJson, GroupEventMessage.class);
            String destination = RealtimeChannels.groupTopic(event.groupId());
            messagingTemplate.convertAndSend(destination, event);
            log.debug("Broadcast {} for instance {} to {}",
                    event.eventType(), event.alarmInstanceId(), destination);
        } catch (Exception ex) {
            log.error("Failed to process Redis group event message: {}", ex.getMessage(), ex);
        }
    }
}

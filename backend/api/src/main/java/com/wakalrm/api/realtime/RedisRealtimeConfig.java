package com.wakalrm.api.realtime;

import com.wakalrm.core.realtime.RealtimeChannels;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

@Configuration
@ConditionalOnProperty(name = "wakalrm.realtime.redis-enabled", havingValue = "true", matchIfMissing = true)
public class RedisRealtimeConfig {

    @Bean
    public RedisMessageListenerContainer redisMessageListenerContainer(
            RedisConnectionFactory connectionFactory,
            RedisGroupEventSubscriber groupEventSubscriber
    ) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(
                groupEventSubscriber,
                ChannelTopic.of(RealtimeChannels.REDIS_GROUP_EVENTS_CHANNEL)
        );
        return container;
    }
}

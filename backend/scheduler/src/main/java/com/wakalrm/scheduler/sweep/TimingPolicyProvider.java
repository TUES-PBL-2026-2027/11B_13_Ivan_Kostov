package com.wakalrm.scheduler.sweep;

import com.wakalrm.core.alarm.AlarmTimingPolicy;
import com.wakalrm.core.realtime.RealtimeChannels;
import com.wakalrm.core.realtime.TimingPolicySnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Resolves the active {@link AlarmTimingPolicy} from Redis so Demo / Time-Warp timer
 * overrides configured via {@code wakalrm-api} apply immediately to scheduler sweeps.
 */
@Component
public class TimingPolicyProvider {

    private static final Logger log = LoggerFactory.getLogger(TimingPolicyProvider.class);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public TimingPolicyProvider(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public AlarmTimingPolicy currentPolicy() {
        try {
            String rawJson = redisTemplate.opsForValue().get(RealtimeChannels.REDIS_TIMING_POLICY_KEY);
            if (rawJson == null || rawJson.isBlank()) {
                return AlarmTimingPolicy.DEFAULT;
            }
            TimingPolicySnapshot snapshot = objectMapper.readValue(rawJson, TimingPolicySnapshot.class);
            return snapshot.toPolicy();
        } catch (Exception ex) {
            log.warn("Failed to read timing policy from Redis, falling back to DEFAULT: {}", ex.getMessage());
            return AlarmTimingPolicy.DEFAULT;
        }
    }
}

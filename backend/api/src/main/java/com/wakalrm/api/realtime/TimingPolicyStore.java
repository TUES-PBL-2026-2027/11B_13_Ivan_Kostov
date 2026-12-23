package com.wakalrm.api.realtime;

import com.wakalrm.core.alarm.AlarmTimingPolicy;
import com.wakalrm.core.realtime.RealtimeChannels;
import com.wakalrm.core.realtime.TimingPolicySnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Reads and persists the active {@link AlarmTimingPolicy} in Redis so Demo / Time-Warp
 * timer overrides are shared live between {@code wakalrm-api} and {@code wakalrm-scheduler}.
 */
@Component
public class TimingPolicyStore {

    private static final Logger log = LoggerFactory.getLogger(TimingPolicyStore.class);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final boolean redisEnabled;
    private final AtomicReference<AlarmTimingPolicy> fallbackPolicy = new AtomicReference<>(AlarmTimingPolicy.DEFAULT);

    public TimingPolicyStore(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            @Value("${wakalrm.realtime.redis-enabled:true}") boolean redisEnabled
    ) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.redisEnabled = redisEnabled;
    }

    public AlarmTimingPolicy currentPolicy() {
        if (!redisEnabled) {
            return fallbackPolicy.get();
        }
        try {
            String rawJson = redisTemplate.opsForValue().get(RealtimeChannels.REDIS_TIMING_POLICY_KEY);
            if (rawJson == null || rawJson.isBlank()) {
                return AlarmTimingPolicy.DEFAULT;
            }
            TimingPolicySnapshot snapshot = objectMapper.readValue(rawJson, TimingPolicySnapshot.class);
            return snapshot.toPolicy();
        } catch (Exception ex) {
            log.warn("Failed to read timing policy from Redis, returning fallback policy: {}", ex.getMessage());
            return fallbackPolicy.get();
        }
    }

    public AlarmTimingPolicy updatePolicy(AlarmTimingPolicy policy) {
        Objects.requireNonNull(policy, "policy must not be null");
        fallbackPolicy.set(policy);
        if (redisEnabled) {
            String json = objectMapper.writeValueAsString(TimingPolicySnapshot.from(policy));
            redisTemplate.opsForValue().set(RealtimeChannels.REDIS_TIMING_POLICY_KEY, json);
        }
        return policy;
    }

    public AlarmTimingPolicy resetToDefault() {
        fallbackPolicy.set(AlarmTimingPolicy.DEFAULT);
        if (redisEnabled) {
            redisTemplate.delete(RealtimeChannels.REDIS_TIMING_POLICY_KEY);
        }
        return AlarmTimingPolicy.DEFAULT;
    }
}

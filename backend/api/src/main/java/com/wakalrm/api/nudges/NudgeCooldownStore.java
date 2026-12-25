package com.wakalrm.api.nudges;

import com.wakalrm.core.realtime.RealtimeChannels;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Enforces per-(alarmInstance, sender) audio nudge cooldowns using atomic Redis
 * {@code SET NX EX} keys so rate limits hold consistently across all {@code wakalrm-api} replicas.
 * Falls back to an in-memory map when Redis is disabled (isolated DB tests).
 */
@Component
@EnableConfigurationProperties(NudgeProperties.class)
public class NudgeCooldownStore {

    private static final Logger log = LoggerFactory.getLogger(NudgeCooldownStore.class);

    public record CooldownDecision(boolean allowed, long retryAfterSeconds, long cooldownSeconds) {
    }

    private final StringRedisTemplate redisTemplate;
    private final NudgeProperties properties;
    private final Clock clock;
    private final boolean redisEnabled;
    private final ConcurrentHashMap<String, Instant> localCooldowns = new ConcurrentHashMap<>();

    public NudgeCooldownStore(
            StringRedisTemplate redisTemplate,
            NudgeProperties properties,
            Clock clock,
            @Value("${wakalrm.realtime.redis-enabled:true}") boolean redisEnabled
    ) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.clock = clock;
        this.redisEnabled = redisEnabled;
    }

    public CooldownDecision tryAcquire(UUID alarmInstanceId, UUID senderUserId) {
        String key = RealtimeChannels.nudgeCooldownKey(alarmInstanceId, senderUserId);
        Duration cooldown = properties.cooldownDuration();
        long cooldownSec = cooldown.toSeconds();

        if (redisEnabled) {
            try {
                Boolean acquired = redisTemplate.opsForValue().setIfAbsent(key, "1", cooldown);
                if (Boolean.TRUE.equals(acquired)) {
                    return new CooldownDecision(true, 0L, cooldownSec);
                }
                Long ttl = redisTemplate.getExpire(key, TimeUnit.SECONDS);
                long remaining = (ttl != null && ttl > 0) ? ttl : cooldownSec;
                return new CooldownDecision(false, remaining, cooldownSec);
            } catch (Exception ex) {
                log.warn("Redis nudge cooldown check failed, falling back to local map: {}", ex.getMessage());
            }
        }

        Instant now = Instant.now(clock);
        Instant newExpiry = now.plus(cooldown);
        Instant[] existing = new Instant[1];
        localCooldowns.compute(key, (k, expiresAt) -> {
            if (expiresAt == null || !expiresAt.isAfter(now)) {
                existing[0] = null;
                return newExpiry;
            }
            existing[0] = expiresAt;
            return expiresAt;
        });

        if (existing[0] == null) {
            return new CooldownDecision(true, 0L, cooldownSec);
        }
        long remaining = Math.max(1L, Duration.between(now, existing[0]).toSeconds());
        return new CooldownDecision(false, remaining, cooldownSec);
    }

    public void release(UUID alarmInstanceId, UUID senderUserId) {
        String key = RealtimeChannels.nudgeCooldownKey(alarmInstanceId, senderUserId);
        localCooldowns.remove(key);
        if (redisEnabled) {
            try {
                redisTemplate.delete(key);
            } catch (Exception ex) {
                log.warn("Failed to release Redis nudge cooldown key {}: {}", key, ex.getMessage());
            }
        }
    }
}

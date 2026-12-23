package com.wakalrm.core.realtime;

import com.wakalrm.core.alarm.AlarmTimingPolicy;

import java.time.Duration;
import java.util.Objects;

/**
 * JSON-friendly snapshot of {@link AlarmTimingPolicy} stored in Redis so Demo / Time-Warp
 * timer overrides take effect immediately across all api and scheduler instances.
 */
public record TimingPolicySnapshot(
        long gracePeriodSeconds,
        long idleTimeoutSeconds,
        long criticalOversleepSeconds
) {

    public TimingPolicySnapshot {
        if (gracePeriodSeconds <= 0) {
            throw new IllegalArgumentException("gracePeriodSeconds must be positive");
        }
        if (idleTimeoutSeconds <= 0) {
            throw new IllegalArgumentException("idleTimeoutSeconds must be positive");
        }
        if (criticalOversleepSeconds <= 0) {
            throw new IllegalArgumentException("criticalOversleepSeconds must be positive");
        }
    }

    public static TimingPolicySnapshot from(AlarmTimingPolicy policy) {
        Objects.requireNonNull(policy, "policy must not be null");
        return new TimingPolicySnapshot(
                policy.gracePeriod().toSeconds(),
                policy.idleTimeout().toSeconds(),
                policy.criticalOversleepThreshold().toSeconds()
        );
    }

    public AlarmTimingPolicy toPolicy() {
        return new AlarmTimingPolicy(
                Duration.ofSeconds(gracePeriodSeconds),
                Duration.ofSeconds(idleTimeoutSeconds),
                Duration.ofSeconds(criticalOversleepSeconds)
        );
    }

    public boolean isDefaultPolicy() {
        return toPolicy().equals(AlarmTimingPolicy.DEFAULT);
    }
}

package com.wakalrm.api.demo;

import com.wakalrm.core.alarm.AlarmTimingPolicy;

public record DemoTimersResponse(
        long gracePeriodSeconds,
        long idleTimeoutSeconds,
        long criticalOversleepSeconds,
        boolean demoMode
) {

    public static DemoTimersResponse from(AlarmTimingPolicy policy) {
        return new DemoTimersResponse(
                policy.gracePeriod().toSeconds(),
                policy.idleTimeout().toSeconds(),
                policy.criticalOversleepThreshold().toSeconds(),
                !policy.equals(AlarmTimingPolicy.DEFAULT)
        );
    }
}

package com.wakalrm.scheduler.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "wakalrm.scheduler")
public record SchedulerProperties(
        boolean enabled,
        long pollIntervalMs,
        int batchSize
) {

    public SchedulerProperties {
        if (pollIntervalMs <= 0) {
            pollIntervalMs = 1000L;
        }
        if (batchSize <= 0) {
            batchSize = 50;
        }
    }
}

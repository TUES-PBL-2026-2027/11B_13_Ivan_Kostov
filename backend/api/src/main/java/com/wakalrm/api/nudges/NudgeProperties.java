package com.wakalrm.api.nudges;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "wakalrm.nudge")
public class NudgeProperties {

    private long cooldownSeconds = 30;

    public long getCooldownSeconds() {
        return cooldownSeconds;
    }

    public void setCooldownSeconds(long cooldownSeconds) {
        this.cooldownSeconds = cooldownSeconds;
    }

    public Duration cooldownDuration() {
        return Duration.ofSeconds(Math.max(1, cooldownSeconds));
    }
}

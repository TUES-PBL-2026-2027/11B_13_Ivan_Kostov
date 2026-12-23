package com.wakalrm.api.demo;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * Configures active Demo / Time-Warp timing thresholds.
 * <ul>
 *   <li>If {@code resetToDefaults} is {@code true}, restores production defaults (60s / 120s / 300s).</li>
 *   <li>If all fields are omitted, applies the Demo preset (5s grace, 10s idle, 20s critical).</li>
 *   <li>Otherwise, overrides any non-null fields while keeping current values for omitted fields.</li>
 * </ul>
 */
public record DemoTimersRequest(
        @Min(1) @Max(3600) Long gracePeriodSeconds,
        @Min(1) @Max(3600) Long idleTimeoutSeconds,
        @Min(1) @Max(7200) Long criticalOversleepSeconds,
        Boolean resetToDefaults
) {
}

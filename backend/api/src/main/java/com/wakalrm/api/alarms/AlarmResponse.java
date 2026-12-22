package com.wakalrm.api.alarms;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public record AlarmResponse(
        UUID id,
        UUID groupId,
        UUID userId,
        String label,
        LocalTime targetTime,
        String timezone,
        boolean isRecurring,
        LocalDate oneTimeDate,
        List<Short> daysOfWeek,
        boolean enabled,
        Instant createdAt,
        AlarmInstanceSummary nextInstance
) {
}

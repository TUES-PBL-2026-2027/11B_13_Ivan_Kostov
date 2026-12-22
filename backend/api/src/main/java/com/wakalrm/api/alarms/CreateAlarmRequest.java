package com.wakalrm.api.alarms;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public record CreateAlarmRequest(
        @NotNull(message = "groupId is required")
        UUID groupId,

        @Size(max = 100, message = "label must be at most 100 characters")
        String label,

        @NotNull(message = "targetTime is required")
        LocalTime targetTime,

        @Size(max = 64, message = "timezone must be at most 64 characters")
        String timezone,

        Boolean isRecurring,

        LocalDate oneTimeDate,

        List<Short> daysOfWeek,

        Boolean enabled
) {
}

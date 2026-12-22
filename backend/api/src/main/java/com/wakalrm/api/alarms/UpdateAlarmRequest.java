package com.wakalrm.api.alarms;

import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public record UpdateAlarmRequest(
        @Size(max = 100, message = "label must be at most 100 characters")
        String label,

        LocalTime targetTime,

        @Size(max = 64, message = "timezone must be at most 64 characters")
        String timezone,

        Boolean isRecurring,

        LocalDate oneTimeDate,

        List<Short> daysOfWeek,

        Boolean enabled
) {
}

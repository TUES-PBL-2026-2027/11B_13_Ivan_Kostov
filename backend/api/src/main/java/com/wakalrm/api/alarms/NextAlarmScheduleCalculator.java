package com.wakalrm.api.alarms;

import com.wakalrm.api.common.ApiException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * Computes the next scheduled UTC {@link Instant} for recurring (weekday-based) or one-time alarms.
 */
@Component
public class NextAlarmScheduleCalculator {

    public Instant computeNextOccurrence(
            LocalTime targetTime,
            ZoneId zoneId,
            boolean recurring,
            LocalDate oneTimeDate,
            Collection<Short> daysOfWeek,
            Instant now
    ) {
        if (!recurring) {
            if (oneTimeDate == null) {
                throw ApiException.badRequest("oneTimeDate is required for non-recurring alarms");
            }
            Instant scheduled = ZonedDateTime.of(oneTimeDate, targetTime, zoneId).toInstant();
            if (!scheduled.isAfter(now)) {
                throw ApiException.badRequest("One-time alarm date and time must be in the future");
            }
            return scheduled;
        }

        if (daysOfWeek == null || daysOfWeek.isEmpty()) {
            throw ApiException.badRequest("daysOfWeek must not be empty for recurring alarms");
        }

        Set<Integer> allowedDays = new HashSet<>();
        for (Short day : daysOfWeek) {
            allowedDays.add(day.intValue());
        }

        LocalDate todayInZone = now.atZone(zoneId).toLocalDate();
        for (int offset = 0; offset <= 7; offset++) {
            LocalDate candidateDate = todayInZone.plusDays(offset);
            if (!allowedDays.contains(candidateDate.getDayOfWeek().getValue())) {
                continue;
            }
            Instant candidate = ZonedDateTime.of(candidateDate, targetTime, zoneId).toInstant();
            if (candidate.isAfter(now)) {
                return candidate;
            }
        }

        throw new IllegalStateException("Could not compute next occurrence for recurring alarm");
    }
}

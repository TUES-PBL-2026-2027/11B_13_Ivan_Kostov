package com.wakalrm.api.alarms;

import com.wakalrm.api.common.ApiException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NextAlarmScheduleCalculatorTest {

    private final NextAlarmScheduleCalculator calculator = new NextAlarmScheduleCalculator();
    private final ZoneId sofia = ZoneId.of("Europe/Sofia");

    @Test
    void recurringAlarmLaterTodaySchedulesToday() {
        // Sunday 2026-12-27 06:00 Europe/Sofia (dayOfWeek = 7)
        Instant now = ZonedDateTime.of(2026, 12, 27, 6, 0, 0, 0, sofia).toInstant();

        Instant next = calculator.computeNextOccurrence(
                LocalTime.of(7, 30),
                sofia,
                true,
                null,
                List.of((short) 7),
                now
        );

        Instant expected = ZonedDateTime.of(2026, 12, 27, 7, 30, 0, 0, sofia).toInstant();
        assertEquals(expected, next);
    }

    @Test
    void recurringAlarmAlreadyPassedTodayWrapsToNextMatchingDay() {
        // Sunday 2026-12-27 08:00 Europe/Sofia (dayOfWeek = 7)
        Instant now = ZonedDateTime.of(2026, 12, 27, 8, 0, 0, 0, sofia).toInstant();

        // Only Sunday selected -> wraps to next Sunday (2027-01-03)
        Instant nextSunday = calculator.computeNextOccurrence(
                LocalTime.of(7, 30),
                sofia,
                true,
                null,
                List.of((short) 7),
                now
        );
        assertEquals(ZonedDateTime.of(2027, 1, 3, 7, 30, 0, 0, sofia).toInstant(), nextSunday);

        // Monday & Wednesday selected -> next Monday (2026-12-28)
        Instant nextMonday = calculator.computeNextOccurrence(
                LocalTime.of(7, 0),
                sofia,
                true,
                null,
                List.of((short) 1, (short) 3),
                now
        );
        assertEquals(ZonedDateTime.of(2026, 12, 28, 7, 0, 0, 0, sofia).toInstant(), nextMonday);
    }

    @Test
    void oneTimeAlarmValidatesFutureAndComputesExactInstant() {
        Instant now = ZonedDateTime.of(2026, 12, 27, 12, 0, 0, 0, sofia).toInstant();

        Instant next = calculator.computeNextOccurrence(
                LocalTime.of(6, 45),
                sofia,
                false,
                LocalDate.of(2026, 12, 28),
                List.of(),
                now
        );
        assertEquals(ZonedDateTime.of(2026, 12, 28, 6, 45, 0, 0, sofia).toInstant(), next);

        // Past one-time alarm rejected
        assertThrows(ApiException.class, () -> calculator.computeNextOccurrence(
                LocalTime.of(11, 59),
                sofia,
                false,
                LocalDate.of(2026, 12, 27),
                List.of(),
                now
        ));
    }
}

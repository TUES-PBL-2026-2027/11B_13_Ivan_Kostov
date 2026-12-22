package com.wakalrm.api.alarms;

import com.wakalrm.api.common.ApiException;
import com.wakalrm.api.groups.GroupMemberRepository;
import com.wakalrm.core.alarm.AlarmStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AlarmService {

    private static final String DEFAULT_TIMEZONE = "Europe/Sofia";

    private final AlarmRepository alarmRepository;
    private final AlarmDayRepository alarmDayRepository;
    private final AlarmInstanceRepository alarmInstanceRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final NextAlarmScheduleCalculator scheduleCalculator;
    private final Clock clock;

    public AlarmService(
            AlarmRepository alarmRepository,
            AlarmDayRepository alarmDayRepository,
            AlarmInstanceRepository alarmInstanceRepository,
            GroupMemberRepository groupMemberRepository,
            NextAlarmScheduleCalculator scheduleCalculator,
            Clock clock
    ) {
        this.alarmRepository = alarmRepository;
        this.alarmDayRepository = alarmDayRepository;
        this.alarmInstanceRepository = alarmInstanceRepository;
        this.groupMemberRepository = groupMemberRepository;
        this.scheduleCalculator = scheduleCalculator;
        this.clock = clock;
    }

    @Transactional
    public AlarmResponse createAlarm(UUID userId, CreateAlarmRequest request) {
        if (!groupMemberRepository.existsByIdGroupIdAndIdUserId(request.groupId(), userId)) {
            throw ApiException.forbidden("You must be a member of the group to create an alarm in it");
        }

        ZoneId zoneId = parseZoneId(request.timezone() == null || request.timezone().isBlank()
                ? DEFAULT_TIMEZONE
                : request.timezone().trim());

        boolean recurring = request.isRecurring() == null || request.isRecurring();
        boolean enabled = request.enabled() == null || request.enabled();
        LocalDate oneTimeDate = request.oneTimeDate();
        List<Short> normalizedDays = validateAndNormalizeRecurrence(recurring, oneTimeDate, request.daysOfWeek());
        Instant now = Instant.now(clock);

        Instant nextScheduledFor = enabled
                ? scheduleCalculator.computeNextOccurrence(request.targetTime(), zoneId, recurring, oneTimeDate, normalizedDays, now)
                : null;

        AlarmEntity savedAlarm = alarmRepository.save(new AlarmEntity(
                request.groupId(),
                userId,
                normalizeLabel(request.label()),
                request.targetTime(),
                zoneId.getId(),
                recurring,
                recurring ? null : oneTimeDate,
                enabled,
                now
        ));

        saveAlarmDays(savedAlarm.getId(), normalizedDays);

        AlarmInstanceEntity createdInstance = null;
        if (nextScheduledFor != null) {
            createdInstance = alarmInstanceRepository.save(
                    new AlarmInstanceEntity(savedAlarm.getId(), nextScheduledFor, AlarmStatus.SCHEDULED)
            );
        }

        return toResponse(savedAlarm, normalizedDays, createdInstance);
    }

    @Transactional(readOnly = true)
    public List<AlarmResponse> listAlarms(UUID userId, UUID groupId) {
        List<AlarmEntity> alarms = (groupId != null)
                ? alarmRepository.findAllByUserIdAndGroupIdOrderByTargetTimeAsc(userId, groupId)
                : alarmRepository.findAllByUserIdOrderByTargetTimeAsc(userId);

        if (alarms.isEmpty()) {
            return List.of();
        }

        List<UUID> alarmIds = alarms.stream().map(AlarmEntity::getId).toList();
        Map<UUID, List<Short>> daysByAlarmId = alarmDayRepository.findAllByIdAlarmIdInOrderByIdDayOfWeekAsc(alarmIds)
                .stream()
                .collect(Collectors.groupingBy(
                        AlarmDayEntity::getAlarmId,
                        Collectors.mapping(AlarmDayEntity::getDayOfWeek, Collectors.toList())
                ));

        return alarms.stream()
                .map(alarm -> {
                    List<Short> days = daysByAlarmId.getOrDefault(alarm.getId(), List.of());
                    AlarmInstanceEntity latest = alarmInstanceRepository
                            .findTopByAlarmIdOrderByScheduledForDesc(alarm.getId())
                            .orElse(null);
                    return toResponse(alarm, days, latest);
                })
                .toList();
    }

    @Transactional
    public AlarmResponse updateAlarm(UUID userId, UUID alarmId, UpdateAlarmRequest request) {
        AlarmEntity alarm = alarmRepository.findById(alarmId)
                .orElseThrow(() -> ApiException.notFound("Alarm not found"));

        if (!alarm.getUserId().equals(userId)) {
            throw ApiException.forbidden("You can only modify your own alarms");
        }

        if (request.label() != null) {
            alarm.setLabel(normalizeLabel(request.label()));
        }

        LocalTime targetTime = request.targetTime() != null ? request.targetTime() : alarm.getTargetTime();
        ZoneId zoneId = parseZoneId(request.timezone() != null ? request.timezone().trim() : alarm.getTimezone());
        boolean recurring = request.isRecurring() != null ? request.isRecurring() : alarm.isRecurring();
        boolean enabled = request.enabled() != null ? request.enabled() : alarm.isEnabled();

        LocalDate oneTimeDate;
        if (recurring) {
            oneTimeDate = null;
        } else {
            oneTimeDate = request.oneTimeDate() != null ? request.oneTimeDate() : alarm.getOneTimeDate();
        }

        List<Short> existingDays = alarmDayRepository.findAllByIdAlarmIdOrderByIdDayOfWeekAsc(alarmId)
                .stream()
                .map(AlarmDayEntity::getDayOfWeek)
                .toList();

        List<Short> requestedDays;
        if (recurring) {
            requestedDays = request.daysOfWeek() != null ? request.daysOfWeek() : existingDays;
        } else {
            requestedDays = request.daysOfWeek() != null ? request.daysOfWeek() : List.of();
        }

        List<Short> normalizedDays = validateAndNormalizeRecurrence(recurring, oneTimeDate, requestedDays);
        Instant now = Instant.now(clock);

        Instant nextScheduledFor = enabled
                ? scheduleCalculator.computeNextOccurrence(targetTime, zoneId, recurring, oneTimeDate, normalizedDays, now)
                : null;

        alarm.setTargetTime(targetTime);
        alarm.setTimezone(zoneId.getId());
        alarm.setRecurring(recurring);
        alarm.setOneTimeDate(oneTimeDate);
        alarm.setEnabled(enabled);
        alarmRepository.save(alarm);

        alarmDayRepository.deleteAllByIdAlarmId(alarmId);
        alarmDayRepository.flush();
        saveAlarmDays(alarmId, normalizedDays);

        // Replace stale SCHEDULED instances with the newly calculated occurrence
        alarmInstanceRepository.deleteAllByAlarmIdAndStatus(alarmId, AlarmStatus.SCHEDULED);
        alarmInstanceRepository.flush();

        if (nextScheduledFor != null && !alarmInstanceRepository.existsByAlarmIdAndScheduledFor(alarmId, nextScheduledFor)) {
            alarmInstanceRepository.save(new AlarmInstanceEntity(alarmId, nextScheduledFor, AlarmStatus.SCHEDULED));
        }

        AlarmInstanceEntity latest = alarmInstanceRepository
                .findTopByAlarmIdOrderByScheduledForDesc(alarmId)
                .orElse(null);

        return toResponse(alarm, normalizedDays, latest);
    }

    @Transactional
    public void deleteAlarm(UUID userId, UUID alarmId) {
        AlarmEntity alarm = alarmRepository.findById(alarmId)
                .orElseThrow(() -> ApiException.notFound("Alarm not found"));

        if (!alarm.getUserId().equals(userId)) {
            throw ApiException.forbidden("You can only delete your own alarms");
        }

        alarmRepository.delete(alarm);
    }

    private void saveAlarmDays(UUID alarmId, List<Short> normalizedDays) {
        if (normalizedDays.isEmpty()) {
            return;
        }
        List<AlarmDayEntity> entities = new ArrayList<>(normalizedDays.size());
        for (Short day : normalizedDays) {
            entities.add(new AlarmDayEntity(alarmId, day));
        }
        alarmDayRepository.saveAll(entities);
    }

    private static ZoneId parseZoneId(String timezone) {
        try {
            return ZoneId.of(timezone);
        } catch (DateTimeException ex) {
            throw ApiException.badRequest("Invalid IANA timezone: " + timezone);
        }
    }

    private static List<Short> validateAndNormalizeRecurrence(
            boolean recurring,
            LocalDate oneTimeDate,
            List<Short> daysOfWeek
    ) {
        if (recurring) {
            if (oneTimeDate != null) {
                throw ApiException.badRequest("oneTimeDate must be null when isRecurring is true");
            }
            if (daysOfWeek == null || daysOfWeek.isEmpty()) {
                throw ApiException.badRequest("daysOfWeek (1=Mon..7=Sun) is required when isRecurring is true");
            }
            Set<Short> sortedUnique = new TreeSet<>();
            for (Short day : daysOfWeek) {
                if (day == null || day < 1 || day > 7) {
                    throw ApiException.badRequest("Each dayOfWeek must be between 1 (Monday) and 7 (Sunday)");
                }
                sortedUnique.add(day);
            }
            return List.copyOf(sortedUnique);
        } else {
            if (oneTimeDate == null) {
                throw ApiException.badRequest("oneTimeDate is required when isRecurring is false");
            }
            if (daysOfWeek != null && !daysOfWeek.isEmpty()) {
                throw ApiException.badRequest("daysOfWeek must be empty when isRecurring is false");
            }
            return List.of();
        }
    }

    private static String normalizeLabel(String label) {
        if (label == null) {
            return null;
        }
        String trimmed = label.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static AlarmResponse toResponse(
            AlarmEntity alarm,
            List<Short> daysOfWeek,
            AlarmInstanceEntity latestInstance
    ) {
        return new AlarmResponse(
                alarm.getId(),
                alarm.getGroupId(),
                alarm.getUserId(),
                alarm.getLabel(),
                alarm.getTargetTime(),
                alarm.getTimezone(),
                alarm.isRecurring(),
                alarm.getOneTimeDate(),
                daysOfWeek,
                alarm.isEnabled(),
                alarm.getCreatedAt(),
                latestInstance != null ? AlarmInstanceSummary.from(latestInstance) : null
        );
    }
}

package com.wakalrm.api.nudges;

import com.wakalrm.api.alarms.AlarmEntity;
import com.wakalrm.api.alarms.AlarmInstanceEntity;
import com.wakalrm.api.alarms.AlarmInstanceRepository;
import com.wakalrm.api.alarms.AlarmRepository;
import com.wakalrm.api.auth.UserEntity;
import com.wakalrm.api.auth.UserRepository;
import com.wakalrm.api.common.ApiException;
import com.wakalrm.api.groups.GroupMemberRepository;
import com.wakalrm.api.realtime.GroupEventPublisher;
import com.wakalrm.api.sounds.CustomSoundEntity;
import com.wakalrm.api.sounds.CustomSoundRepository;
import com.wakalrm.api.sounds.MinioProperties;
import com.wakalrm.core.alarm.AlarmInstanceDomain;
import com.wakalrm.core.alarm.NudgeType;
import com.wakalrm.core.port.AudioStoragePort;
import com.wakalrm.core.port.PresignedUrl;
import com.wakalrm.core.realtime.AudioNudgePayload;
import com.wakalrm.core.realtime.CallEscalationPayload;
import com.wakalrm.core.realtime.GroupEventMessage;
import com.wakalrm.core.realtime.GroupEventType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class NudgeService {

    private final AlarmInstanceRepository alarmInstanceRepository;
    private final AlarmRepository alarmRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final UserRepository userRepository;
    private final CustomSoundRepository customSoundRepository;
    private final NudgeRepository nudgeRepository;
    private final AudioStoragePort audioStoragePort;
    private final MinioProperties minioProperties;
    private final NudgeCooldownStore cooldownStore;
    private final GroupEventPublisher groupEventPublisher;
    private final Clock clock;

    public NudgeService(
            AlarmInstanceRepository alarmInstanceRepository,
            AlarmRepository alarmRepository,
            GroupMemberRepository groupMemberRepository,
            UserRepository userRepository,
            CustomSoundRepository customSoundRepository,
            NudgeRepository nudgeRepository,
            AudioStoragePort audioStoragePort,
            MinioProperties minioProperties,
            NudgeCooldownStore cooldownStore,
            GroupEventPublisher groupEventPublisher,
            Clock clock
    ) {
        this.alarmInstanceRepository = alarmInstanceRepository;
        this.alarmRepository = alarmRepository;
        this.groupMemberRepository = groupMemberRepository;
        this.userRepository = userRepository;
        this.customSoundRepository = customSoundRepository;
        this.nudgeRepository = nudgeRepository;
        this.audioStoragePort = audioStoragePort;
        this.minioProperties = minioProperties;
        this.cooldownStore = cooldownStore;
        this.groupEventPublisher = groupEventPublisher;
        this.clock = clock;
    }

    @Transactional
    public SendAudioNudgeResponse sendAudioNudge(UUID senderUserId, UUID alarmInstanceId, UUID soundId) {
        AlarmInstanceEntity instance = alarmInstanceRepository.findByIdForUpdate(alarmInstanceId)
                .orElseThrow(() -> ApiException.notFound("Alarm instance not found"));
        AlarmEntity alarm = alarmRepository.findById(instance.getAlarmId())
                .orElseThrow(() -> ApiException.notFound("Alarm not found"));

        if (!groupMemberRepository.existsByIdGroupIdAndIdUserId(alarm.getGroupId(), senderUserId)) {
            throw ApiException.forbidden("You must be a member of the group to nudge this user");
        }

        // Enforce pure-Java domain invariants: prank protection (OVERSLEEPING / CRITICAL_OVERSLEEP only) and no self-nudge
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        AlarmInstanceDomain domain = AlarmInstanceDomain.rehydrate(
                instance.getId(),
                instance.getAlarmId(),
                alarm.getGroupId(),
                alarm.getUserId(),
                instance.getScheduledFor(),
                instance.getStatus(),
                instance.getRingStartedAt(),
                instance.getOversleepStartedAt(),
                instance.getLastActivityAt(),
                instance.getWokenUpAt()
        );
        domain.sendAudioNudge(senderUserId, soundId, now);

        CustomSoundEntity sound = customSoundRepository.findByIdAndActiveTrue(soundId)
                .orElseThrow(() -> ApiException.notFound("Custom sound not found"));
        if (!sound.getOwnerId().equals(senderUserId)) {
            throw ApiException.forbidden("You can only send custom sounds that you uploaded");
        }

        UserEntity targetUser = userRepository.findById(alarm.getUserId())
                .orElseThrow(() -> ApiException.notFound("Target user not found"));
        UserEntity senderUser = userRepository.findById(senderUserId)
                .orElseThrow(() -> ApiException.notFound("Sender user not found"));

        NudgeCooldownStore.CooldownDecision decision = cooldownStore.tryAcquire(alarmInstanceId, senderUserId);
        if (!decision.allowed()) {
            throw ApiException.tooManyRequests(
                    "Nudge cooldown active. Please wait " + decision.retryAfterSeconds() + "s before nudging again.",
                    decision.retryAfterSeconds()
            );
        }

        try {
            PresignedUrl playback = audioStoragePort.createPlaybackUrl(
                    sound.getObjectKey(),
                    minioProperties.playbackExpiry()
            );

            NudgeEntity saved = nudgeRepository.save(new NudgeEntity(
                    instance.getId(),
                    senderUserId,
                    NudgeType.AUDIO,
                    sound.getId(),
                    now
            ));

            AudioNudgePayload nudgePayload = new AudioNudgePayload(
                    saved.getId(),
                    senderUser.getId(),
                    senderUser.getUsername(),
                    sound.getId(),
                    sound.getTitle(),
                    sound.getMimeType(),
                    sound.getDurationSec(),
                    playback.url().toString(),
                    playback.expiresAt()
            );

            GroupEventMessage event = new GroupEventMessage(
                    GroupEventType.AUDIO_NUDGE_SENT,
                    alarm.getGroupId(),
                    instance.getId(),
                    alarm.getId(),
                    targetUser.getId(),
                    targetUser.getUsername(),
                    instance.getStatus(),
                    instance.getScheduledFor(),
                    instance.getRingStartedAt(),
                    instance.getOversleepStartedAt(),
                    instance.getLastActivityAt(),
                    instance.getWokenUpAt(),
                    now,
                    nudgePayload
            );
            groupEventPublisher.publishAfterCommit(event);

            return new SendAudioNudgeResponse(
                    saved.getId(),
                    instance.getId(),
                    alarm.getGroupId(),
                    targetUser.getId(),
                    targetUser.getUsername(),
                    senderUser.getId(),
                    senderUser.getUsername(),
                    sound.getId(),
                    sound.getTitle(),
                    sound.getMimeType(),
                    sound.getDurationSec(),
                    playback.url().toString(),
                    playback.expiresAt(),
                    decision.cooldownSeconds(),
                    saved.getSentAt()
            );
        } catch (RuntimeException ex) {
            cooldownStore.release(alarmInstanceId, senderUserId);
            throw ex;
        }
    }

    @Transactional
    public CallEscalationResponse requestEmergencyCall(UUID callerUserId, UUID alarmInstanceId) {
        AlarmInstanceEntity instance = alarmInstanceRepository.findByIdForUpdate(alarmInstanceId)
                .orElseThrow(() -> ApiException.notFound("Alarm instance not found"));
        AlarmEntity alarm = alarmRepository.findById(instance.getAlarmId())
                .orElseThrow(() -> ApiException.notFound("Alarm not found"));

        if (!groupMemberRepository.existsByIdGroupIdAndIdUserId(alarm.getGroupId(), callerUserId)) {
            throw ApiException.forbidden("You must be a member of the group to request an emergency call");
        }

        UserEntity targetUser = userRepository.findById(alarm.getUserId())
                .orElseThrow(() -> ApiException.notFound("Target user not found"));
        UserEntity callerUser = userRepository.findById(callerUserId)
                .orElseThrow(() -> ApiException.notFound("Caller user not found"));

        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        boolean callerIsAwakeToday = alarmInstanceRepository.existsAwakeInGroupSince(
                alarm.getGroupId(),
                callerUserId,
                now.minus(Duration.ofHours(18))
        );
        boolean targetHasPhone = targetUser.getPhoneNumber() != null && !targetUser.getPhoneNumber().isBlank();

        // Pure-Java domain aggregate enforces: no self-call, CRITICAL_OVERSLEEP (>5 min),
        // caller AWAKE today, and target opted-in with valid E.164 phone number.
        AlarmInstanceDomain domain = AlarmInstanceDomain.rehydrate(
                instance.getId(),
                instance.getAlarmId(),
                alarm.getGroupId(),
                alarm.getUserId(),
                instance.getScheduledFor(),
                instance.getStatus(),
                instance.getRingStartedAt(),
                instance.getOversleepStartedAt(),
                instance.getLastActivityAt(),
                instance.getWokenUpAt()
        );
        domain.requestEmergencyCall(
                callerUserId,
                callerIsAwakeToday,
                targetUser.isAllowEmergencyCalls(),
                targetHasPhone,
                now
        );

        NudgeEntity saved = nudgeRepository.save(new NudgeEntity(
                instance.getId(),
                callerUserId,
                NudgeType.CALL,
                null,
                now
        ));

        // Broadcast privacy-safe notification (NEVER includes phoneNumber)
        GroupEventMessage event = new GroupEventMessage(
                GroupEventType.EMERGENCY_CALL_ESCALATED,
                alarm.getGroupId(),
                instance.getId(),
                alarm.getId(),
                targetUser.getId(),
                targetUser.getUsername(),
                instance.getStatus(),
                instance.getScheduledFor(),
                instance.getRingStartedAt(),
                instance.getOversleepStartedAt(),
                instance.getLastActivityAt(),
                instance.getWokenUpAt(),
                now,
                null,
                new CallEscalationPayload(saved.getId(), callerUser.getId(), callerUser.getUsername())
        );
        groupEventPublisher.publishAfterCommit(event);

        String phoneNumber = targetUser.getPhoneNumber();
        return new CallEscalationResponse(
                saved.getId(),
                instance.getId(),
                alarm.getGroupId(),
                targetUser.getId(),
                targetUser.getUsername(),
                callerUser.getId(),
                callerUser.getUsername(),
                phoneNumber,
                "tel:" + phoneNumber,
                saved.getSentAt()
        );
    }

    @Transactional(readOnly = true)
    public List<NudgeHistoryResponse> listInstanceNudges(UUID currentUserId, UUID alarmInstanceId) {
        AlarmInstanceEntity instance = alarmInstanceRepository.findById(alarmInstanceId)
                .orElseThrow(() -> ApiException.notFound("Alarm instance not found"));
        AlarmEntity alarm = alarmRepository.findById(instance.getAlarmId())
                .orElseThrow(() -> ApiException.notFound("Alarm not found"));

        if (!groupMemberRepository.existsByIdGroupIdAndIdUserId(alarm.getGroupId(), currentUserId)) {
            throw ApiException.forbidden("You must be a member of the group to view nudges for this alarm instance");
        }

        List<NudgeEntity> nudges = nudgeRepository.findAllByAlarmInstanceIdOrderBySentAtDesc(alarmInstanceId);
        if (nudges.isEmpty()) {
            return List.of();
        }

        Set<UUID> senderIds = nudges.stream().map(NudgeEntity::getSenderId).collect(Collectors.toSet());
        Map<UUID, String> usernamesById = userRepository.findAllById(senderIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, UserEntity::getUsername));

        Set<UUID> soundIds = nudges.stream()
                .map(NudgeEntity::getSoundId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, String> soundTitlesById = customSoundRepository.findAllById(soundIds).stream()
                .collect(Collectors.toMap(CustomSoundEntity::getId, CustomSoundEntity::getTitle));

        return nudges.stream()
                .map(n -> new NudgeHistoryResponse(
                        n.getId(),
                        n.getAlarmInstanceId(),
                        n.getSenderId(),
                        usernamesById.getOrDefault(n.getSenderId(), "unknown"),
                        n.getNudgeType(),
                        n.getSoundId(),
                        n.getSoundId() != null ? soundTitlesById.get(n.getSoundId()) : null,
                        n.getSentAt()
                ))
                .toList();
    }
}

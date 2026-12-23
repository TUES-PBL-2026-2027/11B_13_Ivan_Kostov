package com.wakalrm.api.challenges;

import com.wakalrm.api.alarms.AlarmEntity;
import com.wakalrm.api.alarms.AlarmInstanceEntity;
import com.wakalrm.api.alarms.AlarmInstanceRepository;
import com.wakalrm.api.alarms.AlarmRepository;
import com.wakalrm.api.auth.UserEntity;
import com.wakalrm.api.auth.UserRepository;
import com.wakalrm.api.common.ApiException;
import com.wakalrm.api.groups.GroupMemberRepository;
import com.wakalrm.api.realtime.GroupEventPublisher;
import com.wakalrm.api.realtime.TimingPolicyStore;
import com.wakalrm.core.alarm.AlarmInstanceDomain;
import com.wakalrm.core.alarm.AlarmStatus;
import com.wakalrm.core.challenge.ChallengeAnswer;
import com.wakalrm.core.challenge.ChallengeFactory;
import com.wakalrm.core.challenge.ChallengePayload;
import com.wakalrm.core.challenge.ChallengeType;
import com.wakalrm.core.challenge.MemorySequenceAnswer;
import com.wakalrm.core.challenge.MemorySequencePayload;
import com.wakalrm.core.challenge.MiniSudokuAnswer;
import com.wakalrm.core.challenge.MiniSudokuPayload;
import com.wakalrm.core.challenge.QuickMathAnswer;
import com.wakalrm.core.challenge.QuickMathPayload;
import com.wakalrm.core.challenge.WakeUpChallenge;
import com.wakalrm.core.exception.IllegalAlarmTransitionException;
import com.wakalrm.core.realtime.GroupEventMessage;
import com.wakalrm.core.realtime.GroupEventType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
public class AlarmInstanceLifecycleService {

    private final AlarmInstanceRepository alarmInstanceRepository;
    private final AlarmRepository alarmRepository;
    private final UserRepository userRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final ChallengeAttemptRepository challengeAttemptRepository;
    private final ChallengeFactory challengeFactory;
    private final GroupEventPublisher groupEventPublisher;
    private final TimingPolicyStore timingPolicyStore;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public AlarmInstanceLifecycleService(
            AlarmInstanceRepository alarmInstanceRepository,
            AlarmRepository alarmRepository,
            UserRepository userRepository,
            GroupMemberRepository groupMemberRepository,
            ChallengeAttemptRepository challengeAttemptRepository,
            ChallengeFactory challengeFactory,
            GroupEventPublisher groupEventPublisher,
            TimingPolicyStore timingPolicyStore,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.alarmInstanceRepository = alarmInstanceRepository;
        this.alarmRepository = alarmRepository;
        this.userRepository = userRepository;
        this.groupMemberRepository = groupMemberRepository;
        this.challengeAttemptRepository = challengeAttemptRepository;
        this.challengeFactory = challengeFactory;
        this.groupEventPublisher = groupEventPublisher;
        this.timingPolicyStore = timingPolicyStore;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AlarmInstanceDetailResponse getInstanceDetail(UUID currentUserId, UUID instanceId) {
        AlarmInstanceEntity instance = alarmInstanceRepository.findById(instanceId)
                .orElseThrow(() -> ApiException.notFound("Alarm instance not found"));
        AlarmEntity alarm = alarmRepository.findById(instance.getAlarmId())
                .orElseThrow(() -> ApiException.notFound("Alarm not found"));

        if (!groupMemberRepository.existsByIdGroupIdAndIdUserId(alarm.getGroupId(), currentUserId)) {
            throw ApiException.forbidden("You must be a member of the group to view this alarm instance");
        }

        UserEntity owner = userRepository.findById(alarm.getUserId())
                .orElseThrow(() -> ApiException.notFound("Alarm owner not found"));

        ActiveChallengeResponse activeChallenge = null;
        if (instance.getStatus() == AlarmStatus.SOLVING && alarm.getUserId().equals(currentUserId)) {
            activeChallenge = challengeAttemptRepository
                    .findByAlarmInstanceIdAndStatus(instance.getId(), ChallengeAttemptStatus.ACTIVE)
                    .map(attempt -> new ActiveChallengeResponse(
                            attempt.getId(),
                            attempt.getChallengeType(),
                            deserializePayload(attempt.getChallengeType(), attempt.getPayloadJson()),
                            attempt.getStartedAt()
                    ))
                    .orElse(null);
        }

        return new AlarmInstanceDetailResponse(
                instance.getId(),
                alarm.getId(),
                alarm.getGroupId(),
                owner.getId(),
                owner.getUsername(),
                instance.getScheduledFor(),
                instance.getStatus(),
                instance.getRingStartedAt(),
                instance.getOversleepStartedAt(),
                instance.getLastActivityAt(),
                instance.getWokenUpAt(),
                activeChallenge
        );
    }

    @Transactional
    public StartSolvingResponse startSolving(UUID currentUserId, UUID instanceId, ChallengeType requestedType) {
        AlarmInstanceEntity instance = alarmInstanceRepository.findByIdForUpdate(instanceId)
                .orElseThrow(() -> ApiException.notFound("Alarm instance not found"));
        AlarmEntity alarm = loadOwnedAlarm(instance.getAlarmId(), currentUserId);
        UserEntity owner = loadOwner(alarm.getUserId());

        Instant now = nowMicros();
        AlarmInstanceDomain domain = rehydrate(instance, alarm);
        domain.startSolving(now);

        WakeUpChallenge challenge = (requestedType != null)
                ? challengeFactory.create(requestedType)
                : challengeFactory.createRandom();
        ChallengePayload payload = challenge.generate();
        String payloadJson = objectMapper.writeValueAsString(payload);

        ChallengeAttemptEntity attempt = challengeAttemptRepository.save(new ChallengeAttemptEntity(
                instance.getId(),
                challenge.getType(),
                payloadJson,
                ChallengeAttemptStatus.ACTIVE,
                now
        ));

        applyDomainState(instance, domain);
        alarmInstanceRepository.save(instance);

        groupEventPublisher.publishAfterCommit(toEvent(GroupEventType.SOLVING_STARTED, owner.getUsername(), domain, now));

        long idleTimeoutSeconds = timingPolicyStore.currentPolicy().idleTimeout().toSeconds();
        return new StartSolvingResponse(
                instance.getId(),
                attempt.getId(),
                domain.status(),
                challenge.getType(),
                payload,
                attempt.getStartedAt(),
                domain.lastActivityAt(),
                idleTimeoutSeconds
        );
    }

    @Transactional
    public HeartbeatResponse heartbeat(UUID currentUserId, UUID instanceId) {
        AlarmInstanceEntity instance = alarmInstanceRepository.findByIdForUpdate(instanceId)
                .orElseThrow(() -> ApiException.notFound("Alarm instance not found"));
        AlarmEntity alarm = loadOwnedAlarm(instance.getAlarmId(), currentUserId);

        Instant now = nowMicros();
        if (instance.getLastActivityAt() != null && now.isBefore(instance.getLastActivityAt())) {
            now = instance.getLastActivityAt();
        }

        AlarmInstanceDomain domain = rehydrate(instance, alarm);
        domain.recordSolvingHeartbeat(now);

        applyDomainState(instance, domain);
        alarmInstanceRepository.save(instance);

        long idleTimeoutSeconds = timingPolicyStore.currentPolicy().idleTimeout().toSeconds();
        return new HeartbeatResponse(
                instance.getId(),
                domain.status(),
                domain.lastActivityAt(),
                idleTimeoutSeconds
        );
    }

    @Transactional
    public SubmitAnswerResponse submitAnswer(
            UUID currentUserId,
            UUID instanceId,
            SubmitAnswerRequest request
    ) {
        if (request == null) {
            throw ApiException.badRequest("Request body is required");
        }

        AlarmInstanceEntity instance = alarmInstanceRepository.findByIdForUpdate(instanceId)
                .orElseThrow(() -> ApiException.notFound("Alarm instance not found"));
        AlarmEntity alarm = loadOwnedAlarm(instance.getAlarmId(), currentUserId);
        UserEntity owner = loadOwner(alarm.getUserId());

        AlarmInstanceDomain domain = rehydrate(instance, alarm);
        if (domain.status() != AlarmStatus.SOLVING) {
            throw new IllegalAlarmTransitionException(
                    domain.status(),
                    "submitAnswer",
                    "alarm instance must be in SOLVING state to submit an answer"
            );
        }

        ChallengeAttemptEntity attempt = challengeAttemptRepository
                .findByAlarmInstanceIdAndStatus(instance.getId(), ChallengeAttemptStatus.ACTIVE)
                .orElseThrow(() -> ApiException.conflict("No active wake-up challenge found for this alarm instance"));

        if (request.challengeType() != null && request.challengeType() != attempt.getChallengeType()) {
            throw ApiException.badRequest(
                    "Submitted challengeType " + request.challengeType()
                            + " does not match active challenge " + attempt.getChallengeType()
            );
        }

        ChallengePayload payload = deserializePayload(attempt.getChallengeType(), attempt.getPayloadJson());
        ChallengeAnswer answer = buildAnswer(attempt.getChallengeType(), request);
        WakeUpChallenge challenge = challengeFactory.create(attempt.getChallengeType());

        Instant now = nowMicros();
        if (instance.getLastActivityAt() != null && now.isBefore(instance.getLastActivityAt())) {
            now = instance.getLastActivityAt();
        }

        boolean solved = challenge.verify(payload, answer);
        if (!solved) {
            domain.recordSolvingHeartbeat(now);
            applyDomainState(instance, domain);
            alarmInstanceRepository.save(instance);
            return new SubmitAnswerResponse(
                    instance.getId(),
                    attempt.getId(),
                    domain.status(),
                    false,
                    null,
                    domain.lastActivityAt(),
                    "Incorrect answer, please try again"
            );
        }

        Instant completionTime = now.isBefore(attempt.getStartedAt()) ? attempt.getStartedAt() : now;
        if (completionTime.isBefore(domain.scheduledFor())) {
            completionTime = domain.scheduledFor();
        }

        domain.completeChallenge(completionTime);
        attempt.setStatus(ChallengeAttemptStatus.SOLVED);
        attempt.setCompletedAt(completionTime);
        challengeAttemptRepository.save(attempt);

        applyDomainState(instance, domain);
        alarmInstanceRepository.save(instance);

        groupEventPublisher.publishAfterCommit(
                toEvent(GroupEventType.USER_WOKE_UP, owner.getUsername(), domain, completionTime)
        );

        return new SubmitAnswerResponse(
                instance.getId(),
                attempt.getId(),
                domain.status(),
                true,
                domain.wokenUpAt(),
                domain.lastActivityAt(),
                "Challenge solved! You are now awake."
        );
    }

    private AlarmEntity loadOwnedAlarm(UUID alarmId, UUID currentUserId) {
        AlarmEntity alarm = alarmRepository.findById(alarmId)
                .orElseThrow(() -> ApiException.notFound("Alarm not found"));
        if (!alarm.getUserId().equals(currentUserId)) {
            throw ApiException.forbidden("You can only interact with your own alarm instances");
        }
        return alarm;
    }

    private UserEntity loadOwner(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("Alarm owner not found"));
    }

    private ChallengePayload deserializePayload(ChallengeType type, String payloadJson) {
        return switch (type) {
            case QUICK_MATH -> objectMapper.readValue(payloadJson, QuickMathPayload.class);
            case MINI_SUDOKU -> objectMapper.readValue(payloadJson, MiniSudokuPayload.class);
            case MEMORY_SEQUENCE -> objectMapper.readValue(payloadJson, MemorySequencePayload.class);
        };
    }

    private static ChallengeAnswer buildAnswer(ChallengeType type, SubmitAnswerRequest request) {
        return switch (type) {
            case QUICK_MATH -> {
                List<Integer> answers = request.answers();
                if (answers == null) {
                    throw ApiException.badRequest("Field 'answers' is required for QUICK_MATH challenges");
                }
                if (answers.stream().anyMatch(java.util.Objects::isNull)) {
                    throw ApiException.badRequest("Field 'answers' must not contain null entries");
                }
                yield new QuickMathAnswer(answers);
            }
            case MINI_SUDOKU -> {
                List<List<Integer>> grid = request.grid();
                if (grid == null) {
                    throw ApiException.badRequest("Field 'grid' is required for MINI_SUDOKU challenges");
                }
                for (List<Integer> row : grid) {
                    if (row == null || row.stream().anyMatch(java.util.Objects::isNull)) {
                        throw ApiException.badRequest("Field 'grid' must not contain null rows or cells");
                    }
                }
                yield new MiniSudokuAnswer(grid);
            }
            case MEMORY_SEQUENCE -> {
                List<String> sequence = request.sequence();
                if (sequence == null) {
                    throw ApiException.badRequest("Field 'sequence' is required for MEMORY_SEQUENCE challenges");
                }
                if (sequence.stream().anyMatch(java.util.Objects::isNull)) {
                    throw ApiException.badRequest("Field 'sequence' must not contain null entries");
                }
                yield new MemorySequenceAnswer(sequence);
            }
        };
    }

    private static AlarmInstanceDomain rehydrate(AlarmInstanceEntity entity, AlarmEntity alarm) {
        return AlarmInstanceDomain.rehydrate(
                entity.getId(),
                entity.getAlarmId(),
                alarm.getGroupId(),
                alarm.getUserId(),
                entity.getScheduledFor(),
                entity.getStatus(),
                entity.getRingStartedAt(),
                entity.getOversleepStartedAt(),
                entity.getLastActivityAt(),
                entity.getWokenUpAt()
        );
    }

    private static void applyDomainState(AlarmInstanceEntity entity, AlarmInstanceDomain domain) {
        entity.setStatus(domain.status());
        entity.setRingStartedAt(domain.ringStartedAt());
        entity.setOversleepStartedAt(domain.oversleepStartedAt());
        entity.setLastActivityAt(domain.lastActivityAt());
        entity.setWokenUpAt(domain.wokenUpAt());
    }

    private static GroupEventMessage toEvent(
            GroupEventType eventType,
            String username,
            AlarmInstanceDomain domain,
            Instant occurredAt
    ) {
        return new GroupEventMessage(
                eventType,
                domain.groupId(),
                domain.id(),
                domain.alarmId(),
                domain.ownerUserId(),
                username,
                domain.status(),
                domain.scheduledFor(),
                domain.ringStartedAt(),
                domain.oversleepStartedAt(),
                domain.lastActivityAt(),
                domain.wokenUpAt(),
                occurredAt
        );
    }

    private Instant nowMicros() {
        return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}

package com.wakalrm.api.challenges;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChallengeAttemptRepository extends JpaRepository<ChallengeAttemptEntity, UUID> {

    Optional<ChallengeAttemptEntity> findByAlarmInstanceIdAndStatus(
            UUID alarmInstanceId,
            ChallengeAttemptStatus status
    );

    List<ChallengeAttemptEntity> findAllByAlarmInstanceIdOrderByStartedAtDesc(UUID alarmInstanceId);
}

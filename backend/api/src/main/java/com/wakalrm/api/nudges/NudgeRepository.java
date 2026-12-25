package com.wakalrm.api.nudges;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface NudgeRepository extends JpaRepository<NudgeEntity, UUID> {

    List<NudgeEntity> findAllByAlarmInstanceIdOrderBySentAtDesc(UUID alarmInstanceId);
}

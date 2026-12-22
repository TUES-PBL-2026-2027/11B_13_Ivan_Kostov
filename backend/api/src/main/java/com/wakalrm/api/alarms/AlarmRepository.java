package com.wakalrm.api.alarms;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AlarmRepository extends JpaRepository<AlarmEntity, UUID> {

    List<AlarmEntity> findAllByUserIdOrderByTargetTimeAsc(UUID userId);

    List<AlarmEntity> findAllByUserIdAndGroupIdOrderByTargetTimeAsc(UUID userId, UUID groupId);
}

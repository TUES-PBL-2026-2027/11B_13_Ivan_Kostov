package com.wakalrm.api.nudges;

import com.wakalrm.core.alarm.NudgeType;

import java.time.Instant;
import java.util.UUID;

public record NudgeHistoryResponse(
        UUID id,
        UUID alarmInstanceId,
        UUID senderUserId,
        String senderUsername,
        NudgeType nudgeType,
        UUID soundId,
        String soundTitle,
        Instant sentAt
) {
}

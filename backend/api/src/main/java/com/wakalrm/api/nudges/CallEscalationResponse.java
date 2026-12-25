package com.wakalrm.api.nudges;

import java.time.Instant;
import java.util.UUID;

/**
 * Gated response returned ONLY by {@code POST /api/instances/{id}/call-escalation} after
 * verifying same group membership, caller is {@code AWAKE}, target is {@code CRITICAL_OVERSLEEP},
 * and target opted in with a valid E.164 phone number.
 */
public record CallEscalationResponse(
        UUID nudgeId,
        UUID alarmInstanceId,
        UUID groupId,
        UUID targetUserId,
        String targetUsername,
        UUID callerUserId,
        String callerUsername,
        String phoneNumber,
        String dialUri,
        Instant sentAt
) {
}

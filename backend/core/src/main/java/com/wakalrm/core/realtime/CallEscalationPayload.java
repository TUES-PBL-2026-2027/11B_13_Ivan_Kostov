package com.wakalrm.core.realtime;

import java.util.Objects;
import java.util.UUID;

/**
 * Privacy-safe payload attached to {@link GroupEventType#EMERGENCY_CALL_ESCALATED} events.
 * Explicitly excludes {@code phoneNumber} — phone numbers are returned ONLY over direct HTTP
 * response to an authorized, awake caller.
 */
public record CallEscalationPayload(
        UUID nudgeId,
        UUID callerUserId,
        String callerUsername
) {

    public CallEscalationPayload {
        Objects.requireNonNull(nudgeId, "nudgeId must not be null");
        Objects.requireNonNull(callerUserId, "callerUserId must not be null");
        Objects.requireNonNull(callerUsername, "callerUsername must not be null");
    }
}

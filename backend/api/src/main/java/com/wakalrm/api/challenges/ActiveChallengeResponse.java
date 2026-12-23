package com.wakalrm.api.challenges;

import com.wakalrm.core.challenge.ChallengePayload;
import com.wakalrm.core.challenge.ChallengeType;

import java.time.Instant;
import java.util.UUID;

public record ActiveChallengeResponse(
        UUID attemptId,
        ChallengeType challengeType,
        ChallengePayload payload,
        Instant startedAt
) {
}

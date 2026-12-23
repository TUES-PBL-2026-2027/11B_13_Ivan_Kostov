package com.wakalrm.api.challenges;

import com.wakalrm.core.challenge.ChallengeType;

public record StartSolvingRequest(
        ChallengeType challengeType
) {
}

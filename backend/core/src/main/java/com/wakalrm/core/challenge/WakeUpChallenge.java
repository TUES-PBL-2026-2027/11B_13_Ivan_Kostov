package com.wakalrm.core.challenge;

/**
 * Strategy Pattern interface for pluggable wake-up verification puzzles.
 */
public interface WakeUpChallenge {

    ChallengeType getType();

    ChallengePayload generate();

    boolean verify(ChallengePayload payload, ChallengeAnswer answer);
}

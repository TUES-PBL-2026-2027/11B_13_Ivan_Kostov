package com.wakalrm.api.challenges;

/**
 * Persistent status of a wake-up challenge attempt, matching chk_challenge_attempts_status.
 */
public enum ChallengeAttemptStatus {
    ACTIVE,
    SOLVED,
    TIMED_OUT
}

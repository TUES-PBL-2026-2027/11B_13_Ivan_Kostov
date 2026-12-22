package com.wakalrm.core.exception;

/**
 * Thrown when an audio nudge violates domain invariants (e.g. prank protection before oversleeping or self-nudge).
 */
public final class NudgeNotAllowedException extends DomainException {

    public NudgeNotAllowedException(String message) {
        super(message);
    }
}

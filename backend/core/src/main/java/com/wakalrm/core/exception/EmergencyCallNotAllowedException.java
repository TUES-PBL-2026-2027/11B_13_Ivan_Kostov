package com.wakalrm.core.exception;

/**
 * Thrown when an emergency phone call escalation violates domain or privacy invariants.
 */
public final class EmergencyCallNotAllowedException extends DomainException {

    public EmergencyCallNotAllowedException(String message) {
        super(message);
    }
}

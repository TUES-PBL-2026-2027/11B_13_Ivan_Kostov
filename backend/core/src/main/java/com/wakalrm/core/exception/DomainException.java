package com.wakalrm.core.exception;

/**
 * Base runtime exception for all WakAlrm domain rule violations.
 */
public abstract class DomainException extends RuntimeException {

    protected DomainException(String message) {
        super(message);
    }
}

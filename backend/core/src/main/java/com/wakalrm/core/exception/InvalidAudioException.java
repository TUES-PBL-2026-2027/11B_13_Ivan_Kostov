package com.wakalrm.core.exception;

/**
 * Thrown when custom audio metadata violates size, duration, or MIME type constraints.
 */
public final class InvalidAudioException extends DomainException {

    public InvalidAudioException(String message) {
        super(message);
    }
}

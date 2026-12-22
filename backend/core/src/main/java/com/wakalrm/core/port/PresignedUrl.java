package com.wakalrm.core.port;

import java.net.URI;
import java.time.Instant;
import java.util.Objects;

/**
 * Time-limited presigned URL returned by {@link AudioStoragePort} for direct client upload or playback.
 */
public record PresignedUrl(URI url, Instant expiresAt) {

    public PresignedUrl {
        Objects.requireNonNull(url, "url must not be null");
        Objects.requireNonNull(expiresAt, "expiresAt must not be null");
        if (!url.isAbsolute()) {
            throw new IllegalArgumentException("Presigned URL must be absolute: " + url);
        }
    }
}

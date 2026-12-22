package com.wakalrm.core.port;

import java.time.Duration;

/**
 * Dependency Inversion port for custom audio object storage (implemented by MinIO/S3 in infrastructure
 * or an in-memory fake in unit tests).
 */
public interface AudioStoragePort {

    PresignedUrl createUploadUrl(String objectKey, String contentType, Duration expiry);

    PresignedUrl createPlaybackUrl(String objectKey, Duration expiry);

    void deleteObject(String objectKey);
}

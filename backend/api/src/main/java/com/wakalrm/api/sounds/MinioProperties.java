package com.wakalrm.api.sounds;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "wakalrm.minio")
public class MinioProperties {

    private String endpoint = "http://localhost:9000";
    private String publicEndpoint = "http://localhost:9000";
    private String accessKey = "wakalrm_minio";
    private String secretKey = "wakalrm_minio_dev";
    private String bucket = "wakalrm-audio";
    private String region = "us-east-1";
    private long uploadUrlExpirySeconds = 300;
    private long playbackUrlExpirySeconds = 300;
    private boolean autoCreateBucket = true;

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public String getPublicEndpoint() {
        return (publicEndpoint != null && !publicEndpoint.isBlank()) ? publicEndpoint : endpoint;
    }

    public void setPublicEndpoint(String publicEndpoint) {
        this.publicEndpoint = publicEndpoint;
    }

    public String getAccessKey() {
        return accessKey;
    }

    public void setAccessKey(String accessKey) {
        this.accessKey = accessKey;
    }

    public String getSecretKey() {
        return secretKey;
    }

    public void setSecretKey(String secretKey) {
        this.secretKey = secretKey;
    }

    public String getBucket() {
        return bucket;
    }

    public void setBucket(String bucket) {
        this.bucket = bucket;
    }

    public String getRegion() {
        return region;
    }

    public void setRegion(String region) {
        this.region = region;
    }

    public long getUploadUrlExpirySeconds() {
        return uploadUrlExpirySeconds;
    }

    public void setUploadUrlExpirySeconds(long uploadUrlExpirySeconds) {
        this.uploadUrlExpirySeconds = uploadUrlExpirySeconds;
    }

    public long getPlaybackUrlExpirySeconds() {
        return playbackUrlExpirySeconds;
    }

    public void setPlaybackUrlExpirySeconds(long playbackUrlExpirySeconds) {
        this.playbackUrlExpirySeconds = playbackUrlExpirySeconds;
    }

    public boolean isAutoCreateBucket() {
        return autoCreateBucket;
    }

    public void setAutoCreateBucket(boolean autoCreateBucket) {
        this.autoCreateBucket = autoCreateBucket;
    }

    public Duration uploadExpiry() {
        return Duration.ofSeconds(Math.max(30, uploadUrlExpirySeconds));
    }

    public Duration playbackExpiry() {
        return Duration.ofSeconds(Math.max(30, playbackUrlExpirySeconds));
    }
}

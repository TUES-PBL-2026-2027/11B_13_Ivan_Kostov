package com.wakalrm.api.sounds;

import com.wakalrm.core.port.AudioStoragePort;
import com.wakalrm.core.port.PresignedUrl;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.BucketAlreadyExistsException;
import software.amazon.awssdk.services.s3.model.BucketAlreadyOwnedByYouException;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * MinIO / S3-compatible infrastructure adapter implementing the domain {@link AudioStoragePort}.
 * Uses separate internal ({@code endpoint}) and client-facing ({@code publicEndpoint}) URIs so
 * presigned PUT/GET URLs are SigV4-signed for whatever host mobile clients reach (e.g.
 * {@code http://localhost:9000} over USB {@code adb reverse}, {@code http://10.0.2.2:9000} on emulator,
 * or Kubernetes Ingress).
 */
@Component
@EnableConfigurationProperties(MinioProperties.class)
public class MinioAudioStorage implements AudioStoragePort {

    private static final Logger log = LoggerFactory.getLogger(MinioAudioStorage.class);

    private final MinioProperties properties;
    private final Clock clock;
    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final AtomicBoolean bucketEnsured = new AtomicBoolean(false);

    public MinioAudioStorage(MinioProperties properties, Clock clock) {
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");

        StaticCredentialsProvider credentials = StaticCredentialsProvider.create(
                AwsBasicCredentials.create(properties.getAccessKey(), properties.getSecretKey())
        );
        Region region = Region.of(properties.getRegion());
        S3Configuration s3Config = S3Configuration.builder()
                .pathStyleAccessEnabled(true)
                .build();

        this.s3Client = S3Client.builder()
                .endpointOverride(URI.create(properties.getEndpoint()))
                .credentialsProvider(credentials)
                .region(region)
                .serviceConfiguration(s3Config)
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .build();

        this.s3Presigner = S3Presigner.builder()
                .endpointOverride(URI.create(properties.getPublicEndpoint()))
                .credentialsProvider(credentials)
                .region(region)
                .serviceConfiguration(s3Config)
                .build();
    }

    @PostConstruct
    void initBucket() {
        if (properties.isAutoCreateBucket()) {
            try {
                ensureBucketExists();
            } catch (Exception ex) {
                log.warn("Could not verify/create MinIO bucket '{}' at startup ({}): {}",
                        properties.getBucket(), properties.getEndpoint(), ex.getMessage());
            }
        }
    }

    public void ensureBucketExists() {
        if (bucketEnsured.get()) {
            return;
        }
        String bucket = properties.getBucket();
        try {
            s3Client.headBucket(HeadBucketRequest.builder().bucket(bucket).build());
            bucketEnsured.set(true);
        } catch (NoSuchBucketException ex) {
            createBucket(bucket);
        } catch (S3Exception ex) {
            if (ex.statusCode() == 404) {
                createBucket(bucket);
            } else {
                throw ex;
            }
        }
    }

    private void createBucket(String bucket) {
        try {
            s3Client.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
            log.info("Created MinIO bucket '{}' at {}", bucket, properties.getEndpoint());
        } catch (BucketAlreadyExistsException | BucketAlreadyOwnedByYouException ignored) {
            // Concurrent creation is safe
        }
        bucketEnsured.set(true);
    }

    @Override
    public PresignedUrl createUploadUrl(String objectKey, String contentType, Duration expiry) {
        Objects.requireNonNull(objectKey, "objectKey must not be null");
        Objects.requireNonNull(contentType, "contentType must not be null");
        Objects.requireNonNull(expiry, "expiry must not be null");

        if (properties.isAutoCreateBucket() && !bucketEnsured.get()) {
            try {
                ensureBucketExists();
            } catch (Exception ex) {
                log.debug("Lazy bucket check failed before presigning upload: {}", ex.getMessage());
            }
        }

        PutObjectRequest putRequest = PutObjectRequest.builder()
                .bucket(properties.getBucket())
                .key(objectKey)
                .contentType(contentType)
                .build();

        PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
                .signatureDuration(expiry)
                .putObjectRequest(putRequest)
                .build();

        PresignedPutObjectRequest presigned = s3Presigner.presignPutObject(presignRequest);
        Instant expiresAt = Instant.now(clock).plus(expiry);
        return new PresignedUrl(toUri(presigned.url().toString()), expiresAt);
    }

    @Override
    public PresignedUrl createPlaybackUrl(String objectKey, Duration expiry) {
        Objects.requireNonNull(objectKey, "objectKey must not be null");
        Objects.requireNonNull(expiry, "expiry must not be null");

        GetObjectRequest getRequest = GetObjectRequest.builder()
                .bucket(properties.getBucket())
                .key(objectKey)
                .build();

        GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
                .signatureDuration(expiry)
                .getObjectRequest(getRequest)
                .build();

        PresignedGetObjectRequest presigned = s3Presigner.presignGetObject(presignRequest);
        Instant expiresAt = Instant.now(clock).plus(expiry);
        return new PresignedUrl(toUri(presigned.url().toString()), expiresAt);
    }

    @Override
    public void deleteObject(String objectKey) {
        Objects.requireNonNull(objectKey, "objectKey must not be null");
        try {
            s3Client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(properties.getBucket())
                    .key(objectKey)
                    .build());
        } catch (NoSuchKeyException | NoSuchBucketException ignored) {
            // Already absent
        } catch (Exception ex) {
            log.warn("Failed to delete MinIO object '{}': {}", objectKey, ex.getMessage());
        }
    }

    @PreDestroy
    void close() {
        s3Presigner.close();
        s3Client.close();
    }

    private static URI toUri(String rawUrl) {
        try {
            return new URI(rawUrl);
        } catch (URISyntaxException ex) {
            throw new IllegalStateException("Invalid presigned URI generated: " + rawUrl, ex);
        }
    }
}

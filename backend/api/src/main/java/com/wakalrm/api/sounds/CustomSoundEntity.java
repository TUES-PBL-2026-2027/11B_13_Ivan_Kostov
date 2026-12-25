package com.wakalrm.api.sounds;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "custom_sounds")
public class CustomSoundEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID ownerId;

    @Column(name = "title", nullable = false, length = 80)
    private String title;

    @Column(name = "object_key", nullable = false, unique = true, length = 255)
    private String objectKey;

    @Column(name = "mime_type", nullable = false, length = 50)
    private String mimeType;

    @Column(name = "duration_sec", nullable = false)
    private short durationSec;

    @Column(name = "file_size_bytes", nullable = false)
    private int fileSizeBytes;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected CustomSoundEntity() {
    }

    public CustomSoundEntity(
            UUID id,
            UUID ownerId,
            String title,
            String objectKey,
            String mimeType,
            short durationSec,
            int fileSizeBytes,
            Instant createdAt
    ) {
        this.id = id;
        this.ownerId = ownerId;
        this.title = title;
        this.objectKey = objectKey;
        this.mimeType = mimeType;
        this.durationSec = durationSec;
        this.fileSizeBytes = fileSizeBytes;
        this.active = true;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public String getTitle() {
        return title;
    }

    public String getObjectKey() {
        return objectKey;
    }

    public String getMimeType() {
        return mimeType;
    }

    public short getDurationSec() {
        return durationSec;
    }

    public int getFileSizeBytes() {
        return fileSizeBytes;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

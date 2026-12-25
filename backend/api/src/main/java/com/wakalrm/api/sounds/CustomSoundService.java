package com.wakalrm.api.sounds;

import com.wakalrm.api.common.ApiException;
import com.wakalrm.core.port.AudioConstraints;
import com.wakalrm.core.port.AudioStoragePort;
import com.wakalrm.core.port.PresignedUrl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class CustomSoundService {

    private final CustomSoundRepository customSoundRepository;
    private final AudioStoragePort audioStoragePort;
    private final MinioProperties minioProperties;
    private final Clock clock;

    public CustomSoundService(
            CustomSoundRepository customSoundRepository,
            AudioStoragePort audioStoragePort,
            MinioProperties minioProperties,
            Clock clock
    ) {
        this.customSoundRepository = customSoundRepository;
        this.audioStoragePort = audioStoragePort;
        this.minioProperties = minioProperties;
        this.clock = clock;
    }

    @Transactional
    public CreateSoundResponse createSound(UUID ownerId, CreateSoundRequest request) {
        String normalizedMime = request.mimeType().trim().toLowerCase(Locale.ROOT);
        AudioConstraints.validateMetadata(normalizedMime, request.durationSec(), request.fileSizeBytes());

        String trimmedTitle = request.title().trim();
        if (trimmedTitle.isEmpty()) {
            throw ApiException.badRequest("Sound title must not be blank");
        }

        UUID soundId = UUID.randomUUID();
        String objectKey = buildObjectKey(ownerId, soundId, normalizedMime);
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);

        CustomSoundEntity entity = customSoundRepository.save(new CustomSoundEntity(
                soundId,
                ownerId,
                trimmedTitle,
                objectKey,
                normalizedMime,
                request.durationSec().shortValue(),
                request.fileSizeBytes(),
                now
        ));

        PresignedUrl upload = audioStoragePort.createUploadUrl(
                objectKey,
                normalizedMime,
                minioProperties.uploadExpiry()
        );

        return new CreateSoundResponse(
                entity.getId(),
                entity.getOwnerId(),
                entity.getTitle(),
                entity.getMimeType(),
                entity.getDurationSec(),
                entity.getFileSizeBytes(),
                entity.getCreatedAt(),
                upload.url().toString(),
                upload.expiresAt(),
                normalizedMime
        );
    }

    @Transactional(readOnly = true)
    public List<SoundResponse> listMySounds(UUID ownerId) {
        return customSoundRepository.findAllByOwnerIdAndActiveTrueOrderByCreatedAtDesc(ownerId)
                .stream()
                .map(sound -> {
                    PresignedUrl playback = audioStoragePort.createPlaybackUrl(
                            sound.getObjectKey(),
                            minioProperties.playbackExpiry()
                    );
                    return new SoundResponse(
                            sound.getId(),
                            sound.getOwnerId(),
                            sound.getTitle(),
                            sound.getMimeType(),
                            sound.getDurationSec(),
                            sound.getFileSizeBytes(),
                            sound.getCreatedAt(),
                            playback.url().toString(),
                            playback.expiresAt()
                    );
                })
                .toList();
    }

    @Transactional
    public void deleteSound(UUID ownerId, UUID soundId) {
        CustomSoundEntity sound = customSoundRepository.findByIdAndActiveTrue(soundId)
                .orElseThrow(() -> ApiException.notFound("Custom sound not found"));

        if (!sound.getOwnerId().equals(ownerId)) {
            throw ApiException.forbidden("You can only delete your own custom sounds");
        }

        // Soft-delete preserves referential integrity with historical rows in nudges (ON DELETE RESTRICT)
        sound.setActive(false);
        customSoundRepository.save(sound);

        String objectKey = sound.getObjectKey();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    audioStoragePort.deleteObject(objectKey);
                }
            });
        } else {
            audioStoragePort.deleteObject(objectKey);
        }
    }

    private static String buildObjectKey(UUID ownerId, UUID soundId, String mimeType) {
        String ext = switch (mimeType) {
            case "audio/mpeg" -> ".mp3";
            case "audio/wav" -> ".wav";
            case "audio/ogg" -> ".ogg";
            default -> "";
        };
        return "sounds/" + ownerId + "/" + soundId + ext;
    }
}

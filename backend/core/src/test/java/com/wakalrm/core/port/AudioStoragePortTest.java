package com.wakalrm.core.port;

import com.wakalrm.core.exception.InvalidAudioException;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AudioStoragePortTest {

    @Test
    void audioConstraintsEnforceMimeDurationAndSizeLimits() {
        assertDoesNotThrow(() -> AudioConstraints.validateMetadata("audio/mpeg", 10, AudioConstraints.MAX_FILE_SIZE_BYTES));
        assertDoesNotThrow(() -> AudioConstraints.validateMetadata("audio/wav", 1, 1024));
        assertDoesNotThrow(() -> AudioConstraints.validateMetadata("audio/ogg", 5, 512_000));

        assertThrows(InvalidAudioException.class, () -> AudioConstraints.validateMetadata("video/mp4", 5, 1024));
        assertThrows(InvalidAudioException.class, () -> AudioConstraints.validateMetadata(null, 5, 1024));
        assertThrows(InvalidAudioException.class, () -> AudioConstraints.validateMetadata("audio/mpeg", 0, 1024));
        assertThrows(InvalidAudioException.class, () -> AudioConstraints.validateMetadata("audio/mpeg", 11, 1024));
        assertThrows(InvalidAudioException.class, () -> AudioConstraints.validateMetadata("audio/mpeg", 5, 0));
        assertThrows(InvalidAudioException.class, () -> AudioConstraints.validateMetadata("audio/mpeg", 5, AudioConstraints.MAX_FILE_SIZE_BYTES + 1));
    }

    @Test
    void presignedUrlRequiresAbsoluteUri() {
        Instant exp = Instant.parse("2026-12-27T08:00:00Z");
        assertDoesNotThrow(() -> new PresignedUrl(URI.create("http://localhost:9000/wakalrm-audio/clip.mp3"), exp));
        assertThrows(IllegalArgumentException.class, () -> new PresignedUrl(URI.create("/relative/clip.mp3"), exp));
    }

    @Test
    void audioStoragePortCanBeImplementedWithInMemoryFake() {
        Set<String> storedKeys = new HashSet<>();
        Instant now = Instant.parse("2026-12-27T07:00:00Z");

        AudioStoragePort fakeStorage = new AudioStoragePort() {
            @Override
            public PresignedUrl createUploadUrl(String objectKey, String contentType, Duration expiry) {
                storedKeys.add(objectKey);
                return new PresignedUrl(URI.create("https://storage.local/upload/" + objectKey), now.plus(expiry));
            }

            @Override
            public PresignedUrl createPlaybackUrl(String objectKey, Duration expiry) {
                return new PresignedUrl(URI.create("https://storage.local/play/" + objectKey), now.plus(expiry));
            }

            @Override
            public void deleteObject(String objectKey) {
                storedKeys.remove(objectKey);
            }
        };

        PresignedUrl upload = fakeStorage.createUploadUrl("u1/rooster.mp3", "audio/mpeg", Duration.ofMinutes(5));
        assertTrue(upload.url().toString().contains("u1/rooster.mp3"));
        assertTrue(storedKeys.contains("u1/rooster.mp3"));

        PresignedUrl play = fakeStorage.createPlaybackUrl("u1/rooster.mp3", Duration.ofMinutes(2));
        assertTrue(play.url().toString().contains("play/u1/rooster.mp3"));

        fakeStorage.deleteObject("u1/rooster.mp3");
        assertFalse(storedKeys.contains("u1/rooster.mp3"));
    }
}

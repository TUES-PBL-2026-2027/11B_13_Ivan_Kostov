package com.wakalrm.android

import com.wakalrm.android.alarm.AudioClipUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioClipUtilsTest {

    @Test
    fun generatesValidRiffWaveSampleClipWithinConstraints() {
        val clip = AudioClipUtils.generateSampleAlarmWav("Test Horn")
        assertEquals("Test Horn", clip.suggestedTitle)
        assertEquals("audio/wav", clip.mimeType)
        assertEquals(2, clip.durationSec)
        assertTrue(clip.bytes.size > 44)
        assertTrue(clip.bytes.size <= AudioClipUtils.MAX_FILE_SIZE_BYTES)
        assertEquals("RIFF", String(clip.bytes, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(clip.bytes, 8, 4, Charsets.US_ASCII))
    }

    @Test
    fun normalizesSupportedAudioMimeTypesAndRejectsUnsupportedOnes() {
        assertEquals("audio/mpeg", AudioClipUtils.normalizeMimeType("audio/mpeg", "song.mp3"))
        assertEquals("audio/mpeg", AudioClipUtils.normalizeMimeType("audio/mp3", "clip.mp3"))
        assertEquals("audio/wav", AudioClipUtils.normalizeMimeType("audio/x-wav", "horn.wav"))
        assertEquals("audio/ogg", AudioClipUtils.normalizeMimeType("application/ogg", "alert.ogg"))
        assertEquals("audio/wav", AudioClipUtils.normalizeMimeType(null, "fallback.WAV"))
        assertNull(AudioClipUtils.normalizeMimeType("video/mp4", "video.mp4"))
    }
}

package com.wakalrm.android.alarm

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.sin

data class PreparedAudioClip(
    val suggestedTitle: String,
    val mimeType: String,
    val durationSec: Int,
    val bytes: ByteArray
)

object AudioClipUtils {

    const val MAX_DURATION_SECONDS = 10
    const val MAX_FILE_SIZE_BYTES = 2 * 1024 * 1024 // 2 MiB
    const val SAMPLE_RATE_HZ = 16_000

    /**
     * Reads an audio document selected via Android's Storage Access Framework, validates
     * WakAlrm's MIME ({@code audio/mpeg}, {@code audio/wav}, {@code audio/ogg}), duration (<= 10s),
     * and file size (<= 2 MiB) constraints, and returns the ready-to-upload bytes.
     */
    suspend fun readFromUri(context: Context, uri: Uri): PreparedAudioClip = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val rawDisplayName = queryDisplayName(context, uri) ?: "Custom Clip"
        val rawMime = resolver.getType(uri)
        val mimeType = normalizeMimeType(rawMime, rawDisplayName)
            ?: throw IllegalArgumentException("Unsupported audio format. Please choose an MP3, WAV, or OGG clip.")

        val bytes = resolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            var total = 0
            while (true) {
                val read = input.read(chunk)
                if (read < 0) break
                total += read
                if (total > MAX_FILE_SIZE_BYTES) {
                    throw IllegalArgumentException("Audio clip exceeds the 2 MB limit.")
                }
                buffer.write(chunk, 0, read)
            }
            buffer.toByteArray()
        } ?: throw IllegalArgumentException("Could not read the selected audio file.")

        if (bytes.isEmpty()) {
            throw IllegalArgumentException("Selected audio file is empty.")
        }

        val durationMs = extractDurationMs(context, uri)
        val durationSec = if (durationMs != null && durationMs > 0) {
            ceil(durationMs / 1000.0).toInt().coerceAtLeast(1)
        } else if (mimeType == "audio/wav") {
            estimateWavDurationSeconds(bytes)
        } else {
            throw IllegalArgumentException("Could not determine audio clip duration.")
        }

        if (durationSec > MAX_DURATION_SECONDS) {
            throw IllegalArgumentException("Audio clip is ${durationSec}s long (maximum allowed is ${MAX_DURATION_SECONDS}s).")
        }

        val title = rawDisplayName
            .substringBeforeLast('.')
            .trim()
            .ifEmpty { "Custom Clip" }
            .take(80)

        PreparedAudioClip(
            suggestedTitle = title,
            mimeType = mimeType,
            durationSec = durationSec,
            bytes = bytes
        )
    }

    /**
     * Synthesizes a valid, loud 16-bit mono PCM WAV clip in memory so users and testers can
     * immediately verify the full MinIO presigned PUT + WebSocket playback flow without needing
     * local audio files on the device.
     */
    fun generateSampleAlarmWav(presetName: String = "Airhorn Blast"): PreparedAudioClip {
        val durationSec = 2
        val totalSamples = SAMPLE_RATE_HZ * durationSec
        val pcm = ByteArray(totalSamples * 2)
        val buf = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE_HZ
            // Three punchy horn bursts (0..0.45s, 0.55..1.0s, 1.1..1.95s)
            val active = (t < 0.45) || (t in 0.55..1.0) || (t in 1.1..1.95)
            val sample = if (active) {
                val base = sin(2.0 * PI * 440.0 * t) * 0.45 +
                    sin(2.0 * PI * 554.37 * t) * 0.30 +
                    sin(2.0 * PI * 880.0 * t) * 0.20
                (base * 28_000.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            } else {
                0.toShort()
            }
            buf.putShort(sample)
        }

        val wavBytes = wrapPcmAsWav(pcm, SAMPLE_RATE_HZ, channels = 1, bitsPerSample = 16)
        return PreparedAudioClip(
            suggestedTitle = presetName,
            mimeType = "audio/wav",
            durationSec = durationSec,
            bytes = wavBytes
        )
    }

    fun normalizeMimeType(rawMime: String?, displayName: String?): String? {
        val mime = rawMime?.trim()?.lowercase()
        when (mime) {
            "audio/mpeg", "audio/mp3" -> return "audio/mpeg"
            "audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave" -> return "audio/wav"
            "audio/ogg", "application/ogg", "audio/opus" -> return "audio/ogg"
        }
        val lowerName = displayName?.lowercase().orEmpty()
        return when {
            lowerName.endsWith(".mp3") -> "audio/mpeg"
            lowerName.endsWith(".wav") -> "audio/wav"
            lowerName.endsWith(".ogg") || lowerName.endsWith(".oga") -> "audio/ogg"
            else -> null
        }
    }

    fun wrapPcmAsWav(
        pcmBytes: ByteArray,
        sampleRate: Int = SAMPLE_RATE_HZ,
        channels: Int = 1,
        bitsPerSample: Int = 16
    ): ByteArray {
        val byteRate = sampleRate * channels * (bitsPerSample / 8)
        val blockAlign = channels * (bitsPerSample / 8)
        val dataSize = pcmBytes.size
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)

        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + dataSize)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16) // PCM chunk size
        header.putShort(1) // AudioFormat = 1 (PCM)
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate)
        header.putShort(blockAlign.toShort())
        header.putShort(bitsPerSample.toShort())
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataSize)

        return ByteArray(44 + dataSize).apply {
            System.arraycopy(header.array(), 0, this, 0, 44)
            System.arraycopy(pcmBytes, 0, this, 44, dataSize)
        }
    }

    private fun estimateWavDurationSeconds(bytes: ByteArray): Int {
        if (bytes.size < 44) return 1
        val bb = ByteBuffer.wrap(bytes, 0, 44).order(ByteOrder.LITTLE_ENDIAN)
        val byteRate = bb.getInt(28)
        if (byteRate <= 0) return 1
        val dataBytes = (bytes.size - 44).coerceAtLeast(1)
        return ceil(dataBytes.toDouble() / byteRate.toDouble()).toInt().coerceAtLeast(1)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? =
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()

    private fun extractDurationMs(context: Context, uri: Uri): Long? =
        runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            } finally {
                retriever.release()
            }
        }.getOrNull()
}

/**
 * Lightweight 16 kHz mono 16-bit PCM WAV microphone recorder capped at 10 seconds.
 */
class WavMicRecorder {

    @Volatile
    private var recording = false

    private var recorderThread: Thread? = null
    private val pcmOutput = ByteArrayOutputStream()

    @SuppressLint("MissingPermission")
    fun start(
        maxDurationSec: Int = AudioClipUtils.MAX_DURATION_SECONDS,
        onElapsedSeconds: (Int) -> Unit,
        onAutoStopped: (PreparedAudioClip) -> Unit,
        onError: (String) -> Unit
    ) {
        if (recording) return
        val minBuf = AudioRecord.getMinBufferSize(
            AudioClipUtils.SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            onError("Microphone recording is unavailable on this device")
            return
        }

        val audioRecord = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                AudioClipUtils.SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        }.getOrElse {
            onError(it.message ?: "Failed to initialize microphone")
            return
        }

        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            audioRecord.release()
            onError("Microphone failed to initialize")
            return
        }

        pcmOutput.reset()
        recording = true

        recorderThread = Thread {
            val buffer = ByteArray(minBuf)
            val maxBytes = AudioClipUtils.SAMPLE_RATE_HZ * 2 * maxDurationSec
            var lastReportedSec = 0
            try {
                audioRecord.startRecording()
                while (recording && pcmOutput.size() < maxBytes) {
                    val read = audioRecord.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        val remaining = maxBytes - pcmOutput.size()
                        val toWrite = minOf(read, remaining)
                        pcmOutput.write(buffer, 0, toWrite)
                        val elapsed = (pcmOutput.size() / (AudioClipUtils.SAMPLE_RATE_HZ * 2)).coerceAtLeast(1)
                        if (elapsed != lastReportedSec) {
                            lastReportedSec = elapsed
                            onElapsedSeconds(elapsed)
                        }
                    }
                }
            } catch (ex: Exception) {
                onError(ex.message ?: "Recording failed")
            } finally {
                val reachedCap = recording && pcmOutput.size() >= maxBytes
                recording = false
                runCatching { audioRecord.stop() }
                runCatching { audioRecord.release() }
                if (reachedCap) {
                    buildClip()?.let(onAutoStopped)
                }
            }
        }.apply { start() }
    }

    fun stopAndBuildClip(): PreparedAudioClip? {
        recording = false
        runCatching { recorderThread?.join(1500) }
        recorderThread = null
        return buildClip()
    }

    private fun buildClip(): PreparedAudioClip? {
        val pcm = pcmOutput.toByteArray()
        if (pcm.isEmpty()) return null
        val wav = AudioClipUtils.wrapPcmAsWav(pcm)
        val durationSec = ceil(pcm.size.toDouble() / (AudioClipUtils.SAMPLE_RATE_HZ * 2.0))
            .toInt()
            .coerceIn(1, AudioClipUtils.MAX_DURATION_SECONDS)
        return PreparedAudioClip(
            suggestedTitle = "Voice Nudge",
            mimeType = "audio/wav",
            durationSec = durationSec,
            bytes = wav
        )
    }
}

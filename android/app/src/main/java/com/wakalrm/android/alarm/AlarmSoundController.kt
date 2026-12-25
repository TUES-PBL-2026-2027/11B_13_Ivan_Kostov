package com.wakalrm.android.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log

/**
 * Controls looping alarm audio ({@link AudioAttributes#USAGE_ALARM}), friend custom audio
 * nudge playback ({@link AudioAttributes#USAGE_ALARM}), in-library clip previews
 * ({@link AudioAttributes#USAGE_MEDIA}), and vibration.
 *
 * When a custom audio nudge arrives while the default alarm ringtone is looping, the default
 * ringtone pauses so the friend's clip blasts clearly at alarm volume, then resumes once the
 * clip finishes (unless the user has entered {@code SOLVING} or {@code AWAKE}).
 */
class AlarmSoundController private constructor(private val appContext: Context) {

    @Volatile
    private var alarmPlayer: MediaPlayer? = null

    @Volatile
    private var nudgePlayer: MediaPlayer? = null

    @Volatile
    private var previewPlayer: MediaPlayer? = null

    @Volatile
    private var alarmRingingActive = false

    @Volatile
    private var lastPlayedNudgeId: String? = null

    @Synchronized
    fun startRinging() {
        alarmRingingActive = true
        if (nudgePlayer != null) {
            // Custom nudge clip is currently blasting; ringtone will resume when it finishes.
            return
        }
        startDefaultLoopingPlayerLocked()
        startVibration()
    }

    /**
     * Immediately streams and blasts a friend's custom audio nudge clip on the Android
     * {@link AudioAttributes#USAGE_ALARM} stream (bypassing silent/vibrate modes).
     * Deduplicates by {@code nudgeId} so shared observers never double-play the same clip.
     */
    @Synchronized
    fun playNudgeClip(nudgeId: String, playbackUrl: String, onFinished: (() -> Unit)? = null) {
        if (nudgeId == lastPlayedNudgeId) {
            return
        }
        lastPlayedNudgeId = nudgeId

        // Pause looping alarm ringtone while friend's custom nudge blasts
        pauseDefaultPlayerLocked()
        stopNudgePlayerLocked()
        stopPreviewLocked()

        triggerNudgeVibrationBurst()

        val player = MediaPlayer()
        nudgePlayer = player
        runCatching {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            player.setDataSource(playbackUrl)
            player.isLooping = false
            player.setOnPreparedListener { mp ->
                synchronized(this) {
                    if (nudgePlayer === mp) {
                        runCatching { mp.start() }
                    } else {
                        runCatching { mp.release() }
                    }
                }
            }
            player.setOnCompletionListener { mp ->
                finishNudgePlayback(mp, onFinished)
            }
            player.setOnErrorListener { mp, what, extra ->
                Log.w(TAG, "Nudge MediaPlayer error (what=$what, extra=$extra) for url=$playbackUrl")
                finishNudgePlayback(mp, onFinished)
                true
            }
            player.prepareAsync()
        }.onFailure { err ->
            Log.w(TAG, "Failed to prepare custom nudge clip: ${err.message}")
            finishNudgePlayback(player, onFinished)
        }
    }

    /**
     * Plays a user's own uploaded clip on the media stream for previewing inside the Sounds tab.
     */
    @Synchronized
    fun previewSound(playbackUrl: String, onFinished: (() -> Unit)? = null) {
        stopPreviewLocked()
        val player = MediaPlayer()
        previewPlayer = player
        runCatching {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            player.setDataSource(playbackUrl)
            player.isLooping = false
            player.setOnPreparedListener { mp ->
                synchronized(this) {
                    if (previewPlayer === mp) {
                        runCatching { mp.start() }
                    } else {
                        runCatching { mp.release() }
                    }
                }
            }
            player.setOnCompletionListener { mp ->
                synchronized(this) {
                    if (previewPlayer === mp) {
                        previewPlayer = null
                    }
                    runCatching { mp.release() }
                }
                onFinished?.invoke()
            }
            player.setOnErrorListener { mp, _, _ ->
                synchronized(this) {
                    if (previewPlayer === mp) {
                        previewPlayer = null
                    }
                    runCatching { mp.release() }
                }
                onFinished?.invoke()
                true
            }
            player.prepareAsync()
        }.onFailure {
            stopPreviewLocked()
            onFinished?.invoke()
        }
    }

    @Synchronized
    fun stopPreview() {
        stopPreviewLocked()
    }

    @Synchronized
    fun muteForSolving() {
        alarmRingingActive = false
        stopDefaultPlayerLocked()
        stopNudgePlayerLocked()
        stopVibration()
    }

    @Synchronized
    fun stopAll() {
        alarmRingingActive = false
        stopDefaultPlayerLocked()
        stopNudgePlayerLocked()
        stopPreviewLocked()
        stopVibration()
        AlarmNotifications.cancelAlarmNotification(appContext)
    }

    private fun finishNudgePlayback(mp: MediaPlayer, onFinished: (() -> Unit)?) {
        synchronized(this) {
            if (nudgePlayer === mp) {
                nudgePlayer = null
            }
            runCatching { mp.release() }

            if (alarmRingingActive) {
                resumeOrStartDefaultPlayerLocked()
                startVibration()
            }
        }
        onFinished?.invoke()
    }

    private fun startDefaultLoopingPlayerLocked() {
        val existing = alarmPlayer
        if (existing != null) {
            runCatching {
                if (!existing.isPlaying) {
                    existing.start()
                }
            }
            return
        }

        runCatching {
            val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

            if (alarmUri != null) {
                val player = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    setDataSource(appContext, alarmUri)
                    isLooping = true
                    prepare()
                    start()
                }
                alarmPlayer = player
            }
        }
    }

    private fun pauseDefaultPlayerLocked() {
        val player = alarmPlayer ?: return
        runCatching {
            if (player.isPlaying) {
                player.pause()
            }
        }
    }

    private fun resumeOrStartDefaultPlayerLocked() {
        val player = alarmPlayer
        if (player != null) {
            runCatching {
                if (!player.isPlaying) {
                    player.start()
                }
            }.onFailure {
                stopDefaultPlayerLocked()
                startDefaultLoopingPlayerLocked()
            }
        } else {
            startDefaultLoopingPlayerLocked()
        }
    }

    private fun stopDefaultPlayerLocked() {
        val player = alarmPlayer
        alarmPlayer = null
        if (player != null) {
            runCatching {
                if (player.isPlaying) {
                    player.stop()
                }
                player.release()
            }
        }
    }

    private fun stopNudgePlayerLocked() {
        val player = nudgePlayer
        nudgePlayer = null
        if (player != null) {
            runCatching {
                if (player.isPlaying) {
                    player.stop()
                }
                player.release()
            }
        }
    }

    private fun stopPreviewLocked() {
        val player = previewPlayer
        previewPlayer = null
        if (player != null) {
            runCatching {
                if (player.isPlaying) {
                    player.stop()
                }
                player.release()
            }
        }
    }

    private fun startVibration() {
        runCatching {
            val vibrator = getVibrator() ?: return
            val pattern = longArrayOf(0, 600, 400, 600, 400)
            vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
        }
    }

    private fun triggerNudgeVibrationBurst() {
        runCatching {
            val vibrator = getVibrator() ?: return
            val pattern = longArrayOf(0, 250, 120, 250, 120, 500)
            vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
        }
    }

    private fun stopVibration() {
        runCatching { getVibrator()?.cancel() }
    }

    @Suppress("DEPRECATION")
    private fun getVibrator(): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

    companion object {
        private const val TAG = "AlarmSoundController"

        @Volatile
        private var instance: AlarmSoundController? = null

        fun getInstance(context: Context): AlarmSoundController =
            instance ?: synchronized(this) {
                instance ?: AlarmSoundController(context.applicationContext).also { instance = it }
            }
    }
}

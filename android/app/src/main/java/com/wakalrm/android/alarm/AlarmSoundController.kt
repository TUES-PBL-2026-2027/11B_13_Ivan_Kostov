package com.wakalrm.android.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Controls looping alarm audio ({@link AudioAttributes#USAGE_ALARM}) and vibration.
 * Mutes immediately when the user enters {@code SOLVING} and resumes if the server
 * idle timeout reverts the alarm back to {@code OVERSLEEPING}.
 */
class AlarmSoundController private constructor(private val appContext: Context) {

    @Volatile
    private var mediaPlayer: MediaPlayer? = null

    @Volatile
    private var isPlaying = false

    @Synchronized
    fun startRinging() {
        if (isPlaying) return
        isPlaying = true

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
                mediaPlayer = player
            }
        }

        startVibration()
    }

    @Synchronized
    fun muteForSolving() {
        stopPlaybackInternal()
    }

    @Synchronized
    fun stopAll() {
        stopPlaybackInternal()
        AlarmNotifications.cancelAlarmNotification(appContext)
    }

    private fun stopPlaybackInternal() {
        isPlaying = false
        val player = mediaPlayer
        mediaPlayer = null
        if (player != null) {
            runCatching {
                if (player.isPlaying) {
                    player.stop()
                }
                player.release()
            }
        }
        stopVibration()
    }

    private fun startVibration() {
        runCatching {
            val vibrator = getVibrator() ?: return
            val pattern = longArrayOf(0, 600, 400, 600, 400)
            vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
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
        @Volatile
        private var instance: AlarmSoundController? = null

        fun getInstance(context: Context): AlarmSoundController =
            instance ?: synchronized(this) {
                instance ?: AlarmSoundController(context.applicationContext).also { instance = it }
            }
    }
}

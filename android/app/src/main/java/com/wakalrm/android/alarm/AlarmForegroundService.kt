package com.wakalrm.android.alarm

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.wakalrm.android.data.GroupEventMessage
import com.wakalrm.android.data.GroupEventType
import com.wakalrm.android.data.SessionStore
import com.wakalrm.android.data.WakAlrmRuntime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground service ({@code foregroundServiceType="mediaPlayback"}) that keeps the
 * {@link com.wakalrm.android.data.StompWebSocketClient} connection and {@link AlarmSoundController}
 * ({@code AudioAttributes.USAGE_ALARM}) alive during {@code RINGING}, {@code OVERSLEEPING},
 * and {@code CRITICAL_OVERSLEEP} — even if the screen is locked or the app is backgrounded —
 * so incoming custom audio nudges blast immediately on the target phone.
 */
class AlarmForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var sessionStore: SessionStore
    private lateinit var soundController: AlarmSoundController

    private var wakeLock: PowerManager.WakeLock? = null
    private var eventCollectorJob: Job? = null

    private var activeAlarmId: String? = null
    private var activeInstanceId: String? = null
    private var activeLabel: String = "Wake Up Alarm"

    override fun onCreate() {
        super.onCreate()
        sessionStore = SessionStore(applicationContext)
        soundController = AlarmSoundController.getInstance(applicationContext)
        subscribeToRealtimeEvents()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_ALARM -> {
                activeAlarmId = intent.getStringExtra(AlarmNotifications.EXTRA_ALARM_ID) ?: activeAlarmId
                activeInstanceId = intent.getStringExtra(AlarmNotifications.EXTRA_INSTANCE_ID) ?: activeInstanceId
                activeLabel = intent.getStringExtra(AlarmNotifications.EXTRA_ALARM_LABEL) ?: activeLabel
                val groupId = intent.getStringExtra(EXTRA_GROUP_ID) ?: sessionStore.selectedGroupId
                val subtitle = intent.getStringExtra(EXTRA_SUBTITLE)
                    ?: "Alarm ringing — tap to solve your wake-up puzzle!"

                startForegroundInternal(subtitle)
                acquireWakeLock()
                ensureWebSocketConnected(groupId)
                soundController.startRinging()
            }

            ACTION_MUTE_FOR_SOLVING -> {
                activeLabel = intent.getStringExtra(AlarmNotifications.EXTRA_ALARM_LABEL) ?: activeLabel
                soundController.muteForSolving()
                startForegroundInternal("Alarm muted — solving wake-up puzzle...")
            }

            ACTION_PLAY_NUDGE -> {
                val nudgeId = intent.getStringExtra(EXTRA_NUDGE_ID)
                val playbackUrl = intent.getStringExtra(EXTRA_PLAYBACK_URL)
                val sender = intent.getStringExtra(EXTRA_SENDER_USERNAME) ?: "A friend"
                val title = intent.getStringExtra(EXTRA_SOUND_TITLE) ?: "Custom Nudge"

                startForegroundInternal("Nudged by @$sender: $title")
                acquireWakeLock()
                if (!nudgeId.isNullOrBlank() && !playbackUrl.isNullOrBlank()) {
                    soundController.playNudgeClip(nudgeId, playbackUrl)
                }
            }

            ACTION_STOP_ALARM -> {
                soundController.stopAll()
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            else -> {
                startForegroundInternal("Alarm active — listening for group updates")
                ensureWebSocketConnected(sessionStore.selectedGroupId)
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        eventCollectorJob?.cancel()
        serviceScope.cancel()
        releaseWakeLock()
        super.onDestroy()
    }

    private fun startForegroundInternal(subtitle: String) {
        val notification = AlarmNotifications.buildForegroundAlarmNotification(
            context = this,
            alarmId = activeAlarmId,
            instanceId = activeInstanceId,
            label = activeLabel,
            subtitle = subtitle
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                AlarmNotifications.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(AlarmNotifications.NOTIFICATION_ID, notification)
        }
    }

    private fun ensureWebSocketConnected(groupId: String?) {
        val token = sessionStore.accessToken ?: return
        val serverUrl = sessionStore.serverUrl
        val targetGroupId = groupId ?: sessionStore.selectedGroupId ?: return
        WakAlrmRuntime.stompClient.connect(serverUrl, token, targetGroupId)
    }

    private fun subscribeToRealtimeEvents() {
        eventCollectorJob?.cancel()
        eventCollectorJob = serviceScope.launch {
            WakAlrmRuntime.stompClient.events.collect { event ->
                handleRealtimeEvent(event)
            }
        }
    }

    private fun handleRealtimeEvent(event: GroupEventMessage) {
        val currentUserId = sessionStore.userId ?: return
        if (event.userId != currentUserId) return

        when (event.eventType) {
            GroupEventType.AUDIO_NUDGE_SENT -> {
                val nudge = event.nudge ?: return
                activeAlarmId = event.alarmId
                activeInstanceId = event.alarmInstanceId
                AlarmNotifications.updateNotificationText(
                    context = this,
                    alarmId = activeAlarmId,
                    instanceId = activeInstanceId,
                    label = activeLabel,
                    subtitle = "Nudged by @${nudge.senderUsername}: ${nudge.soundTitle}"
                )
                soundController.playNudgeClip(nudge.nudgeId, nudge.playbackUrl)
            }

            GroupEventType.ALARM_TRIGGERED,
            GroupEventType.USER_OVERSLEPT,
            GroupEventType.USER_CRITICAL_OVERSLEEP,
            GroupEventType.CHALLENGE_TIMED_OUT -> {
                activeAlarmId = event.alarmId
                activeInstanceId = event.alarmInstanceId
                val subtitle = when (event.eventType) {
                    GroupEventType.USER_OVERSLEPT -> "OVERSLEEPING — friends can now audio-nudge you!"
                    GroupEventType.USER_CRITICAL_OVERSLEEP -> "CRITICAL OVERSLEEP — wake up now!"
                    GroupEventType.CHALLENGE_TIMED_OUT -> "Idle timeout reached — alarm ringing again!"
                    else -> "Alarm ringing — tap to solve your wake-up puzzle!"
                }
                AlarmNotifications.updateNotificationText(
                    context = this,
                    alarmId = activeAlarmId,
                    instanceId = activeInstanceId,
                    label = activeLabel,
                    subtitle = subtitle
                )
                soundController.startRinging()
            }

            GroupEventType.SOLVING_STARTED -> {
                soundController.muteForSolving()
                AlarmNotifications.updateNotificationText(
                    context = this,
                    alarmId = activeAlarmId,
                    instanceId = activeInstanceId,
                    label = activeLabel,
                    subtitle = "Alarm muted — solving wake-up puzzle..."
                )
            }

            GroupEventType.USER_WOKE_UP -> {
                soundController.stopAll()
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }

            GroupEventType.EMERGENCY_CALL_ESCALATED -> {
                val caller = event.callEscalation?.callerUsername ?: "A friend"
                AlarmNotifications.updateNotificationText(
                    context = this,
                    alarmId = activeAlarmId,
                    instanceId = activeInstanceId,
                    label = activeLabel,
                    subtitle = "Emergency call initiated by @$caller!"
                )
            }
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WakAlrm:AlarmForegroundService")
                .apply {
                    setReferenceCounted(false)
                    acquire(30 * 60 * 1000L) // 30-minute safety cap
                }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null
    }

    companion object {
        const val ACTION_START_ALARM = "com.wakalrm.android.action.START_ALARM"
        const val ACTION_MUTE_FOR_SOLVING = "com.wakalrm.android.action.MUTE_FOR_SOLVING"
        const val ACTION_PLAY_NUDGE = "com.wakalrm.android.action.PLAY_NUDGE"
        const val ACTION_STOP_ALARM = "com.wakalrm.android.action.STOP_ALARM"

        const val EXTRA_GROUP_ID = "extra_group_id"
        const val EXTRA_SUBTITLE = "extra_subtitle"
        const val EXTRA_NUDGE_ID = "extra_nudge_id"
        const val EXTRA_PLAYBACK_URL = "extra_playback_url"
        const val EXTRA_SENDER_USERNAME = "extra_sender_username"
        const val EXTRA_SOUND_TITLE = "extra_sound_title"

        fun startForAlarm(
            context: Context,
            alarmId: String,
            instanceId: String?,
            label: String,
            groupId: String? = null,
            subtitle: String? = null
        ) {
            val intent = Intent(context, AlarmForegroundService::class.java).apply {
                action = ACTION_START_ALARM
                putExtra(AlarmNotifications.EXTRA_ALARM_ID, alarmId)
                if (instanceId != null) {
                    putExtra(AlarmNotifications.EXTRA_INSTANCE_ID, instanceId)
                }
                putExtra(AlarmNotifications.EXTRA_ALARM_LABEL, label)
                if (groupId != null) {
                    putExtra(EXTRA_GROUP_ID, groupId)
                }
                if (subtitle != null) {
                    putExtra(EXTRA_SUBTITLE, subtitle)
                }
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun muteForSolving(context: Context, label: String = "Wake Up Alarm") {
            val intent = Intent(context, AlarmForegroundService::class.java).apply {
                action = ACTION_MUTE_FOR_SOLVING
                putExtra(AlarmNotifications.EXTRA_ALARM_LABEL, label)
            }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, AlarmForegroundService::class.java).apply {
                action = ACTION_STOP_ALARM
            }
            runCatching { context.startService(intent) }
        }
    }
}

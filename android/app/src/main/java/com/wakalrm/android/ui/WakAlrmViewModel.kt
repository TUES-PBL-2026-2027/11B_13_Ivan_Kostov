package com.wakalrm.android.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wakalrm.android.alarm.AlarmForegroundService
import com.wakalrm.android.alarm.AlarmSoundController
import com.wakalrm.android.alarm.AudioClipUtils
import com.wakalrm.android.alarm.LocalAlarmScheduler
import com.wakalrm.android.alarm.PreparedAudioClip
import com.wakalrm.android.data.AlarmResponse
import com.wakalrm.android.data.AlarmStatus
import com.wakalrm.android.data.ChallengeType
import com.wakalrm.android.data.CreateAlarmRequest
import com.wakalrm.android.data.CreateSoundRequest
import com.wakalrm.android.data.DemoTimersRequest
import com.wakalrm.android.data.DemoTimersResponse
import com.wakalrm.android.data.GroupBoardEntry
import com.wakalrm.android.data.GroupBoardResponse
import com.wakalrm.android.data.GroupEventMessage
import com.wakalrm.android.data.GroupEventType
import com.wakalrm.android.data.GroupSummary
import com.wakalrm.android.data.LoginRequest
import com.wakalrm.android.data.ParsedChallengePayload
import com.wakalrm.android.data.RegisterRequest
import com.wakalrm.android.data.SessionStore
import com.wakalrm.android.data.SocketConnectionState
import com.wakalrm.android.data.SoundResponse
import com.wakalrm.android.data.SubmitAnswerRequest
import com.wakalrm.android.data.UpdateAlarmRequest
import com.wakalrm.android.data.UpdateProfileRequest
import com.wakalrm.android.data.UserProfile
import com.wakalrm.android.data.WakAlrmRuntime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MainTab {
    BOARD,
    ALARMS,
    SOUNDS,
    PROFILE
}

data class ActiveAlarmUiState(
    val instanceId: String,
    val alarmId: String,
    val label: String,
    val status: AlarmStatus,
    val attemptId: String? = null,
    val challengeType: ChallengeType? = null,
    val payload: ParsedChallengePayload? = null,
    val idleTimeoutSeconds: Long = 120,
    val lastActivityEpochMs: Long = System.currentTimeMillis(),
    val wokenUpAt: String? = null,
    val soundMuted: Boolean = false,
    val feedbackMessage: String? = null,
    val timedOutNotice: String? = null,
    val incomingNudgeBanner: String? = null
)

data class AppUiState(
    val serverUrl: String = SessionStore.DEFAULT_EMULATOR_URL,
    val isAuthenticated: Boolean = false,
    val userId: String? = null,
    val username: String? = null,
    val email: String? = null,
    val phoneNumber: String? = null,
    val allowEmergencyCalls: Boolean = false,
    val currentTab: MainTab = MainTab.BOARD,
    val isLoading: Boolean = false,
    val isUploadingSound: Boolean = false,
    val isSavingProfile: Boolean = false,
    val playingPreviewSoundId: String? = null,
    val pendingDialUri: String? = null,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val recentNudgeBanner: String? = null,
    val groups: List<GroupSummary> = emptyList(),
    val selectedGroupId: String? = null,
    val groupBoard: GroupBoardResponse? = null,
    val alarms: List<AlarmResponse> = emptyList(),
    val sounds: List<SoundResponse> = emptyList(),
    val demoTimers: DemoTimersResponse? = null,
    val socketState: SocketConnectionState = SocketConnectionState.DISCONNECTED,
    val activeAlarm: ActiveAlarmUiState? = null,
    val showRingingScreen: Boolean = false
)

class WakAlrmViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val sessionStore = SessionStore(appContext)
    private val apiClient = WakAlrmRuntime.apiClient
    private val stompClient = WakAlrmRuntime.stompClient
    private val alarmScheduler = LocalAlarmScheduler(appContext)
    private val soundController = AlarmSoundController.getInstance(appContext)

    private val _uiState = MutableStateFlow(
        AppUiState(
            serverUrl = sessionStore.serverUrl,
            isAuthenticated = sessionStore.hasSession(),
            userId = sessionStore.userId,
            username = sessionStore.username,
            email = sessionStore.email,
            phoneNumber = sessionStore.phoneNumber,
            allowEmergencyCalls = sessionStore.allowEmergencyCalls,
            selectedGroupId = sessionStore.selectedGroupId
        )
    )
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    @Volatile
    private var lastHeartbeatSentMs: Long = 0L

    init {
        viewModelScope.launch {
            stompClient.connectionState.collect { connState ->
                _uiState.update { it.copy(socketState = connState) }
            }
        }
        viewModelScope.launch {
            stompClient.events.collect { event ->
                handleRealtimeEvent(event)
            }
        }

        if (sessionStore.hasSession()) {
            refreshAll()
        }
    }

    fun updateServerUrl(newUrl: String) {
        _uiState.update { it.copy(serverUrl = newUrl) }
    }

    fun selectTab(tab: MainTab) {
        _uiState.update { it.copy(currentTab = tab, errorMessage = null) }
        if (tab == MainTab.SOUNDS) {
            refreshSounds()
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    fun login(serverUrl: String, email: String, password: String) {
        val normalized = SessionStore.normalizeServerUrl(serverUrl)
        sessionStore.serverUrl = normalized
        _uiState.update { it.copy(serverUrl = normalized, isLoading = true, errorMessage = null) }

        viewModelScope.launch {
            runCatching {
                apiClient.login(normalized, LoginRequest(email.trim(), password))
            }.onSuccess { auth ->
                sessionStore.saveAuth(auth)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isAuthenticated = true,
                        userId = auth.user.id,
                        username = auth.user.username,
                        email = auth.user.email,
                        phoneNumber = auth.user.phoneNumber,
                        allowEmergencyCalls = auth.user.allowEmergencyCalls,
                        errorMessage = null
                    )
                }
                refreshAll()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = err.message ?: "Login failed")
                }
            }
        }
    }

    fun register(
        serverUrl: String,
        email: String,
        username: String,
        password: String,
        phoneNumber: String?,
        allowEmergencyCalls: Boolean
    ) {
        val normalized = SessionStore.normalizeServerUrl(serverUrl)
        sessionStore.serverUrl = normalized
        _uiState.update { it.copy(serverUrl = normalized, isLoading = true, errorMessage = null) }

        viewModelScope.launch {
            val cleanedPhone = phoneNumber?.trim()?.takeIf { it.isNotEmpty() }
            runCatching {
                apiClient.register(
                    normalized,
                    RegisterRequest(
                        email = email.trim(),
                        username = username.trim(),
                        password = password,
                        phoneNumber = cleanedPhone,
                        allowEmergencyCalls = allowEmergencyCalls
                    )
                )
            }.onSuccess { auth ->
                sessionStore.saveAuth(auth)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isAuthenticated = true,
                        userId = auth.user.id,
                        username = auth.user.username,
                        email = auth.user.email,
                        phoneNumber = auth.user.phoneNumber,
                        allowEmergencyCalls = auth.user.allowEmergencyCalls,
                        errorMessage = null
                    )
                }
                refreshAll()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = err.message ?: "Registration failed")
                }
            }
        }
    }

    fun logout() {
        AlarmForegroundService.stop(appContext)
        soundController.stopAll()
        stompClient.disconnect()
        sessionStore.clearAuth()
        _uiState.update {
            AppUiState(serverUrl = sessionStore.serverUrl)
        }
    }

    fun refreshAll() {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching {
                val groups = apiClient.listGroups(baseUrl, token)
                val alarms = apiClient.listAlarms(baseUrl, token)
                val sounds = runCatching { apiClient.listSounds(baseUrl, token) }.getOrDefault(emptyList())
                val timers = runCatching { apiClient.getDemoTimers(baseUrl, token) }.getOrNull()
                val profile = runCatching { apiClient.getMe(baseUrl, token) }.getOrNull()

                val currentSelected = _uiState.value.selectedGroupId ?: sessionStore.selectedGroupId
                val selectedGroupId = when {
                    currentSelected != null && groups.any { it.id == currentSelected } -> currentSelected
                    else -> groups.firstOrNull()?.id
                }
                val board = if (selectedGroupId != null) {
                    apiClient.getGroupBoard(baseUrl, token, selectedGroupId)
                } else {
                    null
                }

                alarms.forEach { alarmScheduler.scheduleAlarm(it) }

                RefreshBundle(groups, selectedGroupId, board, alarms, sounds, timers, profile)
            }.onSuccess { bundle ->
                sessionStore.selectedGroupId = bundle.selectedGroupId
                bundle.profile?.let { sessionStore.saveProfile(it) }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        groups = bundle.groups,
                        selectedGroupId = bundle.selectedGroupId,
                        groupBoard = bundle.board,
                        alarms = bundle.alarms,
                        sounds = bundle.sounds,
                        demoTimers = bundle.timers,
                        phoneNumber = bundle.profile?.phoneNumber ?: it.phoneNumber,
                        allowEmergencyCalls = bundle.profile?.allowEmergencyCalls ?: it.allowEmergencyCalls
                    )
                }

                if (bundle.selectedGroupId != null) {
                    stompClient.connect(baseUrl, token, bundle.selectedGroupId)
                } else {
                    stompClient.disconnect()
                }

                syncActiveAlarmFromBoard(bundle.board, bundle.alarms)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = err.message ?: "Failed to load data")
                }
            }
        }
    }

    fun refreshSounds() {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl
        viewModelScope.launch {
            runCatching {
                apiClient.listSounds(baseUrl, token)
            }.onSuccess { sounds ->
                _uiState.update { it.copy(sounds = sounds) }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.message ?: "Failed to load custom sounds") }
            }
        }
    }

    fun selectGroup(groupId: String) {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl
        sessionStore.selectedGroupId = groupId
        _uiState.update { it.copy(selectedGroupId = groupId, errorMessage = null) }
        stompClient.connect(baseUrl, token, groupId)

        viewModelScope.launch {
            runCatching {
                apiClient.getGroupBoard(baseUrl, token, groupId)
            }.onSuccess { board ->
                _uiState.update { it.copy(groupBoard = board) }
                syncActiveAlarmFromBoard(board, _uiState.value.alarms)
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.message ?: "Failed to load board") }
            }
        }
    }

    fun createGroup(name: String) {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching {
                apiClient.createGroup(baseUrl, token, name.trim())
            }.onSuccess { created ->
                sessionStore.selectedGroupId = created.id
                _uiState.update {
                    it.copy(
                        selectedGroupId = created.id,
                        infoMessage = "Created group '${created.name}' (code: ${created.inviteCode})"
                    )
                }
                refreshAll()
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "Could not create group") }
            }
        }
    }

    fun joinGroup(inviteCode: String) {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching {
                apiClient.joinGroup(baseUrl, token, inviteCode.trim().uppercase())
            }.onSuccess { joined ->
                sessionStore.selectedGroupId = joined.id
                _uiState.update {
                    it.copy(
                        selectedGroupId = joined.id,
                        infoMessage = "Joined group '${joined.name}'"
                    )
                }
                refreshAll()
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "Could not join group") }
            }
        }
    }

    fun createAlarm(
        groupId: String,
        label: String,
        targetTime: String,
        timezone: String,
        isRecurring: Boolean,
        oneTimeDate: String?,
        daysOfWeek: List<Int>
    ) {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching {
                apiClient.createAlarm(
                    baseUrl,
                    token,
                    CreateAlarmRequest(
                        groupId = groupId,
                        label = label.trim().takeIf { it.isNotEmpty() },
                        targetTime = targetTime,
                        timezone = timezone,
                        isRecurring = isRecurring,
                        oneTimeDate = if (isRecurring) null else oneTimeDate,
                        daysOfWeek = if (isRecurring) daysOfWeek.sorted() else emptyList(),
                        enabled = true
                    )
                )
            }.onSuccess { created ->
                val scheduledLocally = alarmScheduler.scheduleAlarm(created)
                val note = if (scheduledLocally) {
                    "Alarm saved & scheduled locally"
                } else {
                    "Alarm saved on server"
                }
                _uiState.update { it.copy(infoMessage = note) }
                refreshAll()
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "Could not create alarm") }
            }
        }
    }

    fun toggleAlarmEnabled(alarm: AlarmResponse, enabled: Boolean) {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl
        viewModelScope.launch {
            runCatching {
                apiClient.updateAlarm(baseUrl, token, alarm.id, UpdateAlarmRequest(enabled = enabled))
            }.onSuccess { updated ->
                if (updated.enabled) {
                    alarmScheduler.scheduleAlarm(updated)
                } else {
                    alarmScheduler.cancelAlarm(updated.id)
                }
                refreshAll()
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.message ?: "Could not update alarm") }
            }
        }
    }

    fun deleteAlarm(alarmId: String) {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl
        viewModelScope.launch {
            runCatching {
                apiClient.deleteAlarm(baseUrl, token, alarmId)
            }.onSuccess {
                alarmScheduler.cancelAlarm(alarmId)
                _uiState.update { it.copy(infoMessage = "Alarm deleted") }
                refreshAll()
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.message ?: "Could not delete alarm") }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Custom Audio Sounds & Audio Nudges (Milestone 6)
    // -------------------------------------------------------------------------

    suspend fun prepareAudioClipFromUri(uri: Uri): Result<PreparedAudioClip> =
        runCatching { AudioClipUtils.readFromUri(appContext, uri) }

    fun uploadAudioClip(title: String, clip: PreparedAudioClip) {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl
        val finalTitle = title.trim().ifEmpty { clip.suggestedTitle }.take(80)

        viewModelScope.launch {
            _uiState.update { it.copy(isUploadingSound = true, errorMessage = null) }
            runCatching {
                val created = apiClient.createSound(
                    baseUrl = baseUrl,
                    token = token,
                    request = CreateSoundRequest(
                        title = finalTitle,
                        mimeType = clip.mimeType,
                        durationSec = clip.durationSec,
                        fileSizeBytes = clip.bytes.size
                    )
                )
                apiClient.uploadAudioToPresignedUrl(
                    uploadUrl = created.uploadUrl,
                    contentType = created.requiredContentType,
                    audioBytes = clip.bytes
                )
                apiClient.listSounds(baseUrl, token)
            }.onSuccess { updatedSounds ->
                _uiState.update {
                    it.copy(
                        isUploadingSound = false,
                        sounds = updatedSounds,
                        infoMessage = "Uploaded '$finalTitle' (${clip.durationSec}s) to MinIO!"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isUploadingSound = false,
                        errorMessage = err.message ?: "Audio upload failed"
                    )
                }
            }
        }
    }

    fun uploadBuiltInSampleClip(presetName: String = "Airhorn Blast") {
        val sample = AudioClipUtils.generateSampleAlarmWav(presetName)
        uploadAudioClip(presetName, sample)
    }

    fun deleteSound(sound: SoundResponse) {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl
        if (_uiState.value.playingPreviewSoundId == sound.id) {
            soundController.stopPreview()
            _uiState.update { it.copy(playingPreviewSoundId = null) }
        }
        viewModelScope.launch {
            runCatching {
                apiClient.deleteSound(baseUrl, token, sound.id)
                apiClient.listSounds(baseUrl, token)
            }.onSuccess { updatedSounds ->
                _uiState.update {
                    it.copy(
                        sounds = updatedSounds,
                        infoMessage = "Deleted '${sound.title}'"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.message ?: "Failed to delete sound") }
            }
        }
    }

    fun togglePreviewSound(sound: SoundResponse) {
        if (_uiState.value.playingPreviewSoundId == sound.id) {
            soundController.stopPreview()
            _uiState.update { it.copy(playingPreviewSoundId = null) }
            return
        }
        _uiState.update { it.copy(playingPreviewSoundId = sound.id) }
        soundController.previewSound(sound.playbackUrl) {
            _uiState.update { state ->
                if (state.playingPreviewSoundId == sound.id) {
                    state.copy(playingPreviewSoundId = null)
                } else {
                    state
                }
            }
        }
    }

    fun sendAudioNudge(target: GroupBoardEntry, sound: SoundResponse) {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl
        val instanceId = target.alarmInstanceId ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null) }
            runCatching {
                apiClient.sendAudioNudge(baseUrl, token, instanceId, sound.id)
            }.onSuccess { res ->
                _uiState.update {
                    it.copy(
                        infoMessage = "Blasted '${res.soundTitle}' to @${res.targetUsername}! (${res.cooldownSeconds}s cooldown)",
                        recentNudgeBanner = "You nudged @${res.targetUsername} with '${res.soundTitle}'"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = err.message ?: "Could not send audio nudge")
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Profile Privacy Settings & Emergency Call Escalation (Milestone 7)
    // -------------------------------------------------------------------------

    fun updateProfilePrivacy(phoneNumber: String?, allowEmergencyCalls: Boolean) {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl
        val cleanedPhone = phoneNumber?.trim()?.ifEmpty { null }

        viewModelScope.launch {
            _uiState.update { it.copy(isSavingProfile = true, errorMessage = null) }
            runCatching {
                apiClient.updateProfile(
                    baseUrl = baseUrl,
                    token = token,
                    request = UpdateProfileRequest(
                        phoneNumber = cleanedPhone ?: "",
                        allowEmergencyCalls = allowEmergencyCalls
                    )
                )
            }.onSuccess { updated ->
                sessionStore.saveProfile(updated)
                _uiState.update {
                    it.copy(
                        isSavingProfile = false,
                        phoneNumber = updated.phoneNumber,
                        allowEmergencyCalls = updated.allowEmergencyCalls,
                        infoMessage = if (updated.allowEmergencyCalls) {
                            "Emergency calls enabled (${updated.phoneNumber})"
                        } else {
                            "Emergency calls disabled (privacy protected)"
                        }
                    )
                }
                // Refresh board so allowEmergencyCalls flag reflects immediately
                val groupId = _uiState.value.selectedGroupId
                if (groupId != null) {
                    runCatching { apiClient.getGroupBoard(baseUrl, token, groupId) }
                        .onSuccess { board -> _uiState.update { it.copy(groupBoard = board) } }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSavingProfile = false,
                        errorMessage = err.message ?: "Failed to update privacy settings"
                    )
                }
            }
        }
    }

    fun requestEmergencyCall(target: GroupBoardEntry) {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl
        val instanceId = target.alarmInstanceId ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null) }
            runCatching {
                apiClient.requestCallEscalation(baseUrl, token, instanceId)
            }.onSuccess { res ->
                _uiState.update {
                    it.copy(
                        pendingDialUri = res.dialUri,
                        infoMessage = "Opening dialer for @${res.targetUsername} (CALL logged)",
                        recentNudgeBanner = "You initiated an emergency call to @${res.targetUsername}"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = err.message ?: "Emergency call request denied")
                }
            }
        }
    }

    fun consumePendingDialUri() {
        _uiState.update { it.copy(pendingDialUri = null) }
    }

    // -------------------------------------------------------------------------
    // Demo / Time-Warp & Puzzle Lifecycle
    // -------------------------------------------------------------------------

    fun setDemoModeTimers(enableDemo: Boolean) {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl
        viewModelScope.launch {
            runCatching {
                val req = if (enableDemo) {
                    DemoTimersRequest(
                        gracePeriodSeconds = 5,
                        idleTimeoutSeconds = 10,
                        criticalOversleepSeconds = 20
                    )
                } else {
                    DemoTimersRequest(resetToDefaults = true)
                }
                apiClient.updateDemoTimers(baseUrl, token, req)
            }.onSuccess { updated ->
                _uiState.update {
                    it.copy(
                        demoTimers = updated,
                        infoMessage = if (updated.demoMode) {
                            "Demo timers ON (${updated.gracePeriodSeconds}s / ${updated.idleTimeoutSeconds}s / ${updated.criticalOversleepSeconds}s)"
                        } else {
                            "Timers reset to defaults (60s / 120s / 300s)"
                        }
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.message ?: "Could not update demo timers") }
            }
        }
    }

    fun triggerDemoAlarmNow(alarm: AlarmResponse) {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null) }
            runCatching {
                if (_uiState.value.selectedGroupId != alarm.groupId) {
                    selectGroup(alarm.groupId)
                }
                apiClient.triggerDemoNow(baseUrl, token, alarm.id, immediate = false)
            }.onSuccess { triggered ->
                _uiState.update {
                    it.copy(
                        infoMessage = "Demo alarm triggered! Waiting for scheduler tick (~1s)...",
                        activeAlarm = ActiveAlarmUiState(
                            instanceId = triggered.alarmInstanceId,
                            alarmId = triggered.alarmId,
                            label = alarm.label ?: "Demo Alarm",
                            status = triggered.status,
                            idleTimeoutSeconds = it.demoTimers?.idleTimeoutSeconds ?: 10
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.message ?: "Demo trigger failed") }
            }
        }
    }

    fun openActiveAlarmFromIntent(alarmId: String, instanceId: String?, label: String) {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl
        if (instanceId == null) {
            refreshAll()
            return
        }
        viewModelScope.launch {
            runCatching {
                apiClient.getInstanceDetail(baseUrl, token, instanceId)
            }.onSuccess { detail ->
                val parsedPayload = detail.activeChallenge?.let {
                    ParsedChallengePayload.parse(it.challengeType, it.payload, apiClient.json)
                }
                val isRinging = detail.status.isRingingOrOversleeping()
                if (isRinging) {
                    AlarmForegroundService.startForAlarm(
                        context = appContext,
                        alarmId = detail.alarmId,
                        instanceId = detail.id,
                        label = label,
                        groupId = detail.groupId
                    )
                } else {
                    AlarmForegroundService.muteForSolving(appContext, label)
                }
                _uiState.update {
                    it.copy(
                        activeAlarm = ActiveAlarmUiState(
                            instanceId = detail.id,
                            alarmId = detail.alarmId,
                            label = label,
                            status = detail.status,
                            attemptId = detail.activeChallenge?.attemptId,
                            challengeType = detail.activeChallenge?.challengeType,
                            payload = parsedPayload,
                            idleTimeoutSeconds = it.demoTimers?.idleTimeoutSeconds ?: 120,
                            lastActivityEpochMs = System.currentTimeMillis(),
                            wokenUpAt = detail.wokenUpAt,
                            soundMuted = !isRinging
                        ),
                        showRingingScreen = true
                    )
                }
            }.onFailure {
                _uiState.update {
                    it.copy(
                        activeAlarm = ActiveAlarmUiState(
                            instanceId = instanceId,
                            alarmId = alarmId,
                            label = label,
                            status = AlarmStatus.RINGING
                        ),
                        showRingingScreen = true
                    )
                }
            }
        }
    }

    fun openRingingScreen() {
        val active = _uiState.value.activeAlarm ?: return
        _uiState.update { it.copy(showRingingScreen = true) }
        if (active.status == AlarmStatus.SOLVING && active.payload == null) {
            fetchActiveInstanceDetail(active.instanceId, active.label)
        }
    }

    fun closeRingingScreen() {
        val active = _uiState.value.activeAlarm
        if (active?.status == AlarmStatus.AWAKE) {
            AlarmForegroundService.stop(appContext)
            soundController.stopAll()
            _uiState.update { it.copy(showRingingScreen = false, activeAlarm = null) }
            refreshAll()
        } else {
            _uiState.update { it.copy(showRingingScreen = false) }
        }
    }

    fun startSolving(preferredType: ChallengeType? = null) {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl
        val current = _uiState.value.activeAlarm ?: return

        // Mute alarm & any active audio nudge immediately for responsive UX
        soundController.muteForSolving()
        AlarmForegroundService.muteForSolving(appContext, current.label)

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching {
                apiClient.startSolving(baseUrl, token, current.instanceId, preferredType)
            }.onSuccess { res ->
                val parsed = ParsedChallengePayload.parse(res.challengeType, res.payload, apiClient.json)
                lastHeartbeatSentMs = System.currentTimeMillis()
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        activeAlarm = current.copy(
                            status = res.status,
                            attemptId = res.attemptId,
                            challengeType = res.challengeType,
                            payload = parsed,
                            idleTimeoutSeconds = res.idleTimeoutSeconds,
                            lastActivityEpochMs = System.currentTimeMillis(),
                            soundMuted = true,
                            feedbackMessage = null,
                            timedOutNotice = null
                        ),
                        showRingingScreen = true
                    )
                }
            }.onFailure { err ->
                if (current.status.isRingingOrOversleeping()) {
                    soundController.startRinging()
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Could not start puzzle"
                    )
                }
            }
        }
    }

    /**
     * Triggered when the user actively interacts with a puzzle input.
     * Throttled to once every 3 seconds so genuine inactivity allows the server's
     * idle timeout trap (2 min normal / 10s Demo) to fire reliably.
     */
    fun notifyPuzzleInteraction() {
        val active = _uiState.value.activeAlarm ?: return
        if (active.status != AlarmStatus.SOLVING) return
        val now = System.currentTimeMillis()
        if (now - lastHeartbeatSentMs < 3_000L) return
        lastHeartbeatSentMs = now

        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl

        viewModelScope.launch {
            runCatching {
                apiClient.heartbeat(baseUrl, token, active.instanceId)
            }.onSuccess { hb ->
                _uiState.update { state ->
                    val current = state.activeAlarm ?: return@update state
                    if (current.instanceId != hb.alarmInstanceId) return@update state
                    state.copy(
                        activeAlarm = current.copy(
                            lastActivityEpochMs = System.currentTimeMillis(),
                            idleTimeoutSeconds = hb.idleTimeoutSeconds
                        )
                    )
                }
            }
        }
    }

    fun submitAnswer(request: SubmitAnswerRequest) {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl
        val current = _uiState.value.activeAlarm ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching {
                apiClient.submitAnswer(baseUrl, token, current.instanceId, request)
            }.onSuccess { res ->
                if (res.solved) {
                    AlarmForegroundService.stop(appContext)
                    soundController.stopAll()
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            activeAlarm = current.copy(
                                status = AlarmStatus.AWAKE,
                                wokenUpAt = res.wokenUpAt,
                                soundMuted = true,
                                feedbackMessage = res.message,
                                timedOutNotice = null,
                                incomingNudgeBanner = null
                            )
                        )
                    }
                } else {
                    lastHeartbeatSentMs = System.currentTimeMillis()
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            activeAlarm = current.copy(
                                status = res.status,
                                lastActivityEpochMs = System.currentTimeMillis(),
                                feedbackMessage = res.message
                            )
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Failed to submit answer"
                    )
                }
            }
        }
    }

    private fun handleRealtimeEvent(event: GroupEventMessage) {
        val liveBanner = when {
            event.eventType == GroupEventType.AUDIO_NUDGE_SENT && event.nudge != null ->
                "@${event.nudge.senderUsername} nudged @${event.username} with '${event.nudge.soundTitle}'"
            event.eventType == GroupEventType.EMERGENCY_CALL_ESCALATED && event.callEscalation != null ->
                "@${event.callEscalation.callerUsername} escalated an emergency call to @${event.username}!"
            else -> null
        }

        // 1. Live-update the Group Morning Status Board immediately
        _uiState.update { state ->
            val board = state.groupBoard
            val updatedBoard = if (board != null && board.groupId == event.groupId) {
                val updatedEntries = board.entries.map { entry ->
                    if (entry.userId == event.userId) {
                        entry.copy(
                            alarmId = event.alarmId,
                            alarmInstanceId = event.alarmInstanceId,
                            scheduledFor = event.scheduledFor,
                            status = event.status,
                            oversleepStartedAt = event.oversleepStartedAt,
                            wokenUpAt = event.wokenUpAt
                        )
                    } else {
                        entry
                    }
                }
                val finalEntries = if (updatedEntries.any { it.userId == event.userId }) {
                    updatedEntries
                } else {
                    updatedEntries + GroupBoardEntry(
                        userId = event.userId,
                        username = event.username,
                        alarmId = event.alarmId,
                        alarmInstanceId = event.alarmInstanceId,
                        scheduledFor = event.scheduledFor,
                        status = event.status,
                        oversleepStartedAt = event.oversleepStartedAt,
                        wokenUpAt = event.wokenUpAt
                    )
                }
                board.copy(entries = finalEntries)
            } else {
                board
            }
            state.copy(
                groupBoard = updatedBoard,
                recentNudgeBanner = liveBanner ?: state.recentNudgeBanner
            )
        }

        // 2. If this event belongs to the logged-in user, sync AlarmForegroundService, sound, & UI
        val currentUserId = _uiState.value.userId ?: return
        if (event.userId != currentUserId) return

        val alarmLabel = _uiState.value.alarms
            .firstOrNull { it.id == event.alarmId }?.label
            ?: _uiState.value.activeAlarm?.label
            ?: "Wake Up Alarm"

        when (event.eventType) {
            GroupEventType.ALARM_TRIGGERED -> {
                AlarmForegroundService.startForAlarm(
                    context = appContext,
                    alarmId = event.alarmId,
                    instanceId = event.alarmInstanceId,
                    label = alarmLabel,
                    groupId = event.groupId,
                    subtitle = "Alarm ringing — tap to solve your wake-up puzzle!"
                )
                soundController.startRinging()
                _uiState.update { state ->
                    state.copy(
                        activeAlarm = ActiveAlarmUiState(
                            instanceId = event.alarmInstanceId,
                            alarmId = event.alarmId,
                            label = alarmLabel,
                            status = AlarmStatus.RINGING,
                            idleTimeoutSeconds = state.demoTimers?.idleTimeoutSeconds ?: 120,
                            soundMuted = false
                        ),
                        showRingingScreen = true
                    )
                }
            }

            GroupEventType.USER_OVERSLEPT, GroupEventType.USER_CRITICAL_OVERSLEEP -> {
                AlarmForegroundService.startForAlarm(
                    context = appContext,
                    alarmId = event.alarmId,
                    instanceId = event.alarmInstanceId,
                    label = alarmLabel,
                    groupId = event.groupId,
                    subtitle = if (event.eventType == GroupEventType.USER_CRITICAL_OVERSLEEP) {
                        "CRITICAL OVERSLEEP — wake up now!"
                    } else {
                        "OVERSLEEPING — friends can now audio-nudge you!"
                    }
                )
                soundController.startRinging()
                _uiState.update { state ->
                    val existing = state.activeAlarm
                    state.copy(
                        activeAlarm = (existing ?: ActiveAlarmUiState(
                            instanceId = event.alarmInstanceId,
                            alarmId = event.alarmId,
                            label = alarmLabel,
                            status = event.status,
                            idleTimeoutSeconds = state.demoTimers?.idleTimeoutSeconds ?: 120
                        )).copy(
                            instanceId = event.alarmInstanceId,
                            status = event.status,
                            soundMuted = false
                        ),
                        showRingingScreen = true
                    )
                }
            }

            GroupEventType.AUDIO_NUDGE_SENT -> {
                val nudge = event.nudge ?: return
                // Play custom audio clip immediately (deduplicated by nudgeId with AlarmForegroundService)
                soundController.playNudgeClip(nudge.nudgeId, nudge.playbackUrl)
                val notice = "@${nudge.senderUsername} blasted '${nudge.soundTitle}' (${nudge.durationSec}s)!"
                _uiState.update { state ->
                    val existing = state.activeAlarm
                    state.copy(
                        activeAlarm = (existing ?: ActiveAlarmUiState(
                            instanceId = event.alarmInstanceId,
                            alarmId = event.alarmId,
                            label = alarmLabel,
                            status = event.status,
                            idleTimeoutSeconds = state.demoTimers?.idleTimeoutSeconds ?: 120
                        )).copy(
                            instanceId = event.alarmInstanceId,
                            status = event.status,
                            soundMuted = false,
                            incomingNudgeBanner = notice
                        ),
                        showRingingScreen = true
                    )
                }
            }

            GroupEventType.CHALLENGE_TIMED_OUT -> {
                AlarmForegroundService.startForAlarm(
                    context = appContext,
                    alarmId = event.alarmId,
                    instanceId = event.alarmInstanceId,
                    label = alarmLabel,
                    groupId = event.groupId,
                    subtitle = "Idle timeout reached — alarm ringing again!"
                )
                soundController.startRinging()
                _uiState.update { state ->
                    val existing = state.activeAlarm
                    state.copy(
                        activeAlarm = (existing ?: ActiveAlarmUiState(
                            instanceId = event.alarmInstanceId,
                            alarmId = event.alarmId,
                            label = alarmLabel,
                            status = event.status,
                            idleTimeoutSeconds = state.demoTimers?.idleTimeoutSeconds ?: 120
                        )).copy(
                            instanceId = event.alarmInstanceId,
                            status = event.status,
                            attemptId = null,
                            challengeType = null,
                            payload = null,
                            soundMuted = false,
                            feedbackMessage = null,
                            timedOutNotice = "Idle timeout reached! Alarm is ringing again — tap Start Solving to try a new puzzle."
                        ),
                        showRingingScreen = true
                    )
                }
            }

            GroupEventType.SOLVING_STARTED -> {
                AlarmForegroundService.muteForSolving(appContext, alarmLabel)
                soundController.muteForSolving()
                _uiState.update { state ->
                    val existing = state.activeAlarm
                    if (existing != null && existing.instanceId == event.alarmInstanceId) {
                        state.copy(
                            activeAlarm = existing.copy(
                                status = AlarmStatus.SOLVING,
                                soundMuted = true
                            )
                        )
                    } else {
                        state
                    }
                }
            }

            GroupEventType.USER_WOKE_UP -> {
                AlarmForegroundService.stop(appContext)
                soundController.stopAll()
                _uiState.update { state ->
                    val existing = state.activeAlarm
                    if (existing != null && existing.instanceId == event.alarmInstanceId) {
                        state.copy(
                            activeAlarm = existing.copy(
                                status = AlarmStatus.AWAKE,
                                wokenUpAt = event.wokenUpAt,
                                soundMuted = true,
                                timedOutNotice = null,
                                incomingNudgeBanner = null
                            )
                        )
                    } else {
                        state
                    }
                }
            }

            GroupEventType.EMERGENCY_CALL_ESCALATED -> {
                val caller = event.callEscalation?.callerUsername ?: "A friend"
                _uiState.update { state ->
                    val existing = state.activeAlarm
                    if (existing != null && existing.instanceId == event.alarmInstanceId) {
                        state.copy(
                            activeAlarm = existing.copy(
                                incomingNudgeBanner = "Emergency call initiated by @$caller!"
                            )
                        )
                    } else {
                        state
                    }
                }
            }
        }
    }

    private fun syncActiveAlarmFromBoard(board: GroupBoardResponse?, alarms: List<AlarmResponse>) {
        val currentUserId = _uiState.value.userId ?: return
        val myEntry = board?.entries?.firstOrNull { it.userId == currentUserId } ?: return
        val status = myEntry.status ?: return
        val instanceId = myEntry.alarmInstanceId ?: return
        val alarmId = myEntry.alarmId ?: return

        if (status.isActiveAlarm()) {
            val label = alarms.firstOrNull { it.id == alarmId }?.label ?: "Wake Up Alarm"
            val existing = _uiState.value.activeAlarm
            if (existing == null || existing.instanceId != instanceId || existing.status != status) {
                if (status.isRingingOrOversleeping()) {
                    AlarmForegroundService.startForAlarm(
                        context = appContext,
                        alarmId = alarmId,
                        instanceId = instanceId,
                        label = label,
                        groupId = board.groupId
                    )
                }
                _uiState.update { state ->
                    state.copy(
                        activeAlarm = ActiveAlarmUiState(
                            instanceId = instanceId,
                            alarmId = alarmId,
                            label = label,
                            status = status,
                            idleTimeoutSeconds = state.demoTimers?.idleTimeoutSeconds ?: 120,
                            soundMuted = status == AlarmStatus.SOLVING
                        )
                    )
                }
                if (status == AlarmStatus.SOLVING) {
                    fetchActiveInstanceDetail(instanceId, label)
                }
            }
        }
    }

    private fun fetchActiveInstanceDetail(instanceId: String, fallbackLabel: String) {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl
        viewModelScope.launch {
            runCatching {
                apiClient.getInstanceDetail(baseUrl, token, instanceId)
            }.onSuccess { detail ->
                val parsed = detail.activeChallenge?.let {
                    ParsedChallengePayload.parse(it.challengeType, it.payload, apiClient.json)
                }
                _uiState.update { state ->
                    state.copy(
                        activeAlarm = ActiveAlarmUiState(
                            instanceId = detail.id,
                            alarmId = detail.alarmId,
                            label = fallbackLabel,
                            status = detail.status,
                            attemptId = detail.activeChallenge?.attemptId,
                            challengeType = detail.activeChallenge?.challengeType,
                            payload = parsed,
                            idleTimeoutSeconds = state.demoTimers?.idleTimeoutSeconds ?: 120,
                            lastActivityEpochMs = System.currentTimeMillis(),
                            wokenUpAt = detail.wokenUpAt,
                            soundMuted = detail.status == AlarmStatus.SOLVING || detail.status == AlarmStatus.AWAKE
                        )
                    )
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        soundController.stopPreview()
    }

    private data class RefreshBundle(
        val groups: List<GroupSummary>,
        val selectedGroupId: String?,
        val board: GroupBoardResponse?,
        val alarms: List<AlarmResponse>,
        val sounds: List<SoundResponse>,
        val timers: DemoTimersResponse?,
        val profile: UserProfile?
    )
}

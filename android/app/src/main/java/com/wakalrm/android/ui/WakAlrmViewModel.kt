package com.wakalrm.android.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wakalrm.android.alarm.AlarmSoundController
import com.wakalrm.android.alarm.LocalAlarmScheduler
import com.wakalrm.android.data.AlarmResponse
import com.wakalrm.android.data.AlarmStatus
import com.wakalrm.android.data.ChallengeType
import com.wakalrm.android.data.CreateAlarmRequest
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
import com.wakalrm.android.data.StompWebSocketClient
import com.wakalrm.android.data.SubmitAnswerRequest
import com.wakalrm.android.data.UpdateAlarmRequest
import com.wakalrm.android.data.WakAlrmApiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MainTab {
    BOARD,
    ALARMS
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
    val timedOutNotice: String? = null
)

data class AppUiState(
    val serverUrl: String = SessionStore.DEFAULT_EMULATOR_URL,
    val isAuthenticated: Boolean = false,
    val userId: String? = null,
    val username: String? = null,
    val email: String? = null,
    val currentTab: MainTab = MainTab.BOARD,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val groups: List<GroupSummary> = emptyList(),
    val selectedGroupId: String? = null,
    val groupBoard: GroupBoardResponse? = null,
    val alarms: List<AlarmResponse> = emptyList(),
    val demoTimers: DemoTimersResponse? = null,
    val socketState: SocketConnectionState = SocketConnectionState.DISCONNECTED,
    val activeAlarm: ActiveAlarmUiState? = null,
    val showRingingScreen: Boolean = false
)

class WakAlrmViewModel(application: Application) : AndroidViewModel(application) {

    private val sessionStore = SessionStore(application)
    private val apiClient = WakAlrmApiClient()
    private val alarmScheduler = LocalAlarmScheduler(application)
    private val soundController = AlarmSoundController.getInstance(application)
    private val stompClient = StompWebSocketClient(apiClient.okHttpClient, apiClient.json, viewModelScope)

    private val _uiState = MutableStateFlow(
        AppUiState(
            serverUrl = sessionStore.serverUrl,
            isAuthenticated = sessionStore.hasSession(),
            userId = sessionStore.userId,
            username = sessionStore.username,
            email = sessionStore.email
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
                val timers = runCatching { apiClient.getDemoTimers(baseUrl, token) }.getOrNull()

                val currentSelected = _uiState.value.selectedGroupId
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

                Triple(groups, Pair(selectedGroupId, board), Pair(alarms, timers))
            }.onSuccess { (groups, boardPair, alarmsPair) ->
                val (selectedGroupId, board) = boardPair
                val (alarms, timers) = alarmsPair

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        groups = groups,
                        selectedGroupId = selectedGroupId,
                        groupBoard = board,
                        alarms = alarms,
                        demoTimers = timers
                    )
                }

                if (selectedGroupId != null) {
                    stompClient.connect(baseUrl, token, selectedGroupId)
                } else {
                    stompClient.disconnect()
                }

                syncActiveAlarmFromBoard(board, alarms)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = err.message ?: "Failed to load data")
                }
            }
        }
    }

    fun selectGroup(groupId: String) {
        val token = sessionStore.accessToken ?: return
        val baseUrl = sessionStore.serverUrl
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
                    soundController.startRinging()
                } else {
                    soundController.muteForSolving()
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

        // Mute alarm sound immediately for responsive UX
        soundController.muteForSolving()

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
                    soundController.stopAll()
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            activeAlarm = current.copy(
                                status = AlarmStatus.AWAKE,
                                wokenUpAt = res.wokenUpAt,
                                soundMuted = true,
                                feedbackMessage = res.message,
                                timedOutNotice = null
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
            state.copy(groupBoard = updatedBoard)
        }

        // 2. If this event belongs to the logged-in user, sync local ringing sound & full-screen UI
        val currentUserId = _uiState.value.userId ?: return
        if (event.userId != currentUserId) return

        val alarmLabel = _uiState.value.alarms
            .firstOrNull { it.id == event.alarmId }?.label
            ?: _uiState.value.activeAlarm?.label
            ?: "Wake Up Alarm"

        when (event.eventType) {
            GroupEventType.ALARM_TRIGGERED -> {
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

            GroupEventType.CHALLENGE_TIMED_OUT -> {
                // Idle trap fired on backend! Restart alarm sound and clear the expired puzzle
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
                soundController.stopAll()
                _uiState.update { state ->
                    val existing = state.activeAlarm
                    if (existing != null && existing.instanceId == event.alarmInstanceId) {
                        state.copy(
                            activeAlarm = existing.copy(
                                status = AlarmStatus.AWAKE,
                                wokenUpAt = event.wokenUpAt,
                                soundMuted = true,
                                timedOutNotice = null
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
        soundController.stopAll()
        stompClient.disconnect()
    }
}

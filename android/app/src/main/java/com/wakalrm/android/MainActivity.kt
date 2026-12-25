package com.wakalrm.android

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wakalrm.android.alarm.AlarmNotifications
import com.wakalrm.android.ui.MainTab
import com.wakalrm.android.ui.WakAlrmViewModel
import com.wakalrm.android.ui.screens.AlarmsScreen
import com.wakalrm.android.ui.screens.AuthScreen
import com.wakalrm.android.ui.screens.GroupsBoardScreen
import com.wakalrm.android.ui.screens.ProfileScreen
import com.wakalrm.android.ui.screens.RingingPuzzleScreen
import com.wakalrm.android.ui.screens.SoundsScreen
import com.wakalrm.android.ui.theme.WakAlrmColors
import com.wakalrm.android.ui.theme.WakAlrmTheme

class MainActivity : ComponentActivity() {

    private val viewModel: WakAlrmViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* User decision recorded */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }

        AlarmNotifications.ensureChannel(this)
        requestNotificationPermissionIfNeeded()
        handleAlarmIntent(intent)

        setContent {
            WakAlrmTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = WakAlrmColors.Background
                ) {
                    WakAlrmRoot(viewModel = viewModel)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAlarmIntent(intent)
    }

    private fun handleAlarmIntent(intent: Intent?) {
        val alarmId = intent?.getStringExtra(AlarmNotifications.EXTRA_ALARM_ID) ?: return
        val instanceId = intent.getStringExtra(AlarmNotifications.EXTRA_INSTANCE_ID)
        val label = intent.getStringExtra(AlarmNotifications.EXTRA_ALARM_LABEL) ?: "Wake Up Alarm"
        viewModel.openActiveAlarmFromIntent(alarmId, instanceId, label)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WakAlrmRoot(viewModel: WakAlrmViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(state.pendingDialUri) {
        val dialUri = state.pendingDialUri
        if (!dialUri.isNullOrBlank()) {
            val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse(dialUri))
            runCatching { context.startActivity(dialIntent) }
            viewModel.consumePendingDialUri()
        }
    }

    LaunchedEffect(state.infoMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.infoMessage
        if (!msg.isNullOrBlank() && state.isAuthenticated) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    if (!state.isAuthenticated) {
        AuthScreen(
            serverUrl = state.serverUrl,
            isLoading = state.isLoading,
            errorMessage = state.errorMessage,
            onServerUrlChange = viewModel::updateServerUrl,
            onLogin = viewModel::login,
            onRegister = viewModel::register
        )
        return
    }

    val activeAlarm = state.activeAlarm
    if (state.showRingingScreen && activeAlarm != null) {
        RingingPuzzleScreen(
            activeAlarm = activeAlarm,
            isLoading = state.isLoading,
            errorMessage = state.errorMessage,
            onStartSolving = viewModel::startSolving,
            onPuzzleInteraction = viewModel::notifyPuzzleInteraction,
            onSubmitAnswer = viewModel::submitAnswer,
            onClose = viewModel::closeRingingScreen
        )
        return
    }

    Scaffold(
        containerColor = WakAlrmColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("WakAlrm", fontWeight = FontWeight.Bold)
                        state.username?.let {
                            Text(
                                text = "@$it",
                                style = MaterialTheme.typography.labelSmall,
                                color = WakAlrmColors.Primary
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = WakAlrmColors.Surface,
                    titleContentColor = WakAlrmColors.TextPrimary
                ),
                actions = {
                    IconButton(onClick = viewModel::refreshAll) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                    IconButton(onClick = viewModel::logout) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Logout")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = WakAlrmColors.Surface) {
                NavigationBarItem(
                    selected = state.currentTab == MainTab.BOARD,
                    onClick = { viewModel.selectTab(MainTab.BOARD) },
                    icon = { Icon(Icons.Default.Groups, contentDescription = "Board") },
                    label = { Text("Board") }
                )
                NavigationBarItem(
                    selected = state.currentTab == MainTab.ALARMS,
                    onClick = { viewModel.selectTab(MainTab.ALARMS) },
                    icon = { Icon(Icons.Default.Alarm, contentDescription = "Alarms") },
                    label = { Text("Alarms") }
                )
                NavigationBarItem(
                    selected = state.currentTab == MainTab.SOUNDS,
                    onClick = { viewModel.selectTab(MainTab.SOUNDS) },
                    icon = { Icon(Icons.Default.MusicNote, contentDescription = "Sounds") },
                    label = { Text("Sounds") }
                )
                NavigationBarItem(
                    selected = state.currentTab == MainTab.PROFILE,
                    onClick = { viewModel.selectTab(MainTab.PROFILE) },
                    icon = { Icon(Icons.Default.Person, contentDescription = "Profile") },
                    label = { Text("Profile") }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (state.currentTab) {
                MainTab.BOARD -> GroupsBoardScreen(
                    currentUserId = state.userId,
                    groups = state.groups,
                    selectedGroupId = state.selectedGroupId,
                    board = state.groupBoard,
                    sounds = state.sounds,
                    demoTimers = state.demoTimers,
                    socketState = state.socketState,
                    activeAlarm = state.activeAlarm,
                    recentNudgeBanner = state.recentNudgeBanner,
                    onSelectGroup = viewModel::selectGroup,
                    onCreateGroup = viewModel::createGroup,
                    onJoinGroup = viewModel::joinGroup,
                    onToggleDemoTimers = viewModel::setDemoModeTimers,
                    onOpenRingingScreen = viewModel::openRingingScreen,
                    onSendNudge = viewModel::sendAudioNudge,
                    onCallFriend = viewModel::requestEmergencyCall,
                    onNavigateToSounds = { viewModel.selectTab(MainTab.SOUNDS) }
                )

                MainTab.ALARMS -> AlarmsScreen(
                    groups = state.groups,
                    selectedGroupId = state.selectedGroupId,
                    alarms = state.alarms,
                    onCreateAlarm = viewModel::createAlarm,
                    onToggleEnabled = viewModel::toggleAlarmEnabled,
                    onDeleteAlarm = viewModel::deleteAlarm,
                    onDemoTriggerNow = viewModel::triggerDemoAlarmNow
                )

                MainTab.SOUNDS -> SoundsScreen(
                    sounds = state.sounds,
                    isUploading = state.isUploadingSound,
                    playingPreviewSoundId = state.playingPreviewSoundId,
                    onPrepareUri = viewModel::prepareAudioClipFromUri,
                    onUploadClip = viewModel::uploadAudioClip,
                    onUploadSampleHorn = { viewModel.uploadBuiltInSampleClip("Airhorn Blast") },
                    onTogglePreview = viewModel::togglePreviewSound,
                    onDeleteSound = viewModel::deleteSound
                )

                MainTab.PROFILE -> ProfileScreen(
                    username = state.username,
                    email = state.email,
                    serverUrl = state.serverUrl,
                    phoneNumber = state.phoneNumber,
                    allowEmergencyCalls = state.allowEmergencyCalls,
                    isSaving = state.isSavingProfile,
                    onSaveProfile = viewModel::updateProfilePrivacy,
                    onLogout = viewModel::logout
                )
            }
        }
    }
}

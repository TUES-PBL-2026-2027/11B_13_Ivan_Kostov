package com.wakalrm.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wakalrm.android.data.AlarmStatus
import com.wakalrm.android.data.DemoTimersResponse
import com.wakalrm.android.data.GroupBoardEntry
import com.wakalrm.android.data.GroupBoardResponse
import com.wakalrm.android.data.GroupSummary
import com.wakalrm.android.data.SocketConnectionState
import com.wakalrm.android.data.SoundResponse
import com.wakalrm.android.ui.ActiveAlarmUiState
import com.wakalrm.android.ui.theme.WakAlrmColors
import com.wakalrm.android.ui.theme.displayLabel
import com.wakalrm.android.ui.theme.statusColor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun GroupsBoardScreen(
    currentUserId: String?,
    groups: List<GroupSummary>,
    selectedGroupId: String?,
    board: GroupBoardResponse?,
    sounds: List<SoundResponse>,
    demoTimers: DemoTimersResponse?,
    socketState: SocketConnectionState,
    activeAlarm: ActiveAlarmUiState?,
    recentNudgeBanner: String?,
    onSelectGroup: (String) -> Unit,
    onCreateGroup: (String) -> Unit,
    onJoinGroup: (String) -> Unit,
    onToggleDemoTimers: (Boolean) -> Unit,
    onOpenRingingScreen: () -> Unit,
    onSendNudge: (GroupBoardEntry, SoundResponse) -> Unit,
    onCallFriend: (GroupBoardEntry) -> Unit,
    onNavigateToSounds: () -> Unit
) {
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var showJoinDialog by rememberSaveable { mutableStateOf(false) }
    var nudgeTargetEntry by remember { mutableStateOf<GroupBoardEntry?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Active Alarm Banner if current user's alarm is ringing/solving
        if (activeAlarm != null && activeAlarm.status.isActiveAlarm()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = activeAlarm.status.statusColor()),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = Color.White
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Your alarm is ${activeAlarm.status.displayLabel()}!",
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = activeAlarm.label,
                                color = Color.White.copy(alpha = 0.9f),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Button(
                        onClick = onOpenRingingScreen,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = WakAlrmColors.Background
                        )
                    ) {
                        Text("Open")
                    }
                }
            }
        }

        // Groups row + Create / Join buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Groups",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = { showCreateDialog = true },
                    label = { Text("Create") },
                    leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
                AssistChip(
                    onClick = { showJoinDialog = true },
                    label = { Text("Join") },
                    leadingIcon = { Icon(Icons.Default.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
            }
        }

        if (groups.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = WakAlrmColors.Surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("No groups yet", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Create a morning squad or join one with an invite code to see the live status board.",
                        style = MaterialTheme.typography.bodySmall,
                        color = WakAlrmColors.TextSecondary
                    )
                }
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(groups, key = { it.id }) { group ->
                    FilterChip(
                        selected = group.id == selectedGroupId,
                        onClick = { onSelectGroup(group.id) },
                        label = { Text("${group.name} (${group.memberCount})") }
                    )
                }
            }

            // Demo / Time-Warp bar
            Card(
                colors = CardDefaults.cardColors(containerColor = WakAlrmColors.Surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = null,
                            tint = if (demoTimers?.demoMode == true) WakAlrmColors.Primary else WakAlrmColors.TextSecondary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = if (demoTimers?.demoMode == true) "Demo Time-Warp ON" else "Standard Timers",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            val desc = if (demoTimers != null) {
                                "Grace ${demoTimers.gracePeriodSeconds}s · Idle ${demoTimers.idleTimeoutSeconds}s · Critical ${demoTimers.criticalOversleepSeconds}s"
                            } else {
                                "Tap to shrink timers to 5s / 10s / 20s"
                            }
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = WakAlrmColors.TextSecondary
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { onToggleDemoTimers(demoTimers?.demoMode != true) }
                    ) {
                        Text(if (demoTimers?.demoMode == true) "Reset" else "5s/10s")
                    }
                }
            }

            // Board header + WebSocket status
            if (board != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "${board.groupName} Board",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Invite code: ${board.inviteCode}",
                            style = MaterialTheme.typography.bodySmall,
                            color = WakAlrmColors.Primary
                        )
                    }
                    SocketStatusBadge(socketState)
                }

                if (!recentNudgeBanner.isNullOrBlank()) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = WakAlrmColors.Primary.copy(alpha = 0.16f)
                        ),
                        border = BorderStroke(1.dp, WakAlrmColors.Primary),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Campaign,
                                contentDescription = null,
                                tint = WakAlrmColors.Primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = recentNudgeBanner,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = WakAlrmColors.TextPrimary
                            )
                        }
                    }
                }

                val currentUserIsAwake = board.entries.any {
                    it.userId == currentUserId && it.status == AlarmStatus.AWAKE
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(board.entries, key = { "${it.userId}-${it.alarmId}" }) { entry ->
                        BoardMemberCard(
                            entry = entry,
                            isCurrentUser = entry.userId == currentUserId,
                            currentUserIsAwake = currentUserIsAwake,
                            onNudgeClick = { nudgeTargetEntry = entry },
                            onCallFriendClick = { onCallFriend(entry) }
                        )
                    }
                }
            }
        }
    }

    val targetForNudge = nudgeTargetEntry
    if (targetForNudge != null) {
        AlertDialog(
            onDismissRequest = { nudgeTargetEntry = null },
            title = { Text("Nudge @${targetForNudge.username}") },
            text = {
                if (sounds.isEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "You haven't uploaded any custom audio clips yet.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Head to the Sounds tab to pick a file, record a voice clip, or add the built-in Airhorn sample.",
                            style = MaterialTheme.typography.bodySmall,
                            color = WakAlrmColors.TextSecondary
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Choose a sound clip to blast on @${targetForNudge.username}'s phone:",
                            style = MaterialTheme.typography.bodySmall,
                            color = WakAlrmColors.TextSecondary
                        )
                        sounds.forEach { sound ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = WakAlrmColors.Background),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        nudgeTargetEntry = null
                                        onSendNudge(targetForNudge, sound)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = sound.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "${sound.durationSec}s · ${sound.mimeType}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = WakAlrmColors.TextSecondary
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.Campaign,
                                        contentDescription = "Blast clip",
                                        tint = WakAlrmColors.StatusOversleeping
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (sounds.isEmpty()) {
                    Button(
                        onClick = {
                            nudgeTargetEntry = null
                            onNavigateToSounds()
                        }
                    ) {
                        Text("Go to Sounds")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { nudgeTargetEntry = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showCreateDialog) {
        var groupName by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Group") },
            text = {
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it },
                    label = { Text("Group Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreateDialog = false
                        onCreateGroup(groupName)
                    },
                    enabled = groupName.trim().length >= 2
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showJoinDialog) {
        var inviteCode by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showJoinDialog = false },
            title = { Text("Join Group") },
            text = {
                OutlinedTextField(
                    value = inviteCode,
                    onValueChange = { inviteCode = it },
                    label = { Text("Invite Code") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showJoinDialog = false
                        onJoinGroup(inviteCode)
                    },
                    enabled = inviteCode.trim().length >= 4
                ) {
                    Text("Join")
                }
            },
            dismissButton = {
                TextButton(onClick = { showJoinDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SocketStatusBadge(state: SocketConnectionState) {
    val (color, text) = when (state) {
        SocketConnectionState.CONNECTED -> WakAlrmColors.StatusAwake to "LIVE WS"
        SocketConnectionState.CONNECTING -> WakAlrmColors.StatusRinging to "CONNECTING"
        SocketConnectionState.DISCONNECTED -> WakAlrmColors.StatusScheduled to "OFFLINE"
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun BoardMemberCard(
    entry: GroupBoardEntry,
    isCurrentUser: Boolean,
    currentUserIsAwake: Boolean,
    onNudgeClick: () -> Unit,
    onCallFriendClick: () -> Unit
) {
    val badgeColor = entry.status.statusColor()
    val canAudioNudge = !isCurrentUser &&
        entry.alarmInstanceId != null &&
        (entry.status == AlarmStatus.OVERSLEEPING || entry.status == AlarmStatus.CRITICAL_OVERSLEEP)
    val isCriticalOther = !isCurrentUser &&
        entry.alarmInstanceId != null &&
        entry.status == AlarmStatus.CRITICAL_OVERSLEEP
    val nudgeLockedPrankProof = !isCurrentUser &&
        entry.alarmInstanceId != null &&
        (entry.status == AlarmStatus.SCHEDULED || entry.status == AlarmStatus.RINGING)

    Card(
        colors = CardDefaults.cardColors(containerColor = WakAlrmColors.Surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isCurrentUser) "${entry.username} (You)" else entry.username,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    val subtitle = when {
                        entry.wokenUpAt != null -> "Woke up at ${formatLocalTime(entry.wokenUpAt)}"
                        entry.oversleepStartedAt != null -> "Oversleeping since ${formatLocalTime(entry.oversleepStartedAt)}"
                        entry.scheduledFor != null -> "Alarm: ${formatLocalTime(entry.scheduledFor)}"
                        else -> "No enabled alarm in this group"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = WakAlrmColors.TextSecondary
                    )
                }
                Surface(
                    color = badgeColor.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = entry.status.displayLabel(),
                        color = badgeColor,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            if (canAudioNudge) {
                Button(
                    onClick = onNudgeClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WakAlrmColors.StatusOversleeping,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.Campaign,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Nudge with Custom Audio", fontWeight = FontWeight.Bold)
                }
            }

            if (isCriticalOther) {
                if (entry.allowEmergencyCalls) {
                    Button(
                        onClick = onCallFriendClick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = WakAlrmColors.StatusCritical,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Call,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Call Friend (>5m Emergency)", fontWeight = FontWeight.Bold)
                    }
                    if (!currentUserIsAwake) {
                        Text(
                            text = "Solve your own alarm to become AWAKE first (sleeping callers are denied by server).",
                            style = MaterialTheme.typography.labelSmall,
                            color = WakAlrmColors.TextSecondary
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = WakAlrmColors.TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Emergency calls disabled by @${entry.username} (privacy opt-in)",
                            style = MaterialTheme.typography.labelSmall,
                            color = WakAlrmColors.TextSecondary
                        )
                    }
                }
            } else if (!isCurrentUser && entry.status == AlarmStatus.OVERSLEEPING && entry.allowEmergencyCalls) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = WakAlrmColors.TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Emergency phone call unlocks at >5m critical oversleep",
                        style = MaterialTheme.typography.labelSmall,
                        color = WakAlrmColors.TextSecondary
                    )
                }
            } else if (nudgeLockedPrankProof) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = WakAlrmColors.TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Audio nudge locked until oversleeping (prank protection)",
                        style = MaterialTheme.typography.labelSmall,
                        color = WakAlrmColors.TextSecondary
                    )
                }
            }
        }
    }
}

private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

private fun formatLocalTime(isoInstant: String): String =
    runCatching {
        Instant.parse(isoInstant).atZone(ZoneId.systemDefault()).format(TIME_FMT)
    }.getOrDefault(isoInstant)

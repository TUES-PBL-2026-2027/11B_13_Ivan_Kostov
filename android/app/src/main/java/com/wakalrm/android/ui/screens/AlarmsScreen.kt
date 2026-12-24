package com.wakalrm.android.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.wakalrm.android.data.AlarmResponse
import com.wakalrm.android.data.GroupSummary
import com.wakalrm.android.ui.theme.WakAlrmColors
import com.wakalrm.android.ui.theme.displayLabel
import com.wakalrm.android.ui.theme.statusColor
import java.time.LocalDate
import java.time.ZoneId

private val DAY_LABELS = listOf(
    1 to "Mon",
    2 to "Tue",
    3 to "Wed",
    4 to "Thu",
    5 to "Fri",
    6 to "Sat",
    7 to "Sun"
)

@Composable
fun AlarmsScreen(
    groups: List<GroupSummary>,
    selectedGroupId: String?,
    alarms: List<AlarmResponse>,
    onCreateAlarm: (
        groupId: String,
        label: String,
        targetTime: String,
        timezone: String,
        isRecurring: Boolean,
        oneTimeDate: String?,
        daysOfWeek: List<Int>
    ) -> Unit,
    onToggleEnabled: (AlarmResponse, Boolean) -> Unit,
    onDeleteAlarm: (String) -> Unit,
    onDemoTriggerNow: (AlarmResponse) -> Unit
) {
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    val groupNames = remember(groups) { groups.associate { it.id to it.name } }

    Scaffold(
        containerColor = WakAlrmColors.Background,
        floatingActionButton = {
            if (groups.isNotEmpty()) {
                FloatingActionButton(
                    onClick = { showCreateDialog = true },
                    containerColor = WakAlrmColors.Primary,
                    contentColor = WakAlrmColors.OnPrimary
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Create Alarm")
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Your Alarms",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            if (groups.isEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = WakAlrmColors.Surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Join or create a group on the Board tab first before creating alarms.",
                        modifier = Modifier.padding(16.dp),
                        color = WakAlrmColors.TextSecondary
                    )
                }
            } else if (alarms.isEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = WakAlrmColors.Surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("No alarms configured yet", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Tap + to add an alarm. Each alarm syncs to the backend and schedules locally with AlarmManager.",
                            style = MaterialTheme.typography.bodySmall,
                            color = WakAlrmColors.TextSecondary
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(alarms, key = { it.id }) { alarm ->
                        AlarmCard(
                            alarm = alarm,
                            groupName = groupNames[alarm.groupId] ?: "Group",
                            onToggleEnabled = { onToggleEnabled(alarm, it) },
                            onDelete = { onDeleteAlarm(alarm.id) },
                            onDemoTrigger = { onDemoTriggerNow(alarm) }
                        )
                    }
                    item { Spacer(modifier = Modifier.height(72.dp)) }
                }
            }
        }
    }

    if (showCreateDialog && groups.isNotEmpty()) {
        CreateAlarmDialog(
            groups = groups,
            initialGroupId = selectedGroupId ?: groups.first().id,
            onDismiss = { showCreateDialog = false },
            onConfirm = { groupId, label, targetTime, timezone, isRecurring, oneTimeDate, days ->
                showCreateDialog = false
                onCreateAlarm(groupId, label, targetTime, timezone, isRecurring, oneTimeDate, days)
            }
        )
    }
}

@Composable
private fun AlarmCard(
    alarm: AlarmResponse,
    groupName: String,
    onToggleEnabled: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onDemoTrigger: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = WakAlrmColors.Surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = alarm.targetTime.take(5),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${alarm.label ?: "Wake-up Alarm"} · $groupName",
                        style = MaterialTheme.typography.bodyMedium,
                        color = WakAlrmColors.TextSecondary
                    )
                }
                Switch(checked = alarm.enabled, onCheckedChange = onToggleEnabled)
            }

            val scheduleDesc = if (alarm.isRecurring) {
                val days = DAY_LABELS.filter { it.first in alarm.daysOfWeek }.joinToString(", ") { it.second }
                "Repeats: $days (${alarm.timezone})"
            } else {
                "One-time: ${alarm.oneTimeDate} (${alarm.timezone})"
            }
            Text(
                text = scheduleDesc,
                style = MaterialTheme.typography.bodySmall,
                color = WakAlrmColors.TextSecondary
            )

            alarm.nextInstance?.let { inst ->
                Text(
                    text = "Latest status: ${inst.status.displayLabel()}",
                    style = MaterialTheme.typography.labelMedium,
                    color = inst.status.statusColor(),
                    fontWeight = FontWeight.SemiBold
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onDemoTrigger,
                    enabled = alarm.enabled
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Demo Trigger Now")
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete alarm",
                        tint = WakAlrmColors.StatusOversleeping
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateAlarmDialog(
    groups: List<GroupSummary>,
    initialGroupId: String,
    onDismiss: () -> Unit,
    onConfirm: (
        groupId: String,
        label: String,
        targetTime: String,
        timezone: String,
        isRecurring: Boolean,
        oneTimeDate: String?,
        daysOfWeek: List<Int>
    ) -> Unit
) {
    var selectedGroupId by rememberSaveable { mutableStateOf(initialGroupId) }
    var label by rememberSaveable { mutableStateOf("Morning Wake-Up") }
    var hourText by rememberSaveable { mutableStateOf("07") }
    var minuteText by rememberSaveable { mutableStateOf("30") }
    var isRecurring by rememberSaveable { mutableStateOf(true) }
    var selectedDays by remember { mutableStateOf(setOf(1, 2, 3, 4, 5)) }
    var oneTimeDate by rememberSaveable { mutableStateOf(LocalDate.now().plusDays(1).toString()) }
    var timezone by rememberSaveable { mutableStateOf(ZoneId.systemDefault().id) }

    val parsedHour = hourText.toIntOrNull()?.takeIf { it in 0..23 }
    val parsedMinute = minuteText.toIntOrNull()?.takeIf { it in 0..59 }
    val valid = parsedHour != null && parsedMinute != null &&
        (if (isRecurring) selectedDays.isNotEmpty() else oneTimeDate.matches(Regex("\\d{4}-\\d{2}-\\d{2}")))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Alarm") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Group", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    groups.forEach { g ->
                        FilterChip(
                            selected = g.id == selectedGroupId,
                            onClick = { selectedGroupId = g.id },
                            label = { Text(g.name) }
                        )
                    }
                }

                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hourText,
                        onValueChange = { if (it.length <= 2) hourText = it.filter(Char::isDigit) },
                        label = { Text("Hour (0-23)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = minuteText,
                        onValueChange = { if (it.length <= 2) minuteText = it.filter(Char::isDigit) },
                        label = { Text("Min (0-59)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Recurring Weekly")
                    Switch(checked = isRecurring, onCheckedChange = { isRecurring = it })
                }

                if (isRecurring) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DAY_LABELS.forEach { (dayNum, dayLabel) ->
                            val isSelected = dayNum in selectedDays
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedDays = if (isSelected) selectedDays - dayNum else selectedDays + dayNum
                                },
                                label = { Text(dayLabel) }
                            )
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = oneTimeDate,
                        onValueChange = { oneTimeDate = it },
                        label = { Text("Date (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = timezone,
                    onValueChange = { timezone = it },
                    label = { Text("Timezone (IANA)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val h = parsedHour!!.toString().padStart(2, '0')
                    val m = parsedMinute!!.toString().padStart(2, '0')
                    onConfirm(
                        selectedGroupId,
                        label,
                        "$h:$m:00",
                        timezone.trim(),
                        isRecurring,
                        oneTimeDate.trim(),
                        selectedDays.sorted()
                    )
                },
                enabled = valid
            ) {
                Text("Save Alarm")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

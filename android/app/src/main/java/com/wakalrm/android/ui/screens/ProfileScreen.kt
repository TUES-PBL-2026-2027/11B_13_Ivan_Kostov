package com.wakalrm.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.wakalrm.android.ui.theme.WakAlrmColors

private val E164_REGEX = Regex("^\\+[1-9][0-9]{7,14}$")

@Composable
fun ProfileScreen(
    username: String?,
    email: String?,
    serverUrl: String,
    phoneNumber: String?,
    allowEmergencyCalls: Boolean,
    isSaving: Boolean,
    onSaveProfile: (phoneNumber: String?, allowEmergencyCalls: Boolean) -> Unit,
    onLogout: () -> Unit
) {
    var phoneInput by remember(phoneNumber) { mutableStateOf(phoneNumber.orEmpty()) }
    var optInToggle by remember(allowEmergencyCalls) { mutableStateOf(allowEmergencyCalls) }

    val trimmedPhone = phoneInput.trim()
    val phoneIsValid = trimmedPhone.isEmpty() || E164_REGEX.matches(trimmedPhone)
    val optInValid = !optInToggle || E164_REGEX.matches(trimmedPhone)
    val canSave = !isSaving && phoneIsValid && optInValid

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Profile & Privacy",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        // Account info card
        Card(
            colors = CardDefaults.cardColors(containerColor = WakAlrmColors.Surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Person,
                    contentDescription = null,
                    tint = WakAlrmColors.Primary,
                    modifier = Modifier.size(36.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "@${username ?: "user"}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (!email.isNullOrBlank()) {
                        Text(
                            text = email,
                            style = MaterialTheme.typography.bodySmall,
                            color = WakAlrmColors.TextSecondary
                        )
                    }
                    Text(
                        text = "Server: $serverUrl",
                        style = MaterialTheme.typography.labelSmall,
                        color = WakAlrmColors.TextSecondary
                    )
                }
                Surface(
                    color = if (allowEmergencyCalls) {
                        WakAlrmColors.StatusAwake.copy(alpha = 0.2f)
                    } else {
                        WakAlrmColors.StatusScheduled.copy(alpha = 0.2f)
                    },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = if (allowEmergencyCalls) "CALLS ON" else "CALLS OFF",
                        color = if (allowEmergencyCalls) WakAlrmColors.StatusAwake else WakAlrmColors.TextSecondary,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // Emergency Call Escalation & Privacy Guard Card
        Card(
            colors = CardDefaults.cardColors(containerColor = WakAlrmColors.Surface),
            border = BorderStroke(1.dp, WakAlrmColors.Primary.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Call,
                        contentDescription = null,
                        tint = WakAlrmColors.StatusCritical
                    )
                    Text(
                        text = "Emergency Phone Call Escalation",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = WakAlrmColors.Primary,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(16.dp)
                    )
                    Text(
                        text = "Privacy Guard: Your phone number is NEVER exposed on the Group Board or WebSocket events. It is only released to an AWAKE friend in your group if you opt in AND oversleep past 5 minutes (20s in Demo mode).",
                        style = MaterialTheme.typography.bodySmall,
                        color = WakAlrmColors.TextSecondary
                    )
                }

                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = { phoneInput = it },
                    label = { Text("Phone Number (E.164)") },
                    placeholder = { Text("+359888123456") },
                    singleLine = true,
                    isError = !phoneIsValid,
                    supportingText = {
                        if (!phoneIsValid) {
                            Text("Must start with '+' followed by 8–15 digits (e.g. +359888123456)")
                        } else {
                            Text("International E.164 format, e.g. +359888123456")
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Allow emergency calls (>5 min)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (optInToggle) {
                                "Awake friends can dial you in CRITICAL OVERSLEEP."
                            } else {
                                "Friends cannot unlock your phone number."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = WakAlrmColors.TextSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = optInToggle,
                        onCheckedChange = { optInToggle = it }
                    )
                }

                if (optInToggle && trimmedPhone.isEmpty()) {
                    Text(
                        text = "Enter a valid E.164 phone number above to enable emergency calls.",
                        color = WakAlrmColors.StatusOversleeping,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Button(
                    onClick = {
                        onSaveProfile(trimmedPhone.ifEmpty { null }, optInToggle)
                    },
                    enabled = canSave,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Saving...")
                    } else {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save Privacy Settings", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        OutlinedButton(
            onClick = onLogout,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Log Out")
        }
    }
}

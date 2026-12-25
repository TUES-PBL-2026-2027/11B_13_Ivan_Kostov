package com.wakalrm.android.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.wakalrm.android.alarm.PreparedAudioClip
import com.wakalrm.android.alarm.WavMicRecorder
import com.wakalrm.android.data.SoundResponse
import com.wakalrm.android.ui.theme.WakAlrmColors
import kotlinx.coroutines.launch

@Composable
fun SoundsScreen(
    sounds: List<SoundResponse>,
    isUploading: Boolean,
    playingPreviewSoundId: String?,
    onPrepareUri: suspend (Uri) -> Result<PreparedAudioClip>,
    onUploadClip: (title: String, clip: PreparedAudioClip) -> Unit,
    onUploadSampleHorn: () -> Unit,
    onTogglePreview: (SoundResponse) -> Unit,
    onDeleteSound: (SoundResponse) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val micRecorder = remember { WavMicRecorder() }

    var pendingClip by remember { mutableStateOf<PreparedAudioClip?>(null) }
    var pendingTitle by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var recordingSec by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        onDispose {
            if (isRecording) {
                micRecorder.stopAndBuildClip()
            }
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            localError = null
            scope.launch {
                onPrepareUri(uri)
                    .onSuccess { clip ->
                        pendingClip = clip
                        pendingTitle = clip.suggestedTitle
                    }
                    .onFailure { err ->
                        localError = err.message ?: "Could not load selected audio file"
                    }
            }
        }
    }

    fun startMicRecording() {
        localError = null
        recordingSec = 0
        isRecording = true
        micRecorder.start(
            onElapsedSeconds = { sec -> recordingSec = sec },
            onAutoStopped = { clip ->
                isRecording = false
                pendingClip = clip
                pendingTitle = clip.suggestedTitle
            },
            onError = { msg ->
                isRecording = false
                localError = msg
            }
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startMicRecording()
        } else {
            localError = "Microphone permission is required to record a custom voice nudge."
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Custom Nudge Sounds",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = WakAlrmColors.Surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Upload short clips (MP3, WAV, or OGG · max 10s · max 2 MB) to blast oversleeping friends.",
                    style = MaterialTheme.typography.bodySmall,
                    color = WakAlrmColors.TextSecondary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            filePickerLauncher.launch(
                                arrayOf("audio/mpeg", "audio/wav", "audio/x-wav", "audio/ogg", "audio/*")
                            )
                        },
                        enabled = !isUploading && !isRecording,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pick File")
                    }

                    if (isRecording) {
                        Button(
                            onClick = {
                                val clip = micRecorder.stopAndBuildClip()
                                isRecording = false
                                if (clip != null) {
                                    pendingClip = clip
                                    pendingTitle = clip.suggestedTitle
                                } else {
                                    localError = "Recording was too short."
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = WakAlrmColors.StatusOversleeping),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Stop (${recordingSec}s/10s)")
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    startMicRecording()
                                } else {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            enabled = !isUploading,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Record WAV")
                        }
                    }
                }

                OutlinedButton(
                    onClick = onUploadSampleHorn,
                    enabled = !isUploading && !isRecording,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isUploading) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Uploading to MinIO...")
                    } else {
                        Icon(Icons.Default.Campaign, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Quick Upload Built-in Airhorn Sample (2s WAV)")
                    }
                }

                if (!localError.isNullOrBlank()) {
                    Text(
                        text = localError!!,
                        color = WakAlrmColors.StatusOversleeping,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        if (sounds.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = WakAlrmColors.Surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("No custom sounds yet", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Pick an audio file, record a voice nudge, or upload the Airhorn sample — then tap Nudge on an oversleeping friend on the Group Board!",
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
                items(sounds, key = { it.id }) { sound ->
                    SoundCard(
                        sound = sound,
                        isPlaying = playingPreviewSoundId == sound.id,
                        onTogglePreview = { onTogglePreview(sound) },
                        onDelete = { onDeleteSound(sound) }
                    )
                }
            }
        }
    }

    val clipToConfirm = pendingClip
    if (clipToConfirm != null) {
        AlertDialog(
            onDismissRequest = { pendingClip = null },
            title = { Text("Upload Custom Sound") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = pendingTitle,
                        onValueChange = { pendingTitle = it.take(80) },
                        label = { Text("Sound Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Format: ${formatMimeBadge(clipToConfirm.mimeType)} · ${clipToConfirm.durationSec}s · ${formatFileSize(clipToConfirm.bytes.size)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = WakAlrmColors.TextSecondary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val title = pendingTitle
                        pendingClip = null
                        onUploadClip(title, clipToConfirm)
                    },
                    enabled = pendingTitle.trim().isNotEmpty()
                ) {
                    Text("Upload")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingClip = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SoundCard(
    sound: SoundResponse,
    isPlaying: Boolean,
    onTogglePreview: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = WakAlrmColors.Surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(onClick = onTogglePreview) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Stop preview" else "Play preview",
                        tint = if (isPlaying) WakAlrmColors.StatusOversleeping else WakAlrmColors.Primary
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column {
                    Text(
                        text = sound.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = WakAlrmColors.Primary.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = formatMimeBadge(sound.mimeType),
                                color = WakAlrmColors.Primary,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = "${sound.durationSec}s · ${formatFileSize(sound.fileSizeBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = WakAlrmColors.TextSecondary
                        )
                    }
                }
            }

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete sound",
                    tint = Color(0xFF94A3B8)
                )
            }
        }
    }
}

private fun formatMimeBadge(mimeType: String): String = when (mimeType.lowercase()) {
    "audio/mpeg" -> "MP3"
    "audio/wav" -> "WAV"
    "audio/ogg" -> "OGG"
    else -> mimeType.uppercase()
}

private fun formatFileSize(bytes: Int): String =
    if (bytes >= 1024 * 1024) {
        String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    } else {
        "${(bytes / 1024).coerceAtLeast(1)} KB"
    }

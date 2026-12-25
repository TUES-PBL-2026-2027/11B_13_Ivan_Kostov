package com.wakalrm.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AlarmOn
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wakalrm.android.data.AlarmStatus
import com.wakalrm.android.data.ChallengeType
import com.wakalrm.android.data.ParsedChallengePayload
import com.wakalrm.android.data.SubmitAnswerRequest
import com.wakalrm.android.ui.ActiveAlarmUiState
import com.wakalrm.android.ui.theme.WakAlrmColors
import com.wakalrm.android.ui.theme.displayLabel
import com.wakalrm.android.ui.theme.statusColor
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RingingPuzzleScreen(
    activeAlarm: ActiveAlarmUiState,
    isLoading: Boolean,
    errorMessage: String?,
    onStartSolving: (ChallengeType?) -> Unit,
    onPuzzleInteraction: () -> Unit,
    onSubmitAnswer: (SubmitAnswerRequest) -> Unit,
    onClose: () -> Unit
) {
    var selectedPuzzlePreference by remember { mutableStateOf<ChallengeType?>(null) }
    var remainingIdleSec by remember(activeAlarm.lastActivityEpochMs, activeAlarm.idleTimeoutSeconds) {
        mutableLongStateOf(activeAlarm.idleTimeoutSeconds)
    }

    LaunchedEffect(activeAlarm.status, activeAlarm.lastActivityEpochMs, activeAlarm.idleTimeoutSeconds) {
        if (activeAlarm.status == AlarmStatus.SOLVING) {
            while (true) {
                val elapsedSec = (System.currentTimeMillis() - activeAlarm.lastActivityEpochMs) / 1000L
                remainingIdleSec = (activeAlarm.idleTimeoutSeconds - elapsedSec).coerceAtLeast(0L)
                delay(500L)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WakAlrmColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top status header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                color = activeAlarm.status.statusColor(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(
                    text = activeAlarm.status.displayLabel(),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (activeAlarm.soundMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = null,
                    tint = if (activeAlarm.soundMuted) WakAlrmColors.StatusAwake else WakAlrmColors.StatusRinging
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (activeAlarm.soundMuted) "Muted" else "Sound ON",
                    style = MaterialTheme.typography.labelMedium,
                    color = WakAlrmColors.TextSecondary
                )
                if (activeAlarm.status != AlarmStatus.RINGING && activeAlarm.status != AlarmStatus.OVERSLEEPING) {
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(onClick = onClose) { Text("Board") }
                }
            }
        }

        Text(
            text = activeAlarm.label,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )

        if (!activeAlarm.incomingNudgeBanner.isNullOrBlank()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = WakAlrmColors.Primary.copy(alpha = 0.22f)),
                border = BorderStroke(1.5.dp, WakAlrmColors.Primary),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Campaign, contentDescription = null, tint = WakAlrmColors.Primary)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = activeAlarm.incomingNudgeBanner,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }

        if (!activeAlarm.timedOutNotice.isNullOrBlank()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = WakAlrmColors.StatusOversleeping.copy(alpha = 0.2f)),
                border = BorderStroke(1.dp, WakAlrmColors.StatusOversleeping),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = WakAlrmColors.StatusOversleeping)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = activeAlarm.timedOutNotice,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White
                    )
                }
            }
        }

        when {
            activeAlarm.status == AlarmStatus.SCHEDULED -> {
                Card(
                    colors = CardDefaults.cardColors(containerColor = WakAlrmColors.Surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = WakAlrmColors.Primary)
                        Text("Waiting for scheduler to trigger alarm...", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }

            activeAlarm.status.isRingingOrOversleeping() -> {
                Card(
                    colors = CardDefaults.cardColors(containerColor = activeAlarm.status.statusColor().copy(alpha = 0.16f)),
                    border = BorderStroke(2.dp, activeAlarm.status.statusColor()),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = activeAlarm.status.statusColor(),
                            modifier = Modifier.size(64.dp)
                        )
                        Text(
                            text = when (activeAlarm.status) {
                                AlarmStatus.RINGING -> "WAKE UP!"
                                AlarmStatus.OVERSLEEPING -> "YOU ARE OVERSLEEPING!"
                                AlarmStatus.CRITICAL_OVERSLEEP -> "CRITICAL OVERSLEEP!"
                                else -> "WAKE UP!"
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            text = "Tap Start Solving to mute the alarm and prove you're awake.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = WakAlrmColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Optional puzzle selector for easy Demo rehearsal
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Challenge Type (optional)",
                        style = MaterialTheme.typography.labelMedium,
                        color = WakAlrmColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = selectedPuzzlePreference == null,
                            onClick = { selectedPuzzlePreference = null },
                            label = { Text("Random") }
                        )
                        FilterChip(
                            selected = selectedPuzzlePreference == ChallengeType.QUICK_MATH,
                            onClick = { selectedPuzzlePreference = ChallengeType.QUICK_MATH },
                            label = { Text("Quick Math") }
                        )
                        FilterChip(
                            selected = selectedPuzzlePreference == ChallengeType.MINI_SUDOKU,
                            onClick = { selectedPuzzlePreference = ChallengeType.MINI_SUDOKU },
                            label = { Text("4x4 Sudoku") }
                        )
                        FilterChip(
                            selected = selectedPuzzlePreference == ChallengeType.MEMORY_SEQUENCE,
                            onClick = { selectedPuzzlePreference = ChallengeType.MEMORY_SEQUENCE },
                            label = { Text("Memory") }
                        )
                    }
                }

                Button(
                    onClick = { onStartSolving(selectedPuzzlePreference) },
                    enabled = !isLoading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WakAlrmColors.Primary,
                        contentColor = WakAlrmColors.OnPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            color = WakAlrmColors.OnPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(24.dp)
                        )
                    } else {
                        Icon(Icons.Default.AlarmOn, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "START SOLVING (Mute Alarm)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    }
                }

                TextButton(onClick = onClose) {
                    Text("Minimize to Group Board")
                }
            }

            activeAlarm.status == AlarmStatus.SOLVING -> {
                // Idle trap countdown banner
                val warningColor = if (remainingIdleSec <= 5) WakAlrmColors.StatusOversleeping else WakAlrmColors.StatusSolving
                Card(
                    colors = CardDefaults.cardColors(containerColor = warningColor.copy(alpha = 0.2f)),
                    border = BorderStroke(1.dp, warningColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Alarm muted while solving",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White
                        )
                        Text(
                            text = "Idle reset in ${remainingIdleSec}s",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = warningColor
                        )
                    }
                }

                if (!activeAlarm.feedbackMessage.isNullOrBlank()) {
                    Text(
                        text = activeAlarm.feedbackMessage,
                        color = WakAlrmColors.StatusOversleeping,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                when (val payload = activeAlarm.payload) {
                    is ParsedChallengePayload.QuickMath -> {
                        QuickMathPuzzleView(
                            attemptKey = activeAlarm.attemptId ?: activeAlarm.instanceId,
                            payload = payload,
                            isLoading = isLoading,
                            onInteraction = onPuzzleInteraction,
                            onSubmit = { answers ->
                                onSubmitAnswer(
                                    SubmitAnswerRequest(
                                        challengeType = ChallengeType.QUICK_MATH,
                                        answers = answers
                                    )
                                )
                            }
                        )
                    }

                    is ParsedChallengePayload.MiniSudoku -> {
                        MiniSudokuPuzzleView(
                            attemptKey = activeAlarm.attemptId ?: activeAlarm.instanceId,
                            payload = payload,
                            isLoading = isLoading,
                            onInteraction = onPuzzleInteraction,
                            onSubmit = { grid ->
                                onSubmitAnswer(
                                    SubmitAnswerRequest(
                                        challengeType = ChallengeType.MINI_SUDOKU,
                                        grid = grid
                                    )
                                )
                            }
                        )
                    }

                    is ParsedChallengePayload.MemorySequence -> {
                        MemorySequencePuzzleView(
                            attemptKey = activeAlarm.attemptId ?: activeAlarm.instanceId,
                            payload = payload,
                            isLoading = isLoading,
                            onInteraction = onPuzzleInteraction,
                            onSubmit = { seq ->
                                onSubmitAnswer(
                                    SubmitAnswerRequest(
                                        challengeType = ChallengeType.MEMORY_SEQUENCE,
                                        sequence = seq
                                    )
                                )
                            }
                        )
                    }

                    null -> {
                        CircularProgressIndicator(color = WakAlrmColors.Primary)
                        Text("Loading wake-up puzzle...")
                    }
                }
            }

            activeAlarm.status == AlarmStatus.AWAKE -> {
                Card(
                    colors = CardDefaults.cardColors(containerColor = WakAlrmColors.StatusAwake.copy(alpha = 0.2f)),
                    border = BorderStroke(2.dp, WakAlrmColors.StatusAwake),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = WakAlrmColors.StatusAwake,
                            modifier = Modifier.size(72.dp)
                        )
                        Text(
                            text = "You're Awake!",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = activeAlarm.feedbackMessage ?: "Your group board now shows you as AWAKE.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = WakAlrmColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = onClose,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Back to Live Group Board")
                        }
                    }
                }
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            Text(
                text = errorMessage,
                color = WakAlrmColors.StatusOversleeping,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun QuickMathPuzzleView(
    attemptKey: String,
    payload: ParsedChallengePayload.QuickMath,
    isLoading: Boolean,
    onInteraction: () -> Unit,
    onSubmit: (List<Int>) -> Unit
) {
    val inputs = remember(attemptKey) {
        mutableStateListOf<String>().apply { repeat(payload.questions.size) { add("") } }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = WakAlrmColors.Surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Quick Math Challenge", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            payload.questions.forEachIndexed { idx, q ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${q.formattedExpression()} =",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = inputs.getOrElse(idx) { "" },
                        onValueChange = { raw ->
                            val filtered = raw.filterIndexed { i, ch ->
                                ch.isDigit() || (i == 0 && ch == '-')
                            }
                            if (idx < inputs.size) {
                                inputs[idx] = filtered
                                onInteraction()
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(120.dp)
                    )
                }
            }

            val parsedAnswers = inputs.map { it.toIntOrNull() }
            Button(
                onClick = { onSubmit(parsedAnswers.filterNotNull()) },
                enabled = !isLoading && parsedAnswers.size == payload.questions.size && parsedAnswers.all { it != null },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text("Submit Math Answers", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun MiniSudokuPuzzleView(
    attemptKey: String,
    payload: ParsedChallengePayload.MiniSudoku,
    isLoading: Boolean,
    onInteraction: () -> Unit,
    onSubmit: (List<List<Int>>) -> Unit
) {
    val board = remember(attemptKey) {
        mutableStateListOf<Int>().apply {
            for (r in 0 until 4) {
                for (c in 0 until 4) {
                    add(payload.puzzle[r][c])
                }
            }
        }
    }
    var selectedCell by remember(attemptKey) { mutableIntStateOf(-1) }

    Card(
        colors = CardDefaults.cardColors(containerColor = WakAlrmColors.Surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("4x4 Mini-Sudoku", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                text = "Tap an empty cell to cycle 1–4, or select a cell and tap a digit below.",
                style = MaterialTheme.typography.bodySmall,
                color = WakAlrmColors.TextSecondary,
                textAlign = TextAlign.Center
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (r in 0 until 4) {
                    if (r == 2) Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (c in 0 until 4) {
                            if (c == 2) Spacer(modifier = Modifier.width(6.dp))
                            val idx = r * 4 + c
                            val isClue = payload.puzzle[r][c] != 0
                            val value = board[idx]
                            val isSelected = selectedCell == idx

                            Box(
                                modifier = Modifier
                                    .size(58.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        when {
                                            isClue -> WakAlrmColors.SurfaceVariant
                                            isSelected -> WakAlrmColors.Primary.copy(alpha = 0.3f)
                                            else -> WakAlrmColors.Background
                                        }
                                    )
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) WakAlrmColors.Primary else WakAlrmColors.SurfaceVariant,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable(enabled = !isClue) {
                                        selectedCell = idx
                                        board[idx] = (board[idx] + 1) % 5
                                        onInteraction()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (value == 0) "" else value.toString(),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = if (isClue) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    color = if (isClue) WakAlrmColors.TextPrimary else WakAlrmColors.Primary
                                )
                            }
                        }
                    }
                }
            }

            // Quick digit bar
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (1..4).forEach { digit ->
                    OutlinedButton(
                        onClick = {
                            if (selectedCell in 0..15) {
                                val r = selectedCell / 4
                                val c = selectedCell % 4
                                if (payload.puzzle[r][c] == 0) {
                                    board[selectedCell] = digit
                                    onInteraction()
                                }
                            }
                        }
                    ) {
                        Text("$digit")
                    }
                }
            }

            val allFilled = board.all { it in 1..4 }
            Button(
                onClick = {
                    val grid = (0 until 4).map { r ->
                        (0 until 4).map { c -> board[r * 4 + c] }
                    }
                    onSubmit(grid)
                },
                enabled = !isLoading && allFilled,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text("Submit Sudoku Grid", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemorySequencePuzzleView(
    attemptKey: String,
    payload: ParsedChallengePayload.MemorySequence,
    isLoading: Boolean,
    onInteraction: () -> Unit,
    onSubmit: (List<String>) -> Unit
) {
    var showingPattern by remember(attemptKey) { mutableStateOf(true) }
    var countdown by remember(attemptKey) { mutableIntStateOf(4) }
    val recalled = remember(attemptKey) { mutableStateListOf<String>() }

    LaunchedEffect(attemptKey, showingPattern) {
        if (showingPattern) {
            countdown = 4
            while (countdown > 0) {
                delay(1000L)
                countdown -= 1
            }
            showingPattern = false
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = WakAlrmColors.Surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Memory Sequence", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            if (showingPattern) {
                Text(
                    text = "Memorize this sequence (${countdown}s):",
                    style = MaterialTheme.typography.bodyMedium,
                    color = WakAlrmColors.Primary
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    payload.sequence.forEachIndexed { i, token ->
                        Surface(
                            color = paletteColor(token),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = "${i + 1}. $token",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
                OutlinedButton(onClick = { showingPattern = false }) {
                    Text("Ready to Recall Now")
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Tap ${payload.sequence.size} items in order:", style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = {
                        showingPattern = true
                        onInteraction()
                    }) {
                        Text("Peek")
                    }
                }

                // Current recalled sequence
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (recalled.isEmpty()) {
                        Text("(none selected yet)", color = WakAlrmColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                    } else {
                        recalled.forEachIndexed { i, item ->
                            Surface(
                                color = paletteColor(item).copy(alpha = 0.85f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "${i + 1}. $item",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                // Palette buttons
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    payload.palette.forEach { token ->
                        Button(
                            onClick = {
                                if (recalled.size < payload.sequence.size) {
                                    recalled.add(token)
                                    onInteraction()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = paletteColor(token),
                                contentColor = Color.White
                            ),
                            enabled = recalled.size < payload.sequence.size
                        ) {
                            Text(token, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            if (recalled.isNotEmpty()) {
                                recalled.removeAt(recalled.lastIndex)
                                onInteraction()
                            }
                        },
                        enabled = recalled.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Undo")
                    }
                    OutlinedButton(
                        onClick = {
                            recalled.clear()
                            onInteraction()
                        },
                        enabled = recalled.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Clear")
                    }
                }

                Button(
                    onClick = { onSubmit(recalled.toList()) },
                    enabled = !isLoading && recalled.size == payload.sequence.size,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text("Submit Sequence", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun paletteColor(token: String): Color = when (token.uppercase()) {
    "RED" -> Color(0xFFDC2626)
    "BLUE" -> Color(0xFF2563EB)
    "GREEN" -> Color(0xFF16A34A)
    "YELLOW", "AMBER" -> Color(0xFFD97706)
    "PURPLE" -> Color(0xFF7C3AED)
    "ORANGE" -> Color(0xFFEA580C)
    else -> Color(0xFF475569)
}

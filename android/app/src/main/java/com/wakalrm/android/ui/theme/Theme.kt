package com.wakalrm.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.wakalrm.android.data.AlarmStatus

object WakAlrmColors {
    val Background = Color(0xFF0F172A)
    val Surface = Color(0xFF1E293B)
    val SurfaceVariant = Color(0xFF334155)
    val Primary = Color(0xFFF59E0B)
    val OnPrimary = Color(0xFF0F172A)
    val Secondary = Color(0xFF38BDF8)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)

    val StatusScheduled = Color(0xFF64748B)
    val StatusRinging = Color(0xFFF59E0B)
    val StatusOversleeping = Color(0xFFEF4444)
    val StatusCritical = Color(0xFFB91C1C)
    val StatusSolving = Color(0xFF8B5CF6)
    val StatusAwake = Color(0xFF10B981)
}

fun AlarmStatus?.statusColor(): Color = when (this) {
    AlarmStatus.SCHEDULED -> WakAlrmColors.StatusScheduled
    AlarmStatus.RINGING -> WakAlrmColors.StatusRinging
    AlarmStatus.OVERSLEEPING -> WakAlrmColors.StatusOversleeping
    AlarmStatus.CRITICAL_OVERSLEEP -> WakAlrmColors.StatusCritical
    AlarmStatus.SOLVING -> WakAlrmColors.StatusSolving
    AlarmStatus.AWAKE -> WakAlrmColors.StatusAwake
    null -> WakAlrmColors.SurfaceVariant
}

fun AlarmStatus?.displayLabel(): String = when (this) {
    AlarmStatus.SCHEDULED -> "SCHEDULED"
    AlarmStatus.RINGING -> "RINGING"
    AlarmStatus.OVERSLEEPING -> "OVERSLEEPING"
    AlarmStatus.CRITICAL_OVERSLEEP -> "CRITICAL (>5m)"
    AlarmStatus.SOLVING -> "SOLVING PUZZLE"
    AlarmStatus.AWAKE -> "AWAKE"
    null -> "NO ALARM"
}

private val WakAlrmDarkScheme = darkColorScheme(
    primary = WakAlrmColors.Primary,
    onPrimary = WakAlrmColors.OnPrimary,
    secondary = WakAlrmColors.Secondary,
    onSecondary = Color(0xFF0F172A),
    background = WakAlrmColors.Background,
    onBackground = WakAlrmColors.TextPrimary,
    surface = WakAlrmColors.Surface,
    onSurface = WakAlrmColors.TextPrimary,
    surfaceVariant = WakAlrmColors.SurfaceVariant,
    onSurfaceVariant = WakAlrmColors.TextSecondary,
    error = WakAlrmColors.StatusOversleeping,
    onError = Color.White
)

@Composable
fun WakAlrmTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WakAlrmDarkScheme,
        content = content
    )
}

package com.margycode.hush.ui

import android.text.format.DateUtils
import androidx.compose.ui.graphics.Color
import com.margycode.hush.core.AppState
import com.margycode.hush.core.BreventMethod
import com.margycode.hush.core.HibernateMode
import com.margycode.hush.ui.theme.AccentColors

fun formatUptime(seconds: Long): String {
    if (seconds <= 0) return "—"
    val days = seconds / 86_400
    val hours = (seconds % 86_400) / 3_600
    val minutes = (seconds % 3_600) / 60
    return when {
        days > 0 -> "${days}d ${hours}h"
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m"
        else -> "${seconds}s"
    }
}

fun relativeTime(at: Long): String {
    if (at <= 0) return "never"
    return DateUtils.getRelativeTimeSpanString(
        at,
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()
}

fun formatDurationMs(ms: Long): String {
    if (ms <= 0) return "—"
    val min = ms / 60_000
    return when {
        min >= 60 -> "${min / 60}h ${min % 60}m"
        min > 0 -> "${min}m"
        else -> "${ms / 1000}s"
    }
}

fun methodLabel(method: BreventMethod): String = when (method) {
    BreventMethod.STANDBY_THEN_STOP -> "Standby, then force-stop"
    BreventMethod.STANDBY_ONLY -> "Standby only"
    BreventMethod.FORCE_STOP_ONLY -> "Force-stop only"
}

fun methodShort(method: BreventMethod): String = when (method) {
    BreventMethod.STANDBY_THEN_STOP -> "Standby → stop"
    BreventMethod.STANDBY_ONLY -> "Standby"
    BreventMethod.FORCE_STOP_ONLY -> "Force-stop"
}

fun stateLabel(state: AppState): String = when (state) {
    AppState.RUNNING -> "Running"
    AppState.TOP -> "In foreground"
    AppState.STANDBY -> "Hibernated"
    AppState.STOPPED -> "Stopped"
    AppState.IDLE -> "Idle"
}

fun stateColor(state: AppState): Color = when (state) {
    AppState.RUNNING -> AccentColors.running
    AppState.TOP -> AccentColors.running
    AppState.STANDBY -> AccentColors.standby
    AppState.STOPPED -> AccentColors.stopped
    AppState.IDLE -> AccentColors.idle
}

fun hibernateLabel(mode: HibernateMode): String = when (mode) {
    HibernateMode.STANDBY -> "Standby"
    HibernateMode.FORCE_STOP -> "Force-stopped"
}

fun governorModeLabel(mode: String): String = when (mode.uppercase()) {
    "AUTO" -> "Auto"
    "FORCE_NORMAL" -> "Normal"
    "FORCE_GAME" -> "Game"
    "UNKNOWN" -> "Unknown"
    else -> mode.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
}

fun opLabel(op: String): String = op
    .lowercase()
    .replace('_', ' ')
    .replaceFirstChar { it.uppercase() }

fun eventIconName(action: String): String = when (action) {
    "standby" -> "standby"
    "force_stop" -> "stop"
    "restore" -> "restore"
    "launch" -> "launch"
    else -> "info"
}

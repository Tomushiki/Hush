@file:OptIn(kotlin.ExperimentalStdlibApi::class)

package com.margycode.hush.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Launch
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.margycode.hush.BuildConfig
import com.margycode.hush.MainViewModel
import com.margycode.hush.core.BreventMethod
import com.margycode.hush.core.ConnectionState
import com.margycode.hush.ui.components.InfoCard
import com.margycode.hush.ui.components.MetricTile
import com.margycode.hush.ui.components.SectionHeader
import com.margycode.hush.ui.components.StatusDot
import com.margycode.hush.ui.theme.AccentColors

@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onOpenSetup: () -> Unit,
    onOpenDiagnostics: () -> Unit,
) {
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val dynamicColor by viewModel.dynamicColor.collectAsStateWithLifecycle()
    val eventNotifications by viewModel.eventNotifications.collectAsStateWithLifecycle()
    val startOnBoot by viewModel.startOnBoot.collectAsStateWithLifecycle()
    val keepAlive by viewModel.keepAlive.collectAsStateWithLifecycle()

    val online = connection == ConnectionState.ONLINE
    val usageAccess = viewModel.repository.hasUsageAccess()

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text(
                    "Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "Engine, hibernation rules and appearance",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item { EngineCard(viewModel, online, busy, onOpenSetup) }

        item { SectionHeader("Hibernation") }
        item {
            InfoCard {
                Text(
                    "Method",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "What the engine does to a tracked app once it is idle.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BreventMethod.entries.forEach { method ->
                        FilterChip(
                            selected = config.method == method,
                            onClick = { viewModel.updateMethod(method) },
                            label = { Text(methodLabel(method)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                TimeoutRow(
                    title = "Idle before standby",
                    subtitle = "Background time before the app is put to sleep",
                    minutes = config.backgroundTimeoutSec / 60,
                    range = 5..120,
                    step = 5,
                    default = 30,
                    onChange = { viewModel.updateBackgroundTimeout(it) },
                )
                Spacer(Modifier.height(12.dp))
                TimeoutRow(
                    title = "Idle before force-stop",
                    subtitle = "Only used by the standby-then-stop method",
                    minutes = config.standbyTimeoutSec / 60,
                    range = 5..240,
                    step = 5,
                    default = 60,
                    onChange = { viewModel.updateStandbyTimeout(it) },
                )
            }
        }
        item {
            InfoCard {
                SettingSwitch(
                    title = "Aggressive mode",
                    subtitle = "Shorten timeouts when the screen is off and the phone is idle",
                    checked = config.aggressive,
                    onCheckedChange = {
                        viewModel.updateConfig(config.copy(aggressive = it))
                    },
                )
                SettingSwitch(
                    title = "Hibernate on screen off",
                    subtitle = "Start the countdown as soon as the display turns off",
                    checked = config.breventOnScreenOff,
                    onCheckedChange = {
                        viewModel.updateConfig(config.copy(breventOnScreenOff = it))
                    },
                )
                SettingSwitch(
                    title = "Spare media apps",
                    subtitle = "Never hibernate apps that are playing audio or video",
                    checked = config.protectMedia,
                    onCheckedChange = {
                        viewModel.updateConfig(config.copy(protectMedia = it))
                    },
                )
            }
        }

        item { SectionHeader("Automation") }
        item {
            InfoCard {
                SettingSwitch(
                    title = "Keep engine alive",
                    subtitle = "Foreground monitor service that revives the daemon when it dies",
                    checked = keepAlive,
                    onCheckedChange = viewModel::setKeepAlive,
                )
                SettingSwitch(
                    title = "Start on boot",
                    subtitle = "Launch the engine after a reboot, using the last successful method",
                    checked = startOnBoot,
                    onCheckedChange = viewModel::setStartOnBoot,
                )
                SettingSwitch(
                    title = "Activity notifications",
                    subtitle = "Show a notification whenever an app is hibernated or restored",
                    checked = eventNotifications,
                    onCheckedChange = viewModel::setEventNotifications,
                )
            }
        }
        item {
            InfoCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Visibility,
                        contentDescription = null,
                        tint = if (usageAccess) AccentColors.running else AccentColors.warning,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Usage access",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            if (usageAccess) {
                                "Granted — last used and foreground time are available."
                            } else {
                                "Not granted — app statistics stay hidden."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = viewModel::openUsageAccess) {
                        Text(if (usageAccess) "Manage" else "Grant")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.BatterySaver,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Battery optimization",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "Allow Hush to keep the monitor service running.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = viewModel::openBatteryOptimization) {
                        Text("Open")
                    }
                }
            }
        }

        item { SectionHeader("Appearance") }
        item {
            InfoCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.DarkMode, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Theme",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("System", "Light", "Dark").forEachIndexed { index, label ->
                        FilterChip(
                            selected = themeMode == index,
                            onClick = { viewModel.setThemeMode(index) },
                            label = { Text(label) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                SettingSwitch(
                    title = "Dynamic colour",
                    subtitle = "Follow the wallpaper palette on Android 12 and newer",
                    checked = dynamicColor,
                    onCheckedChange = viewModel::setDynamicColor,
                )
            }
        }

        item {
            InfoCard {
                RowActionRow(
                    icon = Icons.Rounded.BugReport,
                    title = "Diagnostics",
                    subtitle = "Engine PID, governor state, raw events and commands",
                    onClick = onOpenDiagnostics,
                )
                RowActionRow(
                    icon = Icons.Rounded.Terminal,
                    title = "Setup guide",
                    subtitle = "Root and ADB launch instructions",
                    onClick = onOpenSetup,
                )
                RowActionRow(
                    icon = Icons.Rounded.Palette,
                    title = "Apps",
                    subtitle = "${viewModel.apps.value.size} packages installed",
                    onClick = { viewModel.navigate(com.margycode.hush.Destination.APPS) },
                )
            }
        }

        item {
            InfoCard(container = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Hush ${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "Hibernation companion for CoreGovernor · derived from Brevent 2.4.11 (WTFPL)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Brevent's original package, icon and protocol are not reused. Hush talks to " +
                        "its own daemon over a token-protected loopback socket and only uses public " +
                        "shell commands (am set-inactive, am force-stop, cmd appops).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = viewModel::openGovernor) {
                        Icon(
                            Icons.Rounded.Launch,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("CoreGovernor")
                    }
                    TextButton(onClick = onOpenDiagnostics) {
                        Text("Copy diagnostics")
                    }
                }
            }
        }
    }
}

@Composable
private fun EngineCard(
    viewModel: MainViewModel,
    online: Boolean,
    busy: Boolean,
    onOpenSetup: () -> Unit,
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    InfoCard(
        container = if (online) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(if (online) AccentColors.running else AccentColors.stopped, size = 10.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (online) "Engine online" else "Engine offline",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (online) {
                        "${status.server?.mode ?: "?"} · pid ${status.server?.pid ?: 0} · " +
                            "up ${formatUptime(status.uptimeSec)}"
                    } else {
                        viewModel.lastError.value ?: "Start the daemon to resume hibernation."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusDot(
                if (online) AccentColors.running else AccentColors.idle,
                size = 8.dp,
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (online) {
                OutlinedButton(
                    onClick = { viewModel.restartServer() },
                    enabled = !busy,
                ) {
                    Icon(
                        Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Restart")
                }
                OutlinedButton(
                    onClick = { viewModel.stopServer() },
                    enabled = !busy,
                ) {
                    Icon(
                        Icons.Rounded.StopCircle,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Stop")
                }
            } else {
                Button(
                    onClick = { viewModel.connectWithRoot() },
                    enabled = !busy,
                ) {
                    Icon(
                        Icons.Rounded.PowerSettingsNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (busy) "Starting…" else "Start with root")
                }
                TextButton(onClick = onOpenSetup) {
                    Icon(
                        Icons.Rounded.CloudOff,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("ADB")
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile(
                value = status.brevent.size.toString(),
                label = "tracked",
                modifier = Modifier.weight(1f),
            )
            MetricTile(
                value = status.priority.size.toString(),
                label = "spared",
                modifier = Modifier.weight(1f),
                accent = AccentColors.standby,
            )
            MetricTile(
                value = status.hibernated.size.toString(),
                label = "resting",
                modifier = Modifier.weight(1f),
                accent = AccentColors.governor,
            )
        }
    }
}

@Composable
private fun TimeoutRow(
    title: String,
    subtitle: String,
    minutes: Int,
    range: IntRange,
    step: Int,
    default: Int,
    onChange: (Int) -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Text(
                    "$minutes min",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(
                onClick = { onChange((minutes - step).coerceAtLeast(range.first)) },
                enabled = minutes > range.first,
            ) { Text("−") }
            TextButton(
                onClick = { onChange((minutes + step).coerceAtMost(range.last)) },
                enabled = minutes < range.last,
            ) { Text("+") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { onChange(default) }) {
                Text("Default")
            }
        }
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun RowActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = androidx.compose.ui.graphics.Color.Transparent,
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

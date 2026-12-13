package com.margycode.hush.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Launch
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.margycode.hush.BuildConfig
import com.margycode.hush.MainViewModel
import com.margycode.hush.core.ConnectionState
import com.margycode.hush.core.Protocol
import com.margycode.hush.ui.components.InfoCard
import com.margycode.hush.ui.components.SectionHeader
import com.margycode.hush.ui.components.StatusDot
import com.margycode.hush.ui.theme.AccentColors

@Composable
fun DiagnosticsScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onOpenSetup: () -> Unit,
) {
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val events by viewModel.events.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()

    val online = connection == ConnectionState.ONLINE
    val server = status.server
    val governor = status.governor
    val adbShell = remember { viewModel.adbShellCommand() }
    val adbRaw = remember { viewModel.adbCommand() }
    val report = remember(connection, status, events) { viewModel.diagnosticsText() }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "Diagnostics",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "What the engine sees right now",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { viewModel.copy("diagnostics", report) }) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy report")
                }
            }
        }

        item {
            InfoCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(if (online) AccentColors.running else AccentColors.stopped, size = 10.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        connection.name.lowercase().replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "app ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(10.dp))
                KeyValue("mode", server?.mode ?: "—")
                KeyValue("pid", if (server != null) server.pid.toString() else "—")
                KeyValue("uid", if (server != null) server.uid.toString() else "—")
                KeyValue("port", "${server?.port ?: Protocol.PORT} · protocol v${Protocol.VERSION}")
                KeyValue("uptime", formatUptime(status.uptimeSec))
                KeyValue("started", relativeTime(server?.startedAt ?: 0L))
                KeyValue("screen", if (status.screenOn) "on" else "off")
                KeyValue("foreground", status.foreground ?: "none")
                KeyValue(
                    "media",
                    if (status.media.isEmpty()) "none" else status.media.joinToString(", "),
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (online) {
                        OutlinedButton(
                            onClick = { viewModel.restartServer() },
                            enabled = !busy,
                        ) { Text("Restart") }
                        OutlinedButton(
                            onClick = { viewModel.stopServer() },
                            enabled = !busy,
                        ) { Text("Stop") }
                    } else {
                        Button(onClick = { viewModel.connectWithRoot() }, enabled = !busy) {
                            Icon(
                                Icons.Rounded.PowerSettingsNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Start")
                        }
                    }
                    TextButton(onClick = onOpenSetup) { Text("Setup guide") }
                }
            }
        }

        item { SectionHeader("CoreGovernor") }
        item {
            InfoCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (governor.installed) "Installed" else "Not installed",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "com.aistudio.coregovernor.mt6789",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    StatusDot(
                        when {
                            !governor.installed -> AccentColors.idle
                            governor.running && governor.governorActive -> AccentColors.running
                            governor.running -> AccentColors.warning
                            else -> AccentColors.idle
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
                KeyValue("running", if (governor.running) "yes" else "no")
                KeyValue("pid", if (governor.pid > 0) governor.pid.toString() else "—")
                KeyValue("mode override", governorModeLabel(governor.modeOverride))
                KeyValue("governor sysfs", if (governor.governorActive) "active" else "not detected")
                KeyValue("config readable", if (governor.configReadable) "yes" else "no")
                Spacer(Modifier.height(8.dp))
                Text(
                    "Hush only reads CoreGovernor's config to show the active mode. It never " +
                        "writes frequencies or governor values.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { viewModel.openGovernor() }, enabled = governor.installed) {
                    Icon(
                        Icons.Rounded.Launch,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Open CoreGovernor")
                }
            }
        }

        item { SectionHeader("Counters") }
        item {
            InfoCard {
                KeyValue("standby actions", status.stats.totalStandby.toString())
                KeyValue("force-stops", status.stats.totalForceStop.toString())
                KeyValue("restores", status.stats.totalRestore.toString())
                KeyValue("last action", relativeTime(status.stats.lastActionAt))
                KeyValue("processes seen", status.processes.size.toString())
                KeyValue("hibernated now", status.hibernated.size.toString())
                Spacer(Modifier.height(8.dp))
                Text(
                    "Method: ${methodLabel(status.config.method)} · " +
                        "standby ${status.config.standbyTimeoutSec / 60} min · " +
                        "background ${status.config.backgroundTimeoutSec / 60} min",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item { SectionHeader("Launch commands") }
        item {
            InfoCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Terminal, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Run once over ADB, no root needed",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.height(8.dp))
                CommandBlock(adbShell ?: adbRaw)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { viewModel.copy("ADB script", adbShell ?: adbRaw) }) {
                        Icon(
                            Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Copy script")
                    }
                    TextButton(onClick = { viewModel.copy("app_process command", adbRaw) }) {
                        Icon(
                            Icons.Rounded.Terminal,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Copy raw")
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = "Recent events",
                actionLabel = if (events.isNotEmpty()) "Clear" else null,
                onAction = if (events.isNotEmpty()) {
                    { viewModel.clearEvents() }
                } else {
                    null
                },
            )
        }
        if (events.isEmpty()) {
            item {
                InfoCard {
                    Text(
                        "No events recorded yet.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Hibernations, restores and governor probes appear here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(events.size) { index ->
                val event = events[index]
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                event.action.replace('_', ' '),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = when (event.action) {
                                    "standby" -> AccentColors.standby
                                    "force_stop" -> AccentColors.stopped
                                    "restore" -> AccentColors.running
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                relativeTime(event.at),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (event.packageName.isNotEmpty()) {
                            Text(
                                event.packageName,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (event.message.isNotEmpty()) {
                            Text(
                                event.message,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        item { SectionHeader("Raw report") }
        item {
            InfoCard {
                SelectionContainer {
                    Text(
                        report,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { viewModel.copy("diagnostics", report) }) {
                        Icon(
                            Icons.Rounded.Send,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Copy report")
                    }
                    TextButton(onClick = { viewModel.clearEvents() }) {
                        Icon(
                            Icons.Rounded.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Clear activity")
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "State is stored in ${Protocol.SERVER_STATE}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.StopCircle,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Logs: ${Protocol.SERVER_LOG}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyValue(key: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            key,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(120.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun CommandBlock(command: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        SelectionContainer {
            Text(
                command,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0f))
                    .padding(12.dp),
            )
        }
    }
}

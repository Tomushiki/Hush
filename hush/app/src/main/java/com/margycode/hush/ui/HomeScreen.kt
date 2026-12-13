package com.margycode.hush.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Launch
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.margycode.hush.Destination
import com.margycode.hush.BuildConfig
import com.margycode.hush.MainViewModel
import com.margycode.hush.core.ConnectionState
import com.margycode.hush.core.ServerEvent
import com.margycode.hush.ui.components.InfoCard
import com.margycode.hush.ui.components.MetricTile
import com.margycode.hush.ui.components.SectionHeader
import com.margycode.hush.ui.components.StatusDot
import com.margycode.hush.ui.theme.AccentColors

@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    onOpenSetup: () -> Unit,
) {
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val events by viewModel.events.collectAsStateWithLifecycle()
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    val brevent by viewModel.brevent.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val lastError by viewModel.lastError.collectAsStateWithLifecycle()
    val governorInstalled = remember { viewModel.repository.governorInstalled() }

    val online = connection == ConnectionState.ONLINE
    val labels = remember(apps) { apps.associate { it.packageName to it.label } }
    val todayStart = remember {
        val calendar = java.util.Calendar.getInstance()
        calendar.set(java.util.Calendar.HOUR_OF_DAY, 0)
        calendar.set(java.util.Calendar.MINUTE, 0)
        calendar.set(java.util.Calendar.SECOND, 0)
        calendar.set(java.util.Calendar.MILLISECOND, 0)
        calendar.timeInMillis
    }
    val todayActions = events.count {
        it.at >= todayStart && (it.action == "standby" || it.action == "force_stop")
    }
    val runningTracked = status.processes.keys.count { it in brevent }
    val hibernated = status.hibernated.size

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            HomeHeader(onOpenDiagnostics = { viewModel.navigate(Destination.DIAGNOSTICS) })
        }
        item {
            HeroCard(
                online = online,
                connecting = connection == ConnectionState.CONNECTING,
                mode = status.server?.mode,
                uptime = formatUptime(status.uptimeSec),
                method = methodShort(config.method),
                error = lastError,
                busy = busy,
                onHibernate = { viewModel.hibernateNow() },
                onRestore = { viewModel.restoreAll() },
                onStart = { viewModel.connectWithRoot() },
                onSetup = onOpenSetup,
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricTile(
                    value = brevent.size.toString(),
                    label = "tracked apps",
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    value = runningTracked.toString(),
                    label = "awake",
                    modifier = Modifier.weight(1f),
                    accent = AccentColors.running,
                )
                MetricTile(
                    value = todayActions.toString(),
                    label = "rested today",
                    modifier = Modifier.weight(1f),
                    accent = AccentColors.standby,
                )
            }
        }
        if (!online) {
            item {
                SetupCard(
                    needsAdb = connection == ConnectionState.NEEDS_ADB,
                    onStart = { viewModel.connectWithRoot() },
                    onSetup = onOpenSetup,
                )
            }
        }
        item {
            GovernorCard(
                installed = status.governor.installed || governorInstalled,
                running = status.governor.running,
                active = status.governor.governorActive,
                mode = status.governor.modeOverride,
                onOpen = { viewModel.openGovernor() },
            )
        }
        item {
            SectionHeader(
                title = "Recent activity",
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
                EmptyActivityCard(online = online, hibernated = hibernated)
            }
        } else {
            items(events.take(6).size) { index ->
                val event = events[index]
                ActivityRow(
                    event = event,
                    label = labels[event.packageName] ?: event.packageName,
                )
            }
        }
        item {
            Text(
                text = "Hush ${BuildConfig.VERSION_NAME} · derived from Brevent, built for CoreGovernor",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun HomeHeader(onOpenDiagnostics: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.tertiary,
                        ),
                    ),
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Bedtime,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = "Hush",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Hibernation companion",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onOpenDiagnostics) {
            Icon(Icons.Rounded.BugReport, contentDescription = "Diagnostics")
        }
    }
}

@Composable
private fun HeroCard(
    online: Boolean,
    connecting: Boolean,
    mode: String?,
    uptime: String,
    method: String,
    error: String?,
    busy: Boolean,
    onHibernate: () -> Unit,
    onRestore: () -> Unit,
    onStart: () -> Unit,
    onSetup: () -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1300),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse-alpha",
    )
    val gradient = Brush.linearGradient(
        listOf(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        ),
    )
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(gradient)
                .padding(22.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(9.dp)
                        .alpha(if (online) pulse else 1f)
                        .background(
                            if (online) AccentColors.running else AccentColors.stopped,
                            CircleShape,
                        ),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (online) "ENGINE ONLINE" else if (connecting) "CONNECTING" else "ENGINE OFFLINE",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(Modifier.weight(1f))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.45f),
                ) {
                    Text(
                        text = when (mode) {
                            "root" -> "root"
                            "adb" -> "adb"
                            else -> "—"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = if (online) "Everything is quiet." else "The engine is asleep.",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (online) {
                    "$method · up $uptime"
                } else {
                    error ?: "Start the daemon to hibernate background apps."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
            )
            Spacer(Modifier.height(20.dp))
            if (online) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onHibernate,
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            contentColor = MaterialTheme.colorScheme.primaryContainer,
                        ),
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primaryContainer,
                            )
                        } else {
                            Icon(Icons.Rounded.Bedtime, contentDescription = null)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("Hibernate now")
                    }
                    OutlinedButton(
                        onClick = onRestore,
                        enabled = !busy,
                    ) {
                        Icon(Icons.Rounded.Restore, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Restore")
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onStart,
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            contentColor = MaterialTheme.colorScheme.primaryContainer,
                        ),
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primaryContainer,
                            )
                        } else {
                            Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("Start engine")
                    }
                    TextButton(onClick = onSetup) {
                        Text("Setup guide", color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
            if (busy) {
                Spacer(Modifier.height(14.dp))
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.2f),
                )
            }
        }
    }
}

@Composable
private fun SetupCard(
    needsAdb: Boolean,
    onStart: () -> Unit,
    onSetup: () -> Unit,
) {
    InfoCard(container = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (needsAdb) "Root unavailable" else "Daemon not reachable",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = if (needsAdb) {
                        "Launch once over ADB, or grant root to Hush."
                    } else {
                        "Start the engine to resume hibernation."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onStart) { Text("Try root") }
            TextButton(onClick = onSetup) { Text("ADB setup") }
        }
    }
}

@Composable
private fun GovernorCard(
    installed: Boolean,
    running: Boolean,
    active: Boolean,
    mode: String,
    onOpen: () -> Unit,
) {
    InfoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(42.dp)
                    .background(AccentColors.governor.copy(alpha = 0.16f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Speed,
                    contentDescription = null,
                    tint = AccentColors.governor,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "CoreGovernor",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = when {
                        !installed -> "Not installed"
                        running -> "${governorModeLabel(mode)} mode · frequency engine live"
                        else -> "Installed · engine idle"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusDot(
                color = when {
                    !installed -> AccentColors.idle
                    running && active -> AccentColors.running
                    running -> AccentColors.warning
                    else -> AccentColors.idle
                },
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Hush rests background apps; CoreGovernor owns CPU and GPU " +
                "frequencies. They work on different layers and never fight over sysfs.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onOpen, enabled = installed) {
            Icon(Icons.Rounded.Launch, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (installed) "Open CoreGovernor" else "Package not found")
        }
    }
}

@Composable
private fun EmptyActivityCard(online: Boolean, hibernated: Int) {
    InfoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(38.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (online) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = if (online) AccentColors.running else AccentColors.warning,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    if (online) "No events yet" else "Waiting for the engine",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (online) {
                        "$hibernated apps are currently resting. Actions will show up here."
                    } else {
                        "Start the daemon to see hibernation events."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ActivityRow(event: ServerEvent, label: String) {
    val icon = eventIcon(event.action)
    val tint = when (event.action) {
        "standby" -> AccentColors.standby
        "force_stop" -> AccentColors.stopped
        "restore" -> AccentColors.running
        "launch" -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f),
                RoundedCornerShape(16.dp),
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(34.dp)
                .background(tint.copy(alpha = 0.15f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            Text(
                event.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            relativeTime(event.at),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun eventIcon(action: String): ImageVector = when (action) {
    "standby" -> Icons.Rounded.Bedtime
    "force_stop" -> Icons.Rounded.StopCircle
    "restore" -> Icons.Rounded.Restore
    "launch" -> Icons.Rounded.Launch
    else -> Icons.Rounded.Bolt
}

@file:OptIn(kotlin.ExperimentalStdlibApi::class)

package com.margycode.hush.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Launch
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.margycode.hush.MainViewModel
import com.margycode.hush.core.AppConfig
import com.margycode.hush.core.AppFilter
import com.margycode.hush.core.AppKind
import com.margycode.hush.core.AppOpsEntry
import com.margycode.hush.core.AppSort
import com.margycode.hush.core.AppState
import com.margycode.hush.core.AppView
import com.margycode.hush.core.BreventConfig
import com.margycode.hush.core.BreventMethod
import com.margycode.hush.core.ConnectionState
import com.margycode.hush.ui.components.AppIcon
import com.margycode.hush.ui.components.InfoCard
import com.margycode.hush.ui.components.StatusDot
import com.margycode.hush.ui.theme.AccentColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen(viewModel: MainViewModel) {
    val views by viewModel.appViews.collectAsStateWithLifecycle()
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()

    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(AppFilter.ALL) }
    var kind by rememberSaveable { mutableStateOf(AppKind.USER) }
    var sort by rememberSaveable { mutableStateOf(AppSort.NAME) }
    var sortMenu by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var detailPackage by remember { mutableStateOf<String?>(null) }

    val usageAccess = remember(views, status) { viewModel.repository.hasUsageAccess() }
    val online = connection == ConnectionState.ONLINE
    val appConfigs by viewModel.appConfigs.collectAsStateWithLifecycle()

    val filtered = remember(views, query, filter, kind, sort) {
        views.asSequence()
            .filter { view ->
                when (kind) {
                    AppKind.USER -> !view.app.system
                    AppKind.SYSTEM -> view.app.system
                    AppKind.ALL -> true
                }
            }
            .filter { view ->
                when (filter) {
                    AppFilter.ALL -> true
                    AppFilter.RUNNING -> view.running
                    AppFilter.HIBERNATED ->
                        view.state == AppState.STANDBY || view.state == AppState.STOPPED

                    AppFilter.TRACKED -> view.tracked
                    AppFilter.PROTECTED -> view.protected
                }
            }
            .filter { view ->
                query.isBlank() ||
                    view.app.label.contains(query, ignoreCase = true) ||
                    view.app.packageName.contains(query, ignoreCase = true)
            }
            .let { sequence ->
                when (sort) {
                    AppSort.NAME -> sequence.sortedWith(
                        compareBy(String.CASE_INSENSITIVE_ORDER) { it.app.label },
                    )

                    AppSort.LAST_USED -> sequence.sortedWith(
                        compareByDescending<AppView> { it.app.lastUsedAt }
                            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.app.label },
                    )

                    AppSort.USAGE -> sequence.sortedWith(
                        compareByDescending<AppView> { it.app.foregroundMs }
                            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.app.label },
                    )
                }
            }
            .toList()
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 12.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Apps",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "${views.size} packages · ${views.count { it.tracked }} tracked",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { sortMenu = true }) {
                    Icon(Icons.Rounded.Sort, contentDescription = "Sort")
                }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    AppSort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    when (option) {
                                        AppSort.NAME -> "App name"
                                        AppSort.LAST_USED -> "Last used"
                                        AppSort.USAGE -> "Usage time"
                                    },
                                )
                            },
                            onClick = {
                                sort = option
                                sortMenu = false
                            },
                            trailingIcon = {
                                if (sort == option) {
                                    Text("✓", color = MaterialTheme.colorScheme.primary)
                                }
                            },
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            placeholder = { Text("Search apps or packages") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(AppFilter.entries.size) { index ->
                val option = AppFilter.entries[index]
                FilterChip(
                    selected = filter == option,
                    onClick = { filter = option },
                    label = {
                        Text(
                            when (option) {
                                AppFilter.ALL -> "All"
                                AppFilter.RUNNING -> "Running"
                                AppFilter.HIBERNATED -> "Hibernated"
                                AppFilter.TRACKED -> "Tracked"
                                AppFilter.PROTECTED -> "Protected"
                            },
                        )
                    },
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(AppKind.entries.size) { index ->
                    val option = AppKind.entries[index]
                    FilterChip(
                        selected = kind == option,
                        onClick = { kind = option },
                        label = {
                            Text(
                                when (option) {
                                    AppKind.USER -> "User"
                                    AppKind.SYSTEM -> "System"
                                    AppKind.ALL -> "Everything"
                                },
                            )
                        },
                    )
                }
            }
            Text(
                "${filtered.size}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (!usageAccess) {
            UsageAccessBanner(onGrant = viewModel::openUsageAccess)
        }
        if (!online) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
            ) {
                Text(
                    "Engine offline — tracking changes are saved and will sync when it starts.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        if (selected.isNotEmpty()) {
            SelectionBar(
                count = selected.size,
                onHibernate = {
                    viewModel.hibernate(selected)
                    selected = emptySet()
                },
                onRestore = {
                    viewModel.restore(selected)
                    selected = emptySet()
                },
                onTrack = {
                    viewModel.setTracked(selected, true)
                    selected = emptySet()
                },
                onProtect = {
                    viewModel.setProtected(selected, true)
                    selected = emptySet()
                },
                onClear = { selected = emptySet() },
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(filtered.size, key = { index -> filtered[index].app.packageName }) { index ->
                val view = filtered[index]
                val isSelected = view.app.packageName in selected
                AppRow(
                    view = view,
                    selected = isSelected,
                    selectionMode = selected.isNotEmpty(),
                    onToggleSelected = {
                        selected = if (isSelected) {
                            selected - view.app.packageName
                        } else {
                            selected + view.app.packageName
                        }
                    },
                    onOpenDetail = { detailPackage = view.app.packageName },
                    onToggleTracked = { viewModel.setTracked(view.app.packageName, !view.tracked) },
                )
            }
            if (filtered.isEmpty()) {
                item {
                    EmptyApps(
                        search = query,
                        onClearFilters = {
                            query = ""
                            filter = AppFilter.ALL
                            kind = AppKind.ALL
                        },
                    )
                }
            }
        }
    }

    val detail = detailPackage?.let { packageName ->
        views.firstOrNull { it.app.packageName == packageName }
    }
    if (detail != null) {
        AppDetailSheet(
            viewModel = viewModel,
            view = detail,
            appConfigs = appConfigs,
            onDismiss = { detailPackage = null },
        )
    }
}

@Composable
private fun UsageAccessBanner(onGrant: () -> Unit) {
    InfoCard(
        container = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.4f),
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Info, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Usage access is off",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Grant it to show last-used and foreground time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onGrant) { Text("Grant") }
        }
    }
}

@Composable
private fun SelectionBar(
    count: Int,
    onHibernate: () -> Unit,
    onRestore: () -> Unit,
    onTrack: () -> Unit,
    onProtect: () -> Unit,
    onClear: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp),
    ) {
        Column {
            Row(
                modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "$count selected",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onClear) {
                    Icon(Icons.Rounded.Close, contentDescription = "Clear selection")
                }
            }
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 6.dp, end = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                TextButton(onClick = onHibernate) { Text("Hibernate") }
                TextButton(onClick = onRestore) { Text("Restore") }
                TextButton(onClick = onTrack) { Text("Track") }
                TextButton(onClick = onProtect) { Text("Protect") }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppRow(
    view: AppView,
    selected: Boolean,
    selectionMode: Boolean,
    onToggleSelected: () -> Unit,
    onOpenDetail: () -> Unit,
    onToggleTracked: () -> Unit,
) {
    val container = when {
        selected -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
        view.tracked -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.20f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.18f)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(container)
            .combinedClickable(
                onClick = {
                    if (selectionMode) onToggleSelected() else onOpenDetail()
                },
                onLongClick = onToggleSelected,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectionMode) {
            Checkbox(checked = selected, onCheckedChange = { onToggleSelected() })
            Spacer(Modifier.width(2.dp))
        }
        AppIcon(view.app.packageName, view.app.label, size = 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                view.app.label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(stateColor(view.state), size = 6.dp)
                Spacer(Modifier.width(5.dp))
                Text(
                    stateLabel(view.state),
                    style = MaterialTheme.typography.labelSmall,
                    color = stateColor(view.state),
                )
                val process = view.app.packageName
                Text(
                    text = when {
                        view.state == AppState.TOP || view.state == AppState.RUNNING ->
                            " · ${process}"
                        view.protected -> " · background allowed"
                        view.app.lastUsedAt > 0 -> " · ${relativeTime(view.app.lastUsedAt)}"
                        else -> " · ${process}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!selectionMode) {
            Switch(
                checked = view.tracked,
                onCheckedChange = { onToggleTracked() },
                modifier = Modifier.height(28.dp),
            )
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun EmptyApps(search: String, onClearFilters: () -> Unit) {
    InfoCard(modifier = Modifier.padding(top = 10.dp)) {
        Icon(Icons.Rounded.Search, contentDescription = null)
        Spacer(Modifier.height(8.dp))
        Text(
            if (search.isBlank()) "Nothing matches this filter" else "No app matches “$search”",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            "Try another package filter or show everything.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onClearFilters) { Text("Reset filters") }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun AppDetailSheet(
    viewModel: MainViewModel,
    view: AppView,
    appConfigs: Map<String, AppConfig>,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var opsExpanded by remember { mutableStateOf(false) }
    var ops by remember(view.app.packageName) { mutableStateOf<List<AppOpsEntry>>(emptyList()) }
    var opsLoading by remember { mutableStateOf(false) }
    var opsReload by remember { mutableStateOf(0) }

    LaunchedEffect(opsExpanded, view.app.packageName, opsReload) {
        if (opsExpanded) {
            opsLoading = true
            ops = viewModel.appOps(view.app.packageName)
            opsLoading = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .padding(bottom = 34.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(view.app.packageName, view.app.label, size = 54.dp, corner = 16.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        view.app.label,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        view.app.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(stateColor(view.state), size = 6.dp)
                        Spacer(Modifier.width(5.dp))
                        Text(
                            stateLabel(view.state),
                            style = MaterialTheme.typography.labelMedium,
                            color = stateColor(view.state),
                        )
                        if (view.app.system) {
                            Text(
                                " · system",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    DetailSwitch(
                        title = "Track with Hush",
                        subtitle = "Include this app in the hibernation list",
                        checked = view.tracked,
                        onCheckedChange = { viewModel.setTracked(view.app.packageName, it) },
                    )
                    DetailSwitch(
                        title = "Allow background",
                        subtitle = "Protect from standby and force-stop",
                        checked = view.protected,
                        onCheckedChange = { viewModel.setProtected(view.app.packageName, it) },
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            PerAppSettings(
                packageName = view.app.packageName,
                currentOverride = appConfigs[view.app.packageName],
                globalConfig = viewModel.config.value,
                onChange = { viewModel.setAppConfig(view.app.packageName, it) },
            )

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatBlock("Last used", relativeTime(view.app.lastUsedAt), Modifier.weight(1f))
                StatBlock(
                    "Foreground",
                    if (view.app.foregroundMs > 0) formatDurationMs(view.app.foregroundMs) else "—",
                    Modifier.weight(1f),
                )
                StatBlock(
                    "Processes",
                    viewModel.status.value.processes[view.app.packageName]
                        ?.processes?.toString() ?: "0",
                    Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AssistChip(
                    onClick = { viewModel.hibernate(listOf(view.app.packageName)) },
                    label = { Text("Hibernate") },
                    leadingIcon = { Icon(Icons.Rounded.Bedtime, null, Modifier.size(16.dp)) },
                )
                AssistChip(
                    onClick = { viewModel.restore(listOf(view.app.packageName)) },
                    label = { Text("Restore") },
                    leadingIcon = { Icon(Icons.Rounded.Restore, null, Modifier.size(16.dp)) },
                )
                AssistChip(
                    onClick = { viewModel.forceStop(listOf(view.app.packageName)) },
                    label = { Text("Force-stop") },
                    leadingIcon = { Icon(Icons.Rounded.StopCircle, null, Modifier.size(16.dp)) },
                )
                AssistChip(
                    onClick = { viewModel.openApp(view.app.packageName) },
                    label = { Text("Open") },
                    leadingIcon = { Icon(Icons.Rounded.Launch, null, Modifier.size(16.dp)) },
                )
                AssistChip(
                    onClick = { viewModel.openAppInfo(view.app.packageName) },
                    label = { Text("App info") },
                    leadingIcon = { Icon(Icons.Rounded.Info, null, Modifier.size(16.dp)) },
                )
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .combinedClickable { opsExpanded = !opsExpanded }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Tune, contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "App ops",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Experimental read/write, like Brevent's AppOps screen",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    if (opsExpanded) Icons.Rounded.Close else Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (opsExpanded) {
                if (opsLoading) {
                    Text(
                        "Reading app ops…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (ops.isEmpty()) {
                    Text(
                        "No app ops returned. The engine may be offline or the package has none.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column {
                        Text(
                            "Tap a mode to cycle allow → ignore → default.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        ops.take(30).forEach { entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    opLabel(entry.op),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                AssistChip(
                                    onClick = {
                                        val next = when (entry.mode.lowercase()) {
                                            "allow" -> "ignore"
                                            "ignore" -> "default"
                                            else -> "allow"
                                        }
                                        viewModel.setAppOp(view.app.packageName, entry.op, next)
                                        ops = ops.map {
                                            if (it.op == entry.op) it.copy(mode = next) else it
                                        }
                                    },
                                    label = {
                                        Text(
                                            entry.mode,
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            TextButton(
                onClick = {
                    viewModel.copy("package name", view.app.packageName)
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Copy package name")
            }
        }
    }
}

@Composable
private fun DetailSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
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
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun StatBlock(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PerAppSettings(
    packageName: String,
    currentOverride: AppConfig?,
    globalConfig: BreventConfig,
    onChange: (AppConfig) -> Unit,
) {
    val effective = currentOverride?.mergeInto(globalConfig) ?: globalConfig
    var custom by remember(currentOverride) {
        mutableStateOf(currentOverride?.let {
            it.method != null || it.backgroundTimeoutSec != null || it.standbyTimeoutSec != null ||
                it.aggressive != null || it.breventOnScreenOff != null || it.protectMedia != null
        } == true)
    }
    // Explicit MutableState (no delegation) so every read/write is unambiguous.
    val draftState = remember(currentOverride, globalConfig) {
        mutableStateOf<AppConfig>(currentOverride ?: AppConfig())
    }

    InfoCard {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Custom settings for this app",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.weight(1f))
                Switch(checked = custom, onCheckedChange = { custom = it; if (!it) onChange(AppConfig()) })
            }
            if (custom) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "Method",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BreventMethod.entries.forEach { method ->
                        val selected = draftState.value.method == method
                        FilterChip(
                            selected = selected,
                            onClick = {
                                draftState.value = draftState.value.copy(method = method)
                                onChange(draftState.value)
                            },
                            label = { Text(methodLabel(method)) },
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                TimeoutChipRow(
                    title = "Idle before standby",
                    minutes = (draftState.value.backgroundTimeoutSec ?: globalConfig.backgroundTimeoutSec) / 60,
                    onChange = { minutes ->
                        draftState.value = draftState.value.copy(backgroundTimeoutSec = minutes * 60)
                        onChange(draftState.value)
                    },
                )
                Spacer(Modifier.height(10.dp))
                TimeoutChipRow(
                    title = "Idle before force-stop",
                    minutes = (draftState.value.standbyTimeoutSec ?: globalConfig.standbyTimeoutSec) / 60,
                    onChange = { minutes ->
                        draftState.value = draftState.value.copy(standbyTimeoutSec = minutes * 60)
                        onChange(draftState.value)
                    },
                )
                Spacer(Modifier.height(14.dp))
                SettingToggle(
                    title = "Aggressive mode",
                    checked = draftState.value.aggressive ?: globalConfig.aggressive,
                    onChange = { draftState.value = draftState.value.copy(aggressive = it); onChange(draftState.value) },
                )
                SettingToggle(
                    title = "Hibernate on screen off",
                    checked = draftState.value.breventOnScreenOff ?: globalConfig.breventOnScreenOff,
                    onChange = { draftState.value = draftState.value.copy(breventOnScreenOff = it); onChange(draftState.value) },
                )
                SettingToggle(
                    title = "Spare media apps",
                    checked = draftState.value.protectMedia ?: globalConfig.protectMedia,
                    onChange = { draftState.value = draftState.value.copy(protectMedia = it); onChange(draftState.value) },
                )
            }
        }
    }
}

@Composable
private fun TimeoutChipRow(
    title: String,
    minutes: Int,
    onChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                "Applies only to this app",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = { onChange((minutes - 5).coerceAtLeast(5)) }, enabled = minutes > 5) {
                Text("−")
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
            TextButton(onClick = { onChange((minutes + 5).coerceAtMost(240)) }, enabled = minutes < 240) {
                Text("+")
            }
        }
    }
}

@Composable
private fun SettingToggle(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

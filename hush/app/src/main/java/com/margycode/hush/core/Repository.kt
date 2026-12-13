package com.margycode.hush.core

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

enum class ConnectionState {
    CONNECTING,
    ONLINE,
    OFFLINE,
    NEEDS_ADB,
    ERROR,
}

data class ActionResult(
    val ok: Boolean,
    val message: String,
    val details: Map<String, String> = emptyMap(),
)

/**
 * Single source of truth for the UI. Talks to the daemon over loopback and
 * merges installed packages with the daemon's live process snapshot.
 */
class Repository private constructor(context: Context) {

    val prefs = Prefs(context)
    val controller = ServerController(context, prefs)

    private val appContext = context.applicationContext
    private val packageManager: PackageManager = appContext.packageManager

    private val _connection = MutableStateFlow(ConnectionState.OFFLINE)
    val connection: StateFlow<ConnectionState> = _connection.asStateFlow()

    private val _status = MutableStateFlow(ServerStatus())
    val status: StateFlow<ServerStatus> = _status.asStateFlow()

    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()

    private val _brevent = MutableStateFlow(prefs.brevent)
    val brevent: StateFlow<Set<String>> = _brevent.asStateFlow()

    private val _priority = MutableStateFlow(prefs.priority)
    val priority: StateFlow<Set<String>> = _priority.asStateFlow()

    private val _appConfigs = MutableStateFlow(prefs.appConfigs)
    val appConfigs: StateFlow<Map<String, AppConfig>> = _appConfigs.asStateFlow()

    private val _events = MutableStateFlow(prefs.recentEvents)
    val events: StateFlow<List<ServerEvent>> = _events.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val appsLoaded = AtomicBoolean(false)
    private val refreshing = AtomicBoolean(false)

    val appViews: StateFlow<List<AppView>> = combine(
        _apps, _status, _brevent, _priority,
    ) { apps, status, brevent, priority ->
        apps.map { app ->
            AppView(
                app = app,
                state = stateOf(app.packageName, status),
                tracked = app.packageName in brevent,
                protected = app.packageName in priority,
            )
        }
    }.stateIn(
        kotlinx.coroutines.CoroutineScope(Dispatchers.Default),
        SharingStarted.WhileSubscribed(5_000),
        emptyList(),
    )

    fun invalidateApps() {
        appsLoaded.set(false)
    }

    fun hasUsageAccess(): Boolean {
        val appOps = appContext.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            appContext.packageName,
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    suspend fun loadApps(force: Boolean = false) = withContext(Dispatchers.IO) {
        if (!force && appsLoaded.get()) return@withContext
        val usage = usageMap()
        val entries = ArrayList<AppEntry>()
        @Suppress("DEPRECATION")
        val packages = packageManager.getInstalledPackages(0)
        for (info in packages) {
            val ai = info.applicationInfo ?: continue
            if (ai.packageName == appContext.packageName) continue
            if (!ai.enabled) continue
            if (ai.flags and ApplicationInfo.FLAG_TEST_ONLY != 0) continue
            if (ai.flags and ApplicationInfo.FLAG_INSTALLED == 0) continue
            val system = ai.flags and ApplicationInfo.FLAG_SYSTEM != 0
            val label = runCatching {
                packageManager.getApplicationLabel(ai).toString()
            }.getOrDefault(ai.packageName)
            val stats = usage[ai.packageName]
            entries.add(
                AppEntry(
                    packageName = ai.packageName,
                    label = label,
                    system = system,
                    lastUsedAt = stats?.first ?: 0L,
                    foregroundMs = stats?.second ?: 0L,
                ),
            )
        }
        entries.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        _apps.value = entries
        appsLoaded.set(true)
    }

    private fun usageMap(): Map<String, Pair<Long, Long>> {
        if (!hasUsageAccess()) return emptyMap()
        val manager = appContext.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyMap()
        val now = System.currentTimeMillis()
        val result = HashMap<String, Pair<Long, Long>>()
        runCatching {
            manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 7L * 86_400_000, now)
                .orEmpty()
                .forEach { stats ->
                    val previous = result[stats.packageName]
                    result[stats.packageName] = Pair(
                        maxOf(previous?.first ?: 0L, stats.lastTimeUsed),
                        (previous?.second ?: 0L) + stats.totalTimeInForeground,
                    )
                }
        }
        return result
    }

    private fun stateOf(packageName: String, status: ServerStatus): AppState {
        val process = status.processes[packageName]
        if (process != null) {
            return if (process.top) AppState.TOP else AppState.RUNNING
        }
        val hibernation = status.hibernated[packageName]
        if (hibernation != null) {
            return if (hibernation.mode == HibernateMode.FORCE_STOP) {
                AppState.STOPPED
            } else {
                AppState.STANDBY
            }
        }
        return AppState.IDLE
    }

    /** Refresh server state. Safe to call often; cheap when offline. */
    suspend fun refresh(showError: Boolean = false) = withContext(Dispatchers.IO) {
        if (!refreshing.compareAndSet(false, true)) return@withContext
        try {
            refreshLocked(showError)
        } finally {
            refreshing.set(false)
        }
    }

    private fun refreshLocked(showError: Boolean) {
        val wasOffline = _connection.value != ConnectionState.ONLINE
        if (wasOffline) _connection.value = ConnectionState.CONNECTING
        val info = controller.ping()
        if (info == null) {
            _status.value = ServerStatus()
            _connection.value = ConnectionState.OFFLINE
            if (showError) _lastError.value = "Engine is not running."
            return
        }
        val response = controller.request(Protocol.CMD_STATUS)
        if (response == null || !response.optBoolean("ok", false)) {
            _connection.value = ConnectionState.ERROR
            _lastError.value = response?.optString("error") ?: "Engine did not answer."
            return
        }
        val fresh = ServerStatus.fromJson(response)
        _status.value = fresh
        _connection.value = ConnectionState.ONLINE
        _lastError.value = null
        mergeEvents(fresh.events)

        val firstOrRestarted = fresh.server?.startedAt != prefs.lastSyncedServerStartedAt
        if (firstOrRestarted) {
            if (!prefs.everSynced && prefs.brevent.isEmpty() && fresh.brevent.isNotEmpty()) {
                prefs.brevent = fresh.brevent
                prefs.priority = fresh.priority
                prefs.config = fresh.config
                _brevent.value = fresh.brevent
                _priority.value = fresh.priority
            }
            pushStateLocked()
            prefs.everSynced = true
            prefs.lastSyncedServerStartedAt = fresh.server?.startedAt ?: 0L
        }
    }

    private fun mergeEvents(serverEvents: List<ServerEvent>) {
        if (serverEvents.isEmpty()) return
        val known = _events.value
        val knownKeys = known.map { it.at to it.packageName }.toSet()
        val incoming = serverEvents
            .filter { (it.at to it.packageName) !in knownKeys }
            .sortedByDescending { it.at }
        if (incoming.isEmpty()) return
        val merged = (incoming + known).sortedByDescending { it.at }.take(50)
        _events.value = merged
        prefs.recentEvents = merged
    }

    private fun pushStateLocked(): Boolean {
        val payload = JSONObject()
            .put("config", prefs.config.toJson())
            .put("brevent", JSONArray(prefs.brevent.toList()))
            .put("priority", JSONArray(prefs.priority.toList()))
            .put(
                "appConfigs",
                JSONObject().apply { prefs.appConfigs.forEach { (pkg, cfg) -> put(pkg, cfg.toJson()) } },
            )
        val response = controller.request(Protocol.CMD_SYNC, payload) ?: return false
        if (!response.optBoolean("ok", false)) return false
        val fresh = ServerStatus.fromJson(response)
        if (fresh.server != null) {
            _status.value = fresh
        }
        return true
    }

    suspend fun pushState() = withContext(Dispatchers.IO) {
        if (pushStateLocked()) {
            _connection.value = ConnectionState.ONLINE
        }
    }

    /**
     * Explicit connect. Tries ping first, then root if the user asks for it.
     * Returns true when the engine answered.
     */
    suspend fun connectWithRoot(): Boolean = withContext(Dispatchers.IO) {
        _busy.value = true
        _connection.value = ConnectionState.CONNECTING
        try {
            if (controller.ping() != null) {
                refresh()
                return@withContext true
            }
            if (!controller.isRootAvailable()) {
                _connection.value = ConnectionState.NEEDS_ADB
                _lastError.value = "Root was not granted. Use the ADB launch script instead."
                return@withContext false
            }
            if (controller.startRoot()) {
                refresh()
                return@withContext _connection.value == ConnectionState.ONLINE
            }
            _connection.value = ConnectionState.NEEDS_ADB
            _lastError.value = "Could not start the engine with root."
            false
        } finally {
            _busy.value = false
        }
    }

    /** Called by the keep-alive service. Never prompts for root by itself. */
    suspend fun autoStartIfAllowed() = withContext(Dispatchers.IO) {
        if (controller.ping() != null) return@withContext
        if (prefs.rootGranted && prefs.startOnBoot) {
            if (controller.startRoot()) {
                refresh()
            }
        }
    }

    suspend fun restartServer(): Boolean = withContext(Dispatchers.IO) {
        _busy.value = true
        try {
            val ok = controller.restartRoot()
            if (ok) refresh()
            ok
        } finally {
            _busy.value = false
        }
    }

    suspend fun shutdownServer() = withContext(Dispatchers.IO) {
        controller.shutdown()
        _status.value = ServerStatus()
        _connection.value = ConnectionState.OFFLINE
    }

    suspend fun hibernateNow(): ActionResult = commandForAll(Protocol.CMD_BREVENT_ALL)

    suspend fun restoreAll(): ActionResult = commandForAll(Protocol.CMD_RESTORE_ALL)

    private suspend fun commandForAll(command: String): ActionResult = withContext(Dispatchers.IO) {
        _busy.value = true
        try {
            val response = controller.request(command)
                ?: return@withContext ActionResult(false, "Engine is offline.")
            val result = parseResult(response)
            if (result.ok) refresh()
            result
        } finally {
            _busy.value = false
        }
    }

    suspend fun hibernate(packages: Collection<String>): ActionResult =
        command(Protocol.CMD_BREVENT, packages)

    suspend fun restore(packages: Collection<String>): ActionResult =
        command(Protocol.CMD_RESTORE, packages)

    suspend fun forceStop(packages: Collection<String>): ActionResult =
        command(Protocol.CMD_FORCE_STOP, packages)

    private suspend fun command(
        cmd: String,
        packages: Collection<String>,
    ): ActionResult = withContext(Dispatchers.IO) {
        if (packages.isEmpty()) return@withContext ActionResult(true, "Nothing to do.")
        _busy.value = true
        try {
            val response = controller.request(
                cmd,
                JSONObject().put("packages", JSONArray(packages.toList())),
            ) ?: return@withContext ActionResult(false, "Engine is offline.")
            val result = parseResult(response)
            if (result.ok) refresh()
            result
        } finally {
            _busy.value = false
        }
    }

    private fun parseResult(response: JSONObject): ActionResult {
        val ok = response.optBoolean("ok", false)
        val results = response.optJSONObject("results")
        val details = LinkedHashMap<String, String>()
        results?.keys()?.forEach { key ->
            details[key] = results.optString(key)
        }
        val skipped = response.optInt("skipped", 0)
        val done = response.optInt("done", details.size)
        val message = when {
            !ok -> response.optString("error", "Request failed.")
            skipped > 0 -> "$done done, $skipped skipped."
            done == 0 -> "Nothing to do."
            done == 1 -> details.values.firstOrNull() ?: "Done."
            else -> "$done apps updated."
        }
        return ActionResult(ok, message, details)
    }

    suspend fun setTracked(packageName: String, tracked: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            val next = if (tracked) _brevent.value + packageName else _brevent.value - packageName
            _brevent.value = next
            prefs.brevent = next
            pushStateLocked()
        }

    suspend fun setTracked(packages: Collection<String>, tracked: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            val next = if (tracked) {
                _brevent.value + packages
            } else {
                _brevent.value - packages
            }
            _brevent.value = next
            prefs.brevent = next
            pushStateLocked()
        }

    suspend fun setProtected(packageName: String, protected: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            val next = if (protected) {
                _priority.value + packageName
            } else {
                _priority.value - packageName
            }
            _priority.value = next
            prefs.priority = next
            pushStateLocked()
        }

    suspend fun updateConfig(config: BreventConfig): Boolean = withContext(Dispatchers.IO) {
        prefs.config = config
        val response = controller.request(
            Protocol.CMD_SET_CONFIG,
            JSONObject().put("config", config.toJson()),
        )
        response?.optBoolean("ok", false) == true
    }

    suspend fun setAppConfig(packageName: String, config: AppConfig): Boolean =
        withContext(Dispatchers.IO) {
            val next = prefs.appConfigs + (packageName to config)
            prefs.appConfigs = next
            _appConfigs.value = next
            pushStateLocked()
        }

    suspend fun appOps(packageName: String): List<AppOpsEntry> = withContext(Dispatchers.IO) {
        val response = controller.request(
            Protocol.CMD_APP_OPS,
            JSONObject().put("action", "get").put("package", packageName),
        ) ?: return@withContext emptyList()
        val ops = response.optJSONArray("ops") ?: return@withContext emptyList()
        (0 until ops.length()).mapNotNull { index ->
            ops.optJSONObject(index)?.let(AppOpsEntry::fromJson)
        }
    }

    suspend fun setAppOp(packageName: String, op: String, mode: String): Boolean =
        withContext(Dispatchers.IO) {
            val response = controller.request(
                Protocol.CMD_APP_OPS,
                JSONObject()
                    .put("action", "set")
                    .put("package", packageName)
                    .put("op", op)
                    .put("mode", mode),
            )
            response?.optBoolean("ok", false) == true
        }

    fun clearEvents() {
        _events.value = emptyList()
        prefs.recentEvents = emptyList()
    }

    suspend fun refreshGovernor() = withContext(Dispatchers.IO) {
        val response = controller.request(Protocol.CMD_GOVERNOR)
            ?: return@withContext
        val governor = GovernorStatus.fromJson(response.optJSONObject("governor"))
        _status.value = _status.value.copy(governor = governor)
    }

    fun governorInstalled(): Boolean = runCatching {
        packageManager.getApplicationInfo(Protocol.GOVERNOR_PACKAGE, 0)
        true
    }.getOrDefault(false)

    companion object {
        @Volatile
        private var instance: Repository? = null

        fun get(context: Context): Repository =
            instance ?: synchronized(this) {
                instance ?: Repository(context).also { instance = it }
            }
    }
}

package com.margycode.hush

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.margycode.hush.core.AppConfig
import com.margycode.hush.core.AppOpsEntry
import com.margycode.hush.core.AppView
import com.margycode.hush.core.BreventConfig
import com.margycode.hush.core.BreventMethod
import com.margycode.hush.core.ConnectionState
import com.margycode.hush.core.Protocol
import com.margycode.hush.core.Repository
import com.margycode.hush.service.NotificationHelper
import com.margycode.hush.service.HushMonitorService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class Destination {
    HOME,
    APPS,
    SETTINGS,
    DIAGNOSTICS,
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val repository = Repository.get(application)
    val prefs = repository.prefs

    val connection = repository.connection
    val status = repository.status
    val apps = repository.apps
    val appViews = repository.appViews
    val brevent = repository.brevent
    val priority = repository.priority
    val appConfigs = repository.appConfigs
    val events = repository.events
    val lastError = repository.lastError
    val busy = repository.busy

    private val _destination = MutableStateFlow(Destination.HOME)
    val destination: StateFlow<Destination> = _destination.asStateFlow()

    private var returnDestination = Destination.HOME

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _config = MutableStateFlow(prefs.config)
    val config: StateFlow<BreventConfig> = _config.asStateFlow()

    private val _themeMode = MutableStateFlow(prefs.themeMode)
    val themeMode: StateFlow<Int> = _themeMode.asStateFlow()

    private val _dynamicColor = MutableStateFlow(prefs.dynamicColor)
    val dynamicColor: StateFlow<Boolean> = _dynamicColor.asStateFlow()

    private val _eventNotifications = MutableStateFlow(prefs.eventNotifications)
    val eventNotifications: StateFlow<Boolean> = _eventNotifications.asStateFlow()

    private val _startOnBoot = MutableStateFlow(prefs.startOnBoot)
    val startOnBoot: StateFlow<Boolean> = _startOnBoot.asStateFlow()

    private val _keepAlive = MutableStateFlow(prefs.keepAlive)
    val keepAlive: StateFlow<Boolean> = _keepAlive.asStateFlow()

    private var pollJob: Job? = null

    init {
        viewModelScope.launch {
            repository.loadApps()
            repository.refresh()
            if (prefs.rootGranted) repository.autoStartIfAllowed()
        }
    }

    fun onResume() {
        startPolling()
        viewModelScope.launch {
            repository.loadApps(force = true)
            repository.refresh()
        }
    }

    fun onPause() {
        pollJob?.cancel()
        pollJob = null
    }

    private fun startPolling() {
        if (pollJob?.isActive == true) return
        pollJob = viewModelScope.launch {
            while (isActive) {
                repository.refresh()
                // Keep the visible screen snappy, but poll less when the
                // engine is down: reconnecting does not need 5 s cadence.
                delay(if (repository.connection.value == ConnectionState.ONLINE) 5_000 else 10_000)
            }
        }
    }

    fun navigate(destination: Destination) {
        if (destination == Destination.DIAGNOSTICS) {
            if (_destination.value != Destination.DIAGNOSTICS) {
                returnDestination = _destination.value
            }
        }
        _destination.value = destination
    }

    fun backFromDiagnostics() {
        _destination.value = returnDestination
    }

    fun say(message: String) {
        _message.value = message
    }

    fun clearEvents() {
        repository.clearEvents()
        say("Activity cleared.")
    }

    fun clearMessage() {
        _message.value = null
    }

    fun connectWithRoot() {
        viewModelScope.launch {
            say("Starting engine…")
            val ok = repository.connectWithRoot()
            say(if (ok) "Engine online." else repository.lastError.value ?: "Engine is offline.")
        }
    }

    fun restartServer() {
        viewModelScope.launch {
            say("Restarting engine…")
            val ok = repository.restartServer()
            say(if (ok) "Engine restarted." else "Restart failed. Try the ADB command.")
        }
    }

    fun stopServer() {
        viewModelScope.launch {
            repository.shutdownServer()
            say("Engine stopped.")
        }
    }

    fun hibernateNow() {
        viewModelScope.launch {
            val result = repository.hibernateNow()
            say(result.message)
        }
    }

    fun restoreAll() {
        viewModelScope.launch {
            val result = repository.restoreAll()
            say(result.message)
        }
    }

    fun hibernate(packages: Collection<String>) {
        viewModelScope.launch {
            val result = repository.hibernate(packages)
            say(result.message)
        }
    }

    fun restore(packages: Collection<String>) {
        viewModelScope.launch {
            val result = repository.restore(packages)
            say(result.message)
        }
    }

    fun forceStop(packages: Collection<String>) {
        viewModelScope.launch {
            val result = repository.forceStop(packages)
            say(result.message)
        }
    }

    fun setTracked(packageName: String, tracked: Boolean) {
        viewModelScope.launch { repository.setTracked(packageName, tracked) }
    }

    fun setTracked(packages: Collection<String>, tracked: Boolean) {
        viewModelScope.launch {
            repository.setTracked(packages, tracked)
            say(if (tracked) "${packages.size} apps tracked." else "${packages.size} apps untracked.")
        }
    }

    fun setProtected(packageName: String, protected: Boolean) {
        viewModelScope.launch { repository.setProtected(packageName, protected) }
    }

    fun setProtected(packages: Collection<String>, protected: Boolean) {
        viewModelScope.launch {
            packages.forEach { repository.setProtected(it, protected) }
            say(if (protected) "${packages.size} apps protected." else "${packages.size} apps unprotected.")
        }
    }

    fun setAppConfig(packageName: String, config: AppConfig) {
        viewModelScope.launch {
            val ok = repository.setAppConfig(packageName, config)
            say(if (ok) "Per-app settings saved for $packageName." else "Could not save per-app settings.")
        }
    }

    fun updateConfig(next: BreventConfig) {
        if (next == _config.value) return
        _config.value = next
        viewModelScope.launch { repository.updateConfig(next) }
    }

    fun updateMethod(method: BreventMethod) = updateConfig(_config.value.copy(method = method))

    fun updateBackgroundTimeout(minutes: Int) =
        updateConfig(_config.value.copy(backgroundTimeoutSec = minutes * 60))

    fun updateStandbyTimeout(minutes: Int) =
        updateConfig(_config.value.copy(standbyTimeoutSec = minutes * 60))

    fun setThemeMode(mode: Int) {
        _themeMode.value = mode.coerceIn(0, 2)
        prefs.themeMode = _themeMode.value
    }

    fun setDynamicColor(enabled: Boolean) {
        _dynamicColor.value = enabled
        prefs.dynamicColor = enabled
    }

    fun setEventNotifications(enabled: Boolean) {
        _eventNotifications.value = enabled
        prefs.eventNotifications = enabled
        if (enabled) NotificationHelper.createChannels(getApplication())
    }

    fun setStartOnBoot(enabled: Boolean) {
        _startOnBoot.value = enabled
        prefs.startOnBoot = enabled
    }

    fun setKeepAlive(enabled: Boolean) {
        _keepAlive.value = enabled
        prefs.keepAlive = enabled
        val context = getApplication<Application>()
        if (enabled) {
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, HushMonitorService::class.java),
                )
            }
        } else {
            context.stopService(Intent(context, HushMonitorService::class.java))
        }
    }

    suspend fun appOps(packageName: String): List<AppOpsEntry> = repository.appOps(packageName)

    fun setAppOp(packageName: String, op: String, mode: String) {
        viewModelScope.launch {
            val ok = repository.setAppOp(packageName, op, mode)
            say(if (ok) "${op.replace('_', ' ')}: $mode" else "Could not change $op.")
        }
    }

    fun copy(label: String, text: String) {
        val clipboard = getApplication<Application>()
            .getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        say("Copied $label.")
    }

    fun openApp(packageName: String) {
        val context = getApplication<Application>()
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
        if (intent == null) {
            say("No launch activity for $packageName.")
            return
        }
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { say("Could not launch app.") }
    }

    fun openAppInfo(packageName: String) {
        val context = getApplication<Application>()
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.parse("package:$packageName"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure { say("Could not open app settings.") }
    }

    fun openGovernor() {
        val context = getApplication<Application>()
        val intent = context.packageManager
            .getLaunchIntentForPackage(Protocol.GOVERNOR_PACKAGE)
        if (intent == null) {
            say("CoreGovernor is not installed.")
            return
        }
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { say("Could not open CoreGovernor.") }
    }

    fun openUsageAccess() {
        val context = getApplication<Application>()
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure { say("Could not open usage access settings.") }
    }

    fun openBatteryOptimization() {
        val context = getApplication<Application>()
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure { say("Could not open battery settings.") }
    }

    fun adbCommand(): String = repository.controller.adbCommand()

    fun adbShellCommand(): String? = repository.controller.adbShellCommand()

    fun diagnosticsText(): String {
        val status = repository.status.value
        val connection = repository.connection.value
        return buildString {
            appendLine("Hush diagnostics")
            appendLine("app: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("connection: $connection")
            appendLine("server: ${status.server?.versionName ?: "none"} mode=${status.server?.mode ?: "?"} pid=${status.server?.pid ?: 0}")
            appendLine("port: ${Protocol.PORT} protocol: ${Protocol.VERSION}")
            appendLine("tracked: ${repository.brevent.value.size} protected: ${repository.priority.value.size}")
            appendLine("running: ${status.processes.size} hibernated: ${status.hibernated.size}")
            appendLine("foreground: ${status.foreground ?: "none"}")
            appendLine("screen on: ${status.screenOn} media: ${status.media.size}")
            appendLine("governor: installed=${status.governor.installed} running=${status.governor.running} mode=${status.governor.modeOverride} active=${status.governor.governorActive}")
            appendLine("stats: standby=${status.stats.totalStandby} forceStop=${status.stats.totalForceStop} restore=${status.stats.totalRestore}")
            appendLine("method: ${status.config.method.wire}")
            appendLine("recent events:")
            repository.events.value.take(20).forEach {
                appendLine("  ${it.at} ${it.action} ${it.packageName} ${it.message}")
            }
        }
    }

    fun trackedPackages(): Set<String> = repository.brevent.value

    fun viewsSnapshot(): List<AppView> = repository.appViews.value
}

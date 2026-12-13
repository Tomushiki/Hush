package com.margycode.hush.service

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import com.margycode.hush.R
import com.margycode.hush.core.ConnectionState
import com.margycode.hush.core.Repository
import com.margycode.hush.core.ServerEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Keeps the daemon reachable, re-syncs after a reboot, and turns new engine
 * events into a single low-noise notification.
 */
class HushMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loop: Job? = null

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createChannels(this)
        startInForeground(online = false, count = 0, mode = "offline")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (loop == null) {
            loop = scope.launch { monitor() }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        loop?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun monitor() {
        val repository = Repository.get(this)
        var lastEventAt = repository.events.value.firstOrNull()?.at ?: 0L
        while (scope.isActive) {
            runCatching { repository.autoStartIfAllowed() }
            runCatching { repository.refresh() }
            val online = repository.connection.value == ConnectionState.ONLINE
            val status = repository.status.value
            val tracked = repository.brevent.value.size
            val mode = when {
                !online -> "offline"
                status.server?.mode == "root" -> "root"
                status.server?.mode == "adb" -> "adb"
                else -> "unknown"
            }
            startInForeground(online, tracked, mode)

            if (repository.prefs.eventNotifications) {
                val event = repository.events.value.firstOrNull()
                if (event != null && event.at > lastEventAt) {
                    notifyEvent(event)
                    lastEventAt = event.at
                }
            }
            delay(if (online) 20_000 else 30_000)
        }
    }

    private fun notifyEvent(event: ServerEvent) {
        if (event.action != "standby" && event.action != "force_stop") return
        val action = if (event.action == "standby") {
            getString(R.string.notif_event_hibernated, labelFor(event.packageName))
        } else {
            getString(R.string.notif_event_stopped, labelFor(event.packageName))
        }
        NotificationHelper.event(this, getString(R.string.app_name), action)
    }

    private fun labelFor(packageName: String): String = runCatching {
        val info = packageManager.getApplicationInfo(packageName, 0)
        packageManager.getApplicationLabel(info).toString()
    }.getOrDefault(packageName)

    private fun startInForeground(online: Boolean, count: Int, mode: String) {
        val notification = NotificationHelper.service(this, online, count, mode)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NotificationHelper.ID_SERVICE,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NotificationHelper.ID_SERVICE, notification)
        }
        runCatching {
            NotificationManagerCompat.from(this).notify(
                NotificationHelper.ID_SERVICE,
                notification,
            )
        }
    }
}

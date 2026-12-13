package com.margycode.hush.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.margycode.hush.core.Repository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Revives the engine after a reboot or an app update.
 *
 * The daemon itself is started through `su`, which needs no foreground service;
 * the monitor service is only a best-effort extra, because Android 12+ may
 * refuse a boot-time foreground start.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val repository = Repository.get(context)
        val prefs = repository.prefs
        if (!prefs.startOnBoot && !prefs.keepAlive) return

        val pending = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            try {
                if (prefs.keepAlive) {
                    runCatching {
                        ContextCompat.startForegroundService(
                            context,
                            Intent(context, HushMonitorService::class.java),
                        )
                    }
                }
                if (prefs.startOnBoot && prefs.rootGranted) {
                    runCatching { repository.autoStartIfAllowed() }
                }
            } finally {
                pending.finish()
                scope.cancel()
            }
        }
    }
}

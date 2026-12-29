package dev.neo.autoflow.runtime

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.neo.autoflow.core.EventKind
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("automation") ?: return
        val token = intent.getStringExtra("token") ?: return
        dispatch(context) { it.alarm(id, token) }
    }

    private fun dispatch(context: Context, action: suspend (AutoFlowGraph) -> Unit) {
        val pending = goAsync()
        val graph = (context.applicationContext as AutoFlowApplication).graph
        graph.scope.launch {
            try {
                graph.guarded { withTimeout(8_000) { action(graph) } }
            } finally {
                pending.finish()
            }
        }
    }
}

class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val event = when (action) {
            Intent.ACTION_BOOT_COMPLETED -> EventKind.BOOT_COMPLETED
            else -> null
        }
        if (event == null && action !in setOf(
                Intent.ACTION_MY_PACKAGE_REPLACED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            )) return
        val pending = goAsync()
        val appContext = context.applicationContext
        val graph = (appContext as AutoFlowApplication).graph
        graph.scope.launch {
            try {
                WirelessAdbManager.refreshStatus(appContext)
                if (action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                    AppUpdateManager.cleanupInstalledCache(appContext)
                }
                graph.guarded {
                    withTimeout(8_000) {
                        if (event == EventKind.BOOT_COMPLETED) graph.rescheduleClock()
                        if (event != null) graph.event(event) else graph.rescheduleClock()
                        graph.restorePowerMonitor()
                    }
                }
            } finally {
                pending.finish()
            }
        }
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            graph.scope.launch {
                WirelessAdbManager.autoReconnectIfPaired(appContext)
            }
        }
    }
}

package dev.neo.autoflow.runtime

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import dev.neo.autoflow.MainActivity
import dev.neo.autoflow.R
import dev.neo.autoflow.core.EventKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

class PowerMonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val graph get() = (application as AutoFlowApplication).graph
    private var registered = false
    private var destroyed = false
    private var wifiCallbackRegistered = false
    private var statusObserverStarted = false
    private val wifiNetworks = mutableSetOf<Network>()
    private val lastEventAt = mutableMapOf<EventKind, Long>()

    // ConnectivityManager callbacks track Wi-Fi network availability, unlike broadcasts for radio-switch state.
    private val wifiCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (wifiNetworks.add(network) && wifiNetworks.size == 1) dispatchEvent(this@PowerMonitorService, EventKind.WIFI_CONNECTED)
        }

        override fun onLost(network: Network) {
            if (wifiNetworks.remove(network) && wifiNetworks.isEmpty()) dispatchEvent(this@PowerMonitorService, EventKind.WIFI_DISCONNECTED)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val event = when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> EventKind.CHARGING_CONNECTED
                Intent.ACTION_POWER_DISCONNECTED -> EventKind.CHARGING_DISCONNECTED
                Intent.ACTION_SCREEN_OFF -> EventKind.SCREEN_OFF
                Intent.ACTION_SCREEN_ON -> EventKind.SCREEN_ON
                Intent.ACTION_USER_PRESENT -> EventKind.USER_PRESENT
                Intent.ACTION_BATTERY_LOW -> EventKind.BATTERY_LOW
                Intent.ACTION_BATTERY_OKAY -> EventKind.BATTERY_OKAY
                Intent.ACTION_HEADSET_PLUG -> {
                    if (isInitialStickyBroadcast) return
                    when (intent.getIntExtra("state", -1)) {
                        1 -> EventKind.HEADSET_PLUGGED
                        0 -> EventKind.HEADSET_UNPLUGGED
                        else -> return
                    }
                }
                Intent.ACTION_AIRPLANE_MODE_CHANGED -> {
                    if (intent.getBooleanExtra("state", false)) EventKind.AIRPLANE_MODE_ON
                    else EventKind.AIRPLANE_MODE_OFF
                }
                else -> return
            }
            dispatchEvent(context, event, goAsync())
        }
    }

    private fun dispatchEvent(context: Context, event: EventKind, pending: BroadcastReceiver.PendingResult? = null) {
        if (!notificationsVisible(context)) {
            graph.powerMonitorFailed()
            stopSelf()
            pending?.finish()
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (lastEventAt[event]?.let { now - it < EVENT_DEBOUNCE_MILLIS } == true) {
            pending?.finish()
            return
        }
        lastEventAt[event] = now
        graph.scope.launch {
            try {
                graph.guarded { withTimeout(8_000) { graph.event(event) } }
            } finally {
                pending?.finish()
            }
        }
    }

    private fun buildStatusNotification(): Notification {
        val ws = graph.workspace.value
        val paused = ws?.paused == true
        val enabledCount = ws?.automations?.count { it.enabled } ?: 0
        val listeningEvents = graph.needsPowerMonitor()
        val adbStatus = WirelessAdbManager.status.value
        val adbLabel = when {
            adbStatus.state == WirelessAdbState.CONNECTED -> "无线调试已连接"
            adbStatus.paired -> "无线调试待重连"
            else -> "无线调试未配对"
        }
        val title = when {
            paused -> "默行 · 已全局暂停"
            listeningEvents -> "默行 · 后台监听中"
            else -> "默行 · 后台守护中"
        }
        val body = if (paused) {
            "所有自动化已暂停 · $adbLabel"
        } else {
            val eventPart = if (listeningEvents) " · 设备事件监听" else ""
            "$enabledCount 条已启用$eventPart · $adbLabel"
        }

        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val toggleIntent = Intent(this, PowerMonitorService::class.java).setAction(togglePauseAction(this))
        val togglePending = PendingIntent.getService(
            this,
            1,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val toggleAction = Notification.Action.Builder(
            null,
            if (paused) "恢复" else "暂停",
            togglePending,
        ).build()

        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .addAction(toggleAction)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
            .also { it.flags = it.flags or Notification.FLAG_NO_CLEAR or Notification.FLAG_ONGOING_EVENT }
    }

    private fun updateNotification() {
        if (!notificationsVisible(this)) return
        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildStatusNotification())
    }

    private fun ensureStatusObserver() {
        if (statusObserverStarted) return
        statusObserverStarted = true
        scope.launch {
            combine(graph.workspace, WirelessAdbManager.status, graph.powerMonitorStatus) { _, _, _ -> Unit }
                .collect {
                    if (!destroyed) updateNotification()
                }
        }
    }

    private fun unregisterEventReceivers() {
        if (registered) {
            runCatching { unregisterReceiver(receiver) }
            registered = false
        }
        if (wifiCallbackRegistered) {
            runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(wifiCallback) }
            wifiCallbackRegistered = false
        }
        wifiNetworks.clear()
        lastEventAt.clear()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == togglePauseAction(this)) {
            graph.scope.launch {
                graph.guarded {
                    val currentlyPaused = graph.workspace.value?.paused == true
                    graph.setPaused(!currentlyPaused)
                }
            }
        }
        val visible = notificationsVisible(this)
        WirelessAdbManager.refreshStatus(this)
        try {
            val notification = buildStatusNotification()
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            graph.powerMonitorFailed()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (!visible) {
            graph.powerMonitorFailed()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        ensureStatusObserver()
        scope.launch {
            try {
                val listeningActive = graph.activatePowerMonitor {
                    withContext(Dispatchers.Main.immediate) {
                        if (destroyed) throw CancellationException("服务已停止")
                        check(notificationsVisible(this@PowerMonitorService))
                        if (!registered) {
                            val filter = IntentFilter().apply {
                                addAction(Intent.ACTION_POWER_CONNECTED)
                                addAction(Intent.ACTION_POWER_DISCONNECTED)
                                addAction(Intent.ACTION_SCREEN_OFF)
                                addAction(Intent.ACTION_SCREEN_ON)
                                addAction(Intent.ACTION_USER_PRESENT)
                                addAction(Intent.ACTION_BATTERY_LOW)
                                addAction(Intent.ACTION_BATTERY_OKAY)
                                addAction(Intent.ACTION_HEADSET_PLUG)
                                addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
                            }
                            if (Build.VERSION.SDK_INT >= 33) {
                                registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
                            } else {
                                registerReceiver(receiver, filter)
                            }
                            registered = true
                        }
                        if (!wifiCallbackRegistered) {
                            val connectivity = getSystemService(ConnectivityManager::class.java)
                            val request = NetworkRequest.Builder()
                                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                                .build()
                            connectivity.activeNetwork?.let { network ->
                                if (connectivity.getNetworkCapabilities(network)
                                        ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
                                ) wifiNetworks.add(network)
                            }
                            connectivity.registerNetworkCallback(request, wifiCallback, Handler(Looper.getMainLooper()))
                            wifiCallbackRegistered = true
                        }
                    }
                }
                if (!listeningActive) {
                    unregisterEventReceivers()
                    if (!isResidentEnabled(this@PowerMonitorService)) {
                        stopSelf(startId)
                        return@launch
                    }
                }
                updateNotification()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                graph.powerMonitorFailed()
                if (!isResidentEnabled(this@PowerMonitorService)) {
                    stopSelf(startId)
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        destroyed = true
        scope.cancel()
        unregisterEventReceivers()
        stopForeground(STOP_FOREGROUND_REMOVE)
        graph.powerMonitorStopped()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL = "autoflow_power_monitor"
        private const val PREFS_NAME = "autoflow_appearance"
        private const val KEY_RESIDENT_NOTIFICATION = "resident_notification_enabled"
        private const val NOTIFICATION_ID = 1
        private const val EVENT_DEBOUNCE_MILLIS = 750L

        private fun togglePauseAction(context: Context): String = "${context.packageName}.action.TOGGLE_PAUSE"

        internal fun isResidentEnabled(context: Context): Boolean =
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_RESIDENT_NOTIFICATION, true)

        internal fun setResidentEnabled(context: Context, enabled: Boolean) {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_RESIDENT_NOTIFICATION, enabled)
                .apply()
        }

        internal fun refreshNotification(context: Context) {
            if (!notificationsVisible(context)) return
            val graph = (context.applicationContext as? AutoFlowApplication)?.graph ?: return
            if (!graph.needsPowerMonitor() && !isResidentEnabled(context)) return
            runCatching {
                val intent = Intent(context.applicationContext, PowerMonitorService::class.java)
                context.applicationContext.startForegroundService(intent)
            }
        }

        internal fun notificationsVisible(context: Context): Boolean {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "后台守护与设备事件监听", NotificationManager.IMPORTANCE_LOW).apply {
                    setShowBadge(false)
                },
            )
            return (Build.VERSION.SDK_INT < 33 ||
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
                manager.areNotificationsEnabled() &&
                manager.getNotificationChannel(CHANNEL).importance != NotificationManager.IMPORTANCE_NONE
        }
    }
}

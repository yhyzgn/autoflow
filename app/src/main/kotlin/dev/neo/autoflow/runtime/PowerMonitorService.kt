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
import android.os.Build
import android.os.IBinder
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

class PowerMonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val graph get() = (application as AutoFlowApplication).graph
    private var registered = false
    private var destroyed = false
    private var wifiCallbackRegistered = false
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


    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val visible = notificationsVisible(this)
        try {
            val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val notification = Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("简流 · 设备事件监听中")
                .setContentText("监听屏幕、电源、Wi-Fi 和低电量事件；可在简流设置中暂停")
                .setContentIntent(open)
                .setOngoing(true)
                .build()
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
        scope.launch {
            try {
                val active = graph.activatePowerMonitor {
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
                if (!active) stopSelf(startId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                graph.powerMonitorFailed()
                stopSelf(startId)
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        destroyed = true
        scope.cancel()
        if (registered) unregisterReceiver(receiver)
        registered = false
        if (wifiCallbackRegistered) {
            getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(wifiCallback)
            wifiCallbackRegistered = false
        }
        wifiNetworks.clear()
        lastEventAt.clear()
        stopForeground(STOP_FOREGROUND_REMOVE)
        graph.powerMonitorStopped()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL = "autoflow_power_monitor"
        private const val NOTIFICATION_ID = 1
        private const val EVENT_DEBOUNCE_MILLIS = 750L

        internal fun notificationsVisible(context: Context): Boolean {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "设备事件监听", NotificationManager.IMPORTANCE_LOW))
            return (Build.VERSION.SDK_INT < 33 ||
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
                manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL).importance != NotificationManager.IMPORTANCE_NONE
        }
    }
}

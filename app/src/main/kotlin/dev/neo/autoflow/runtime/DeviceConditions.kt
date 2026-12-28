package dev.neo.autoflow.runtime

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import dev.neo.autoflow.core.DeviceCondition

internal data class BatteryState(val plugged: Boolean, val percent: Int?)

internal fun readBatteryState(context: Context): BatteryState? {
    val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
    val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    return BatteryState(
        plugged = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0,
        percent = if (level >= 0 && scale > 0) (level.toLong() * 100 / scale).toInt() else null,
    )
}

// Wi-Fi means the active network uses Wi-Fi, not internet reachability or a particular SSID.
internal fun isWifiConnected(context: Context): Boolean {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    return manager.getNetworkCapabilities(manager.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
}

internal fun readDeviceCondition(context: Context, condition: DeviceCondition, minimumBattery: Int): Boolean = when (condition) {
    DeviceCondition.WIFI_CONNECTED -> isWifiConnected(context)
    DeviceCondition.WIFI_DISCONNECTED -> !isWifiConnected(context)
    else -> {
        val battery = checkNotNull(readBatteryState(context)) { "无法读取电池状态" }
        when (condition) {
            DeviceCondition.CHARGING -> battery.plugged
            DeviceCondition.NOT_CHARGING -> !battery.plugged
            DeviceCondition.BATTERY_AT_LEAST -> checkNotNull(battery.percent) { "无法读取电量" } >= minimumBattery
            else -> error("不是电池条件")
        }
    }
}

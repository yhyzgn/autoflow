package dev.neo.autoflow.runtime

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.service.quicksettings.PendingIntentActivityWrapper
import androidx.core.service.quicksettings.TileServiceCompat
import dev.neo.autoflow.R
import kotlinx.coroutines.launch

class WirelessAdbTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        WirelessAdbManager.refreshStatus(this)
        updateTile(WirelessAdbManager.status.value)
    }

    override fun onClick() {
        super.onClick()
        val appContext = applicationContext
        val graph = (appContext as AutoFlowApplication).graph
        WirelessAdbManager.refreshStatus(appContext)
        val current = WirelessAdbManager.status.value
        when {
            !current.paired -> {
                val posted = if (WirelessAdbManager.isNativePairingSupported()) {
                    WirelessAdbNotificationPairing.showInputNotification(appContext)
                } else {
                    false
                }
                val target = if (posted && WirelessAdbManager.isNativePairingSupported()) {
                    Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                } else {
                    packageManager.getLaunchIntentForPackage(packageName)
                }
                if (target != null) {
                    target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    val wrapper = PendingIntentActivityWrapper(
                        this,
                        0,
                        target,
                        PendingIntent.FLAG_UPDATE_CURRENT,
                        false,
                    )
                    TileServiceCompat.startActivityAndCollapse(this, wrapper)
                }
            }
            current.state == WirelessAdbState.CONNECTED -> {
                graph.scope.launch {
                    WirelessAdbManager.disconnect(appContext)
                    updateTile(WirelessAdbManager.status.value)
                }
            }
            current.state == WirelessAdbState.CONNECTING || current.state == WirelessAdbState.PAIRING -> Unit
            else -> {
                qsTile?.let { tile ->
                    tile.state = Tile.STATE_UNAVAILABLE
                    if (Build.VERSION.SDK_INT >= 29) tile.subtitle = "连接中…"
                    tile.updateTile()
                }
                graph.scope.launch {
                    WirelessAdbManager.connect(appContext)
                    updateTile(WirelessAdbManager.status.value)
                }
            }
        }
    }

    private fun updateTile(snapshot: WirelessAdbSnapshot) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.tile_wireless_adb)
        tile.state = when (snapshot.state) {
            WirelessAdbState.CONNECTED -> Tile.STATE_ACTIVE
            WirelessAdbState.CONNECTING, WirelessAdbState.PAIRING -> Tile.STATE_UNAVAILABLE
            WirelessAdbState.DISCONNECTED, WirelessAdbState.ERROR, WirelessAdbState.UNPAIRED -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = when (snapshot.state) {
                WirelessAdbState.CONNECTED -> snapshot.endpoint ?: "已连接"
                WirelessAdbState.CONNECTING -> "连接中…"
                WirelessAdbState.PAIRING -> "配对中…"
                WirelessAdbState.DISCONNECTED -> "点此重连"
                WirelessAdbState.ERROR -> "点击重试"
                WirelessAdbState.UNPAIRED -> "点此配对"
            }
        }
        tile.updateTile()
    }
}

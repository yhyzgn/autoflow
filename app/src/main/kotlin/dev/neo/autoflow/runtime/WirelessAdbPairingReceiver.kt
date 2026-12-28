package dev.neo.autoflow.runtime

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import dev.neo.autoflow.R
import kotlinx.coroutines.launch

internal object WirelessAdbNotificationPairing {
    const val CHANNEL_ID = "autoflow_adb_pairing"
    const val NOTIFICATION_ID = 48201
    const val EXTRA_REMOTE_INPUT_CODE = "pairing_code"

    fun submitAction(context: Context): String = "${context.packageName}.action.WIRELESS_ADB_PAIR_SUBMIT"
    fun cancelAction(context: Context): String = "${context.packageName}.action.WIRELESS_ADB_PAIR_CANCEL"

    fun canPostNotification(context: Context): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        val permissionOk = Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return permissionOk && nm.areNotificationsEnabled()
    }

    fun showInputNotification(
        context: Context,
        title: String = "等待输入无线调试配对码",
        body: String = "开启「无线调试 → 使用配对码配对设备」后，直接在此下拉输入 6 位配对码发送",
    ): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        if (!canPostNotification(context)) return false
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "无线调试配对", NotificationManager.IMPORTANCE_HIGH),
        )
        val submitFlags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val submitIntent = PendingIntent.getBroadcast(
            context,
            1,
            Intent(context, WirelessAdbPairingReceiver::class.java).setAction(submitAction(context)),
            submitFlags,
        )
        val cancelIntent = PendingIntent.getBroadcast(
            context,
            2,
            Intent(context, WirelessAdbPairingReceiver::class.java).setAction(cancelAction(context)),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val remoteInput = RemoteInput.Builder(EXTRA_REMOTE_INPUT_CODE)
            .setLabel("输入 6 位配对码")
            .build()
        val pairAction = Notification.Action.Builder(
            null,
            "输入配对码",
            submitIntent,
        ).addRemoteInput(remoteInput).build()
        val cancelAction = Notification.Action.Builder(
            null,
            "取消",
            cancelIntent,
        ).build()
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .addAction(pairAction)
            .addAction(cancelAction)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        nm.notify(NOTIFICATION_ID, notification)
        return true
    }

    fun showStatusNotification(context: Context, title: String, body: String, ongoing: Boolean = false) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (!canPostNotification(context)) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "无线调试配对", NotificationManager.IMPORTANCE_HIGH),
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setOnlyAlertOnce(true)
            .build()
        nm.notify(NOTIFICATION_ID, notification)
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    }
}

class WirelessAdbPairingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            WirelessAdbNotificationPairing.cancelAction(context) -> {
                WirelessAdbNotificationPairing.cancel(context)
            }
            WirelessAdbNotificationPairing.submitAction(context) -> {
                val input = RemoteInput.getResultsFromIntent(intent)
                    ?.getCharSequence(WirelessAdbNotificationPairing.EXTRA_REMOTE_INPUT_CODE)
                    ?.toString()
                    .orEmpty()
                    .trim()
                val appContext = context.applicationContext
                val pending = goAsync()
                val graph = (appContext as AutoFlowApplication).graph
                graph.scope.launch {
                    try {
                        WirelessAdbNotificationPairing.showStatusNotification(
                            appContext,
                            "正在配对无线调试…",
                            "正在通过 mDNS 发现本机配对端口并完成 TLS 握手",
                            ongoing = true,
                        )
                        val result = WirelessAdbManager.pair(appContext, input)
                        if (result.isSuccess) {
                            WirelessAdbNotificationPairing.showStatusNotification(
                                appContext,
                                "无线调试配对成功",
                                result.getOrNull() ?: "现在可直接执行免 Root 强停应用",
                                ongoing = false,
                            )
                        } else {
                            WirelessAdbNotificationPairing.showInputNotification(
                                appContext,
                                "配对未成功，可重新输入",
                                result.exceptionOrNull()?.message ?: "请检查配对码并重试",
                            )
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }
}

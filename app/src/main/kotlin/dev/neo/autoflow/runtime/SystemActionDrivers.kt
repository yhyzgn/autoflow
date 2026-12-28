package dev.neo.autoflow.runtime

import android.Manifest
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import dev.neo.autoflow.R
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.AppLaunchMode
import dev.neo.autoflow.core.AudioStream
import dev.neo.autoflow.core.MediaCommand
import dev.neo.autoflow.core.TorchMode
import dev.neo.autoflow.core.label
import java.net.URI
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal suspend fun executeToast(context: Context, action: Action.Toast): String {
    require(action.version == 1 && action.message.isNotBlank() && action.message.length <= 500) {
        "展开后的轻提示内容超出长度限制"
    }
    withContext(Dispatchers.Main.immediate) {
        Toast.makeText(
            context.applicationContext,
            action.message,
            if (action.longDuration) Toast.LENGTH_LONG else Toast.LENGTH_SHORT,
        ).show()
    }
    return ""
}

internal suspend fun executeClipboardCopy(context: Context, action: Action.ClipboardCopy): String {
    require(action.version == 1 && action.text.length <= 65_536) { "展开后的剪贴板内容超出长度限制" }
    withContext(Dispatchers.Main.immediate) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
            ?: error("此设备不支持剪贴板服务")
        clipboard.setPrimaryClip(ClipData.newPlainText("AutoFlow", action.text))
    }
    return ""
}

internal fun isAppInForeground(context: Context): Boolean {
    val am = context.getSystemService(ActivityManager::class.java) ?: return false
    val pid = Process.myPid()
    return am.runningAppProcesses.orEmpty().any {
        it.pid == pid && it.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }
}

internal fun canLaunchActivityNow(context: Context): Boolean =
    Build.VERSION.SDK_INT < 29 || isAppInForeground(context) || Settings.canDrawOverlays(context)

private const val LAUNCH_FALLBACK_CHANNEL = "autoflow_launch_fallback"

internal fun postLaunchFallbackNotification(context: Context, title: String, body: String, targetIntent: Intent) {
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    val allowed = (Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
        nm.areNotificationsEnabled()
    if (!allowed) return
    nm.createNotificationChannel(NotificationChannel(LAUNCH_FALLBACK_CHANNEL, "后台启动提醒", NotificationManager.IMPORTANCE_HIGH))
    val pending = PendingIntent.getActivity(
        context,
        targetIntent.hashCode(),
        targetIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = Notification.Builder(context, LAUNCH_FALLBACK_CHANNEL)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(title)
        .setContentText(body)
        .setContentIntent(pending)
        .setAutoCancel(true)
        .build()
    nm.notify(("launch:" + (targetIntent.component?.packageName ?: targetIntent.dataString ?: title)).hashCode(), notification)
}

private fun resolveAppLaunchIntent(context: Context, packageName: String): Intent? {
    val pm = context.packageManager
    pm.getLaunchIntentForPackage(packageName)?.let { return it }
    val query = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setPackage(packageName)
    val resolved = runCatching { pm.queryIntentActivities(query, 0) }.getOrDefault(emptyList()).firstOrNull()
        ?: return null
    val activity = resolved.activityInfo ?: return null
    return Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(ComponentName(activity.packageName, activity.name))
}

internal suspend fun executeLaunchApp(context: Context, action: Action.LaunchApp): String {
    require(action.version == 1 && action.packageName.isNotBlank() && action.packageName.length <= 256) {
        "应用包名无效"
    }
    val intent = resolveAppLaunchIntent(context, action.packageName)
        ?: error("未找到可启动的应用（${action.packageName}）")
    val flags = when (action.launchMode) {
        AppLaunchMode.NORMAL -> Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        AppLaunchMode.NEW_TASK -> Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT
        AppLaunchMode.CLEAR_TASK -> Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        AppLaunchMode.EXCLUDE_RECENTS -> Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
    }
    intent.addFlags(flags)
    val pm = context.packageManager
    val appLabel = runCatching {
        pm.getApplicationLabel(pm.getApplicationInfo(action.packageName, 0)).toString()
    }.getOrDefault(action.packageName).ifBlank { action.packageName }
    val modePrefix = if (action.launchMode == AppLaunchMode.NORMAL) "" else "（${action.launchMode.label()}）"

    if (!canLaunchActivityNow(context)) {
        val component = intent.component
        if (component != null) {
            val via = tryStartComponentViaPrivilegedShell(
                context,
                component.flattenToShortString(),
                action.launchMode,
            )
            if (via != null) {
                return "已通过 $via 启动「$appLabel」$modePrefix"
            }
        }
        postLaunchFallbackNotification(
            context,
            "点击打开「$appLabel」",
            "后台自动启动受系统限制；请开启悬浮窗权限或配对无线调试 ADB",
            intent,
        )
        error("后台启动「$appLabel」被 Android 限制：请到设置配对“无线调试 ADB”（免悬浮窗直启），或开启“悬浮窗（显示在其他应用上层）”权限")
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        error("未找到可启动的应用")
    } catch (_: SecurityException) {
        error("系统拒绝从当前状态启动「$appLabel」，请检查悬浮窗与后台弹出界面权限")
    }
    val interactive = context.getSystemService(PowerManager::class.java)?.isInteractive ?: true
    return if (interactive) "已请求启动「$appLabel」$modePrefix" else "已请求启动「$appLabel」$modePrefix（锁屏状态下需解锁后显示）"
}

internal suspend fun executeOpenUrl(context: Context, action: Action.OpenUrl): String {
    require(action.version == 1 && action.url.length <= 8192) { "展开后的网页地址无效" }
    val uri = try { URI(action.url) } catch (_: Exception) {
        throw IllegalArgumentException("展开后的 HTTPS 地址无效")
    }
    require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null &&
        (uri.port == -1 || uri.port in 1..65535)) {
        "打开网页须使用不含凭据的有效 HTTPS 地址"
    }
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(action.url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (!canLaunchActivityNow(context)) {
        val via = tryStartViewIntentViaPrivilegedShell(context, Intent.ACTION_VIEW, uri = action.url)
        if (via != null) return "已通过 $via 打开网页"
        postLaunchFallbackNotification(context, "点击打开网页", "后台自动打开浏览器受系统限制；授予悬浮窗或配对无线调试 ADB 后可自动弹出", intent)
        error("后台打开网页被系统限制：请配对无线调试 ADB 或开启“悬浮窗（显示在其他应用上层）”权限")
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        error("未找到可打开该网页的浏览器")
    } catch (_: SecurityException) {
        error("系统拒绝打开该网页")
    }
    return ""
}

internal suspend fun executeTorch(context: Context, action: Action.Torch): String {
    require(action.version == 1) { "手电筒动作版本不受支持" }
    val cameraManager = context.getSystemService(CameraManager::class.java)
        ?: error("此设备不支持相机闪光灯控制")
    val cameraId = try {
        val ids = cameraManager.cameraIdList
        ids.firstOrNull { id ->
            val chars = cameraManager.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: ids.firstOrNull { id ->
            cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    } catch (_: CameraAccessException) {
        error("无法访问闪光灯硬件")
    } catch (_: SecurityException) {
        error("系统拒绝访问闪光灯硬件")
    } ?: error("此设备没有可用的闪光灯")

    val targetOn = when (action.mode) {
        TorchMode.ON -> true
        TorchMode.OFF -> false
        TorchMode.TOGGLE -> !readCurrentTorchState(cameraManager, cameraId)
    }
    try {
        cameraManager.setTorchMode(cameraId, targetOn)
    } catch (_: CameraAccessException) {
        error("闪光灯正被占用或不可用")
    } catch (_: SecurityException) {
        error("系统拒绝切换手电筒状态")
    } catch (_: IllegalArgumentException) {
        error("闪光灯硬件不支持手电筒模式")
    }
    return if (targetOn) "手电筒已开启" else "手电筒已关闭"
}

private suspend fun readCurrentTorchState(cameraManager: CameraManager, cameraId: String): Boolean {
    val state = CompletableDeferred<Boolean>()
    val callback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(id: String, enabled: Boolean) {
            if (id == cameraId) state.complete(enabled)
        }
    }
    return try {
        cameraManager.registerTorchCallback(callback, Handler(Looper.getMainLooper()))
        withTimeoutOrNull(400L) { state.await() } ?: false
    } catch (_: Exception) {
        false
    } finally {
        runCatching { cameraManager.unregisterTorchCallback(callback) }
    }
}

internal fun executeMediaControl(context: Context, action: Action.MediaControl): String {
    require(action.version == 1) { "媒体控制版本不受支持" }
    val audio = context.getSystemService(AudioManager::class.java)
        ?: error("此设备不支持媒体控制")
    val keyCode = when (action.command) {
        MediaCommand.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        MediaCommand.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
        MediaCommand.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        MediaCommand.STOP -> KeyEvent.KEYCODE_MEDIA_STOP
    }
    try {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    } catch (_: SecurityException) {
        error("系统拒绝发送媒体控制指令")
    }
    return ""
}

internal suspend fun executeStreamVolume(context: Context, action: Action.StreamVolume): String {
    require(action.version == 1 && action.percent in 0..100) { "通道音量须为 0–100%" }
    val streamType = when (action.stream) {
        AudioStream.MEDIA -> AudioManager.STREAM_MUSIC
        AudioStream.RING -> AudioManager.STREAM_RING
        AudioStream.NOTIFICATION -> AudioManager.STREAM_NOTIFICATION
        AudioStream.ALARM -> AudioManager.STREAM_ALARM
        AudioStream.CALL -> AudioManager.STREAM_VOICE_CALL
    }
    val audio = context.getSystemService(AudioManager::class.java) ?: error("此设备不支持音量控制")
    val min = if (Build.VERSION.SDK_INT >= 28) audio.getStreamMinVolume(streamType) else 0
    val max = audio.getStreamMaxVolume(streamType)
    val target = min + ((max - min) * action.percent / 100.0).roundToInt()
    if (action.stream in setOf(AudioStream.RING, AudioStream.NOTIFICATION) && action.percent == 0) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 24 && !nm.isNotificationPolicyAccessGranted) {
            val shell = PrivilegedShell.execute(context, "cmd media_session volume --stream $streamType --set $target")
            if (shell.succeeded) return "已通过 ${shell.via} 将${action.stream.label()}设为 ${action.percent}%"
            error("将铃声或通知静音需要勿扰权限（或配对无线调试 ADB）")
        }
    }
    try {
        check(!audio.isVolumeFixed) { "当前设备音量已固定，无法调整" }
        audio.setStreamVolume(streamType, target, 0)
        check(audio.getStreamVolume(streamType) == target) { "系统拒绝修改该通道音量" }
    } catch (_: SecurityException) {
        val shell = PrivilegedShell.execute(context, "cmd media_session volume --stream $streamType --set $target")
        if (shell.succeeded) return "已通过 ${shell.via} 将${action.stream.label()}设为 ${action.percent}%"
        error("需要勿扰权限或系统拒绝修改音量")
    }
    return ""
}

internal suspend fun executeAutoBrightness(context: Context, action: Action.AutoBrightness): String {
    require(action.version == 1) { "自动亮度版本不受支持" }
    val target = if (action.enabled) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
    if (!Settings.System.canWrite(context)) {
        val shell = PrivilegedShell.execute(context, "settings put system screen_brightness_mode $target")
        if (shell.succeeded) return "已通过 ${shell.via} ${if (action.enabled) "开启" else "关闭"}自动亮度"
        error("需要修改系统设置的权限（或配对无线调试 ADB）")
    }
    try {
        val resolver = context.contentResolver
        check(Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, target))
        check(Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE) == target)
    } catch (_: SecurityException) {
        error("需要修改系统设置的权限")
    } catch (_: Exception) {
        error("系统拒绝修改自动亮度开关")
    }
    return ""
}

internal suspend fun executeScreenTimeout(context: Context, action: Action.ScreenTimeout): String {
    require(action.version == 1 && action.seconds in 15..1800) { "息屏时间须为 15–1800 秒" }
    val millis = action.seconds * 1000
    if (!Settings.System.canWrite(context)) {
        val shell = PrivilegedShell.execute(context, "settings put system screen_off_timeout $millis")
        if (shell.succeeded) return "已通过 ${shell.via} 将息屏时间设为 ${action.seconds} 秒"
        error("需要修改系统设置的权限（或配对无线调试 ADB）")
    }
    try {
        val resolver = context.contentResolver
        check(Settings.System.putInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT, millis))
        check(Settings.System.getInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT) == millis)
    } catch (_: SecurityException) {
        error("需要修改系统设置的权限")
    } catch (_: Exception) {
        error("系统拒绝修改息屏时间")
    }
    return ""
}

internal fun executeShareText(context: Context, action: Action.ShareText): String {
    require(action.version == 1 && action.text.isNotBlank() && action.text.length <= 65_536) {
        "展开后的分享内容无效或超出限制"
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, action.text)
        if (action.subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, action.subject)
    }
    val chooser = Intent.createChooser(send, "分享内容").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (!canLaunchActivityNow(context)) {
        postLaunchFallbackNotification(context, "点击分享内容", "后台自动调起分享受系统限制；授予悬浮窗权限后可自动弹出", chooser)
        error("后台调起分享面板被系统限制：请到设置开启“悬浮窗（显示在其他应用上层）”权限")
    }
    try {
        context.startActivity(chooser)
    } catch (_: ActivityNotFoundException) {
        error("未找到可接收分享的应用")
    } catch (_: SecurityException) {
        error("系统拒绝打开分享面板")
    }
    return ""
}

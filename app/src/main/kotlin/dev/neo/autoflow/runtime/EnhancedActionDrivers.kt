package dev.neo.autoflow.runtime

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.Settings
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.CloseAppMethod
import dev.neo.autoflow.core.DeviceInfoSnapshot
import dev.neo.autoflow.core.SystemSettingsTarget
import dev.neo.autoflow.core.label
import dev.neo.autoflow.core.validSafeFileName
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

private val safePackageRegex = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

private sealed interface RootForceStopResult {
    data object Succeeded : RootForceStopResult
    data class Failed(val reason: String) : RootForceStopResult
}

private suspend fun tryRootForceStop(packageName: String): RootForceStopResult = withContext(Dispatchers.IO) {
    require(safePackageRegex.matches(packageName)) { "应用包名格式不安全" }
    runInterruptible {
        val process = try {
            ProcessBuilder("su", "-c", "am force-stop $packageName")
                .redirectErrorStream(true)
                .start()
        } catch (_: Exception) {
            return@runInterruptible RootForceStopResult.Failed("设备未安装 su 或未获取 Root 权限")
        }
        try {
            val finished = process.waitFor(5, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return@runInterruptible RootForceStopResult.Failed("Root 强停命令超时（请确认是否弹出 Root 授权窗）")
            }
            val output = runCatching { process.inputStream.bufferedReader().readText().trim() }.getOrDefault("")
            if (process.exitValue() == 0) {
                RootForceStopResult.Succeeded
            } else {
                val detail = output.take(120).ifBlank { "退出码 ${process.exitValue()}" }
                RootForceStopResult.Failed("Root 拒绝授权或执行失败（$detail）")
            }
        } finally {
            runCatching { process.destroy() }
        }
    }
}

internal suspend fun executeCloseApp(context: Context, action: Action.CloseApp): String {
    require(action.version == 1 && safePackageRegex.matches(action.packageName) && action.packageName.length <= 256) {
        "要关闭的应用包名无效"
    }
    require(action.packageName != context.packageName) {
        "不能使用关闭应用动作强杀默行自身"
    }
    val pm = context.packageManager
    val appInfo = runCatching { pm.getApplicationInfo(action.packageName, 0) }.getOrNull()
        ?: error("未找到已安装的应用（${action.packageName}）")
    val appLabel = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(action.packageName).ifBlank { action.packageName }

    return when (action.method) {
        CloseAppMethod.WIRELESS_ADB -> {
            val adb = WirelessAdbManager.forceStop(context, action.packageName)
            if (adb.isSuccess) {
                "已通过无线调试 ADB 强制停止「$appLabel」（进程已结束）"
            } else {
                error("无线调试强停「$appLabel」失败：${adb.exceptionOrNull()?.message ?: "请检查设置中的无线调试配对状态"}")
            }
        }
        CloseAppMethod.ROOT_FORCE_STOP -> {
            when (val root = tryRootForceStop(action.packageName)) {
                RootForceStopResult.Succeeded -> "已通过 Root 强制停止「$appLabel」"
                is RootForceStopResult.Failed -> error("强制停止「$appLabel」失败：${root.reason}")
            }
        }
        CloseAppMethod.BACKGROUND_KILL -> {
            val am = context.getSystemService(ActivityManager::class.java)
                ?: error("此设备不支持后台进程管理服务")
            am.killBackgroundProcesses(action.packageName)
            "已请求清理「$appLabel」的后台缓存进程（非强杀，无法关闭前台或受保护应用）"
        }
        CloseAppMethod.AUTO -> {
            val adbPaired = WirelessAdbManager.isPairedOrConnected(context)
            val adbFailureReason: String? = if (adbPaired) {
                val adb = WirelessAdbManager.forceStop(context, action.packageName)
                if (adb.isSuccess) {
                    return "已通过无线调试 ADB 强制停止「$appLabel」（进程已结束）"
                }
                adb.exceptionOrNull()?.message
            } else {
                null
            }
            when (val root = tryRootForceStop(action.packageName)) {
                RootForceStopResult.Succeeded -> "已通过 Root 强制停止「$appLabel」"
                is RootForceStopResult.Failed -> {
                    if (adbPaired) {
                        error("强制停止「$appLabel」失败：${adbFailureReason ?: "无线调试未返回成功"}（Root 不可用：${root.reason}）")
                    }
                    val am = context.getSystemService(ActivityManager::class.java)
                        ?: error("此设备不支持后台进程管理服务")
                    am.killBackgroundProcesses(action.packageName)
                    "未能真强杀（尚未配对无线调试且无 Root：${root.reason}），已降级清理「$appLabel」后台缓存；请在「设置 → 无线调试 ADB」完成一次配对"
                }
            }
        }
        CloseAppMethod.OPEN_APP_INFO -> {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${action.packageName}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (!canLaunchActivityNow(context)) {
                postLaunchFallbackNotification(context, "点击前往强停「$appLabel」", "后台打开应用详情页受系统限制；授予悬浮窗权限后可自动弹出", intent)
                error("后台打开「$appLabel」详情页被系统限制：请到设置开启“悬浮窗（显示在其他应用上层）”权限")
            }
            try {
                context.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                error("此设备未提供应用详情设置页")
            } catch (_: SecurityException) {
                error("系统拒绝打开应用详情设置页")
            }
            "已打开「$appLabel」的应用详情页（可点击强行停止）"
        }
    }
}

internal suspend fun executeGoHome(context: Context, action: Action.GoHome): String {
    require(action.version == 1) { "返回桌面版本不受支持" }
    val intent = Intent(Intent.ACTION_MAIN).apply {
        addCategory(Intent.CATEGORY_HOME)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (!canLaunchActivityNow(context)) {
        val via = tryStartViewIntentViaPrivilegedShell(context, Intent.ACTION_MAIN, category = Intent.CATEGORY_HOME)
        if (via != null) return ""
        postLaunchFallbackNotification(context, "点击返回桌面", "后台返回桌面受系统限制；授予悬浮窗或配对无线调试 ADB 后可自动执行", intent)
        error("后台返回桌面被系统限制：请配对无线调试 ADB 或开启“悬浮窗（显示在其他应用上层）”权限")
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        error("未找到可用的系统桌面")
    } catch (_: SecurityException) {
        error("系统拒绝返回桌面")
    }
    return ""
}

internal suspend fun executeOpenSystemSettings(context: Context, action: Action.OpenSystemSettings): String {
    require(action.version == 1) { "打开系统设置版本不受支持" }
    val settingsAction = when (action.target) {
        SystemSettingsTarget.WIFI -> Settings.ACTION_WIFI_SETTINGS
        SystemSettingsTarget.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
        SystemSettingsTarget.WIRELESS -> Settings.ACTION_WIRELESS_SETTINGS
        SystemSettingsTarget.LOCATION -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
        SystemSettingsTarget.BATTERY -> Intent.ACTION_POWER_USAGE_SUMMARY
        SystemSettingsTarget.DISPLAY -> Settings.ACTION_DISPLAY_SETTINGS
        SystemSettingsTarget.SOUND -> Settings.ACTION_SOUND_SETTINGS
        SystemSettingsTarget.NOTIFICATIONS -> Settings.ACTION_APP_NOTIFICATION_SETTINGS
        SystemSettingsTarget.ACCESSIBILITY -> Settings.ACTION_ACCESSIBILITY_SETTINGS
        SystemSettingsTarget.DATE_TIME -> Settings.ACTION_DATE_SETTINGS
        SystemSettingsTarget.APPLICATION_DETAILS -> Settings.ACTION_APPLICATION_DETAILS_SETTINGS
        SystemSettingsTarget.DEVELOPER -> Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
    }
    val intent = when (action.target) {
        SystemSettingsTarget.NOTIFICATIONS -> Intent(settingsAction).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        SystemSettingsTarget.APPLICATION_DETAILS -> {
            val pkg = action.packageName.ifBlank { context.packageName }
            Intent(settingsAction, Uri.parse("package:$pkg"))
        }
        else -> Intent(settingsAction)
    }.apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (!canLaunchActivityNow(context)) {
        val uri = if (action.target == SystemSettingsTarget.APPLICATION_DETAILS) {
            "package:${action.packageName.ifBlank { context.packageName }}"
        } else null
        val via = tryStartViewIntentViaPrivilegedShell(context, settingsAction, uri = uri)
        if (via != null) return "已通过 $via 打开${action.target.label()}"
        postLaunchFallbackNotification(context, "点击打开${action.target.label()}", "后台打开系统设置受系统限制；授予悬浮窗或配对无线调试 ADB 后可自动弹出", intent)
        error("后台打开「${action.target.label()}」被系统限制：请配对无线调试 ADB 或开启“悬浮窗（显示在其他应用上层）”权限")
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        error("此设备未提供「${action.target.label()}」页面")
    } catch (_: SecurityException) {
        error("系统拒绝打开「${action.target.label()}」")
    }
    return "已打开${action.target.label()}"
}

internal fun executeCancelNotifications(context: Context, action: Action.CancelNotifications): String {
    require(action.version == 1) { "清除通知版本不受支持" }
    val nm = context.getSystemService(NotificationManager::class.java)
        ?: error("此设备不支持通知管理服务")
    val active = runCatching { nm.activeNotifications.size }.getOrDefault(0)
    nm.cancelAll()
    return if (active > 0) "已清除 $active 条默行通知" else "已清除默行通知"
}

internal fun executeSetAlarm(context: Context, action: Action.SetAlarm): String {
    require(action.version == 1 && action.hour in 0..23 && action.minute in 0..59 && action.message.length <= 200) {
        "系统闹钟参数无效"
    }
    val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
        putExtra(AlarmClock.EXTRA_HOUR, action.hour)
        putExtra(AlarmClock.EXTRA_MINUTES, action.minute)
        if (action.message.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, action.message)
        putExtra(AlarmClock.EXTRA_SKIP_UI, action.skipUi)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (!canLaunchActivityNow(context)) {
        postLaunchFallbackNotification(context, "点击创建 %02d:%02d 闹钟".format(action.hour, action.minute), "后台拉起系统时钟受限；授予悬浮窗权限后可自动创建", intent)
        error("后台创建系统闹钟被系统限制：请到设置开启“悬浮窗（显示在其他应用上层）”权限")
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        error("此设备没有支持创建闹钟的系统时钟应用")
    } catch (_: SecurityException) {
        error("系统拒绝创建闹钟，请检查时钟应用权限")
    }
    return ""
}

internal fun executeSetTimer(context: Context, action: Action.SetTimer): String {
    require(action.version == 1 && action.seconds in 1..86_400 && action.message.length <= 200) {
        "系统倒计时参数无效"
    }
    val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
        putExtra(AlarmClock.EXTRA_LENGTH, action.seconds)
        if (action.message.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, action.message)
        putExtra(AlarmClock.EXTRA_SKIP_UI, action.skipUi)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (!canLaunchActivityNow(context)) {
        postLaunchFallbackNotification(context, "点击启动 ${action.seconds} 秒倒计时", "后台拉起系统时钟受限；授予悬浮窗权限后可自动启动", intent)
        error("后台创建系统倒计时被系统限制：请到设置开启“悬浮窗（显示在其他应用上层）”权限")
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        error("此设备没有支持倒计时的系统时钟应用")
    } catch (_: SecurityException) {
        error("系统拒绝创建倒计时")
    }
    return ""
}

internal fun executeDialNumber(context: Context, action: Action.DialNumber): String {
    val trimmed = action.phoneNumber.trim()
    require(action.version == 1 && trimmed.isNotEmpty() && trimmed.length <= 64 && Regex("^[0-9+*#\\-() ]{1,40}$").matches(trimmed)) {
        "展开后的电话号码无效"
    }
    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(trimmed)}")).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (!canLaunchActivityNow(context)) {
        postLaunchFallbackNotification(context, "点击拨号 $trimmed", "后台拉起拨号盘受系统限制；授予悬浮窗权限后可自动弹出", intent)
        error("后台打开拨号盘被系统限制：请到设置开启“悬浮窗（显示在其他应用上层）”权限")
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        error("此设备没有可用的拨号应用")
    } catch (_: SecurityException) {
        error("系统拒绝打开拨号盘")
    }
    return ""
}

internal suspend fun executeOpenDeepLink(context: Context, action: Action.OpenDeepLink): String {
    val trimmed = action.uri.trim()
    val parsed = try { URI(trimmed) } catch (_: Exception) { null }
    require(action.version == 1 && trimmed.isNotEmpty() && trimmed.length <= 8192 && !parsed?.scheme.isNullOrBlank() && !parsed?.scheme.equals("file", ignoreCase = true)) {
        "展开后的深度链接无效或包含不允许的 file:// 协议"
    }
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (action.packageName.isNotBlank()) setPackage(action.packageName)
    }
    if (!canLaunchActivityNow(context)) {
        val via = tryStartViewIntentViaPrivilegedShell(
            context,
            Intent.ACTION_VIEW,
            uri = trimmed,
            packageName = action.packageName.ifBlank { null },
        )
        if (via != null) return "已通过 $via 打开 ${parsed?.scheme}:// 链接"
        postLaunchFallbackNotification(context, "点击打开深度链接", "后台拉起目标应用受系统限制；授予悬浮窗或配对无线调试 ADB 后可自动跳转", intent)
        error("后台打开深度链接被系统限制：请配对无线调试 ADB 或开启“悬浮窗（显示在其他应用上层）”权限")
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        error("未找到可处理该深度链接的应用（${parsed?.scheme}://）")
    } catch (_: SecurityException) {
        error("系统拒绝打开该深度链接")
    }
    return "已请求打开 ${parsed?.scheme}:// 链接"
}

internal suspend fun executeScreenRotation(context: Context, action: Action.ScreenRotation): String {
    require(action.version == 1) { "屏幕自动旋转版本不受支持" }
    val target = if (action.enabled) 1 else 0
    if (!Settings.System.canWrite(context)) {
        val shell = PrivilegedShell.execute(context, "settings put system accelerometer_rotation $target")
        if (shell.succeeded) return "已通过 ${shell.via} ${if (action.enabled) "开启自动旋转" else "锁定屏幕方向"}"
        error("需要修改系统设置的权限（或配对无线调试 ADB）")
    }
    try {
        val resolver = context.contentResolver
        check(Settings.System.putInt(resolver, Settings.System.ACCELEROMETER_ROTATION, target))
        check(Settings.System.getInt(resolver, Settings.System.ACCELEROMETER_ROTATION) == target)
    } catch (_: SecurityException) {
        error("需要修改系统设置的权限")
    } catch (_: Exception) {
        error("系统拒绝修改屏幕自动旋转设置")
    }
    return ""
}

internal suspend fun executeFileDelete(context: Context, action: Action.FileDelete): String = withContext(Dispatchers.IO) {
    require(action.version == 1 && validSafeFileName(action.fileName)) { "文件名不合法或包含非法路径" }
    val target = resolvePrivateNoteFile(context, action.fileName)
    if (!target.exists()) return@withContext "文件「${action.fileName.trim()}」本就不存在"
    check(target.isFile && target.delete()) { "无法删除文件「${action.fileName.trim()}」" }
    "已删除文件「${action.fileName.trim()}」"
}

internal fun readDeviceInfoSnapshot(context: Context): DeviceInfoSnapshot {
    val model = Build.MODEL?.trim().orEmpty().ifBlank { "Android" }
    val androidVersion = Build.VERSION.RELEASE?.trim().orEmpty().ifBlank { "API ${Build.VERSION.SDK_INT}" }
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
    val networkType = when {
        caps == null -> "none"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "vpn"
        else -> "other"
    }
    val audio = context.getSystemService(AudioManager::class.java)
    val mediaPercent = if (audio == null) {
        0
    } else {
        val min = if (Build.VERSION.SDK_INT >= 28) audio.getStreamMinVolume(AudioManager.STREAM_MUSIC) else 0
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val cur = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (max <= min) 0 else (((cur - min).toDouble() / (max - min).toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
    }
    return DeviceInfoSnapshot(
        model = model,
        androidVersion = androidVersion,
        networkType = networkType,
        mediaVolumePercent = mediaPercent,
    )
}

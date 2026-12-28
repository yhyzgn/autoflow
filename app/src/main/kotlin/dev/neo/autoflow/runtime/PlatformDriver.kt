package dev.neo.autoflow.runtime

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import dev.neo.autoflow.R
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.RingerMode
import kotlin.math.roundToInt
import java.io.ByteArrayOutputStream
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class PlatformDriver(private val context: Context, private val runId: String) {
    private var notificationId = 0

    suspend fun execute(action: Action): String {
        currentCoroutineContext().ensureActive()
        return when (action) {
            is Action.Notify -> notify(action)
            is Action.Wait -> {
                require(action.seconds in 1..300) { "等待时长超出范围" }
                delay(action.seconds * 1000)
                ""
            }
            is Action.Vibrate -> {
                require(action.milliseconds in 1..5000) { "振动时长超出范围" }
                val vibrator = context.getSystemService(Vibrator::class.java)
                check(vibrator.hasVibrator()) { "此设备没有振动器" }
                vibrator.vibrate(VibrationEffect.createOneShot(action.milliseconds, VibrationEffect.DEFAULT_AMPLITUDE))
                ""
            }
            is Action.HttpRequest -> request(action)
            is Action.RingerMode -> ringerMode(action)
            is Action.MediaVolume -> mediaVolume(action)
            is Action.ScreenBrightness -> screenBrightness(action)
            is Action.Toast -> executeToast(context, action)
            is Action.ClipboardCopy -> executeClipboardCopy(context, action)
            is Action.LaunchApp -> executeLaunchApp(context, action)
            is Action.OpenUrl -> executeOpenUrl(context, action)
            is Action.Torch -> executeTorch(context, action)
            is Action.MediaControl -> executeMediaControl(context, action)
            is Action.StreamVolume -> executeStreamVolume(context, action)
            is Action.AutoBrightness -> executeAutoBrightness(context, action)
            is Action.ScreenTimeout -> executeScreenTimeout(context, action)
            is Action.ShareText -> executeShareText(context, action)
            is Action.Beep -> executeBeep(action)
            is Action.Say -> executeSay(context, action)
            is Action.ClipboardRead -> executeClipboardRead(context)
            is Action.FileWrite -> executeFileWrite(context, action)
            is Action.FileRead -> executeFileRead(context, action)
            is Action.DndMode -> executeDndMode(context, action)
            is Action.CloseApp -> executeCloseApp(context, action)
            is Action.GoHome -> executeGoHome(context, action)
            is Action.OpenSystemSettings -> executeOpenSystemSettings(context, action)
            is Action.CancelNotifications -> executeCancelNotifications(context, action)
            is Action.SetAlarm -> executeSetAlarm(context, action)
            is Action.SetTimer -> executeSetTimer(context, action)
            is Action.DialNumber -> executeDialNumber(context, action)
            is Action.OpenDeepLink -> executeOpenDeepLink(context, action)
            is Action.FileDelete -> executeFileDelete(context, action)
            is Action.ScreenRotation -> executeScreenRotation(context, action)
            is Action.ToggleWifi -> executeToggleWifi(context, action)
            is Action.ToggleBluetooth -> executeToggleBluetooth(context, action)
            is Action.ToggleMobileData -> executeToggleMobileData(context, action)
            is Action.ToggleAirplaneMode -> executeToggleAirplaneMode(context, action)
            is Action.ToggleLocation -> executeToggleLocation(context, action)
            is Action.ToggleDarkMode -> executeToggleDarkMode(context, action)
            is Action.TogglePowerSaver -> executeTogglePowerSaver(context, action)
            is Action.ToggleNfc -> executeToggleNfc(context, action)
            is Action.GlobalKeyEvent -> executeGlobalKeyEvent(context, action)
            is Action.AppEnableState -> executeAppEnableState(context, action)
            is Action.SystemSettingWrite -> executeSystemSettingWrite(context, action)
            is Action.SetVariable, is Action.Branch, is Action.Loop, is Action.WaitUntil, is Action.Stop,
            is Action.MathEval, is Action.VariableClear, is Action.Goto,
            is Action.SetGlobalVariable, is Action.ClearGlobalVariable,
            is Action.PerformTask, is Action.Return,
            is Action.JsonExtract, is Action.TextTransform,
            is Action.BatteryRead, is Action.WifiRead,
            is Action.ArrayOp, is Action.RegexExtract,
            is Action.WaitRandom, is Action.RandomNumber,
            is Action.FormatDateTime, is Action.DeviceInfoRead -> error("变量与流程控制应由工作流引擎执行")
        }.also { currentCoroutineContext().ensureActive() }
    }

    private suspend fun ringerMode(action: Action.RingerMode): String {
        require(action.version == 1) { "铃声模式版本不受支持" }
        if (action.mode == RingerMode.VIBRATE) {
            check(context.getSystemService(Vibrator::class.java).hasVibrator()) { "此设备没有振动器" }
        }
        val audio = context.getSystemService(AudioManager::class.java)
        val target = when (action.mode) {
            RingerMode.RINGING -> AudioManager.RINGER_MODE_NORMAL
            RingerMode.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
            RingerMode.SILENT -> AudioManager.RINGER_MODE_SILENT
        }
        val notifications = context.getSystemService(NotificationManager::class.java)
        val hasDndAccess = Build.VERSION.SDK_INT < 24 || notifications.isNotificationPolicyAccessGranted
        if (!hasDndAccess) {
            val shell = PrivilegedShell.execute(context, "settings put global mode_ringer $target")
            if (shell.succeeded && audio.ringerMode == target) return ""
            error("需要勿扰权限")
        }
        return changeDeviceSetting("需要勿扰权限", "系统拒绝修改铃声模式") {
            audio.ringerMode = target
            check(audio.ringerMode == target)
        }
    }

    private suspend fun mediaVolume(action: Action.MediaVolume): String {
        require(action.version == 1 && action.percent in 0..100) { "媒体音量须为 0–100%（版本 1）" }
        val audio = context.getSystemService(AudioManager::class.java)
        val minimum = if (Build.VERSION.SDK_INT >= 28) audio.getStreamMinVolume(AudioManager.STREAM_MUSIC) else 0
        val maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = minimum + ((maximum - minimum) * action.percent / 100.0).roundToInt()
        return try {
            changeDeviceSetting("系统拒绝修改媒体音量", "系统拒绝修改媒体音量") {
                check(!audio.isVolumeFixed)
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                check(audio.getStreamVolume(AudioManager.STREAM_MUSIC) == target)
            }
        } catch (failure: IllegalStateException) {
            val shell = PrivilegedShell.execute(context, "cmd media_session volume --stream 3 --set $target")
            if (shell.succeeded) "已通过 ${shell.via} 将媒体音量设为 ${action.percent}%" else throw failure
        }
    }

    private suspend fun screenBrightness(action: Action.ScreenBrightness): String {
        require(action.version == 1 && action.percent in 0..100) { "屏幕亮度须为 0–100%（版本 1）" }
        val target = (255 * action.percent / 100.0).roundToInt()
        if (!Settings.System.canWrite(context)) {
            val shell = PrivilegedShell.execute(
                context,
                "settings put system screen_brightness_mode 0 && settings put system screen_brightness $target",
            )
            if (shell.succeeded) return "已通过 ${shell.via} 将屏幕亮度设为 ${action.percent}%"
            error("需要修改系统设置的权限")
        }
        return changeDeviceSetting("需要修改系统设置的权限", "系统拒绝修改屏幕亮度") {
            val resolver = context.contentResolver
            check(Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL))
            check(Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, target))
            check(Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE) == Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            check(Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS) == target)
        }
    }

    private inline fun changeDeviceSetting(permissionFailure: String, rejected: String, change: () -> Unit): String {
        try {
            change()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: SecurityException) {
            error(permissionFailure)
        } catch (_: RuntimeException) {
            error(rejected)
        } catch (_: Settings.SettingNotFoundException) {
            error(rejected)
        }
        return ""
    }

    private fun notify(action: Action.Notify): String {
        require(action.title.isNotBlank() && action.title.length <= 200 && action.body.length <= 4000) {
            "展开后的通知内容超出长度限制"
        }
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "自动化通知", NotificationManager.IMPORTANCE_DEFAULT))
        check(manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL).importance != NotificationManager.IMPORTANCE_NONE) {
            "通知已被系统关闭，请在设置中启用"
        }
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            throw IllegalStateException("尚未授予通知权限")
        }
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(action.title)
            .setContentText(action.body)
            .setStyle(Notification.BigTextStyle().bigText(action.body))
            .setAutoCancel(true)
            .build()
        manager.notify(runId, notificationId++, notification)
        return ""
    }

    private suspend fun request(action: Action.HttpRequest): String {
        val uri = try { URI(action.url) } catch (_: Exception) {
            throw IllegalArgumentException("展开后的 HTTPS 地址无效")
        }
        require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null &&
            uri.fragment == null && (uri.port == -1 || uri.port in 1..65535) && action.url.length <= 8192) {
            "请求必须使用不含凭据或片段的 HTTPS 地址"
        }
        require(action.body.length <= 65_536) { "展开后的请求正文不能超过 64 KiB" }
        val body = action.body.toByteArray(Charsets.UTF_8)
        require(body.size <= 65_536) { "展开后的请求正文不能超过 64 KiB" }
        require(body.isEmpty() || action.method.name != "GET") { "GET 请求不能包含正文" }
        return withContext(Dispatchers.IO) {
            val connection = try { uri.toURL().openConnection() as HttpsURLConnection } catch (_: Exception) {
                throw IllegalStateException("无法建立 HTTPS 连接")
            }
            val deadline = SystemClock.elapsedRealtime() + 15_000
            // Disconnect also bounds blocked writes and tears down sockets when the worker is cancelled.
            val watchdog = launch {
                try { delay(15_000) } finally { connection.disconnect() }
            }
            try {
                runInterruptible {
                    connection.instanceFollowRedirects = false
                    connection.connectTimeout = 15_000
                    connection.readTimeout = 15_000
                    connection.requestMethod = action.method.name
                    connection.useCaches = false
                    connection.setRequestProperty("Accept", "application/json, text/plain, */*")
                    connection.setRequestProperty("Accept-Encoding", "identity")
                    if (body.isNotEmpty()) {
                        connection.doOutput = true
                        connection.setFixedLengthStreamingMode(body.size)
                        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        connection.outputStream.use { it.write(body) }
                    }
                    val status = connection.responseCode
                    if (status in 300..399) throw HttpFailure("已拒绝 HTTP 重定向")
                    if (status !in 200..299) throw HttpFailure("HTTPS 请求失败（HTTP $status）")
                    if (connection.contentLengthLong > 65_536) throw HttpFailure("响应超过 64 KiB 限制")
                    val output = ByteArrayOutputStream()
                    connection.inputStream.use { input ->
                        val buffer = ByteArray(4096)
                        while (true) {
                            if (Thread.currentThread().isInterrupted) throw InterruptedException()
                            val remaining = deadline - SystemClock.elapsedRealtime()
                            if (remaining <= 0) throw HttpFailure("HTTPS 请求超时")
                            connection.readTimeout = remaining.coerceAtMost(15_000).toInt()
                            val count = input.read(buffer)
                            if (count == -1) break
                            if (output.size() + count > 65_536) throw HttpFailure("响应超过 64 KiB 限制")
                            output.write(buffer, 0, count)
                        }
                    }
                    output.toString(Charsets.UTF_8.name())
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: HttpFailure) {
                throw failure
            } catch (_: Exception) {
                throw IllegalStateException("HTTPS 请求失败，请检查网络、证书与服务状态")
            } finally {
                watchdog.cancel()
                connection.disconnect()
            }
        }
    }

    private class HttpFailure(message: String) : Exception(message)

    companion object {
        const val CHANNEL = "autoflow_actions"
    }
}

package dev.neo.autoflow.runtime

import android.app.NotificationManager
import android.content.ClipboardManager
import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.BeepTone
import dev.neo.autoflow.core.DndFilter
import dev.neo.autoflow.core.label
import dev.neo.autoflow.core.validSafeFileName
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val MAX_NOTE_FILE_BYTES = 65_536

internal suspend fun executeBeep(action: Action.Beep): String {
    require(action.version == 1 && action.durationMillis in 50..2000 && action.volumePercent in 1..100) {
        "提示音参数超出范围"
    }
    val toneType = when (action.tone) {
        BeepTone.NOTIFICATION -> ToneGenerator.TONE_PROP_BEEP
        BeepTone.CONFIRM -> ToneGenerator.TONE_PROP_ACK
        BeepTone.ALERT -> ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD
        BeepTone.SOFT -> ToneGenerator.TONE_PROP_BEEP2
    }
    val generator = try {
        ToneGenerator(AudioManager.STREAM_NOTIFICATION, action.volumePercent)
    } catch (_: RuntimeException) {
        error("此设备无法初始化提示音播放器")
    }
    try {
        check(generator.startTone(toneType, action.durationMillis)) { "无法播放提示音" }
        delay(action.durationMillis.toLong())
    } finally {
        generator.stopTone()
        generator.release()
    }
    return ""
}

internal suspend fun executeSay(context: Context, action: Action.Say): String {
    require(action.version == 1 && action.text.isNotBlank() && action.text.length <= 2000) {
        "播报文本无效或超出长度限制"
    }
    require(action.speechRate in 50..200 && action.pitch in 50..200) { "语速或音调超出范围" }
    var engine: TextToSpeech? = null
    try {
        val ready = try {
            withTimeout(10_000L) {
                withContext(Dispatchers.Main.immediate) {
                    suspendCancellableCoroutine<TextToSpeech> { continuation ->
                        val lock = Any()
                        var ttsInstance: TextToSpeech? = null
                        var syncStatus: Int? = null
                        fun complete(instance: TextToSpeech, status: Int) {
                            if (status == TextToSpeech.SUCCESS) {
                                if (continuation.isActive) {
                                    continuation.resume(instance)
                                } else {
                                    runCatching { instance.stop() }
                                    runCatching { instance.shutdown() }
                                }
                            } else {
                                runCatching { instance.shutdown() }
                                if (continuation.isActive) {
                                    continuation.resumeWithException(IllegalStateException("语音合成引擎不可用或未安装语音包"))
                                }
                            }
                        }
                        val created = TextToSpeech(context.applicationContext) { status ->
                            val readyInstance = synchronized(lock) {
                                val current = ttsInstance
                                if (current == null) {
                                    syncStatus = status
                                    null
                                } else {
                                    current
                                }
                            }
                            if (readyInstance != null) complete(readyInstance, status)
                        }
                        val immediateStatus = synchronized(lock) {
                            ttsInstance = created
                            syncStatus
                        }
                        engine = created
                        continuation.invokeOnCancellation {
                            runCatching { created.stop() }
                            runCatching { created.shutdown() }
                        }
                        if (immediateStatus != null) {
                            complete(created, immediateStatus)
                        }
                    }
                }
            }
        } catch (_: TimeoutCancellationException) {
            error("语音合成引擎初始化超时")
        }
        ready.setSpeechRate(action.speechRate / 100f)
        ready.setPitch(action.pitch / 100f)
        val utteranceId = "autoflow-say-${UUID.randomUUID()}"
        try {
            withTimeout(60_000L) {
                suspendCancellableCoroutine<Unit> { continuation ->
                    ready.setOnUtteranceProgressListener(SayUtteranceListener(utteranceId, continuation))
                    continuation.invokeOnCancellation { ready.stop() }
                    val queued = ready.speak(action.text, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
                    if (queued != TextToSpeech.SUCCESS && continuation.isActive) {
                        continuation.resumeWithException(IllegalStateException("无法启动语音播报"))
                    }
                }
            }
        } catch (_: TimeoutCancellationException) {
            ready.stop()
            error("语音播报超过 60 秒，已停止")
        }
        return ""
    } finally {
        engine?.stop()
        engine?.shutdown()
    }
}

internal suspend fun executeClipboardRead(context: Context): String = withContext(Dispatchers.Main.immediate) {
    val manager = context.getSystemService(ClipboardManager::class.java)
        ?: error("此设备不支持剪贴板服务")
    val clip = manager.primaryClip
        ?: error("无法读取剪贴板（Android 10+ 限制后台读取，或剪贴板为空）")
    if (clip.itemCount <= 0) error("剪贴板为空")
    val text = clip.getItemAt(0).coerceToText(context)?.toString()
        ?: error("剪贴板内容不可转为文本")
    require(text.length <= 65_536) { "剪贴板文本超过 64 KiB 上限" }
    text
}

internal suspend fun executeFileWrite(context: Context, action: Action.FileWrite): String = withContext(Dispatchers.IO) {
    require(action.version == 1 && validSafeFileName(action.fileName)) { "文件名不合法或包含非法路径" }
    require(action.content.length <= 65_536) { "文件内容超过 64 KiB 上限" }
    val target = resolvePrivateNoteFile(context, action.fileName)
    val contentBytes = action.content.toByteArray(StandardCharsets.UTF_8)
    if (action.append && target.exists()) {
        val total = target.length() + contentBytes.size
        require(total <= MAX_NOTE_FILE_BYTES) { "追加后文件超过 64 KiB 上限" }
        target.appendBytes(contentBytes)
    } else {
        require(contentBytes.size <= MAX_NOTE_FILE_BYTES) { "文件内容超过 64 KiB 上限" }
        val temp = File(target.parentFile, "${target.name}.tmp")
        temp.writeBytes(contentBytes)
        if (!temp.renameTo(target)) {
            target.writeBytes(contentBytes)
            temp.delete()
        }
    }
    ""
}

internal suspend fun executeFileRead(context: Context, action: Action.FileRead): String = withContext(Dispatchers.IO) {
    require(action.version == 1 && validSafeFileName(action.fileName)) { "文件名不合法或包含非法路径" }
    val target = resolvePrivateNoteFile(context, action.fileName)
    check(target.exists() && target.isFile) { "文件「${action.fileName.trim()}」不存在" }
    require(target.length() <= MAX_NOTE_FILE_BYTES) { "文件超过 64 KiB 读取上限" }
    val text = target.readText(StandardCharsets.UTF_8)
    require(text.length <= 65_536) { "文件内容超过 64 KiB 上限" }
    text
}

internal fun resolvePrivateNoteFile(context: Context, rawName: String): File {
    val dir = File(context.filesDir, "autoflow_notes").apply { mkdirs() }
    val trimmed = rawName.trim()
    val candidate = File(dir, trimmed)
    val canonicalDir = dir.canonicalFile
    val canonicalFile = candidate.canonicalFile
    require(canonicalFile.parentFile == canonicalDir) { "文件路径越界，已拒绝访问" }
    return canonicalFile
}

internal suspend fun executeDndMode(context: Context, action: Action.DndMode): String {
    require(action.version == 1) { "勿扰模式版本不受支持" }
    val notifications = context.getSystemService(NotificationManager::class.java)
        ?: error("此设备不支持勿扰模式控制")
    if (Build.VERSION.SDK_INT >= 24 && !notifications.isNotificationPolicyAccessGranted) {
        val modeArg = when (action.filter) {
            DndFilter.ALL -> "off"
            DndFilter.PRIORITY -> "priority"
            DndFilter.ALARMS -> "alarms"
            DndFilter.NONE -> "none"
        }
        val shell = PrivilegedShell.execute(context, "cmd notification set_dnd $modeArg")
        if (shell.succeeded) return "已通过 ${shell.via} 将勿扰模式设为${action.filter.label()}"
        error("需要勿扰权限（或配对无线调试 ADB）")
    }
    val target = when (action.filter) {
        DndFilter.ALL -> NotificationManager.INTERRUPTION_FILTER_ALL
        DndFilter.PRIORITY -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
        DndFilter.ALARMS -> NotificationManager.INTERRUPTION_FILTER_ALARMS
        DndFilter.NONE -> NotificationManager.INTERRUPTION_FILTER_NONE
    }
    try {
        notifications.setInterruptionFilter(target)
        check(notifications.currentInterruptionFilter == target) { "系统拒绝切换勿扰模式" }
    } catch (_: SecurityException) {
        error("需要勿扰权限")
    }
    return ""
}

private class SayUtteranceListener(
    private val utteranceId: String,
    private val continuation: kotlinx.coroutines.CancellableContinuation<Unit>,
) : UtteranceProgressListener() {
    override fun onStart(id: String?) = Unit

    override fun onDone(id: String?) {
        if (id == utteranceId && continuation.isActive) continuation.resume(Unit)
    }

    @Deprecated("Deprecated in Java")
    override fun onError(id: String?) {
        if (id == utteranceId && continuation.isActive) {
            continuation.resumeWithException(IllegalStateException("语音播报失败"))
        }
    }

    override fun onError(id: String?, errorCode: Int) {
        if (id == utteranceId && continuation.isActive) {
            continuation.resumeWithException(IllegalStateException("语音播报失败（错误码 $errorCode）"))
        }
    }
}

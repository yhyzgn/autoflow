package dev.neo.autoflow.runtime

import android.content.Context
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

internal data class PrivilegedExecResult(
    val succeeded: Boolean,
    val via: String,
    val output: String,
    val error: String = "",
)

internal object PrivilegedShell {
    fun quote(raw: String): String = "'" + raw.replace("'", "'\\''") + "'"

    suspend fun tryExecRoot(command: String, timeoutSeconds: Long = 6L): Result<String> =
        withContext(Dispatchers.IO) {
            runInterruptible {
                val process = try {
                    ProcessBuilder("su", "-c", command)
                        .redirectErrorStream(true)
                        .start()
                } catch (_: Exception) {
                    return@runInterruptible Result.failure(IllegalStateException("设备未安装 su 或未获取 Root 权限"))
                }
                try {
                    val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
                    if (!finished) {
                        process.destroyForcibly()
                        return@runInterruptible Result.failure(IllegalStateException("Root 命令执行超时"))
                    }
                    val output = runCatching { process.inputStream.bufferedReader().readText().trim() }.getOrDefault("")
                    if (process.exitValue() == 0) {
                        val errorMarker = listOf("SecurityException", "Permission denied", "Error:", "Exception:")
                            .firstOrNull { output.contains(it, ignoreCase = true) }
                        if (errorMarker != null) {
                            Result.failure(IllegalStateException(output.take(160)))
                        } else {
                            Result.success(output)
                        }
                    } else {
                        Result.failure(IllegalStateException(output.take(120).ifBlank { "Root 拒绝授权或退出码 ${process.exitValue()}" }))
                    }
                } finally {
                    runCatching { process.destroy() }
                }
            }
        }

    suspend fun execute(context: Context, command: String, timeoutMillis: Long = 8_000L): PrivilegedExecResult {
        var adbError = ""
        if (WirelessAdbManager.isPairedOrConnected(context)) {
            val adbResult = WirelessAdbManager.execShell(context, command, timeoutMillis)
            if (adbResult.isSuccess) {
                return PrivilegedExecResult(
                    succeeded = true,
                    via = "无线调试 ADB",
                    output = adbResult.getOrDefault(""),
                )
            }
            adbError = adbResult.exceptionOrNull()?.message.orEmpty()
        }
        val rootResult = tryExecRoot(command, (timeoutMillis / 1000L).coerceIn(4L, 15L))
        if (rootResult.isSuccess) {
            return PrivilegedExecResult(
                succeeded = true,
                via = "Root",
                output = rootResult.getOrDefault(""),
            )
        }
        val rootError = rootResult.exceptionOrNull()?.message.orEmpty()
        val combinedError = buildString {
            if (adbError.isNotBlank()) {
                append("无线调试失败（$adbError）")
                if (rootError.isNotBlank()) append("；")
            } else {
                append("尚未配对无线调试 ADB，")
            }
            if (rootError.isNotBlank()) append("Root 不可用（$rootError）")
        }
        return PrivilegedExecResult(
            succeeded = false,
            via = "",
            output = "",
            error = combinedError,
        )
    }

    suspend fun requireExecute(context: Context, command: String, actionLabel: String): String {
        val result = execute(context, command)
        if (!result.succeeded) {
            error("$actionLabel 需要无线调试 ADB 或 Root：${result.error}")
        }
        return result.via
    }
}

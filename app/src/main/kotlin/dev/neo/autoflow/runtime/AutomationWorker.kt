package dev.neo.autoflow.runtime

import android.content.Context
import android.os.PowerManager
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.neo.autoflow.core.Conditions
import dev.neo.autoflow.core.RunRecord
import dev.neo.autoflow.core.RunStatus
import dev.neo.autoflow.core.ScreenCondition
import dev.neo.autoflow.core.WorkflowEngine
import dev.neo.autoflow.core.isWithinTimeWindow
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

class AutomationWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val id = inputData.getString("automation") ?: return Result.failure()
        val token = inputData.getString("token") ?: return Result.failure()
        val graph = (applicationContext as AutoFlowApplication).graph
        var run: RunRecord? = null
        try {
            return graph.executionLock(id).withLock {
                val (automation, record, revision) = graph.claim(id, token) ?: return@withLock Result.success()
                run = record
                graph.checkCurrent(automation, revision)
                val skipped = unmetCondition(automation.conditions)
                if (skipped != null) {
                    graph.finish(record.id, RunStatus.SKIPPED, skipped)
                    return@withLock Result.success()
                }
                val now = ZonedDateTime.now()
                val driver = PlatformDriver(applicationContext, record.id)
                val initialGlobals = graph.workspace.value?.globalVariables.orEmpty()
                val report = withTimeout(8 * 60_000L) {
                    WorkflowEngine().execute(
                        automation = automation,
                        initialVariables = mapOf(
                            "task" to automation.name,
                            "time" to now.format(DateTimeFormatter.ofPattern("HH:mm")),
                            "time_sec" to now.format(DateTimeFormatter.ofPattern("HH:mm:ss")),
                            "date" to now.toLocalDate().toString(),
                        ),
                        driver = { action ->
                            graph.checkCurrent(automation, revision)
                            driver.execute(action)
                        },
                        onStep = { step ->
                            graph.checkCurrent(automation, revision)
                            graph.step(record.id, step)
                        },
                        conditionReader = { condition, minimumBattery ->
                            graph.checkCurrent(automation, revision)
                            readDeviceCondition(applicationContext, condition, minimumBattery)
                        },
                        initialGlobalVariables = initialGlobals,
                        onGlobalVariablesChange = { updatedGlobals ->
                            graph.checkCurrent(automation, revision)
                            graph.updateGlobalVariables(updatedGlobals)
                        },
                        taskResolver = { targetId ->
                            graph.workspace.value?.automations?.firstOrNull { it.id == targetId }
                        },
                        batteryReader = {
                            graph.checkCurrent(automation, revision)
                            val battery = checkNotNull(readBatteryState(applicationContext)) { "无法读取电池状态" }
                            dev.neo.autoflow.core.BatterySnapshot(
                                percent = checkNotNull(battery.percent) { "无法读取电量百分比" },
                                plugged = battery.plugged,
                            )
                        },
                        wifiReader = {
                            graph.checkCurrent(automation, revision)
                            isWifiConnected(applicationContext)
                        },
                        deviceInfoReader = {
                            graph.checkCurrent(automation, revision)
                            readDeviceInfoSnapshot(applicationContext)
                        },
                    )
                }
                graph.finish(record.id, if (report.succeeded) RunStatus.SUCCEEDED else RunStatus.FAILED, report.message)
                if (report.succeeded) Result.success() else Result.failure()
            }
        } catch (_: TimeoutCancellationException) {
            withContext(NonCancellable) {
                graph.guarded { run?.let { graph.finish(it.id, RunStatus.FAILED, "运行超过 8 分钟，已停止") } }
            }
            return Result.failure()
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                graph.guarded { run?.let { graph.finish(it.id, RunStatus.CANCELLED, "运行已取消") } }
            }
            throw cancelled
        } catch (_: Exception) {
            graph.guarded { run?.let { graph.finish(it.id, RunStatus.FAILED, "运行失败，请检查配置、权限与本地存储") } }
            return Result.failure()
        }
    }

    private fun unmetCondition(conditions: Conditions): String? {
        if (conditions.charging || conditions.notCharging || conditions.minimumBattery > 0 || conditions.maximumBattery < 100) {
            val battery = readBatteryState(applicationContext) ?: return "无法读取电池状态，未执行动作"
            if (conditions.charging && !battery.plugged) return "未接入电源，已跳过"
            if (conditions.notCharging && battery.plugged) return "正在充电，已跳过"
            if (conditions.minimumBattery > 0 || conditions.maximumBattery < 100) {
                val percent = battery.percent ?: return "无法读取电量，未执行动作"
                if (percent < conditions.minimumBattery) return "电量低于设定下限，已跳过"
                if (percent > conditions.maximumBattery) return "电量高于设定上限，已跳过"
            }
        }
        if (conditions.wifi || conditions.notWifi) {
            val connected = isWifiConnected(applicationContext)
            if (conditions.wifi && !connected) return "未连接 Wi-Fi，已跳过"
            if (conditions.notWifi && connected) return "已连接 Wi-Fi，已跳过"
        }
        if (conditions.screenState != ScreenCondition.ANY) {
            val interactive = applicationContext.getSystemService(PowerManager::class.java)?.isInteractive ?: return "无法读取屏幕状态，未执行动作"
            if (conditions.screenState == ScreenCondition.ON && !interactive) return "当前处于息屏状态，已跳过"
            if (conditions.screenState == ScreenCondition.OFF && interactive) return "当前处于亮屏状态，已跳过"
        }
        val start = conditions.timeWindowStart
        val end = conditions.timeWindowEnd
        if (!start.isNullOrEmpty() && !end.isNullOrEmpty()) {
            val now = ZonedDateTime.now()
            if (!isWithinTimeWindow(now.hour, now.minute, start, end, now.second)) {
                return "当前不在允许时间段（$start–$end）内，已跳过"
            }
        }
        return null
    }
}

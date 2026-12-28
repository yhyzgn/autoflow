package dev.neo.autoflow.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.ThreadLocalRandom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay

private val reference = Regex("\\$\\{([A-Za-z_][A-Za-z0-9_.]*)\\}")

fun renderTemplate(text: String, variables: Map<String, String>): String = reference.replace(text) {
    variables[it.groupValues[1]] ?: throw IllegalArgumentException("变量 ${it.groupValues[1]} 尚未定义")
}

private fun renderTemplate(text: String, locals: Map<String, String>, globals: Map<String, String>): String = reference.replace(text) {
    val key = it.groupValues[1]
    locals[key] ?: globals[key] ?: throw IllegalArgumentException("变量 $key 尚未定义")
}

data class ExecutionReport(
    val succeeded: Boolean,
    val steps: List<StepLog>,
    val message: String,
    val returnValue: String? = null,
)

// Includes the final limit-failure step; the private workspace keeps 200 runs.
const val MAX_RECORDED_STEPS = 200
const val MAX_SUBTASK_DEPTH = 8

enum class FlowControl { NEXT, BREAK, STOP, RETURN, FAILED }

data class BatterySnapshot(val percent: Int, val plugged: Boolean)

data class DeviceInfoSnapshot(
    val model: String,
    val androidVersion: String,
    val networkType: String,
    val mediaVolumePercent: Int,
)

class WorkflowEngine(private val monotonicMillis: () -> Long = { System.nanoTime() / 1_000_000 }) {
    suspend fun execute(
        automation: Automation,
        initialVariables: Map<String, String>,
        driver: suspend (Action) -> String,
        onStep: suspend (StepLog) -> Unit = {},
        conditionReader: suspend (DeviceCondition, Int) -> Boolean = { _, _ -> error("无法读取设备条件") },
        initialGlobalVariables: Map<String, String> = emptyMap(),
        onGlobalVariablesChange: suspend (Map<String, String>) -> Unit = {},
        taskResolver: (String) -> Automation? = { null },
        batteryReader: suspend () -> BatterySnapshot = { error("无法读取电池状态") },
        wifiReader: suspend () -> Boolean = { error("无法读取 Wi-Fi 状态") },
        deviceInfoReader: suspend () -> DeviceInfoSnapshot = { error("无法读取设备与网络信息") },
    ): ExecutionReport {
        val errors = automation.validationErrors()
        require(errors.isEmpty()) { errors.joinToString("；") }
        val globals = initialGlobalVariables.toMutableMap()
        val steps = mutableListOf<StepLog>()
        var continuedErrors = 0
        suspend fun record(step: StepLog) { steps += step; onStep(step) }

        suspend fun runTask(
            target: Automation,
            taskLocals: MutableMap<String, String>,
            prefix: String,
            subtaskDepth: Int,
        ): Pair<FlowControl, String?> {
            var taskReturnValue: String? = null

            suspend fun waitUntil(action: Action.WaitUntil, path: String): FlowControl {
                val start = monotonicMillis()
                val limit = action.timeoutSeconds * 1000
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val matched = conditionReader(action.condition, action.minimumBattery)
                    val elapsed = (monotonicMillis() - start).coerceAtLeast(0)
                    if (matched && elapsed <= limit) {
                        taskLocals.remove("err")
                        taskLocals.remove("errmsg")
                        record(StepLog(path, action.label(), true, "条件已成立，已等待 ${elapsed / 1000} 秒"))
                        return FlowControl.NEXT
                    }
                    if (elapsed >= limit) {
                        val proceed = action.onTimeout == TimeoutBehavior.CONTINUE
                        val msg = "等待 ${action.timeoutSeconds} 秒后超时，" + if (proceed) "继续下一步" else "结束流程"
                        record(StepLog(path, action.label(), proceed, msg))
                        if (proceed) {
                            taskLocals.remove("err")
                            taskLocals.remove("errmsg")
                            return FlowControl.NEXT
                        }
                        if (action.continueAfterError) {
                            continuedErrors++
                            taskLocals["err"] = "1"
                            taskLocals["errmsg"] = msg
                            return FlowControl.NEXT
                        }
                        return FlowControl.FAILED
                    }
                    delay(minOf(action.intervalSeconds * 1000, limit - elapsed))
                }
            }

            suspend fun sequence(actions: List<Action>, seqPrefix: String): FlowControl {
                val labelTargets = buildMap {
                    actions.forEachIndexed { idx, item ->
                        item.stepLabel?.takeIf { it.isNotEmpty() }?.let { put(it, idx) }
                    }
                }
                var index = 0
                while (index < actions.size) {
                    val action = actions[index]
                    val path = "$seqPrefix${index + 1}"
                    currentCoroutineContext().ensureActive()
                    if (steps.size >= MAX_RECORDED_STEPS - 1) {
                        record(StepLog(path, action.label(), false, "运行记录达到 200 步上限（含本条），后续动作已停止"))
                        return FlowControl.FAILED
                    }
                    try {
                        val guard = action.guard
                        if (guard != null && !guard.matches()) {
                            record(StepLog(path, action.label(), false, "条件不匹配，已跳过", skipped = true))
                            index++
                            continue
                        }
                        var driverMessage = ""
                        when (action) {
                            is Action.SetVariable -> taskLocals[action.name] = renderTemplate(action.value, taskLocals, globals)
                            is Action.VariableClear -> taskLocals.remove(action.name)
                            is Action.SetGlobalVariable -> {
                                val nextValue = renderTemplate(action.value, taskLocals, globals)
                                require(nextValue.length <= 65_536) { "全局变量值不能超过 64 KiB" }
                                require(action.name in globals || globals.size < 200) { "全局变量已达 200 个上限" }
                                globals[action.name] = nextValue
                                onGlobalVariablesChange(globals.toMap())
                            }
                            is Action.ClearGlobalVariable -> {
                                if (globals.remove(action.name) != null) onGlobalVariablesChange(globals.toMap())
                            }
                            is Action.MathEval -> {
                                val expanded = renderTemplate(action.expression, taskLocals, globals)
                                taskLocals[action.saveAs] = evaluateMathExpression(expanded)
                            }
                            is Action.JsonExtract -> {
                                val expandedSource = renderTemplate(action.source, taskLocals, globals)
                                val expandedPath = renderTemplate(action.path, taskLocals, globals)
                                taskLocals[action.saveAs] = extractJsonPath(expandedSource, expandedPath)
                            }
                            is Action.TextTransform -> {
                                val expandedSource = renderTemplate(action.source, taskLocals, globals)
                                val expandedArg = renderTemplate(action.argument, taskLocals, globals)
                                val expandedRepl = renderTemplate(action.replacement, taskLocals, globals)
                                taskLocals[action.saveAs] = applyTextTransform(expandedSource, action.operation, expandedArg, expandedRepl)
                            }
                            is Action.BatteryRead -> {
                                val snapshot = batteryReader()
                                if (action.saveLevelAs.isNotEmpty()) taskLocals[action.saveLevelAs] = snapshot.percent.toString()
                                if (action.saveChargingAs.isNotEmpty()) taskLocals[action.saveChargingAs] = snapshot.plugged.toString()
                            }
                            is Action.WifiRead -> {
                                val connected = wifiReader()
                                taskLocals[action.saveConnectedAs] = connected.toString()
                            }
                            is Action.ArrayOp -> {
                                val expandedValue = renderTemplate(action.value, taskLocals, globals)
                                val expandedIndex = renderTemplate(action.index, taskLocals, globals)
                                val expandedDelimiter = renderTemplate(action.delimiter, taskLocals, globals)
                                val currentRaw = taskLocals[action.arrayVar] ?: globals[action.arrayVar]
                                val (nextArray, outputVal) = applyArrayOperation(
                                    currentRaw,
                                    action.operation,
                                    expandedValue,
                                    expandedIndex,
                                    expandedDelimiter,
                                )
                                if (nextArray != null) taskLocals[action.arrayVar] = nextArray
                                if (action.saveAs.isNotEmpty() && outputVal != null) taskLocals[action.saveAs] = outputVal
                            }
                            is Action.RegexExtract -> {
                                val expandedSource = renderTemplate(action.source, taskLocals, globals)
                                val expandedPattern = renderTemplate(action.pattern, taskLocals, globals)
                                taskLocals[action.saveAs] = applyRegexExtract(expandedSource, expandedPattern, action.groupIndex)
                            }
                            is Action.WaitRandom -> {
                                val chosen = if (action.minSeconds == action.maxSeconds) {
                                    action.minSeconds
                                } else {
                                    ThreadLocalRandom.current().nextLong(action.minSeconds, action.maxSeconds + 1L)
                                }
                                delay(chosen * 1000L)
                                if (action.saveAs.isNotEmpty()) taskLocals[action.saveAs] = chosen.toString()
                                driverMessage = "已随机等待 $chosen 秒"
                            }
                            is Action.RandomNumber -> {
                                val chosen = if (action.min == action.max) {
                                    action.min
                                } else {
                                    ThreadLocalRandom.current().nextLong(action.min, action.max + 1L)
                                }
                                taskLocals[action.saveAs] = chosen.toString()
                                driverMessage = "已生成随机数 $chosen"
                            }
                            is Action.FormatDateTime -> {
                                val expandedFormat = renderTemplate(action.format, taskLocals, globals).trim()
                                val targetInstant = Instant.now().plusSeconds(action.offsetSeconds)
                                val formatted = when (expandedFormat) {
                                    "EPOCH_S" -> targetInstant.epochSecond.toString()
                                    "EPOCH_MS" -> targetInstant.toEpochMilli().toString()
                                    else -> try {
                                        DateTimeFormatter.ofPattern(expandedFormat).format(targetInstant.atZone(ZoneId.systemDefault()))
                                    } catch (_: Exception) {
                                        throw IllegalArgumentException("时间格式「$expandedFormat」无效")
                                    }
                                }
                                taskLocals[action.saveAs] = formatted
                                driverMessage = "已格式化：$formatted"
                            }
                            is Action.DeviceInfoRead -> {
                                val info = deviceInfoReader()
                                if (action.saveModelAs.isNotEmpty()) taskLocals[action.saveModelAs] = info.model
                                if (action.saveAndroidVersionAs.isNotEmpty()) taskLocals[action.saveAndroidVersionAs] = info.androidVersion
                                if (action.saveNetworkTypeAs.isNotEmpty()) taskLocals[action.saveNetworkTypeAs] = info.networkType
                                if (action.saveVolumeAs.isNotEmpty()) taskLocals[action.saveVolumeAs] = info.mediaVolumePercent.toString()
                                driverMessage = "已读取设备信息（${info.model} · ${info.networkType}）"
                            }
                            is Action.Goto -> {
                                val targetIndex = labelTargets[action.targetLabel]
                                    ?: throw IllegalArgumentException("目标标签不存在")
                                taskLocals.remove("err")
                                taskLocals.remove("errmsg")
                                record(StepLog(path, action.label(), true, "已跳转至步骤 ${targetIndex + 1}"))
                                index = targetIndex
                                continue
                            }
                            is Action.PerformTask -> {
                                if (subtaskDepth >= MAX_SUBTASK_DEPTH) {
                                    throw IllegalStateException("子任务调用嵌套超过 $MAX_SUBTASK_DEPTH 层上限")
                                }
                                val child = taskResolver(action.targetAutomationId)
                                    ?: throw IllegalArgumentException("未找到目标子任务")
                                val childErrors = child.validationErrors()
                                require(childErrors.isEmpty()) { "目标子任务配置无效：${childErrors.first()}" }
                                val p1 = renderTemplate(action.param1, taskLocals, globals)
                                val p2 = renderTemplate(action.param2, taskLocals, globals)
                                val childLocals = mutableMapOf<String, String>().apply {
                                    initialVariables["time"]?.let { put("time", it) }
                                    initialVariables["date"]?.let { put("date", it) }
                                    put("task", child.name)
                                    if (p1.isNotEmpty()) put("par1", p1)
                                    if (p2.isNotEmpty()) put("par2", p2)
                                }
                                record(StepLog(path, action.label(), true, "开始调用子任务「${child.name}」"))
                                val (childControl, childReturn) = runTask(child, childLocals, "$path.sub.", subtaskDepth + 1)
                                when (childControl) {
                                    FlowControl.FAILED -> {
                                        if (action.continueAfterError) {
                                            continuedErrors++
                                            taskLocals["err"] = "1"
                                            taskLocals["errmsg"] = "子任务执行失败"
                                            index++
                                            continue
                                        }
                                        return FlowControl.FAILED
                                    }
                                    else -> {
                                        if (action.returnTo.isNotEmpty() && childReturn != null) {
                                            taskLocals[action.returnTo] = childReturn
                                        }
                                        taskLocals.remove("err")
                                        taskLocals.remove("errmsg")
                                        index++
                                        continue
                                    }
                                }
                            }
                            is Action.Return -> {
                                taskReturnValue = renderTemplate(action.value, taskLocals, globals)
                                taskLocals.remove("err")
                                taskLocals.remove("errmsg")
                                record(StepLog(path, action.label(), true, "已返回结果"))
                                return FlowControl.RETURN
                            }
                            is Action.Branch -> {
                                val matched = evaluateBranchCondition(
                                    operator = action.operator,
                                    variableName = action.variable,
                                    locals = taskLocals,
                                    globals = globals,
                                    rightTemplate = action.equals,
                                    render = { renderTemplate(it, taskLocals, globals) },
                                )
                                taskLocals.remove("err")
                                taskLocals.remove("errmsg")
                                record(StepLog(path, action.label(), true, if (matched) "条件成立" else "条件不成立"))
                                val result = sequence(if (matched) action.ifTrue else action.ifFalse, "$path.")
                                if (result != FlowControl.NEXT) return result
                                index++
                                continue
                            }
                            is Action.Loop -> {
                                val items = if (action.mode == LoopMode.LIST) action.listItems() else emptyList()
                                val rounds = if (action.mode == LoopMode.COUNT) action.count else items.size
                                taskLocals.remove("err")
                                taskLocals.remove("errmsg")
                                record(StepLog(path, action.label(), true, "开始循环，共 $rounds 轮"))
                                for (round in 1..rounds) {
                                    currentCoroutineContext().ensureActive()
                                    if (action.variable.isNotEmpty()) taskLocals[action.variable] = if (action.mode == LoopMode.COUNT) round.toString() else items[round - 1]
                                    when (val result = sequence(action.body, "$path.$round.")) {
                                        FlowControl.BREAK -> break
                                        FlowControl.NEXT -> Unit
                                        else -> return result
                                    }
                                }
                                index++
                                continue
                            }
                            is Action.Stop -> {
                                taskLocals.remove("err")
                                taskLocals.remove("errmsg")
                                record(StepLog(path, action.label(), true, if (action.scope == StopScope.FLOW) "已停止" else "已结束本次循环"))
                                return if (action.scope == StopScope.FLOW) FlowControl.STOP else FlowControl.BREAK
                            }
                            is Action.WaitUntil -> {
                                val result = waitUntil(action, path)
                                if (result != FlowControl.NEXT) return result
                                index++
                                continue
                            }
                            else -> {
                                val resolved = when (action) {
                                    is Action.Notify -> action.copy(title = renderTemplate(action.title, taskLocals, globals), body = renderTemplate(action.body, taskLocals, globals))
                                    is Action.HttpRequest -> action.copy(url = renderTemplate(action.url, taskLocals, globals), body = renderTemplate(action.body, taskLocals, globals))
                                    is Action.Toast -> action.copy(message = renderTemplate(action.message, taskLocals, globals))
                                    is Action.ClipboardCopy -> action.copy(text = renderTemplate(action.text, taskLocals, globals))
                                    is Action.OpenUrl -> action.copy(url = renderTemplate(action.url, taskLocals, globals))
                                    is Action.ShareText -> action.copy(text = renderTemplate(action.text, taskLocals, globals), subject = renderTemplate(action.subject, taskLocals, globals))
                                    is Action.Say -> action.copy(text = renderTemplate(action.text, taskLocals, globals))
                                    is Action.FileWrite -> action.copy(content = renderTemplate(action.content, taskLocals, globals))
                                    is Action.SetAlarm -> action.copy(message = renderTemplate(action.message, taskLocals, globals))
                                    is Action.SetTimer -> action.copy(message = renderTemplate(action.message, taskLocals, globals))
                                    is Action.DialNumber -> action.copy(phoneNumber = renderTemplate(action.phoneNumber, taskLocals, globals))
                                    is Action.OpenDeepLink -> action.copy(uri = renderTemplate(action.uri, taskLocals, globals))
                                    is Action.SystemSettingWrite -> action.copy(value = renderTemplate(action.value, taskLocals, globals))
                                    else -> action
                                }
                                currentCoroutineContext().ensureActive()
                                val output = driver(resolved)
                                when {
                                    action is Action.HttpRequest && action.saveAs.isNotEmpty() -> taskLocals[action.saveAs] = output
                                    action is Action.ClipboardRead -> taskLocals[action.saveAs] = output
                                    action is Action.FileRead -> taskLocals[action.saveAs] = output
                                    action is Action.Torch || action is Action.LaunchApp || action is Action.CloseApp ||
                                        action is Action.OpenSystemSettings || action is Action.OpenDeepLink ||
                                        action is Action.CancelNotifications || action is Action.FileDelete ||
                                        action is Action.ToggleWifi || action is Action.ToggleBluetooth ||
                                        action is Action.ToggleMobileData || action is Action.ToggleAirplaneMode ||
                                        action is Action.ToggleLocation || action is Action.ToggleDarkMode ||
                                        action is Action.TogglePowerSaver || action is Action.ToggleNfc ||
                                        action is Action.GlobalKeyEvent || action is Action.AppEnableState ||
                                        action is Action.SystemSettingWrite -> driverMessage = output
                                }
                            }
                        }
                        taskLocals.remove("err")
                        taskLocals.remove("errmsg")
                        val message = when (action) {
                            is Action.RingerMode -> "已切换为${action.mode.label()}"
                            is Action.MediaVolume -> "媒体音量已设为 ${action.percent}%"
                            is Action.ScreenBrightness -> "屏幕亮度已设为 ${action.percent}%"
                            is Action.Toast -> "已显示轻提示"
                            is Action.ClipboardCopy -> "已复制到剪贴板"
                            is Action.LaunchApp -> driverMessage.ifBlank { "已启动应用" }
                            is Action.OpenUrl -> "已打开网页"
                            is Action.Torch -> driverMessage.ifBlank { "手电筒已${action.mode.label()}" }
                            is Action.MediaControl -> "已发送媒体控制：${action.command.label()}"
                            is Action.MathEval -> "已计算并写入变量"
                            is Action.VariableClear -> "已清除变量"
                            is Action.SetGlobalVariable -> "已更新全局变量"
                            is Action.ClearGlobalVariable -> "已清除全局变量"
                            is Action.JsonExtract -> "已提取 JSON 字段"
                            is Action.TextTransform -> "已完成文本处理"
                            is Action.StreamVolume -> "${action.stream.label()}已设为 ${action.percent}%"
                            is Action.AutoBrightness -> if (action.enabled) "已开启自动亮度" else "已关闭自动亮度"
                            is Action.ScreenTimeout -> "息屏时间已设为 ${action.seconds} 秒"
                            is Action.ShareText -> "已打开系统分享"
                            is Action.BatteryRead -> "已读取电池状态"
                            is Action.WifiRead -> "已读取 Wi-Fi 状态"
                            is Action.ArrayOp -> "已完成数组${action.operation.label()}"
                            is Action.RegexExtract -> "已提取正则匹配内容"
                            is Action.Beep -> "已播放${action.tone.label()}"
                            is Action.Say -> "已完成语音播报"
                            is Action.ClipboardRead -> "已读取剪贴板内容"
                            is Action.FileWrite -> if (action.append) "已追加写入文件" else "已写入文件"
                            is Action.FileRead -> "已读取文件内容"
                            is Action.DndMode -> "勿扰模式已设为${action.filter.label()}"
                            is Action.CloseApp -> driverMessage.ifBlank { "已请求关闭应用" }
                            is Action.GoHome -> "已请求返回桌面"
                            is Action.OpenSystemSettings -> driverMessage.ifBlank { "已打开${action.target.label()}" }
                            is Action.CancelNotifications -> driverMessage.ifBlank { "已清除默行通知" }
                            is Action.SetAlarm -> "已请求创建 %02d:%02d 系统闹钟".format(action.hour, action.minute)
                            is Action.SetTimer -> "已请求创建 ${action.seconds} 秒系统倒计时"
                            is Action.DialNumber -> "已打开系统拨号盘"
                            is Action.OpenDeepLink -> driverMessage.ifBlank { "已请求打开深度链接" }
                            is Action.WaitRandom -> driverMessage.ifBlank { "已完成随机等待" }
                            is Action.RandomNumber -> driverMessage.ifBlank { "已生成随机数" }
                            is Action.FormatDateTime -> driverMessage.ifBlank { "已格式化日期时间" }
                            is Action.DeviceInfoRead -> driverMessage.ifBlank { "已读取设备与网络信息" }
                            is Action.FileDelete -> driverMessage.ifBlank { "已删除文件 ${action.fileName}" }
                            is Action.ScreenRotation -> if (action.enabled) "已开启屏幕自动旋转" else "已锁定屏幕方向"
                            is Action.ToggleWifi -> driverMessage.ifBlank { if (action.enabled) "已开启 Wi-Fi" else "已关闭 Wi-Fi" }
                            is Action.ToggleBluetooth -> driverMessage.ifBlank { if (action.enabled) "已开启蓝牙" else "已关闭蓝牙" }
                            is Action.ToggleMobileData -> driverMessage.ifBlank { if (action.enabled) "已开启移动数据" else "已关闭移动数据" }
                            is Action.ToggleAirplaneMode -> driverMessage.ifBlank { if (action.enabled) "已开启飞行模式" else "已关闭飞行模式" }
                            is Action.ToggleLocation -> driverMessage.ifBlank { if (action.enabled) "已开启定位服务" else "已关闭定位服务" }
                            is Action.ToggleDarkMode -> driverMessage.ifBlank { "深色模式已设为${action.mode.label()}" }
                            is Action.TogglePowerSaver -> driverMessage.ifBlank { if (action.enabled) "已开启省电模式" else "已关闭省电模式" }
                            is Action.ToggleNfc -> driverMessage.ifBlank { if (action.enabled) "已开启 NFC" else "已关闭 NFC" }
                            is Action.GlobalKeyEvent -> driverMessage.ifBlank { "已执行${action.key.label()}" }
                            is Action.AppEnableState -> driverMessage.ifBlank { if (action.enabled) "已启用应用" else "已冻结应用" }
                            is Action.SystemSettingWrite -> driverMessage.ifBlank { "已修改系统设置 ${action.key}" }
                            else -> "已完成"
                        }
                        record(StepLog(path, action.label(), true, message))
                        index++
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        val failureMessage = failure.message ?: "动作执行失败"
                        if (action.continueAfterError) {
                            continuedErrors++
                            taskLocals["err"] = "1"
                            taskLocals["errmsg"] = failureMessage
                            record(StepLog(path, action.label(), false, "$failureMessage（已继续）"))
                            index++
                        } else {
                            record(StepLog(path, action.label(), false, failureMessage))
                            return FlowControl.FAILED
                        }
                    }
                }
                return FlowControl.NEXT
            }

            val control = sequence(target.actions, prefix)
            return control to taskReturnValue
        }

        val (result, returnValue) = runTask(automation, initialVariables.toMutableMap(), "", 0)
        val succeeded = result == FlowControl.NEXT || result == FlowControl.STOP || result == FlowControl.RETURN
        return ExecutionReport(
            succeeded = succeeded,
            steps = steps,
            message = when {
                result == FlowControl.STOP && continuedErrors > 0 -> "已停止（含 $continuedErrors 步出错后继续）"
                result == FlowControl.STOP -> "已停止"
                result == FlowControl.RETURN && continuedErrors > 0 -> "已返回结果（含 $continuedErrors 步出错后继续）"
                result == FlowControl.RETURN -> "已返回结果"
                result == FlowControl.NEXT && continuedErrors > 0 -> "流程已完成（含 $continuedErrors 步出错后继续）"
                result == FlowControl.NEXT -> "流程已完成"
                else -> "动作失败，后续动作已停止"
            },
            returnValue = returnValue,
        )
    }
}

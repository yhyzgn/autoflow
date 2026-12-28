package dev.neo.autoflow.core

import java.net.URI

private val variableName = Regex("[A-Za-z_][A-Za-z0-9_]{0,63}")
private val identifier = Regex("[A-Za-z0-9_-]{1,80}")
private val template = Regex("\\$\\{[A-Za-z_][A-Za-z0-9_.]*\\}")
private val reservedVariables = setOf("task", "time", "date")

fun validVariableName(value: String): Boolean = variableName.matches(value) && value !in reservedVariables

// AutoFlow input safety policy, matching the JSON container bound; not a Tasker limit.
const val MAX_GUARD_PREDICATES = 500

internal fun ActionGuard.structureValidationError(): String? = when {
    version != 2 -> "动作条件版本不受支持"
    predicates.size > MAX_GUARD_PREDICATES -> "动作条件最多包含 500 项"
    connectors.size != (predicates.size - 1).coerceAtLeast(0) -> "动作条件连接数量不合法"
    else -> null
}

fun ActionGuard.validationError(): String? {
    structureValidationError()?.let { return it }
    for (predicate in predicates) predicate.validationError()?.let { return it }
    return null
}

fun ActionGuardPredicate.validationError(): String? = when {
    left.length > 65536 || right.length > 65536 -> "动作条件文本不能超过 65536 字符"
    (operator == ActionGuardOperator.MATCHES || operator == ActionGuardOperator.NOT_MATCHES) &&
        (right.startsWith("~R") || right.startsWith("!~R")) -> "动作条件暂不支持正则表达式模式"
    else -> null
}

data class ValidationIssue(val message: String, val targetKey: String)

fun Automation.validationErrors(): List<String> = validationIssues().map { it.message }.distinct()

fun Automation.validationIssues(): List<ValidationIssue> = buildList {
    fun addIssue(message: String, targetKey: String) { add(ValidationIssue(message, targetKey)) }
    if (!identifier.matches(id)) addIssue("自动化标识不合法", "identity")
    if (name.isBlank() || name.length > 120) addIssue("名称须为 1–120 个字符", "identity")
    if (description.length > 500) addIssue("描述不能超过 500 个字符", "identity")
    if (cooldownSeconds !in 0..86400) addIssue("触发冷却时间须为 0–86400 秒", "policy")
    if (priority !in 0..10) addIssue("任务优先级须为 0–10", "policy")
    if (conditions.minimumBattery !in 0..100) addIssue("电量须为 0–100%", "conditions")
    if (conditions.maximumBattery !in 0..100) addIssue("电量上限须为 0–100%", "conditions")
    if (conditions.minimumBattery > conditions.maximumBattery) addIssue("最低电量不能高于最高电量", "conditions")
    if (conditions.charging && conditions.notCharging) addIssue("不能同时要求“充电中”和“未充电”", "conditions")
    if (conditions.wifi && conditions.notWifi) addIssue("不能同时要求“已连 Wi-Fi”和“未连 Wi-Fi”", "conditions")
    val hasStart = !conditions.timeWindowStart.isNullOrEmpty()
    val hasEnd = !conditions.timeWindowEnd.isNullOrEmpty()
    if (hasStart != hasEnd) {
        addIssue("时间段限制需要同时选择开始和结束时间", "conditions")
    } else if (hasStart && hasEnd) {
        if (!validClockTime(conditions.timeWindowStart!!) || !validClockTime(conditions.timeWindowEnd!!)) {
            addIssue("时间段格式须为 24 小时制 HH:mm 或 HH:mm:ss", "conditions")
        }
    }
    when (val value = trigger) {
        Trigger.Manual, is Trigger.DeviceEvent -> Unit
        is Trigger.Once -> if (value.atEpochMillis <= 0) addIssue("请选择有效日期", "trigger")
        is Trigger.Daily -> if (value.hour !in 0..23 || value.minute !in 0..59 || value.second !in 0..59 ||
            value.days.isEmpty() || value.days.any { it !in 1..7 }) addIssue("请选择有效时间与重复日期", "trigger")
        is Trigger.Interval -> if (value.minutes !in 15..525600 || value.anchorEpochMillis <= 0) {
            addIssue("重复间隔须为 15 分钟到 365 天", "trigger")
        }
    }
    if (actions.isEmpty()) addIssue("请至少添加一个动作", "actions-heading")
    var count = 0
    var waitSeconds = 0L
    fun checkActions(items: List<Action>, depth: Int, loopDepth: Int, pathPrefix: String) {
        if (depth > 8) { addIssue("条件分支与循环最多嵌套 8 层", "actions-heading"); return }
        val labelCounts = items.mapNotNull { it.stepLabel?.takeIf { label -> label.isNotEmpty() } }.groupingBy { it }.eachCount()
        items.forEachIndexed { index, action ->
            val targetKey = "action-path:$pathPrefix$index"
            action.guard?.validationError()?.let { addIssue(it, targetKey) }
            action.stepLabel?.let { stepLabel ->
                if (stepLabel.length > 120) addIssue("步骤标签不能超过 120 字符", targetKey)
                if (stepLabel.isNotEmpty() && (labelCounts[stepLabel] ?: 0) > 1) addIssue("同一列表中的步骤标签不能重复", targetKey)
            }
            count++
            when (action) {
                is Action.Notify -> if (action.title.isBlank() || action.title.length > 200 ||
                    action.body.length > 4000) addIssue("通知标题须为 1–200 字，正文最多 4000 字", targetKey)
                is Action.Wait -> {
                    if (action.seconds !in 1..300) addIssue("单次等待须为 1–300 秒", targetKey)
                    waitSeconds += action.seconds.coerceIn(0, 301)
                }
                is Action.Vibrate -> if (action.milliseconds !in 1..5000) addIssue("振动须为 1–5000 毫秒", targetKey)
                is Action.HttpRequest -> {
                    val uri = try { URI(template.replace(action.url, "value")) } catch (_: Exception) { null }
                    if (uri?.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null) {
                        addIssue("网络请求须使用不含用户名密码的 HTTPS 地址", targetKey)
                    }
                    if (action.body.length > 65536) addIssue("请求正文不能超过 64 KiB", targetKey)
                    if (action.saveAs.isNotEmpty() && !validVariableName(action.saveAs)) addIssue("响应变量名不合法", targetKey)
                }
                is Action.SetVariable -> {
                    if (!validVariableName(action.name)) addIssue("变量名须为英文、数字或下划线，且不能使用内置变量名", targetKey)
                    if (action.value.length > 65536) addIssue("变量值不能超过 64 KiB", targetKey)
                }
                is Action.Branch -> {
                    if (!variableName.matches(action.variable)) addIssue("分支变量名不合法", targetKey)
                    if (action.equals.length > 65536) addIssue("比较值不能超过 64 KiB", targetKey)
                    if (action.operator == BranchOperator.REGEX_MATCH) {
                        if (action.equals.isEmpty() || action.equals.length > 256) {
                            addIssue("正则分支模式须为 1–256 字符", targetKey)
                        } else if (!template.containsMatchIn(action.equals)) {
                            if (runCatching { Regex(action.equals) }.isFailure) addIssue("正则分支表达式语法无效", targetKey)
                        }
                    }
                    checkActions(action.ifTrue, depth + 1, loopDepth, "$pathPrefix$index.t.")
                    checkActions(action.ifFalse, depth + 1, loopDepth, "$pathPrefix$index.f.")
                }
                is Action.Loop -> {
                    if (action.version != 1) addIssue("循环版本不受支持", targetKey)
                    if (action.mode == LoopMode.COUNT && action.count !in 1..100) addIssue("循环次数须为 1–100", targetKey)
                    if (action.items.length > 65536) addIssue("循环列表不能超过 65536 字符", targetKey)
                    if (action.mode == LoopMode.LIST && action.listItems().size !in 1..100) addIssue("循环列表须有 1–100 个非空项，每行一项", targetKey)
                    if (action.variable.isNotEmpty() && !validVariableName(action.variable)) addIssue("循环变量名不合法，不能使用内置变量名", targetKey)
                    if (action.body.isEmpty()) addIssue("循环内请至少添加一个动作", targetKey)
                    checkActions(action.body, depth + 1, loopDepth + 1, "$pathPrefix$index.b.")
                }
                is Action.WaitUntil -> {
                    if (action.version != 1) addIssue("等待条件版本不受支持", targetKey)
                    if (action.minimumBattery !in 0..100) addIssue("等待条件电量须为 0–100%", targetKey)
                    if (action.intervalSeconds !in 1..60) addIssue("检查间隔须为 1–60 秒", targetKey)
                    // shortcut: waits are limited to 300 seconds, upgrade when runs become resumable foreground workers.
                    if (action.timeoutSeconds !in 1..300) addIssue("最长等待须为 1–300 秒", targetKey)
                    waitSeconds += action.timeoutSeconds.coerceIn(0, 301)
                }
                is Action.Stop -> {
                    if (action.version != 1) addIssue("停止版本不受支持", targetKey)
                    if (action.scope == StopScope.LOOP && loopDepth == 0) addIssue("结束本次循环只能放在循环内", targetKey)
                }
                is Action.RingerMode -> if (action.version != 1) addIssue("铃声模式版本不受支持", targetKey)
                is Action.MediaVolume -> {
                    if (action.version != 1) addIssue("媒体音量版本不受支持", targetKey)
                    if (action.percent !in 0..100) addIssue("媒体音量须为 0–100%", targetKey)
                }
                is Action.ScreenBrightness -> {
                    if (action.version != 1) addIssue("屏幕亮度版本不受支持", targetKey)
                    if (action.percent !in 0..100) addIssue("屏幕亮度须为 0–100%", targetKey)
                }
                is Action.Toast -> {
                    if (action.version != 1) addIssue("轻提示版本不受支持", targetKey)
                    if (action.message.isBlank() || action.message.length > 500) addIssue("轻提示内容须为 1–500 字", targetKey)
                }
                is Action.ClipboardCopy -> {
                    if (action.version != 1) addIssue("剪贴板动作版本不受支持", targetKey)
                    if (action.text.length > 65536) addIssue("剪贴板文本不能超过 65536 字符", targetKey)
                }
                is Action.LaunchApp -> {
                    if (action.version != 1) addIssue("启动应用版本不受支持", targetKey)
                    if (!packageName(action.packageName) || action.packageName.length > 256) addIssue("请选择有效的应用包名", targetKey)
                }
                is Action.OpenUrl -> {
                    if (action.version != 1) addIssue("打开网页版本不受支持", targetKey)
                    val uri = try { URI(template.replace(action.url, "value")) } catch (_: Exception) { null }
                    if (uri?.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null || action.url.length > 8192) {
                        addIssue("打开网页须使用不含凭据的有效 HTTPS 地址", targetKey)
                    }
                }
                is Action.Torch -> if (action.version != 1) addIssue("手电筒版本不受支持", targetKey)
                is Action.MediaControl -> if (action.version != 1) addIssue("媒体控制版本不受支持", targetKey)
                is Action.MathEval -> {
                    if (action.version != 1) addIssue("数学计算版本不受支持", targetKey)
                    if (action.expression.isBlank() || action.expression.length > 4096) addIssue("数学表达式须为 1–4096 字符", targetKey)
                    if (!validVariableName(action.saveAs)) addIssue("计算结果变量名须为英文、数字或下划线，且不能使用内置变量名", targetKey)
                }
                is Action.VariableClear -> {
                    if (action.version != 1) addIssue("清除变量版本不受支持", targetKey)
                    if (!validVariableName(action.name)) addIssue("要清除的变量名不合法或属于内置变量", targetKey)
                }
                is Action.Goto -> {
                    if (action.version != 1) addIssue("跳转动作版本不受支持", targetKey)
                    if (action.targetLabel.isEmpty() || action.targetLabel.length > 120) addIssue("请填写要跳转的目标标签", targetKey)
                    else if (labelCounts[action.targetLabel] != 1) addIssue("目标标签「${action.targetLabel}」不存在于当前动作列表", targetKey)
                }
                is Action.SetGlobalVariable -> {
                    if (action.version != 1) addIssue("全局变量版本不受支持", targetKey)
                    if (!validVariableName(action.name)) addIssue("全局变量名须为英文、数字或下划线，且不能使用内置变量名", targetKey)
                    if (action.value.length > 65536) addIssue("全局变量值不能超过 64 KiB", targetKey)
                }
                is Action.ClearGlobalVariable -> {
                    if (action.version != 1) addIssue("清除全局变量版本不受支持", targetKey)
                    if (!validVariableName(action.name)) addIssue("要清除的全局变量名不合法或属于内置变量", targetKey)
                }
                is Action.PerformTask -> {
                    if (action.version != 1) addIssue("调用子任务版本不受支持", targetKey)
                    if (!identifier.matches(action.targetAutomationId)) addIssue("请选择有效的目标子任务", targetKey)
                    if (action.param1.length > 65536 || action.param2.length > 65536) addIssue("子任务参数不能超过 64 KiB", targetKey)
                    if (action.returnTo.isNotEmpty() && !validVariableName(action.returnTo)) addIssue("返回值变量名不合法", targetKey)
                }
                is Action.Return -> {
                    if (action.version != 1) addIssue("返回结果版本不受支持", targetKey)
                    if (action.value.length > 65536) addIssue("返回值不能超过 64 KiB", targetKey)
                }
                is Action.JsonExtract -> {
                    if (action.version != 1) addIssue("JSON 解析版本不受支持", targetKey)
                    if (action.source.length > 65536) addIssue("JSON 输入不能超过 64 KiB", targetKey)
                    if (action.path.isBlank() || action.path.length > 512) addIssue("请填写有效的 JSON 路径（如 data.items[0].name）", targetKey)
                    if (!validVariableName(action.saveAs)) addIssue("JSON 结果变量名不合法", targetKey)
                }
                is Action.TextTransform -> {
                    if (action.version != 1) addIssue("文本处理版本不受支持", targetKey)
                    if (action.source.length > 65536 || action.argument.length > 4096 || action.replacement.length > 4096) {
                        addIssue("文本处理参数超出长度限制", targetKey)
                    }
                    if ((action.operation == TextOperation.REPLACE || action.operation == TextOperation.SPLIT_PICK) && action.argument.isEmpty()) {
                        addIssue("请填写匹配或分隔文本", targetKey)
                    }
                    if (!validVariableName(action.saveAs)) addIssue("文本处理结果变量名不合法", targetKey)
                }
                is Action.StreamVolume -> {
                    if (action.version != 1) addIssue("通道音量版本不受支持", targetKey)
                    if (action.percent !in 0..100) addIssue("通道音量须为 0–100%", targetKey)
                }
                is Action.AutoBrightness -> if (action.version != 1) addIssue("自动亮度版本不受支持", targetKey)
                is Action.ScreenTimeout -> {
                    if (action.version != 1) addIssue("息屏时间版本不受支持", targetKey)
                    if (action.seconds !in 15..1800) addIssue("息屏时间须为 15–1800 秒", targetKey)
                }
                is Action.ShareText -> {
                    if (action.version != 1) addIssue("系统分享版本不受支持", targetKey)
                    if (action.text.isBlank() || action.text.length > 65536) addIssue("分享内容须为 1–65536 字符", targetKey)
                    if (action.subject.length > 200) addIssue("分享主题最多 200 字符", targetKey)
                }
                is Action.BatteryRead -> {
                    if (action.version != 1) addIssue("读取电池版本不受支持", targetKey)
                    if (action.saveLevelAs.isEmpty() && action.saveChargingAs.isEmpty()) addIssue("请至少填写一个保存电量或充电状态的变量名", targetKey)
                    if (action.saveLevelAs.isNotEmpty() && !validVariableName(action.saveLevelAs)) addIssue("电量变量名不合法", targetKey)
                    if (action.saveChargingAs.isNotEmpty() && !validVariableName(action.saveChargingAs)) addIssue("充电状态变量名不合法", targetKey)
                }
                is Action.WifiRead -> {
                    if (action.version != 1) addIssue("读取 Wi-Fi 版本不受支持", targetKey)
                    if (!validVariableName(action.saveConnectedAs)) addIssue("Wi-Fi 状态变量名不合法", targetKey)
                }
                is Action.ArrayOp -> {
                    if (action.version != 1) addIssue("数组操作版本不受支持", targetKey)
                    if (!validVariableName(action.arrayVar)) addIssue("数组变量名不合法", targetKey)
                    if (action.value.length > 65536 || action.index.length > 64 || action.delimiter.length > 64) {
                        addIssue("数组操作参数超出长度限制", targetKey)
                    }
                    if (action.saveAs.isNotEmpty() && !validVariableName(action.saveAs)) addIssue("数组结果变量名不合法", targetKey)
                    if (action.operation in setOf(ArrayOperation.GET, ArrayOperation.LENGTH, ArrayOperation.JOIN, ArrayOperation.CONTAINS) && action.saveAs.isEmpty()) {
                        addIssue("该数组操作需要指定保存结果的变量名", targetKey)
                    }
                }
                is Action.RegexExtract -> {
                    if (action.version != 1) addIssue("正则提取版本不受支持", targetKey)
                    if (action.source.length > 65536) addIssue("正则输入文本不能超过 64 KiB", targetKey)
                    if (action.pattern.isEmpty() || action.pattern.length > 256) addIssue("正则表达式须为 1–256 字符", targetKey)
                    else if (!template.containsMatchIn(action.pattern) && runCatching { Regex(action.pattern) }.isFailure) {
                        addIssue("正则表达式语法无效", targetKey)
                    }
                    if (action.groupIndex !in 0..9) addIssue("捕获组序号须为 0–9", targetKey)
                    if (!validVariableName(action.saveAs)) addIssue("正则结果变量名不合法", targetKey)
                }
                is Action.Beep -> {
                    if (action.version != 1) addIssue("提示音版本不受支持", targetKey)
                    if (action.durationMillis !in 50..2000) addIssue("提示音时长须为 50–2000 毫秒", targetKey)
                    if (action.volumePercent !in 1..100) addIssue("提示音音量须为 1–100%", targetKey)
                }
                is Action.Say -> {
                    if (action.version != 1) addIssue("语音播报版本不受支持", targetKey)
                    if (action.text.isBlank() || action.text.length > 2000) addIssue("播报文本须为 1–2000 字符", targetKey)
                    if (action.speechRate !in 50..200) addIssue("语速须为 50–200%", targetKey)
                    if (action.pitch !in 50..200) addIssue("音调须为 50–200%", targetKey)
                }
                is Action.ClipboardRead -> {
                    if (action.version != 1) addIssue("读取剪贴板版本不受支持", targetKey)
                    if (!validVariableName(action.saveAs)) addIssue("剪贴板变量名不合法", targetKey)
                }
                is Action.FileWrite -> {
                    if (action.version != 1) addIssue("写入文件版本不受支持", targetKey)
                    if (!validSafeFileName(action.fileName)) addIssue("文件名仅支持 1–120 个字母、数字、汉字、点、下划线、空格或短横线，且禁止路径穿越", targetKey)
                    if (action.content.length > 65536) addIssue("文件内容不能超过 64 KiB", targetKey)
                }
                is Action.FileRead -> {
                    if (action.version != 1) addIssue("读取文件版本不受支持", targetKey)
                    if (!validSafeFileName(action.fileName)) addIssue("文件名格式不合法或包含非法路径字符", targetKey)
                    if (!validVariableName(action.saveAs)) addIssue("文件内容变量名不合法", targetKey)
                }
                is Action.DndMode -> if (action.version != 1) addIssue("勿扰模式版本不受支持", targetKey)
                is Action.CloseApp -> {
                    if (action.version != 1) addIssue("关闭应用版本不受支持", targetKey)
                    if (!packageName(action.packageName) || action.packageName.length > 256) addIssue("请选择要关闭的有效应用包名", targetKey)
                }
                is Action.GoHome -> if (action.version != 1) addIssue("返回桌面版本不受支持", targetKey)
                is Action.OpenSystemSettings -> {
                    if (action.version != 1) addIssue("打开系统设置版本不受支持", targetKey)
                    if (action.target == SystemSettingsTarget.APPLICATION_DETAILS && action.packageName.isNotEmpty() && (!packageName(action.packageName) || action.packageName.length > 256)) {
                        addIssue("应用详情目标包名格式无效", targetKey)
                    }
                }
                is Action.CancelNotifications -> if (action.version != 1) addIssue("清除通知版本不受支持", targetKey)
                is Action.SetAlarm -> {
                    if (action.version != 1) addIssue("创建闹钟版本不受支持", targetKey)
                    if (action.hour !in 0..23 || action.minute !in 0..59) addIssue("闹钟时间须在 00:00–23:59 范围内", targetKey)
                    if (action.message.length > 200) addIssue("闹钟备注不能超过 200 字", targetKey)
                }
                is Action.SetTimer -> {
                    if (action.version != 1) addIssue("创建倒计时版本不受支持", targetKey)
                    if (action.seconds !in 1..86_400) addIssue("倒计时须为 1–86400 秒", targetKey)
                    if (action.message.length > 200) addIssue("倒计时备注不能超过 200 字", targetKey)
                }
                is Action.DialNumber -> {
                    if (action.version != 1) addIssue("拨号动作版本不受支持", targetKey)
                    val sample = template.replace(action.phoneNumber, "10086").trim()
                    if (action.phoneNumber.isBlank() || action.phoneNumber.length > 64 || !Regex("^[0-9+*#\\-() ]{1,40}$").matches(sample)) {
                        addIssue("请填写有效的电话号码（可含变量，仅限数字及 + * # -）", targetKey)
                    }
                }
                is Action.OpenDeepLink -> {
                    if (action.version != 1) addIssue("深度链接版本不受支持", targetKey)
                    val sample = template.replace(action.uri, "value").trim()
                    val parsed = try { URI(sample) } catch (_: Exception) { null }
                    if (action.uri.isBlank() || action.uri.length > 8192 || parsed?.scheme.isNullOrBlank() || parsed?.scheme.equals("file", ignoreCase = true)) {
                        addIssue("请填写包含有效协议头的深度链接（禁止 file://）", targetKey)
                    }
                    if (action.packageName.isNotEmpty() && (!packageName(action.packageName) || action.packageName.length > 256)) {
                        addIssue("指定打开应用包名无效", targetKey)
                    }
                }
                is Action.WaitRandom -> {
                    if (action.version != 1) addIssue("随机等待版本不受支持", targetKey)
                    if (action.minSeconds !in 1..300 || action.maxSeconds !in 1..300 || action.minSeconds > action.maxSeconds) {
                        addIssue("随机等待范围须在 1–300 秒内且最小值不大于最大值", targetKey)
                    } else {
                        waitSeconds += action.maxSeconds
                    }
                    if (action.saveAs.isNotEmpty() && !validVariableName(action.saveAs)) addIssue("保存等待秒数的变量名不合法", targetKey)
                }
                is Action.RandomNumber -> {
                    if (action.version != 1) addIssue("随机数版本不受支持", targetKey)
                    if (action.min > action.max || action.min < -1_000_000_000L || action.max > 1_000_000_000L) {
                        addIssue("随机数范围须在 -10亿 到 10亿 之间且最小值不大于最大值", targetKey)
                    }
                    if (!validVariableName(action.saveAs)) addIssue("随机数结果变量名不合法", targetKey)
                }
                is Action.FormatDateTime -> {
                    if (action.version != 1) addIssue("格式化时间版本不受支持", targetKey)
                    if (action.format.isBlank() || action.format.length > 120) {
                        addIssue("请填写有效的时间格式（如 yyyy-MM-dd HH:mm:ss 或 EPOCH_S）", targetKey)
                    } else if (action.format != "EPOCH_S" && action.format != "EPOCH_MS" && !template.containsMatchIn(action.format) &&
                        runCatching { java.time.format.DateTimeFormatter.ofPattern(action.format) }.isFailure
                    ) {
                        addIssue("时间格式语法无效，请检查格式字符（如 yyyy-MM-dd HH:mm:ss）", targetKey)
                    }
                    if (action.offsetSeconds !in -315_360_000L..315_360_000L) addIssue("时间偏移超出合理范围（±10 年）", targetKey)
                    if (!validVariableName(action.saveAs)) addIssue("格式化结果变量名不合法", targetKey)
                }
                is Action.DeviceInfoRead -> {
                    if (action.version != 1) addIssue("读取设备信息版本不受支持", targetKey)
                    val vars = listOf(action.saveModelAs, action.saveAndroidVersionAs, action.saveNetworkTypeAs, action.saveVolumeAs)
                    if (vars.all { it.isEmpty() }) addIssue("请至少填写一个要保存的设备信息变量名", targetKey)
                    vars.filter { it.isNotEmpty() }.forEach { v ->
                        if (!validVariableName(v)) addIssue("设备信息变量名「$v」不合法", targetKey)
                    }
                }
                is Action.FileDelete -> {
                    if (action.version != 1) addIssue("删除文件版本不受支持", targetKey)
                    if (!validSafeFileName(action.fileName)) addIssue("文件名格式不合法或包含非法路径字符", targetKey)
                }
                is Action.ScreenRotation -> if (action.version != 1) addIssue("自动旋转版本不受支持", targetKey)
                is Action.ToggleWifi -> if (action.version != 1) addIssue("Wi-Fi 开关版本不受支持", targetKey)
                is Action.ToggleBluetooth -> if (action.version != 1) addIssue("蓝牙开关版本不受支持", targetKey)
                is Action.ToggleMobileData -> if (action.version != 1) addIssue("移动数据开关版本不受支持", targetKey)
                is Action.ToggleAirplaneMode -> if (action.version != 1) addIssue("飞行模式开关版本不受支持", targetKey)
                is Action.ToggleLocation -> if (action.version != 1) addIssue("定位开关版本不受支持", targetKey)
                is Action.ToggleDarkMode -> if (action.version != 1) addIssue("深色模式开关版本不受支持", targetKey)
                is Action.TogglePowerSaver -> if (action.version != 1) addIssue("省电模式开关版本不受支持", targetKey)
                is Action.ToggleNfc -> if (action.version != 1) addIssue("NFC 开关版本不受支持", targetKey)
                is Action.GlobalKeyEvent -> if (action.version != 1) addIssue("系统按键版本不受支持", targetKey)
                is Action.AppEnableState -> {
                    if (action.version != 1) addIssue("冻结/启用应用版本不受支持", targetKey)
                    if (!packageName(action.packageName) || action.packageName.length > 256) addIssue("请选择有效的应用包名", targetKey)
                }
                is Action.SystemSettingWrite -> {
                    if (action.version != 1) addIssue("修改系统键值版本不受支持", targetKey)
                    if (!Regex("^[a-z][a-z0-9_]{0,63}$").matches(action.key)) {
                        addIssue("设置键名须为小写字母开头，仅含小写字母、数字和下划线（1–64 位）", targetKey)
                    }
                    val sampleValue = template.replace(action.value, "1")
                    if (action.value.isEmpty() || action.value.length > 128 || !Regex("^[A-Za-z0-9_.:/\\-]{1,128}$").matches(sampleValue)) {
                        addIssue("设置值仅支持 1–128 位字母、数字与 _ . : / -（禁止空格与 shell 符号）", targetKey)
                    }
                }
            }
        }
    }
    checkActions(actions, 0, 0, "")
    if (count > 200) addIssue("单个自动化最多包含 200 个动作", "actions-heading")
    if (waitSeconds > 420) addIssue("所有等待合计不能超过 7 分钟", "actions-heading")
}

fun Workspace.migrateToCurrentVersion(): Workspace = when (schemaVersion) {
    1 -> copy(schemaVersion = CURRENT_WORKSPACE_SCHEMA_VERSION)
    CURRENT_WORKSPACE_SCHEMA_VERSION -> this
    else -> throw IllegalArgumentException("不支持此备份版本")
}

fun Workspace.validate() {
    require(schemaVersion == CURRENT_WORKSPACE_SCHEMA_VERSION) { "不支持此备份版本" }
    require(automations.size <= 500) { "最多导入 500 个自动化" }
    require(automations.map { it.id }.distinct().size == automations.size) { "自动化标识重复" }
    require(globalVariables.size <= 200) { "最多保存 200 个全局变量" }
    globalVariables.forEach { (key, value) ->
        require(validVariableName(key)) { "全局变量名不合法：$key" }
        require(value.length <= 65536) { "全局变量值不能超过 64 KiB" }
    }
    automations.forEach { require(it.validationErrors().isEmpty()) { it.validationErrors().joinToString("；") } }
}

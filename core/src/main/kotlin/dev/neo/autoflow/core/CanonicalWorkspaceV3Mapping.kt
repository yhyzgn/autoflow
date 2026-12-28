@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package dev.neo.autoflow.core

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val graphJson = Json { encodeDefaults = true; explicitNulls = true; ignoreUnknownKeys = false }

internal fun canonicalActionSpecs(): List<CanonicalSpec> = listOf(
    actionSpec("autoflow.action.notify", listOf(
        field("title", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(200, false), CanonicalValue.StringValue("来自简流"), CanonicalSensitivity.SENSITIVE, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
        field("body", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(4000, true), CanonicalValue.TemplateValue("autoflowTemplateV2", "现在是 \${time}，让事情准时发生。"), CanonicalSensitivity.SENSITIVE, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
    )),
    actionSpec("autoflow.action.wait", listOf(field("seconds", CanonicalFieldType.DURATION, CanonicalFieldConstraints.Duration("seconds", 1, 300), CanonicalValue.IntegerValue(5)))),
    actionSpec("autoflow.action.vibrate", listOf(field("milliseconds", CanonicalFieldType.DURATION, CanonicalFieldConstraints.Duration("milliseconds", 1, 5000), CanonicalValue.IntegerValue(300)))),
    actionSpec("autoflow.action.http-request", listOf(
        field("url", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(65536, false), CanonicalValue.StringValue(""), CanonicalSensitivity.SECRET, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE), listOf(CanonicalValidationRule.HTTPS_WITHOUT_USERINFO)),
        field("method", CanonicalFieldType.ENUM, CanonicalFieldConstraints.Enum(HttpMethod.entries.map { CanonicalEnumOption(it.name, null, it.name) }), CanonicalValue.StringValue(HttpMethod.GET.name)),
        field("body", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(65536, true), CanonicalValue.StringValue(""), CanonicalSensitivity.SECRET, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
        field("saveAs", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("response"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME)),
    ), outputs = listOf("response")),
    actionSpec("autoflow.action.set-variable", listOf(
        field("name", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("message"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME, CanonicalValidationRule.NONEMPTY)),
        field("value", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(65536, true), CanonicalValue.StringValue(""), CanonicalSensitivity.SENSITIVE, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
    )),
    actionSpec("autoflow.action.branch", listOf(
        field("variable", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("message"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.VARIABLE_READ_NAME)),
        field("equals", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(65536, true), CanonicalValue.StringValue(""), CanonicalSensitivity.SENSITIVE, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
        enumField("operator", BranchOperator.entries.map { it.name }, BranchOperator.EQUALS.name),
    )),
    actionSpec("autoflow.action.loop", listOf(
        enumField("mode", LoopMode.entries.map { it.name }, LoopMode.COUNT.name),
        field("count", CanonicalFieldType.INT, CanonicalFieldConstraints.Integer(1, 100), CanonicalValue.IntegerValue(5)),
        field("items", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(65536, true), CanonicalValue.StringValue(""), CanonicalSensitivity.SENSITIVE),
        field("variable", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(64, true), CanonicalValue.StringValue(""), CanonicalSensitivity.SENSITIVE),
    )),
    actionSpec("autoflow.action.wait-until", listOf(
        enumField("condition", DeviceCondition.entries.map { it.name }, DeviceCondition.CHARGING.name),
        field("minimumBattery", CanonicalFieldType.INT, CanonicalFieldConstraints.Integer(0, 100), CanonicalValue.IntegerValue(50)),
        field("intervalSeconds", CanonicalFieldType.DURATION, CanonicalFieldConstraints.Duration("seconds", 1, 60), CanonicalValue.IntegerValue(5)),
        field("timeoutSeconds", CanonicalFieldType.DURATION, CanonicalFieldConstraints.Duration("seconds", 1, 300), CanonicalValue.IntegerValue(60)),
        enumField("onTimeout", TimeoutBehavior.entries.map { it.name }, TimeoutBehavior.END.name),
    )),
    actionSpec("autoflow.action.stop", listOf(enumField("scope", StopScope.entries.map { it.name }, StopScope.FLOW.name))),
    actionSpec("autoflow.action.ringer-mode", listOf(enumField("mode", RingerMode.entries.map { it.name }, RingerMode.RINGING.name))),
    actionSpec("autoflow.action.media-volume", listOf(field("percent", CanonicalFieldType.INT, CanonicalFieldConstraints.Integer(0, 100), CanonicalValue.IntegerValue(50)))),
    actionSpec("autoflow.action.screen-brightness", listOf(field("percent", CanonicalFieldType.INT, CanonicalFieldConstraints.Integer(0, 100), CanonicalValue.IntegerValue(50)))),
    actionSpec("autoflow.action.toast", listOf(
        field("message", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(500, true), CanonicalValue.StringValue("已完成"), CanonicalSensitivity.SENSITIVE, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
        field("longDuration", CanonicalFieldType.BOOL, CanonicalFieldConstraints.BooleanValue, CanonicalValue.BooleanValue(false)),
    )),
    actionSpec("autoflow.action.clipboard-copy", listOf(
        field("text", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(65536, true), CanonicalValue.StringValue(""), CanonicalSensitivity.SECRET, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
    )),
    actionSpec("autoflow.action.launch-app", listOf(
        field("app", CanonicalFieldType.APP, CanonicalFieldConstraints.App(allowActivity = false), CanonicalValue.Unset).copy(defaultKnowledge = CanonicalDefaultKnowledge.UNSET),
        enumField("launchMode", AppLaunchMode.entries.map { it.name }, AppLaunchMode.NORMAL.name),
    )),
    actionSpec("autoflow.action.open-url", listOf(
        field("url", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(8192, false), CanonicalValue.StringValue("https://"), CanonicalSensitivity.SECRET, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE), listOf(CanonicalValidationRule.HTTPS_WITHOUT_USERINFO)),
    )),
    actionSpec("autoflow.action.torch", listOf(enumField("mode", TorchMode.entries.map { it.name }, TorchMode.TOGGLE.name))),
    actionSpec("autoflow.action.media-control", listOf(enumField("command", MediaCommand.entries.map { it.name }, MediaCommand.PLAY_PAUSE.name))),
    actionSpec("autoflow.action.math-eval", listOf(
        field("expression", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(4096, false), CanonicalValue.StringValue("1 + 1"), CanonicalSensitivity.SENSITIVE, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE), listOf(CanonicalValidationRule.NONEMPTY)),
        field("saveAs", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("result"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME, CanonicalValidationRule.NONEMPTY)),
    ), outputs = listOf("result")),
    actionSpec("autoflow.action.variable-clear", listOf(
        field("name", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("message"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME, CanonicalValidationRule.NONEMPTY)),
    )),
    actionSpec("autoflow.action.goto", listOf(
        field("targetLabel", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(120, false), CanonicalValue.StringValue(""), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.NONEMPTY)),
    )),
    actionSpec("autoflow.action.set-global-variable", listOf(
        field("name", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("shared"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME, CanonicalValidationRule.NONEMPTY)),
        field("value", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(65536, true), CanonicalValue.StringValue(""), CanonicalSensitivity.SECRET, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
    )),
    actionSpec("autoflow.action.clear-global-variable", listOf(
        field("name", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("shared"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME, CanonicalValidationRule.NONEMPTY)),
    )),
    actionSpec("autoflow.action.perform-task", listOf(
        field("targetAutomationId", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(80, false), CanonicalValue.StringValue(""), CanonicalSensitivity.PUBLIC, validation = listOf(CanonicalValidationRule.NONEMPTY)),
        field("param1", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(65536, true), CanonicalValue.StringValue(""), CanonicalSensitivity.SECRET, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
        field("param2", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(65536, true), CanonicalValue.StringValue(""), CanonicalSensitivity.SECRET, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
        field("returnTo", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue(""), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME)),
    ), outputs = listOf("returnValue")),
    actionSpec("autoflow.action.return", listOf(
        field("value", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(65536, true), CanonicalValue.StringValue(""), CanonicalSensitivity.SECRET, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
    )),
    actionSpec("autoflow.action.json-extract", listOf(
        field("source", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(65536, true), CanonicalValue.TemplateValue("autoflowTemplateV2", "\${response}"), CanonicalSensitivity.SECRET, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
        field("path", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(512, false), CanonicalValue.StringValue(""), CanonicalSensitivity.SENSITIVE, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE), listOf(CanonicalValidationRule.NONEMPTY)),
        field("saveAs", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("extracted"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME, CanonicalValidationRule.NONEMPTY)),
    ), outputs = listOf("extracted")),
    actionSpec("autoflow.action.text-transform", listOf(
        field("source", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(65536, true), CanonicalValue.StringValue(""), CanonicalSensitivity.SECRET, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
        enumField("operation", TextOperation.entries.map { it.name }, TextOperation.TRIM.name),
        field("argument", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(4096, false), CanonicalValue.StringValue(""), CanonicalSensitivity.SENSITIVE, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
        field("replacement", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(4096, false), CanonicalValue.StringValue(""), CanonicalSensitivity.SENSITIVE, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
        field("saveAs", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("result"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME, CanonicalValidationRule.NONEMPTY)),
    ), outputs = listOf("result")),
    actionSpec("autoflow.action.stream-volume", listOf(
        enumField("stream", AudioStream.entries.map { it.name }, AudioStream.MEDIA.name),
        field("percent", CanonicalFieldType.INT, CanonicalFieldConstraints.Integer(0, 100), CanonicalValue.IntegerValue(50)),
    )),
    actionSpec("autoflow.action.auto-brightness", listOf(
        field("enabled", CanonicalFieldType.BOOL, CanonicalFieldConstraints.BooleanValue, CanonicalValue.BooleanValue(true)),
    )),
    actionSpec("autoflow.action.screen-timeout", listOf(
        field("seconds", CanonicalFieldType.DURATION, CanonicalFieldConstraints.Duration("seconds", 15, 1800), CanonicalValue.IntegerValue(60)),
    )),
    actionSpec("autoflow.action.share-text", listOf(
        field("text", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(65536, true), CanonicalValue.StringValue(""), CanonicalSensitivity.SECRET, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
        field("subject", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(200, false), CanonicalValue.StringValue(""), CanonicalSensitivity.SENSITIVE, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
    )),
    actionSpec("autoflow.action.battery-read", listOf(
        field("saveLevelAs", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("battery_level"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME)),
        field("saveChargingAs", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("is_charging"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME)),
    ), outputs = listOf("level", "charging")),
    actionSpec("autoflow.action.wifi-read", listOf(
        field("saveConnectedAs", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("wifi_connected"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME, CanonicalValidationRule.NONEMPTY)),
    ), outputs = listOf("connected")),
    actionSpec("autoflow.action.array-op", listOf(
        field("arrayVar", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("items"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME, CanonicalValidationRule.NONEMPTY)),
        enumField("operation", ArrayOperation.entries.map { it.name }, ArrayOperation.PUSH.name),
        field("value", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(65536, true), CanonicalValue.StringValue(""), CanonicalSensitivity.SECRET, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
        field("index", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("1"), CanonicalSensitivity.SENSITIVE, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
        field("delimiter", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue(","), CanonicalSensitivity.SENSITIVE, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
        field("saveAs", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue(""), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME)),
    ), outputs = listOf("result")),
    actionSpec("autoflow.action.regex-extract", listOf(
        field("source", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(65536, true), CanonicalValue.StringValue(""), CanonicalSensitivity.SECRET, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
        field("pattern", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(256, false), CanonicalValue.StringValue(""), CanonicalSensitivity.SENSITIVE, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE), listOf(CanonicalValidationRule.NONEMPTY)),
        field("groupIndex", CanonicalFieldType.INT, CanonicalFieldConstraints.Integer(0, 9), CanonicalValue.IntegerValue(0)),
        field("saveAs", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("match"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME, CanonicalValidationRule.NONEMPTY)),
    ), outputs = listOf("match")),
    actionSpec("autoflow.action.beep", listOf(
        enumField("tone", BeepTone.entries.map { it.name }, BeepTone.NOTIFICATION.name),
        field("durationMillis", CanonicalFieldType.DURATION, CanonicalFieldConstraints.Duration("milliseconds", 50, 2000), CanonicalValue.IntegerValue(250)),
        field("volumePercent", CanonicalFieldType.INT, CanonicalFieldConstraints.Integer(1, 100), CanonicalValue.IntegerValue(70)),
    )),
    actionSpec("autoflow.action.say", listOf(
        field("text", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(2000, true), CanonicalValue.StringValue(""), CanonicalSensitivity.SENSITIVE, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE), listOf(CanonicalValidationRule.NONEMPTY)),
        field("speechRate", CanonicalFieldType.INT, CanonicalFieldConstraints.Integer(50, 200), CanonicalValue.IntegerValue(100)),
        field("pitch", CanonicalFieldType.INT, CanonicalFieldConstraints.Integer(50, 200), CanonicalValue.IntegerValue(100)),
    )),
    actionSpec("autoflow.action.clipboard-read", listOf(
        field("saveAs", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("clipboard"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME, CanonicalValidationRule.NONEMPTY)),
    ), outputs = listOf("clipboard")),
    actionSpec("autoflow.action.file-write", listOf(
        field("fileName", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(120, false), CanonicalValue.StringValue("note.txt"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.NONEMPTY)),
        field("content", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(65536, true), CanonicalValue.StringValue(""), CanonicalSensitivity.SECRET, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
        field("append", CanonicalFieldType.BOOL, CanonicalFieldConstraints.BooleanValue, CanonicalValue.BooleanValue(false)),
    )),
    actionSpec("autoflow.action.file-read", listOf(
        field("fileName", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(120, false), CanonicalValue.StringValue("note.txt"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.NONEMPTY)),
        field("saveAs", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("file_content"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME, CanonicalValidationRule.NONEMPTY)),
    ), outputs = listOf("content")),
    actionSpec("autoflow.action.dnd-mode", listOf(
        enumField("filter", DndFilter.entries.map { it.name }, DndFilter.PRIORITY.name),
    )),
    actionSpec("autoflow.action.close-app", listOf(
        field("app", CanonicalFieldType.APP, CanonicalFieldConstraints.App(allowActivity = false), CanonicalValue.Unset).copy(defaultKnowledge = CanonicalDefaultKnowledge.UNSET),
        enumField("method", CloseAppMethod.entries.map { it.name }, CloseAppMethod.AUTO.name),
    )),
    actionSpec("autoflow.action.go-home", emptyList()),
    actionSpec("autoflow.action.open-system-settings", listOf(
        enumField("target", SystemSettingsTarget.entries.map { it.name }, SystemSettingsTarget.WIFI.name),
        field("packageName", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(256, false), CanonicalValue.StringValue(""), CanonicalSensitivity.PUBLIC),
    )),
    actionSpec("autoflow.action.cancel-notifications", emptyList()),
    actionSpec("autoflow.action.set-alarm", listOf(
        field("hour", CanonicalFieldType.INT, CanonicalFieldConstraints.Integer(0, 23), CanonicalValue.IntegerValue(8)),
        field("minute", CanonicalFieldType.INT, CanonicalFieldConstraints.Integer(0, 59), CanonicalValue.IntegerValue(0)),
        field("message", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(200, false), CanonicalValue.StringValue(""), CanonicalSensitivity.SENSITIVE, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
        field("skipUi", CanonicalFieldType.BOOL, CanonicalFieldConstraints.BooleanValue, CanonicalValue.BooleanValue(false)),
    )),
    actionSpec("autoflow.action.set-timer", listOf(
        field("seconds", CanonicalFieldType.DURATION, CanonicalFieldConstraints.Duration("seconds", 1, 86400), CanonicalValue.IntegerValue(300)),
        field("message", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(200, false), CanonicalValue.StringValue(""), CanonicalSensitivity.SENSITIVE, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE)),
        field("skipUi", CanonicalFieldType.BOOL, CanonicalFieldConstraints.BooleanValue, CanonicalValue.BooleanValue(false)),
    )),
    actionSpec("autoflow.action.dial-number", listOf(
        field("phoneNumber", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue(""), CanonicalSensitivity.SECRET, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE), listOf(CanonicalValidationRule.NONEMPTY)),
    )),
    actionSpec("autoflow.action.open-deep-link", listOf(
        field("uri", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(8192, false), CanonicalValue.StringValue(""), CanonicalSensitivity.SECRET, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE), listOf(CanonicalValidationRule.NONEMPTY)),
        field("packageName", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(256, false), CanonicalValue.StringValue(""), CanonicalSensitivity.PUBLIC),
    )),
    actionSpec("autoflow.action.wait-random", listOf(
        field("minSeconds", CanonicalFieldType.DURATION, CanonicalFieldConstraints.Duration("seconds", 1, 300), CanonicalValue.IntegerValue(2)),
        field("maxSeconds", CanonicalFieldType.DURATION, CanonicalFieldConstraints.Duration("seconds", 1, 300), CanonicalValue.IntegerValue(10)),
        field("saveAs", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue(""), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME)),
    ), outputs = listOf("seconds")),
    actionSpec("autoflow.action.random-number", listOf(
        field("min", CanonicalFieldType.INT, CanonicalFieldConstraints.Integer(-1_000_000_000L, 1_000_000_000L), CanonicalValue.IntegerValue(1)),
        field("max", CanonicalFieldType.INT, CanonicalFieldConstraints.Integer(-1_000_000_000L, 1_000_000_000L), CanonicalValue.IntegerValue(100)),
        field("saveAs", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("random_num"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME, CanonicalValidationRule.NONEMPTY)),
    ), outputs = listOf("value")),
    actionSpec("autoflow.action.format-date-time", listOf(
        field("format", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(120, false), CanonicalValue.StringValue("yyyy-MM-dd HH:mm:ss"), CanonicalSensitivity.SENSITIVE, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE), listOf(CanonicalValidationRule.NONEMPTY)),
        field("offsetSeconds", CanonicalFieldType.INT, CanonicalFieldConstraints.Integer(-315_360_000L, 315_360_000L), CanonicalValue.IntegerValue(0)),
        field("saveAs", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("formatted_time"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME, CanonicalValidationRule.NONEMPTY)),
    ), outputs = listOf("formatted")),
    actionSpec("autoflow.action.device-info-read", listOf(
        field("saveModelAs", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("device_model"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME)),
        field("saveAndroidVersionAs", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("android_version"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME)),
        field("saveNetworkTypeAs", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("network_type"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME)),
        field("saveVolumeAs", CanonicalFieldType.VARIABLE, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue("media_volume"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.TASKER_VARIABLE_NAME)),
    ), outputs = listOf("model", "androidVersion", "networkType", "volume")),
    actionSpec("autoflow.action.file-delete", listOf(
        field("fileName", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(120, false), CanonicalValue.StringValue("note.txt"), CanonicalSensitivity.SENSITIVE, validation = listOf(CanonicalValidationRule.NONEMPTY)),
    )),
    actionSpec("autoflow.action.screen-rotation", listOf(
        field("enabled", CanonicalFieldType.BOOL, CanonicalFieldConstraints.BooleanValue, CanonicalValue.BooleanValue(true)),
    )),
    actionSpec("autoflow.action.toggle-wifi", listOf(
        field("enabled", CanonicalFieldType.BOOL, CanonicalFieldConstraints.BooleanValue, CanonicalValue.BooleanValue(true)),
    )),
    actionSpec("autoflow.action.toggle-bluetooth", listOf(
        field("enabled", CanonicalFieldType.BOOL, CanonicalFieldConstraints.BooleanValue, CanonicalValue.BooleanValue(true)),
    )),
    actionSpec("autoflow.action.toggle-mobile-data", listOf(
        field("enabled", CanonicalFieldType.BOOL, CanonicalFieldConstraints.BooleanValue, CanonicalValue.BooleanValue(true)),
    )),
    actionSpec("autoflow.action.toggle-airplane-mode", listOf(
        field("enabled", CanonicalFieldType.BOOL, CanonicalFieldConstraints.BooleanValue, CanonicalValue.BooleanValue(true)),
    )),
    actionSpec("autoflow.action.toggle-location", listOf(
        field("enabled", CanonicalFieldType.BOOL, CanonicalFieldConstraints.BooleanValue, CanonicalValue.BooleanValue(true)),
    )),
    actionSpec("autoflow.action.toggle-dark-mode", listOf(
        enumField("mode", DarkModeSetting.entries.map { it.name }, DarkModeSetting.NIGHT.name),
    )),
    actionSpec("autoflow.action.toggle-power-saver", listOf(
        field("enabled", CanonicalFieldType.BOOL, CanonicalFieldConstraints.BooleanValue, CanonicalValue.BooleanValue(true)),
    )),
    actionSpec("autoflow.action.toggle-nfc", listOf(
        field("enabled", CanonicalFieldType.BOOL, CanonicalFieldConstraints.BooleanValue, CanonicalValue.BooleanValue(true)),
    )),
    actionSpec("autoflow.action.global-key-event", listOf(
        enumField("key", GlobalKeyAction.entries.map { it.name }, GlobalKeyAction.SLEEP.name),
    )),
    actionSpec("autoflow.action.app-enable-state", listOf(
        field("app", CanonicalFieldType.APP, CanonicalFieldConstraints.App(allowActivity = false), CanonicalValue.Unset).copy(defaultKnowledge = CanonicalDefaultKnowledge.UNSET),
        field("enabled", CanonicalFieldType.BOOL, CanonicalFieldConstraints.BooleanValue, CanonicalValue.BooleanValue(false)),
    )),
    actionSpec("autoflow.action.system-setting-write", listOf(
        enumField("namespace", SettingNamespace.entries.map { it.name }, SettingNamespace.GLOBAL.name),
        field("key", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(64, false), CanonicalValue.StringValue(""), CanonicalSensitivity.PUBLIC, validation = listOf(CanonicalValidationRule.NONEMPTY)),
        field("value", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(128, false), CanonicalValue.StringValue(""), CanonicalSensitivity.SENSITIVE, setOf(CanonicalBindingMode.LITERAL, CanonicalBindingMode.TEMPLATE), listOf(CanonicalValidationRule.NONEMPTY)),
    )),
    CanonicalSpec("autoflow.context.time", CanonicalSpecKind.CONTEXT, specVersion = 1, availability = CanonicalAvailability.ACTIVE, fields = emptyList(), evidence = listOf("autoflow-scheduler-v2"), contextContract = CanonicalContextContract(CanonicalContextFamily.TIME, CanonicalTriggerMode.EDGE)),
    CanonicalSpec("autoflow.context.event", CanonicalSpecKind.CONTEXT, specVersion = 1, availability = CanonicalAvailability.ACTIVE, fields = listOf(field(
        "event", CanonicalFieldType.ENUM,
        CanonicalFieldConstraints.Enum(EventKind.entries.map { CanonicalEnumOption(it.name, null, it.name) }),
        CanonicalValue.Unset,
    ).copy(defaultKnowledge = CanonicalDefaultKnowledge.UNSET)), evidence = listOf("autoflow-device-event-v1"), contextContract = CanonicalContextContract(CanonicalContextFamily.EVENT, CanonicalTriggerMode.EDGE)),
)
private fun actionSpec(id: String, fields: List<CanonicalFieldSpec>, outputs: List<String> = emptyList()) = CanonicalSpec(
    id, CanonicalSpecKind.ACTION, specVersion = 1, availability = CanonicalAvailability.ACTIVE,
    fields = fields, outputs = outputs, childSlots = when (id) { "autoflow.action.branch" -> setOf("ifTrue", "ifFalse"); "autoflow.action.loop" -> setOf("body"); else -> emptySet() }, evidence = listOf("autoflow-owned-action-contract-v2"),
)

private fun enumField(key: String, values: List<String>, default: String) = field(key, CanonicalFieldType.ENUM,
    CanonicalFieldConstraints.Enum(values.map { CanonicalEnumOption(it, null, it) }), CanonicalValue.StringValue(default))

private fun field(
    key: String,
    type: CanonicalFieldType,
    constraints: CanonicalFieldConstraints,
    default: CanonicalValue,
    sensitivity: CanonicalSensitivity = CanonicalSensitivity.PUBLIC,
    bindings: Set<CanonicalBindingMode> = setOf(CanonicalBindingMode.LITERAL),
    validation: List<CanonicalValidationRule> = emptyList(),
) = CanonicalFieldSpec(key, type, constraints, default, bindingModes = bindings, sensitivity = sensitivity, validation = validation)

private fun Action.toCanonicalNode(taskId: String, path: String): CanonicalActionNode {
    fun literal(value: String, sensitivity: CanonicalSensitivity = CanonicalSensitivity.SENSITIVE) = CanonicalValueEntry(CanonicalValue.StringValue(value), sensitivity)
    fun template(value: String, sensitivity: CanonicalSensitivity = CanonicalSensitivity.SENSITIVE) = CanonicalValueEntry(CanonicalValue.TemplateValue("autoflowTemplateV2", value), sensitivity)
    val typeId: String
    val params: Map<String, CanonicalValueEntry>
    val children: Map<String, List<CanonicalActionNode>>
    when (this) {
        is Action.Notify -> { typeId = "autoflow.action.notify"; params = mapOf("title" to template(title), "body" to template(body)); children = emptyMap() }
        is Action.Wait -> { typeId = "autoflow.action.wait"; params = mapOf("seconds" to CanonicalValueEntry(CanonicalValue.IntegerValue(seconds), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.Vibrate -> { typeId = "autoflow.action.vibrate"; params = mapOf("milliseconds" to CanonicalValueEntry(CanonicalValue.IntegerValue(milliseconds), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.HttpRequest -> { typeId = "autoflow.action.http-request"; params = mapOf("url" to template(url, CanonicalSensitivity.SECRET), "method" to CanonicalValueEntry(CanonicalValue.StringValue(method.name), CanonicalSensitivity.PUBLIC), "body" to template(body, CanonicalSensitivity.SECRET), "saveAs" to literal(saveAs)); children = emptyMap() }
        is Action.SetVariable -> { typeId = "autoflow.action.set-variable"; params = mapOf("name" to literal(name), "value" to template(value)); children = emptyMap() }
        is Action.Branch -> { typeId = "autoflow.action.branch"; params = mapOf("variable" to literal(variable), "equals" to template(equals), "operator" to literal(operator.name, CanonicalSensitivity.PUBLIC)); children = mapOf("ifTrue" to ifTrue.mapIndexed { index, action -> action.toCanonicalNode(taskId, "$path.t$index") }, "ifFalse" to ifFalse.mapIndexed { index, action -> action.toCanonicalNode(taskId, "$path.f$index") }) }
        is Action.Loop -> {
            typeId = "autoflow.action.loop"
            params = mapOf("mode" to literal(mode.name, CanonicalSensitivity.PUBLIC), "count" to CanonicalValueEntry(CanonicalValue.IntegerValue(count.toLong()), CanonicalSensitivity.PUBLIC), "items" to literal(items), "variable" to literal(variable))
            children = mapOf("body" to body.mapIndexed { index, action -> action.toCanonicalNode(taskId, "$path.b$index") })
        }
        is Action.WaitUntil -> {
            typeId = "autoflow.action.wait-until"
            params = mapOf("condition" to literal(condition.name, CanonicalSensitivity.PUBLIC), "minimumBattery" to CanonicalValueEntry(CanonicalValue.IntegerValue(minimumBattery.toLong()), CanonicalSensitivity.PUBLIC), "intervalSeconds" to CanonicalValueEntry(CanonicalValue.IntegerValue(intervalSeconds), CanonicalSensitivity.PUBLIC), "timeoutSeconds" to CanonicalValueEntry(CanonicalValue.IntegerValue(timeoutSeconds), CanonicalSensitivity.PUBLIC), "onTimeout" to literal(onTimeout.name, CanonicalSensitivity.PUBLIC))
            children = emptyMap()
        }
        is Action.Stop -> { typeId = "autoflow.action.stop"; params = mapOf("scope" to literal(scope.name, CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.RingerMode -> { typeId = "autoflow.action.ringer-mode"; params = mapOf("mode" to literal(mode.name, CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.MediaVolume -> { typeId = "autoflow.action.media-volume"; params = mapOf("percent" to CanonicalValueEntry(CanonicalValue.IntegerValue(percent.toLong()), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.ScreenBrightness -> { typeId = "autoflow.action.screen-brightness"; params = mapOf("percent" to CanonicalValueEntry(CanonicalValue.IntegerValue(percent.toLong()), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.Toast -> { typeId = "autoflow.action.toast"; params = mapOf("message" to template(message), "longDuration" to CanonicalValueEntry(CanonicalValue.BooleanValue(longDuration), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.ClipboardCopy -> { typeId = "autoflow.action.clipboard-copy"; params = mapOf("text" to template(text, CanonicalSensitivity.SECRET)); children = emptyMap() }
        is Action.LaunchApp -> { typeId = "autoflow.action.launch-app"; params = mapOf("app" to CanonicalValueEntry(CanonicalValue.AppValue(packageName), CanonicalSensitivity.PUBLIC), "launchMode" to literal(launchMode.name, CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.OpenUrl -> { typeId = "autoflow.action.open-url"; params = mapOf("url" to template(url, CanonicalSensitivity.SECRET)); children = emptyMap() }
        is Action.Torch -> { typeId = "autoflow.action.torch"; params = mapOf("mode" to literal(mode.name, CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.MediaControl -> { typeId = "autoflow.action.media-control"; params = mapOf("command" to literal(command.name, CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.MathEval -> { typeId = "autoflow.action.math-eval"; params = mapOf("expression" to template(expression), "saveAs" to literal(saveAs)); children = emptyMap() }
        is Action.VariableClear -> { typeId = "autoflow.action.variable-clear"; params = mapOf("name" to literal(name)); children = emptyMap() }
        is Action.Goto -> { typeId = "autoflow.action.goto"; params = mapOf("targetLabel" to literal(targetLabel)); children = emptyMap() }
        is Action.SetGlobalVariable -> { typeId = "autoflow.action.set-global-variable"; params = mapOf("name" to literal(name), "value" to template(value, CanonicalSensitivity.SECRET)); children = emptyMap() }
        is Action.ClearGlobalVariable -> { typeId = "autoflow.action.clear-global-variable"; params = mapOf("name" to literal(name)); children = emptyMap() }
        is Action.PerformTask -> { typeId = "autoflow.action.perform-task"; params = mapOf("targetAutomationId" to literal(targetAutomationId, CanonicalSensitivity.PUBLIC), "param1" to template(param1, CanonicalSensitivity.SECRET), "param2" to template(param2, CanonicalSensitivity.SECRET), "returnTo" to literal(returnTo)); children = emptyMap() }
        is Action.Return -> { typeId = "autoflow.action.return"; params = mapOf("value" to template(value, CanonicalSensitivity.SECRET)); children = emptyMap() }
        is Action.JsonExtract -> { typeId = "autoflow.action.json-extract"; params = mapOf("source" to template(source, CanonicalSensitivity.SECRET), "path" to template(this.path), "saveAs" to literal(saveAs)); children = emptyMap() }
        is Action.TextTransform -> { typeId = "autoflow.action.text-transform"; params = mapOf("source" to template(source, CanonicalSensitivity.SECRET), "operation" to literal(operation.name, CanonicalSensitivity.PUBLIC), "argument" to template(argument), "replacement" to template(replacement), "saveAs" to literal(saveAs)); children = emptyMap() }
        is Action.StreamVolume -> { typeId = "autoflow.action.stream-volume"; params = mapOf("stream" to literal(stream.name, CanonicalSensitivity.PUBLIC), "percent" to CanonicalValueEntry(CanonicalValue.IntegerValue(percent.toLong()), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.AutoBrightness -> { typeId = "autoflow.action.auto-brightness"; params = mapOf("enabled" to CanonicalValueEntry(CanonicalValue.BooleanValue(enabled), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.ScreenTimeout -> { typeId = "autoflow.action.screen-timeout"; params = mapOf("seconds" to CanonicalValueEntry(CanonicalValue.IntegerValue(seconds.toLong()), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.ShareText -> { typeId = "autoflow.action.share-text"; params = mapOf("text" to template(text, CanonicalSensitivity.SECRET), "subject" to template(subject)); children = emptyMap() }
        is Action.BatteryRead -> { typeId = "autoflow.action.battery-read"; params = mapOf("saveLevelAs" to literal(saveLevelAs), "saveChargingAs" to literal(saveChargingAs)); children = emptyMap() }
        is Action.WifiRead -> { typeId = "autoflow.action.wifi-read"; params = mapOf("saveConnectedAs" to literal(saveConnectedAs)); children = emptyMap() }
        is Action.ArrayOp -> { typeId = "autoflow.action.array-op"; params = mapOf("arrayVar" to literal(arrayVar), "operation" to literal(operation.name, CanonicalSensitivity.PUBLIC), "value" to template(value, CanonicalSensitivity.SECRET), "index" to template(index), "delimiter" to template(delimiter), "saveAs" to literal(saveAs)); children = emptyMap() }
        is Action.RegexExtract -> { typeId = "autoflow.action.regex-extract"; params = mapOf("source" to template(source, CanonicalSensitivity.SECRET), "pattern" to template(pattern), "groupIndex" to CanonicalValueEntry(CanonicalValue.IntegerValue(groupIndex.toLong()), CanonicalSensitivity.PUBLIC), "saveAs" to literal(saveAs)); children = emptyMap() }
        is Action.Beep -> { typeId = "autoflow.action.beep"; params = mapOf("tone" to literal(tone.name, CanonicalSensitivity.PUBLIC), "durationMillis" to CanonicalValueEntry(CanonicalValue.IntegerValue(durationMillis.toLong()), CanonicalSensitivity.PUBLIC), "volumePercent" to CanonicalValueEntry(CanonicalValue.IntegerValue(volumePercent.toLong()), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.Say -> { typeId = "autoflow.action.say"; params = mapOf("text" to template(text), "speechRate" to CanonicalValueEntry(CanonicalValue.IntegerValue(speechRate.toLong()), CanonicalSensitivity.PUBLIC), "pitch" to CanonicalValueEntry(CanonicalValue.IntegerValue(pitch.toLong()), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.ClipboardRead -> { typeId = "autoflow.action.clipboard-read"; params = mapOf("saveAs" to literal(saveAs)); children = emptyMap() }
        is Action.FileWrite -> { typeId = "autoflow.action.file-write"; params = mapOf("fileName" to literal(fileName), "content" to template(content, CanonicalSensitivity.SECRET), "append" to CanonicalValueEntry(CanonicalValue.BooleanValue(append), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.FileRead -> { typeId = "autoflow.action.file-read"; params = mapOf("fileName" to literal(fileName), "saveAs" to literal(saveAs)); children = emptyMap() }
        is Action.DndMode -> { typeId = "autoflow.action.dnd-mode"; params = mapOf("filter" to literal(filter.name, CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.CloseApp -> { typeId = "autoflow.action.close-app"; params = mapOf("app" to CanonicalValueEntry(CanonicalValue.AppValue(packageName), CanonicalSensitivity.PUBLIC), "method" to literal(method.name, CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.GoHome -> { typeId = "autoflow.action.go-home"; params = emptyMap(); children = emptyMap() }
        is Action.OpenSystemSettings -> { typeId = "autoflow.action.open-system-settings"; params = mapOf("target" to literal(target.name, CanonicalSensitivity.PUBLIC), "packageName" to literal(packageName, CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.CancelNotifications -> { typeId = "autoflow.action.cancel-notifications"; params = emptyMap(); children = emptyMap() }
        is Action.SetAlarm -> { typeId = "autoflow.action.set-alarm"; params = mapOf("hour" to CanonicalValueEntry(CanonicalValue.IntegerValue(hour.toLong()), CanonicalSensitivity.PUBLIC), "minute" to CanonicalValueEntry(CanonicalValue.IntegerValue(minute.toLong()), CanonicalSensitivity.PUBLIC), "message" to template(message), "skipUi" to CanonicalValueEntry(CanonicalValue.BooleanValue(skipUi), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.SetTimer -> { typeId = "autoflow.action.set-timer"; params = mapOf("seconds" to CanonicalValueEntry(CanonicalValue.IntegerValue(seconds.toLong()), CanonicalSensitivity.PUBLIC), "message" to template(message), "skipUi" to CanonicalValueEntry(CanonicalValue.BooleanValue(skipUi), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.DialNumber -> { typeId = "autoflow.action.dial-number"; params = mapOf("phoneNumber" to template(phoneNumber, CanonicalSensitivity.SECRET)); children = emptyMap() }
        is Action.OpenDeepLink -> { typeId = "autoflow.action.open-deep-link"; params = mapOf("uri" to template(uri, CanonicalSensitivity.SECRET), "packageName" to literal(packageName, CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.WaitRandom -> { typeId = "autoflow.action.wait-random"; params = mapOf("minSeconds" to CanonicalValueEntry(CanonicalValue.IntegerValue(minSeconds), CanonicalSensitivity.PUBLIC), "maxSeconds" to CanonicalValueEntry(CanonicalValue.IntegerValue(maxSeconds), CanonicalSensitivity.PUBLIC), "saveAs" to literal(saveAs)); children = emptyMap() }
        is Action.RandomNumber -> { typeId = "autoflow.action.random-number"; params = mapOf("min" to CanonicalValueEntry(CanonicalValue.IntegerValue(min), CanonicalSensitivity.PUBLIC), "max" to CanonicalValueEntry(CanonicalValue.IntegerValue(max), CanonicalSensitivity.PUBLIC), "saveAs" to literal(saveAs)); children = emptyMap() }
        is Action.FormatDateTime -> { typeId = "autoflow.action.format-date-time"; params = mapOf("format" to template(format), "offsetSeconds" to CanonicalValueEntry(CanonicalValue.IntegerValue(offsetSeconds), CanonicalSensitivity.PUBLIC), "saveAs" to literal(saveAs)); children = emptyMap() }
        is Action.DeviceInfoRead -> { typeId = "autoflow.action.device-info-read"; params = mapOf("saveModelAs" to literal(saveModelAs), "saveAndroidVersionAs" to literal(saveAndroidVersionAs), "saveNetworkTypeAs" to literal(saveNetworkTypeAs), "saveVolumeAs" to literal(saveVolumeAs)); children = emptyMap() }
        is Action.FileDelete -> { typeId = "autoflow.action.file-delete"; params = mapOf("fileName" to literal(fileName)); children = emptyMap() }
        is Action.ScreenRotation -> { typeId = "autoflow.action.screen-rotation"; params = mapOf("enabled" to CanonicalValueEntry(CanonicalValue.BooleanValue(enabled), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.ToggleWifi -> { typeId = "autoflow.action.toggle-wifi"; params = mapOf("enabled" to CanonicalValueEntry(CanonicalValue.BooleanValue(enabled), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.ToggleBluetooth -> { typeId = "autoflow.action.toggle-bluetooth"; params = mapOf("enabled" to CanonicalValueEntry(CanonicalValue.BooleanValue(enabled), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.ToggleMobileData -> { typeId = "autoflow.action.toggle-mobile-data"; params = mapOf("enabled" to CanonicalValueEntry(CanonicalValue.BooleanValue(enabled), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.ToggleAirplaneMode -> { typeId = "autoflow.action.toggle-airplane-mode"; params = mapOf("enabled" to CanonicalValueEntry(CanonicalValue.BooleanValue(enabled), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.ToggleLocation -> { typeId = "autoflow.action.toggle-location"; params = mapOf("enabled" to CanonicalValueEntry(CanonicalValue.BooleanValue(enabled), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.ToggleDarkMode -> { typeId = "autoflow.action.toggle-dark-mode"; params = mapOf("mode" to literal(mode.name, CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.TogglePowerSaver -> { typeId = "autoflow.action.toggle-power-saver"; params = mapOf("enabled" to CanonicalValueEntry(CanonicalValue.BooleanValue(enabled), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.ToggleNfc -> { typeId = "autoflow.action.toggle-nfc"; params = mapOf("enabled" to CanonicalValueEntry(CanonicalValue.BooleanValue(enabled), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.GlobalKeyEvent -> { typeId = "autoflow.action.global-key-event"; params = mapOf("key" to literal(key.name, CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.AppEnableState -> { typeId = "autoflow.action.app-enable-state"; params = mapOf("app" to CanonicalValueEntry(CanonicalValue.AppValue(packageName), CanonicalSensitivity.PUBLIC), "enabled" to CanonicalValueEntry(CanonicalValue.BooleanValue(enabled), CanonicalSensitivity.PUBLIC)); children = emptyMap() }
        is Action.SystemSettingWrite -> { typeId = "autoflow.action.system-setting-write"; params = mapOf("namespace" to literal(namespace.name, CanonicalSensitivity.PUBLIC), "key" to literal(key, CanonicalSensitivity.PUBLIC), "value" to template(value)); children = emptyMap() }
    }
    val outputs = when {
        this is Action.HttpRequest && saveAs.isNotEmpty() -> listOf(CanonicalOutputBinding("response", CanonicalValue.ReferenceValue("taskData", saveAs), CanonicalSensitivity.SENSITIVE))
        this is Action.MathEval -> listOf(CanonicalOutputBinding("result", CanonicalValue.ReferenceValue("taskData", saveAs), CanonicalSensitivity.SENSITIVE))
        this is Action.PerformTask && returnTo.isNotEmpty() -> listOf(CanonicalOutputBinding("returnValue", CanonicalValue.ReferenceValue("taskData", returnTo), CanonicalSensitivity.SENSITIVE))
        this is Action.JsonExtract -> listOf(CanonicalOutputBinding("extracted", CanonicalValue.ReferenceValue("taskData", saveAs), CanonicalSensitivity.SENSITIVE))
        this is Action.TextTransform -> listOf(CanonicalOutputBinding("result", CanonicalValue.ReferenceValue("taskData", saveAs), CanonicalSensitivity.SENSITIVE))
        this is Action.BatteryRead -> buildList {
            if (saveLevelAs.isNotEmpty()) add(CanonicalOutputBinding("level", CanonicalValue.ReferenceValue("taskData", saveLevelAs), CanonicalSensitivity.SENSITIVE))
            if (saveChargingAs.isNotEmpty()) add(CanonicalOutputBinding("charging", CanonicalValue.ReferenceValue("taskData", saveChargingAs), CanonicalSensitivity.SENSITIVE))
        }
        this is Action.WifiRead -> listOf(CanonicalOutputBinding("connected", CanonicalValue.ReferenceValue("taskData", saveConnectedAs), CanonicalSensitivity.SENSITIVE))
        this is Action.ArrayOp && saveAs.isNotEmpty() -> listOf(CanonicalOutputBinding("result", CanonicalValue.ReferenceValue("taskData", saveAs), CanonicalSensitivity.SENSITIVE))
        this is Action.RegexExtract -> listOf(CanonicalOutputBinding("match", CanonicalValue.ReferenceValue("taskData", saveAs), CanonicalSensitivity.SENSITIVE))
        this is Action.ClipboardRead -> listOf(CanonicalOutputBinding("clipboard", CanonicalValue.ReferenceValue("taskData", saveAs), CanonicalSensitivity.SENSITIVE))
        this is Action.FileRead -> listOf(CanonicalOutputBinding("content", CanonicalValue.ReferenceValue("taskData", saveAs), CanonicalSensitivity.SENSITIVE))
        this is Action.WaitRandom && saveAs.isNotEmpty() -> listOf(CanonicalOutputBinding("seconds", CanonicalValue.ReferenceValue("taskData", saveAs), CanonicalSensitivity.SENSITIVE))
        this is Action.RandomNumber -> listOf(CanonicalOutputBinding("value", CanonicalValue.ReferenceValue("taskData", saveAs), CanonicalSensitivity.SENSITIVE))
        this is Action.FormatDateTime -> listOf(CanonicalOutputBinding("formatted", CanonicalValue.ReferenceValue("taskData", saveAs), CanonicalSensitivity.SENSITIVE))
        this is Action.DeviceInfoRead -> buildList {
            if (saveModelAs.isNotEmpty()) add(CanonicalOutputBinding("model", CanonicalValue.ReferenceValue("taskData", saveModelAs), CanonicalSensitivity.SENSITIVE))
            if (saveAndroidVersionAs.isNotEmpty()) add(CanonicalOutputBinding("androidVersion", CanonicalValue.ReferenceValue("taskData", saveAndroidVersionAs), CanonicalSensitivity.SENSITIVE))
            if (saveNetworkTypeAs.isNotEmpty()) add(CanonicalOutputBinding("networkType", CanonicalValue.ReferenceValue("taskData", saveNetworkTypeAs), CanonicalSensitivity.SENSITIVE))
            if (saveVolumeAs.isNotEmpty()) add(CanonicalOutputBinding("volume", CanonicalValue.ReferenceValue("taskData", saveVolumeAs), CanonicalSensitivity.SENSITIVE))
        }
        else -> emptyList()
    }
    return CanonicalActionNode("$taskId:$path", typeId, 1, params, CanonicalCommonFields(condition = guard, label = stepLabel, continueAfterError = continueAfterError), outputs, children)
}

fun Workspace.toCanonicalV3(requestedActivation: Map<String, Boolean> = automations.associate { it.id to it.enabled }, importHolds: Set<String> = emptySet()): WorkspaceV3 {
    validate()
    require(requestedActivation.keys.all { id -> automations.any { it.id == id } } && importHolds.all { id -> automations.any { it.id == id } })
    val tasks = automations.mapIndexed { index, automation ->
        val policy = when (automation.collisionPolicy) {
            CollisionPolicy.IGNORE_NEW -> CanonicalPolicy.IGNORE
            CollisionPolicy.ABORT_EXISTING -> CanonicalPolicy.ABORT_EXISTING
        }
        CanonicalTask(
            id = "task-${automation.id}", sourceId = automation.id, name = automation.name, description = automation.description,
            updatedAt = automation.updatedAt, displayOrder = index,
            activation = CanonicalActivation(
                kind = when (automation.trigger) { Trigger.Manual -> CanonicalTaskKind.MANUAL; is Trigger.Once -> CanonicalTaskKind.ONCE; is Trigger.Daily -> CanonicalTaskKind.DAILY; is Trigger.Interval -> CanonicalTaskKind.INTERVAL; is Trigger.DeviceEvent -> CanonicalTaskKind.EVENT },
                scheduledEnabled = requestedActivation[automation.id] ?: automation.enabled, precisionRequested = automation.exact, importHold = automation.id in importHolds,
            ),
            admissionFilters = CanonicalAdmissionFilters(
                chargingRequired = automation.conditions.charging,
                minimumBatteryPercent = automation.conditions.minimumBattery,
                wifiRequired = automation.conditions.wifi,
                chargingForbidden = automation.conditions.notCharging,
                wifiForbidden = automation.conditions.notWifi,
                maximumBatteryPercent = automation.conditions.maximumBattery,
                screenState = automation.conditions.screenState.name,
                timeWindowStart = automation.conditions.timeWindowStart,
                timeWindowEnd = automation.conditions.timeWindowEnd,
            ),
            nodes = automation.actions.mapIndexed { actionIndex, action -> action.toCanonicalNode("task-${automation.id}", "a$actionIndex") },
            priority = automation.priority,
            collisionPolicy = policy, cancellationPolicy = CanonicalPolicy.RESEARCH_UNRESOLVED,
            cooldownMillis = automation.cooldownSeconds * 1000L,
        )
    }
    val profiles = automations.mapNotNull { automation ->
        val context = automation.trigger.toCanonicalContext(automation.id) ?: return@mapNotNull null
        val policy = when (automation.collisionPolicy) {
            CollisionPolicy.IGNORE_NEW -> CanonicalPolicy.IGNORE
            CollisionPolicy.ABORT_EXISTING -> CanonicalPolicy.ABORT_EXISTING
        }
        CanonicalProfile(
            id = "profile-${automation.id}", name = automation.name, description = automation.description,
            enabled = requestedActivation[automation.id] ?: automation.enabled, updatedAt = automation.updatedAt,
            contexts = listOf(context), enterTaskId = "task-${automation.id}",
            priority = automation.priority,
            collisionPolicy = policy, restorePolicy = CanonicalPolicy.RESEARCH_UNRESOLVED,
            cooldownMillis = automation.cooldownSeconds * 1000L,
        )
    }
    val globalData = globalVariables.entries.sortedBy { it.key }.map { (key, value) ->
        CanonicalData(
            id = "global-$key",
            name = key,
            scope = CanonicalDataScope.GLOBAL,
            lifetime = CanonicalDataLifetime.GLOBAL_PERSISTENT,
            serialization = CanonicalSerialization.UTF8,
            value = CanonicalValue.StringValue(value),
            sensitivity = CanonicalSensitivity.SECRET,
            ownerId = null,
        )
    }
    return WorkspaceV3(specs = canonicalActionSpecs(), profiles = profiles, tasks = tasks, data = globalData, runs = runs.map { it.toCanonicalRun(automations) }, settings = CanonicalSettings(paused, keepScreenOn)).also { it.validateCanonicalV3() }
}

private fun Trigger.toCanonicalContext(sourceId: String): CanonicalContext? = when (this) {
    Trigger.Manual -> null
    is Trigger.Once -> CanonicalContext("context-$sourceId", CanonicalContextFamily.TIME, "autoflow.context.time", 1, CanonicalTriggerMode.EDGE, schedule = CanonicalSchedule.Once(atEpochMillis))
    is Trigger.Daily -> CanonicalContext("context-$sourceId", CanonicalContextFamily.TIME, "autoflow.context.time", 1, CanonicalTriggerMode.EDGE, schedule = CanonicalSchedule.Daily(hour, minute, days, second = second))
    is Trigger.Interval -> CanonicalContext("context-$sourceId", CanonicalContextFamily.TIME, "autoflow.context.time", 1, CanonicalTriggerMode.EDGE, schedule = CanonicalSchedule.Interval(minutes, anchorEpochMillis))
    is Trigger.DeviceEvent -> CanonicalContext("context-$sourceId", CanonicalContextFamily.EVENT, "autoflow.context.event", 1, CanonicalTriggerMode.EDGE, params = mapOf("event" to CanonicalValueEntry(CanonicalValue.StringValue(event.name), CanonicalSensitivity.PUBLIC)))
}

private fun RunRecord.toCanonicalRun(automations: List<Automation>) = CanonicalRunEvidence(
    id, automations.firstOrNull { it.id == automationId }?.let { "task-${it.id}" }, automationId, automationName,
    startedAt, finishedAt, when (status) { RunStatus.RUNNING -> CanonicalRunStatus.STARTED; RunStatus.SUCCEEDED -> CanonicalRunStatus.SUCCEEDED; RunStatus.FAILED -> CanonicalRunStatus.FAILED; RunStatus.SKIPPED -> CanonicalRunStatus.SKIPPED; RunStatus.CANCELLED -> CanonicalRunStatus.CANCELLED; RunStatus.INTERRUPTED -> CanonicalRunStatus.INTERRUPTED },
    status, source, message, steps.map { CanonicalStepEvidence(it.path, it.label, it.success, it.message, it.skipped, when { it.success -> "succeeded"; it.skipped -> "skipped"; else -> "failed" }) },
)

private fun CanonicalValueEntry.toStringValue(allowTemplate: Boolean): String = when (val value = value) {
    is CanonicalValue.StringValue -> value.value
    is CanonicalValue.TemplateValue -> { require(allowTemplate && value.dialect == "autoflowTemplateV2"); value.text }
    else -> error("Canonical field type mismatch")
}

private fun CanonicalActionNode.toAction(): Action {
    require(unsupportedReason == null)
    val spec = canonicalActionSpecs().single { it.id == typeId }
    validateCanonicalParameters(spec, params)
    require(commonFields.nativeCondition == null) { "Action common fields cannot be represented in Workspace v2" }
    val guard = commonFields.condition
    val label = commonFields.label
    val continueOnError = commonFields.continueAfterError
    fun string(key: String, templateAllowed: Boolean) = params.getValue(key).toStringValue(templateAllowed)
    fun integer(key: String) = (params.getValue(key).value as CanonicalValue.IntegerValue).value
    fun bool(key: String) = (params.getValue(key).value as CanonicalValue.BooleanValue).value
    val expectedOutputs = when {
        typeId == "autoflow.action.http-request" && string("saveAs", false).isNotEmpty() -> listOf(CanonicalOutputBinding("response", CanonicalValue.ReferenceValue("taskData", string("saveAs", false)), CanonicalSensitivity.SENSITIVE))
        typeId == "autoflow.action.math-eval" -> listOf(CanonicalOutputBinding("result", CanonicalValue.ReferenceValue("taskData", string("saveAs", false)), CanonicalSensitivity.SENSITIVE))
        typeId == "autoflow.action.perform-task" && string("returnTo", false).isNotEmpty() -> listOf(CanonicalOutputBinding("returnValue", CanonicalValue.ReferenceValue("taskData", string("returnTo", false)), CanonicalSensitivity.SENSITIVE))
        typeId == "autoflow.action.json-extract" -> listOf(CanonicalOutputBinding("extracted", CanonicalValue.ReferenceValue("taskData", string("saveAs", false)), CanonicalSensitivity.SENSITIVE))
        typeId == "autoflow.action.text-transform" -> listOf(CanonicalOutputBinding("result", CanonicalValue.ReferenceValue("taskData", string("saveAs", false)), CanonicalSensitivity.SENSITIVE))
        typeId == "autoflow.action.battery-read" -> buildList {
            val level = string("saveLevelAs", false)
            val charging = string("saveChargingAs", false)
            if (level.isNotEmpty()) add(CanonicalOutputBinding("level", CanonicalValue.ReferenceValue("taskData", level), CanonicalSensitivity.SENSITIVE))
            if (charging.isNotEmpty()) add(CanonicalOutputBinding("charging", CanonicalValue.ReferenceValue("taskData", charging), CanonicalSensitivity.SENSITIVE))
        }
        typeId == "autoflow.action.wifi-read" -> listOf(CanonicalOutputBinding("connected", CanonicalValue.ReferenceValue("taskData", string("saveConnectedAs", false)), CanonicalSensitivity.SENSITIVE))
        typeId == "autoflow.action.array-op" && string("saveAs", false).isNotEmpty() -> listOf(CanonicalOutputBinding("result", CanonicalValue.ReferenceValue("taskData", string("saveAs", false)), CanonicalSensitivity.SENSITIVE))
        typeId == "autoflow.action.regex-extract" -> listOf(CanonicalOutputBinding("match", CanonicalValue.ReferenceValue("taskData", string("saveAs", false)), CanonicalSensitivity.SENSITIVE))
        typeId == "autoflow.action.clipboard-read" -> listOf(CanonicalOutputBinding("clipboard", CanonicalValue.ReferenceValue("taskData", string("saveAs", false)), CanonicalSensitivity.SENSITIVE))
        typeId == "autoflow.action.file-read" -> listOf(CanonicalOutputBinding("content", CanonicalValue.ReferenceValue("taskData", string("saveAs", false)), CanonicalSensitivity.SENSITIVE))
        typeId == "autoflow.action.wait-random" && string("saveAs", false).isNotEmpty() -> listOf(CanonicalOutputBinding("seconds", CanonicalValue.ReferenceValue("taskData", string("saveAs", false)), CanonicalSensitivity.SENSITIVE))
        typeId == "autoflow.action.random-number" -> listOf(CanonicalOutputBinding("value", CanonicalValue.ReferenceValue("taskData", string("saveAs", false)), CanonicalSensitivity.SENSITIVE))
        typeId == "autoflow.action.format-date-time" -> listOf(CanonicalOutputBinding("formatted", CanonicalValue.ReferenceValue("taskData", string("saveAs", false)), CanonicalSensitivity.SENSITIVE))
        typeId == "autoflow.action.device-info-read" -> buildList {
            val m = string("saveModelAs", false)
            val a = string("saveAndroidVersionAs", false)
            val n = string("saveNetworkTypeAs", false)
            val v = string("saveVolumeAs", false)
            if (m.isNotEmpty()) add(CanonicalOutputBinding("model", CanonicalValue.ReferenceValue("taskData", m), CanonicalSensitivity.SENSITIVE))
            if (a.isNotEmpty()) add(CanonicalOutputBinding("androidVersion", CanonicalValue.ReferenceValue("taskData", a), CanonicalSensitivity.SENSITIVE))
            if (n.isNotEmpty()) add(CanonicalOutputBinding("networkType", CanonicalValue.ReferenceValue("taskData", n), CanonicalSensitivity.SENSITIVE))
            if (v.isNotEmpty()) add(CanonicalOutputBinding("volume", CanonicalValue.ReferenceValue("taskData", v), CanonicalSensitivity.SENSITIVE))
        }
        else -> emptyList()
    }
    require(outputBindings == expectedOutputs) { "Canonical output bindings do not match their action parameters" }
    return when (typeId) {
        "autoflow.action.notify" -> Action.Notify(string("title", true), string("body", true), guard, label, continueOnError)
        "autoflow.action.wait" -> Action.Wait(integer("seconds"), guard, label, continueOnError)
        "autoflow.action.vibrate" -> Action.Vibrate(integer("milliseconds"), guard, label, continueOnError)
        "autoflow.action.http-request" -> Action.HttpRequest(string("url", true), HttpMethod.valueOf(string("method", false)), string("body", true), string("saveAs", false), guard, label, continueOnError)
        "autoflow.action.set-variable" -> Action.SetVariable(string("name", false), string("value", true), guard, label, continueOnError)
        "autoflow.action.branch" -> Action.Branch(string("variable", false), string("equals", true), children.getValue("ifTrue").map { it.toAction() }, children.getValue("ifFalse").map { it.toAction() }, guard, label, continueOnError, BranchOperator.valueOf(string("operator", false)))
        "autoflow.action.loop" -> Action.Loop(LoopMode.valueOf(string("mode", false)), integer("count").toInt(), string("items", false), string("variable", false), children.getValue("body").map { it.toAction() }, guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.wait-until" -> Action.WaitUntil(DeviceCondition.valueOf(string("condition", false)), integer("minimumBattery").toInt(), integer("intervalSeconds"), integer("timeoutSeconds"), TimeoutBehavior.valueOf(string("onTimeout", false)), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.stop" -> Action.Stop(StopScope.valueOf(string("scope", false)), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.ringer-mode" -> Action.RingerMode(RingerMode.valueOf(string("mode", false)), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.media-volume" -> Action.MediaVolume(integer("percent").toInt(), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.screen-brightness" -> Action.ScreenBrightness(integer("percent").toInt(), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.toast" -> Action.Toast(string("message", true), bool("longDuration"), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.clipboard-copy" -> Action.ClipboardCopy(string("text", true), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.launch-app" -> Action.LaunchApp(
            packageName = (params.getValue("app").value as CanonicalValue.AppValue).packageName,
            guard = guard,
            stepLabel = label,
            continueAfterError = continueOnError,
            launchMode = params["launchMode"]?.toStringValue(false)?.let(AppLaunchMode::valueOf) ?: AppLaunchMode.NORMAL,
        )
        "autoflow.action.open-url" -> Action.OpenUrl(string("url", true), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.torch" -> Action.Torch(TorchMode.valueOf(string("mode", false)), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.media-control" -> Action.MediaControl(MediaCommand.valueOf(string("command", false)), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.math-eval" -> Action.MathEval(string("expression", true), string("saveAs", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.variable-clear" -> Action.VariableClear(string("name", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.goto" -> Action.Goto(string("targetLabel", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.set-global-variable" -> Action.SetGlobalVariable(string("name", false), string("value", true), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.clear-global-variable" -> Action.ClearGlobalVariable(string("name", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.perform-task" -> Action.PerformTask(string("targetAutomationId", false), string("param1", true), string("param2", true), string("returnTo", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.return" -> Action.Return(string("value", true), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.json-extract" -> Action.JsonExtract(string("source", true), string("path", true), string("saveAs", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.text-transform" -> Action.TextTransform(string("source", true), TextOperation.valueOf(string("operation", false)), string("argument", true), string("replacement", true), string("saveAs", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.stream-volume" -> Action.StreamVolume(AudioStream.valueOf(string("stream", false)), integer("percent").toInt(), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.auto-brightness" -> Action.AutoBrightness(bool("enabled"), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.screen-timeout" -> Action.ScreenTimeout(integer("seconds").toInt(), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.share-text" -> Action.ShareText(string("text", true), string("subject", true), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.battery-read" -> Action.BatteryRead(string("saveLevelAs", false), string("saveChargingAs", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.wifi-read" -> Action.WifiRead(string("saveConnectedAs", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.array-op" -> Action.ArrayOp(string("arrayVar", false), ArrayOperation.valueOf(string("operation", false)), string("value", true), string("index", true), string("delimiter", true), string("saveAs", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.regex-extract" -> Action.RegexExtract(string("source", true), string("pattern", true), integer("groupIndex").toInt(), string("saveAs", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.beep" -> Action.Beep(BeepTone.valueOf(string("tone", false)), integer("durationMillis").toInt(), integer("volumePercent").toInt(), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.say" -> Action.Say(string("text", true), integer("speechRate").toInt(), integer("pitch").toInt(), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.clipboard-read" -> Action.ClipboardRead(string("saveAs", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.file-write" -> Action.FileWrite(string("fileName", false), string("content", true), bool("append"), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.file-read" -> Action.FileRead(string("fileName", false), string("saveAs", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.dnd-mode" -> Action.DndMode(DndFilter.valueOf(string("filter", false)), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.close-app" -> Action.CloseApp((params.getValue("app").value as CanonicalValue.AppValue).packageName, CloseAppMethod.valueOf(string("method", false)), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.go-home" -> Action.GoHome(guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.open-system-settings" -> Action.OpenSystemSettings(SystemSettingsTarget.valueOf(string("target", false)), string("packageName", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.cancel-notifications" -> Action.CancelNotifications(guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.set-alarm" -> Action.SetAlarm(integer("hour").toInt(), integer("minute").toInt(), string("message", true), bool("skipUi"), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.set-timer" -> Action.SetTimer(integer("seconds").toInt(), string("message", true), bool("skipUi"), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.dial-number" -> Action.DialNumber(string("phoneNumber", true), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.open-deep-link" -> Action.OpenDeepLink(string("uri", true), string("packageName", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.wait-random" -> Action.WaitRandom(integer("minSeconds"), integer("maxSeconds"), string("saveAs", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.random-number" -> Action.RandomNumber(integer("min"), integer("max"), string("saveAs", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.format-date-time" -> Action.FormatDateTime(string("format", true), integer("offsetSeconds"), string("saveAs", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.device-info-read" -> Action.DeviceInfoRead(string("saveModelAs", false), string("saveAndroidVersionAs", false), string("saveNetworkTypeAs", false), string("saveVolumeAs", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.file-delete" -> Action.FileDelete(string("fileName", false), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.screen-rotation" -> Action.ScreenRotation(bool("enabled"), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.toggle-wifi" -> Action.ToggleWifi(bool("enabled"), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.toggle-bluetooth" -> Action.ToggleBluetooth(bool("enabled"), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.toggle-mobile-data" -> Action.ToggleMobileData(bool("enabled"), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.toggle-airplane-mode" -> Action.ToggleAirplaneMode(bool("enabled"), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.toggle-location" -> Action.ToggleLocation(bool("enabled"), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.toggle-dark-mode" -> Action.ToggleDarkMode(DarkModeSetting.valueOf(string("mode", false)), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.toggle-power-saver" -> Action.TogglePowerSaver(bool("enabled"), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.toggle-nfc" -> Action.ToggleNfc(bool("enabled"), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.global-key-event" -> Action.GlobalKeyEvent(GlobalKeyAction.valueOf(string("key", false)), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.app-enable-state" -> Action.AppEnableState((params.getValue("app").value as CanonicalValue.AppValue).packageName, bool("enabled"), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        "autoflow.action.system-setting-write" -> Action.SystemSettingWrite(SettingNamespace.valueOf(string("namespace", false)), string("key", false), string("value", true), guard = guard, stepLabel = label, continueAfterError = continueOnError)
        else -> error("Unsupported canonical action type")
    }
}

fun WorkspaceV3.toWorkspaceV2(honorImportHolds: Boolean = false): Workspace {
    validateCanonicalV3()
    require(bundleSchemas.isEmpty() && projects.isEmpty() && scenes.isEmpty() && extensions.isEmpty()) { "Workspace v3 contains data that cannot be represented in Workspace v2" }
    val globalVariables = linkedMapOf<String, String>()
    data.forEach { datum ->
        val str = datum.value as? CanonicalValue.StringValue
        require(
            str != null &&
                datum.id == "global-${datum.name}" &&
                datum.scope == CanonicalDataScope.GLOBAL &&
                datum.lifetime == CanonicalDataLifetime.GLOBAL_PERSISTENT &&
                datum.serialization == CanonicalSerialization.UTF8 &&
                datum.sensitivity == CanonicalSensitivity.SECRET &&
                datum.ownerId == null &&
                validVariableName(datum.name),
        ) { "Workspace v3 contains data that cannot be represented in Workspace v2" }
        globalVariables[datum.name] = str.value
    }
    // Older saved graphs predate newly added, unused action specifications.
    require(canonicalActionSpecs().containsAll(specs)) { "Workspace v3 contains specifications that cannot be represented in Workspace v2" }
    require(tasks.all {
        it.label == null &&
            it.priority in 0..10 &&
            it.collisionPolicy in setOf(CanonicalPolicy.IGNORE, CanonicalPolicy.ABORT_EXISTING) &&
            it.cooldownMillis in 0..86_400_000L &&
            it.cooldownMillis % 1000L == 0L &&
            !it.keepRunning &&
            it.cancellationPolicy == CanonicalPolicy.RESEARCH_UNRESOLVED &&
            it.inputs.isEmpty() &&
            it.result == null
    }) { "Workspace v3 task contains unsupported scheduling or result fields" }
    val profilesByTask = profiles.associateBy { it.enterTaskId }
    require(profiles.all {
        it.contexts.size == 1 &&
            it.exitTaskId == null &&
            it.priority in 0..10 &&
            it.cooldownMillis in 0..86_400_000L &&
            it.cooldownMillis % 1000L == 0L &&
            it.diagnostics.isEmpty() &&
            it.collisionPolicy in setOf(CanonicalPolicy.IGNORE, CanonicalPolicy.ABORT_EXISTING) &&
            it.restorePolicy == CanonicalPolicy.RESEARCH_UNRESOLVED
    }) { "Workspace v3 profile contains unsupported fields" }
    val automations = tasks.sortedBy { it.displayOrder }.map { task ->
        val profile = profilesByTask[task.id]
        require(task.activation.policyId == "autoflowSchedulerV2" && task.activation.kind != CanonicalTaskKind.UNSUPPORTED)
        val trigger = when (task.activation.kind) {
            CanonicalTaskKind.MANUAL -> { require(profile == null); Trigger.Manual }
            CanonicalTaskKind.ONCE, CanonicalTaskKind.DAILY, CanonicalTaskKind.INTERVAL -> {
                val context = requireNotNull(profile?.contexts?.singleOrNull())
                require(context.specId == "autoflow.context.time" && context.family == CanonicalContextFamily.TIME && context.triggerMode == CanonicalTriggerMode.EDGE && !context.inverted && context.params.isEmpty())
                when (val schedule = requireNotNull(context.schedule)) {
                    is CanonicalSchedule.Once -> Trigger.Once(schedule.atEpochMillis)
                    is CanonicalSchedule.Daily -> { require(schedule.zonePolicy == "systemDefault"); Trigger.Daily(schedule.hour, schedule.minute, schedule.days, schedule.second) }
                    is CanonicalSchedule.Interval -> Trigger.Interval(schedule.minutes, schedule.anchorEpochMillis)
                }
            }
            CanonicalTaskKind.EVENT -> {
                val context = requireNotNull(profile?.contexts?.singleOrNull())
                require(context.specId == "autoflow.context.event" && context.family == CanonicalContextFamily.EVENT && context.triggerMode == CanonicalTriggerMode.EDGE && !context.inverted && context.schedule == null)
                validateCanonicalParameters(canonicalActionSpecs().single { it.id == "autoflow.context.event" }.copy(kind = CanonicalSpecKind.CONTEXT), context.params)
                val event = context.params.getValue("event").toStringValue(false)
                Trigger.DeviceEvent(EventKind.valueOf(event))
            }
            CanonicalTaskKind.UNSUPPORTED -> error("Unsupported activation")
        }
        require(profile == null || (profile.enabled == task.activation.scheduledEnabled && profile.priority == task.priority && profile.collisionPolicy == task.collisionPolicy && profile.cooldownMillis == task.cooldownMillis))
        val filters = task.admissionFilters
        Automation(
            id = task.sourceId, name = task.name, description = task.description,
            enabled = task.activation.scheduledEnabled && !(honorImportHolds && task.activation.importHold),
            trigger = trigger,
            conditions = Conditions(
                charging = filters.chargingRequired,
                wifi = filters.wifiRequired,
                minimumBattery = filters.minimumBatteryPercent,
                notCharging = filters.chargingForbidden,
                notWifi = filters.wifiForbidden,
                maximumBattery = filters.maximumBatteryPercent,
                screenState = ScreenCondition.valueOf(filters.screenState),
                timeWindowStart = filters.timeWindowStart,
                timeWindowEnd = filters.timeWindowEnd,
            ),
            actions = task.nodes.map { it.toAction() }, exact = task.activation.precisionRequested, updatedAt = task.updatedAt,
            collisionPolicy = when (task.collisionPolicy) {
                CanonicalPolicy.ABORT_EXISTING -> CollisionPolicy.ABORT_EXISTING
                else -> CollisionPolicy.IGNORE_NEW
            },
            cooldownSeconds = (task.cooldownMillis / 1000L).toInt(),
            priority = task.priority,
        )
    }
    require(runs.all { it.legacyStatus != null }) { "Workspace v3 run evidence cannot be represented in Workspace v2" }
    val oldRuns = runs.map { run ->
        require(run.status == requireNotNull(run.legacyStatus).toCanonicalStatus())
        require(run.steps.all { it.outcome == when { it.success -> "succeeded"; it.skipped -> "skipped"; else -> "failed" } })
        RunRecord(run.id, run.sourceTaskId, run.taskNameSnapshot, run.startedAt, run.finishedAt, requireNotNull(run.legacyStatus), run.source, run.message, run.steps.map { StepLog(it.path, it.label, it.success, it.message, it.skipped) })
    }
    val projected = Workspace(automations = automations, runs = oldRuns, paused = settings.paused, keepScreenOn = settings.keepScreenOn, globalVariables = globalVariables).also { it.validate() }
    val rebuilt = projected.toCanonicalV3(tasks.associate { it.sourceId to it.activation.scheduledEnabled }, tasks.filter { it.activation.importHold }.mapTo(mutableSetOf()) { it.sourceId })
    require(this == rebuilt.copy(specs = specs)) { "Workspace v3 contains fields that cannot be represented losslessly in Workspace v2" }
    return projected
}

internal fun RunStatus.toCanonicalStatus() = when (this) { RunStatus.RUNNING -> CanonicalRunStatus.STARTED; RunStatus.SUCCEEDED -> CanonicalRunStatus.SUCCEEDED; RunStatus.FAILED -> CanonicalRunStatus.FAILED; RunStatus.SKIPPED -> CanonicalRunStatus.SKIPPED; RunStatus.CANCELLED -> CanonicalRunStatus.CANCELLED; RunStatus.INTERRUPTED -> CanonicalRunStatus.INTERRUPTED }


fun decodeCanonicalWorkspaceV3Graph(source: String): WorkspaceV3 {
    requireCanonicalJsonStructure(source)
    val graph = try { graphJson.decodeFromString<WorkspaceV3>(source) } catch (_: Exception) { throw IllegalArgumentException("Canonical v3 graph is invalid or unsupported") }
    requireCanonicalJsonShape(graphJson.parseToJsonElement(source), graphJson.parseToJsonElement(graphJson.encodeToString(graph)))
    graph.validateCanonicalV3()
    return graph
}

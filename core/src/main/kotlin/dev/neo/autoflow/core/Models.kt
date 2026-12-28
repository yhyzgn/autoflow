@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package dev.neo.autoflow.core

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Required
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

internal const val CURRENT_WORKSPACE_SCHEMA_VERSION = 2
@Serializable
data class Automation(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "新的自动化",
    val description: String = "",
    val enabled: Boolean = false,
    val trigger: Trigger = Trigger.Daily(),
    val conditions: Conditions = Conditions(),
    val actions: List<Action> = listOf(Action.Notify()),
    val exact: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val collisionPolicy: CollisionPolicy = CollisionPolicy.IGNORE_NEW,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val cooldownSeconds: Int = 0,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val priority: Int = 0,
)

@Serializable
sealed interface Trigger {
    @Serializable data object Manual : Trigger
    @Serializable data class Once(val atEpochMillis: Long) : Trigger
    @Serializable data class Daily(
        val hour: Int = 9,
        val minute: Int = 0,
        val days: Set<Int> = (1..7).toSet(),
        @EncodeDefault(EncodeDefault.Mode.NEVER) val second: Int = 0,
    ) : Trigger
    @Serializable data class Interval(
        val minutes: Long = 60,
        val anchorEpochMillis: Long = System.currentTimeMillis(),
    ) : Trigger
    @Serializable data class DeviceEvent(val event: EventKind) : Trigger
}

@Serializable
enum class EventKind {
    CHARGING_CONNECTED, CHARGING_DISCONNECTED, BOOT_COMPLETED,
    SCREEN_OFF, SCREEN_ON, WIFI_CONNECTED, WIFI_DISCONNECTED, BATTERY_LOW,
    BATTERY_OKAY, HEADSET_PLUGGED, HEADSET_UNPLUGGED,
    AIRPLANE_MODE_ON, AIRPLANE_MODE_OFF, USER_PRESENT,
}

@Serializable
data class Conditions(
    val charging: Boolean = false,
    val wifi: Boolean = false,
    val minimumBattery: Int = 0,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val notCharging: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val notWifi: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val maximumBattery: Int = 100,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val screenState: ScreenCondition = ScreenCondition.ANY,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val timeWindowStart: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val timeWindowEnd: String? = null,
)

@Serializable(with = ActionGuardSerializer::class)
data class ActionGuard(
    val version: Int = 2,
    val predicates: List<ActionGuardPredicate>,
    val connectors: List<ActionGuardConnector>,
)

@Serializable
data class ActionGuardPredicate(
    val operator: ActionGuardOperator,
    val left: String,
    val right: String,
)

@Serializable
enum class ActionGuardConnector {
    @SerialName("And") AND,
    @SerialName("Or") OR,
    @SerialName("Xor") XOR,
    @SerialName("And2") AND_HIGH,
    @SerialName("Or2") OR_HIGH,
    @SerialName("Xor2") XOR_HIGH,
}

@Serializable
enum class ActionGuardOperator {
    @SerialName("eq") EQUALS,
    @SerialName("neq") NOT_EQUALS,
    @SerialName("matches") MATCHES,
    @SerialName("not_matches") NOT_MATCHES,
    @SerialName("math_less_than") MATH_LESS_THAN,
    @SerialName("math_greater_than") MATH_GREATER_THAN,
    @SerialName("math_equals") MATH_EQUALS,
    @SerialName("math_not_equals") MATH_NOT_EQUALS,
    @SerialName("even") EVEN,
    @SerialName("odd") ODD,
}

@Serializable
sealed interface Action {
    val guard: ActionGuard?
    val stepLabel: String?
    val continueAfterError: Boolean

    @Serializable data class Notify(
        val title: String = "来自简流",
        val body: String = "现在是 \${time}，让事情准时发生。",
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class Wait(
        val seconds: Long = 5,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class Vibrate(
        val milliseconds: Long = 300,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class HttpRequest(
        val url: String = "",
        val method: HttpMethod = HttpMethod.GET,
        val body: String = "",
        val saveAs: String = "response",
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class SetVariable(
        val name: String = "message",
        val value: String = "",
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class Branch(
        val variable: String = "message",
        val equals: String = "",
        val ifTrue: List<Action> = listOf(Notify()),
        val ifFalse: List<Action> = emptyList(),
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
        @EncodeDefault(EncodeDefault.Mode.NEVER) val operator: BranchOperator = BranchOperator.EQUALS,
    ) : Action
    @Serializable data class Loop(
        val mode: LoopMode = LoopMode.COUNT,
        val count: Int = 5,
        val items: String = "",
        val variable: String = "",
        val body: List<Action> = listOf(Notify()),
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class WaitUntil(
        val condition: DeviceCondition = DeviceCondition.CHARGING,
        val minimumBattery: Int = 50,
        val intervalSeconds: Long = 5,
        val timeoutSeconds: Long = 60,
        val onTimeout: TimeoutBehavior = TimeoutBehavior.END,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class Stop(
        val scope: StopScope = StopScope.FLOW,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class RingerMode(
        val mode: dev.neo.autoflow.core.RingerMode = dev.neo.autoflow.core.RingerMode.RINGING,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class MediaVolume(
        val percent: Int = 50,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class ScreenBrightness(
        val percent: Int = 50,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class Toast(
        val message: String = "已完成",
        val longDuration: Boolean = false,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class ClipboardCopy(
        val text: String = "",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class LaunchApp(
        val packageName: String = "",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
        @EncodeDefault(EncodeDefault.Mode.NEVER) val launchMode: AppLaunchMode = AppLaunchMode.NORMAL,
    ) : Action
    @Serializable data class OpenUrl(
        val url: String = "https://",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class Torch(
        val mode: TorchMode = TorchMode.TOGGLE,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class MediaControl(
        val command: MediaCommand = MediaCommand.PLAY_PAUSE,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class MathEval(
        val expression: String = "1 + 1",
        val saveAs: String = "result",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class VariableClear(
        val name: String = "message",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class Goto(
        val targetLabel: String = "",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class SetGlobalVariable(
        val name: String = "shared",
        val value: String = "",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class ClearGlobalVariable(
        val name: String = "shared",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class PerformTask(
        val targetAutomationId: String = "",
        val param1: String = "",
        val param2: String = "",
        val returnTo: String = "",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class Return(
        val value: String = "",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class JsonExtract(
        val source: String = "\${response}",
        val path: String = "",
        val saveAs: String = "extracted",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class TextTransform(
        val source: String = "",
        val operation: TextOperation = TextOperation.TRIM,
        val argument: String = "",
        val replacement: String = "",
        val saveAs: String = "result",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class StreamVolume(
        val stream: AudioStream = AudioStream.MEDIA,
        val percent: Int = 50,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class AutoBrightness(
        val enabled: Boolean = true,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class ScreenTimeout(
        val seconds: Int = 60,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class ShareText(
        val text: String = "",
        val subject: String = "",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class BatteryRead(
        val saveLevelAs: String = "battery_level",
        val saveChargingAs: String = "is_charging",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class WifiRead(
        val saveConnectedAs: String = "wifi_connected",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class ArrayOp(
        val arrayVar: String = "items",
        val operation: ArrayOperation = ArrayOperation.PUSH,
        val value: String = "",
        val index: String = "1",
        val delimiter: String = ",",
        val saveAs: String = "",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class RegexExtract(
        val source: String = "",
        val pattern: String = "",
        val groupIndex: Int = 0,
        val saveAs: String = "match",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class Beep(
        val tone: BeepTone = BeepTone.NOTIFICATION,
        val durationMillis: Int = 250,
        val volumePercent: Int = 70,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class Say(
        val text: String = "",
        val speechRate: Int = 100,
        val pitch: Int = 100,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class ClipboardRead(
        val saveAs: String = "clipboard",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class FileWrite(
        val fileName: String = "note.txt",
        val content: String = "",
        val append: Boolean = false,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class FileRead(
        val fileName: String = "note.txt",
        val saveAs: String = "file_content",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class DndMode(
        val filter: DndFilter = DndFilter.PRIORITY,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class CloseApp(
        val packageName: String = "",
        val method: CloseAppMethod = CloseAppMethod.AUTO,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class GoHome(
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class OpenSystemSettings(
        val target: SystemSettingsTarget = SystemSettingsTarget.WIFI,
        val packageName: String = "",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class CancelNotifications(
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class SetAlarm(
        val hour: Int = 8,
        val minute: Int = 0,
        val message: String = "",
        val skipUi: Boolean = false,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class SetTimer(
        val seconds: Int = 300,
        val message: String = "",
        val skipUi: Boolean = false,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class DialNumber(
        val phoneNumber: String = "",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class OpenDeepLink(
        val uri: String = "",
        val packageName: String = "",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class WaitRandom(
        val minSeconds: Long = 2,
        val maxSeconds: Long = 10,
        val saveAs: String = "",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class RandomNumber(
        val min: Long = 1,
        val max: Long = 100,
        val saveAs: String = "random_num",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class FormatDateTime(
        val format: String = "yyyy-MM-dd HH:mm:ss",
        val offsetSeconds: Long = 0,
        val saveAs: String = "formatted_time",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class DeviceInfoRead(
        val saveModelAs: String = "device_model",
        val saveAndroidVersionAs: String = "android_version",
        val saveNetworkTypeAs: String = "network_type",
        val saveVolumeAs: String = "media_volume",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class FileDelete(
        val fileName: String = "note.txt",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class ScreenRotation(
        val enabled: Boolean = true,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class ToggleWifi(
        val enabled: Boolean = true,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class ToggleBluetooth(
        val enabled: Boolean = true,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class ToggleMobileData(
        val enabled: Boolean = true,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class ToggleAirplaneMode(
        val enabled: Boolean = true,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class ToggleLocation(
        val enabled: Boolean = true,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class ToggleDarkMode(
        val mode: DarkModeSetting = DarkModeSetting.NIGHT,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class TogglePowerSaver(
        val enabled: Boolean = true,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class ToggleNfc(
        val enabled: Boolean = true,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class GlobalKeyEvent(
        val key: GlobalKeyAction = GlobalKeyAction.SLEEP,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class AppEnableState(
        val packageName: String = "",
        val enabled: Boolean = false,
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
    @Serializable data class SystemSettingWrite(
        val namespace: SettingNamespace = SettingNamespace.GLOBAL,
        val key: String = "",
        val value: String = "",
        val version: Int = 1,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val guard: ActionGuard? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val stepLabel: String? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) override val continueAfterError: Boolean = false,
    ) : Action
}

@Serializable
enum class HttpMethod { GET, POST, PUT, DELETE }

@Serializable enum class LoopMode { COUNT, LIST }
@Serializable enum class DeviceCondition { CHARGING, NOT_CHARGING, WIFI_CONNECTED, WIFI_DISCONNECTED, BATTERY_AT_LEAST }
@Serializable enum class TimeoutBehavior { END, CONTINUE }
@Serializable enum class StopScope { FLOW, LOOP }
@Serializable enum class RingerMode { RINGING, VIBRATE, SILENT }
@Serializable enum class TorchMode { ON, OFF, TOGGLE }
@Serializable enum class MediaCommand { PLAY_PAUSE, NEXT, PREVIOUS, STOP }
@Serializable enum class TextOperation { TRIM, UPPERCASE, LOWERCASE, REPLACE, LENGTH, SUBSTRING, SPLIT_PICK }
@Serializable enum class AudioStream { MEDIA, RING, NOTIFICATION, ALARM, CALL }
@Serializable enum class CollisionPolicy { IGNORE_NEW, ABORT_EXISTING }
@Serializable enum class ScreenCondition { ANY, ON, OFF }
@Serializable enum class BranchOperator { EQUALS, NOT_EQUALS, CONTAINS, NOT_CONTAINS, REGEX_MATCH, LESS_THAN, GREATER_THAN, IS_SET, IS_NOT_SET }
@Serializable enum class ArrayOperation { PUSH, POP, GET, LENGTH, JOIN, CONTAINS, SORT, CLEAR }
@Serializable enum class BeepTone { NOTIFICATION, CONFIRM, ALERT, SOFT }
@Serializable enum class DndFilter { ALL, PRIORITY, ALARMS, NONE }
@Serializable enum class AppLaunchMode { NORMAL, NEW_TASK, CLEAR_TASK, EXCLUDE_RECENTS }
@Serializable enum class CloseAppMethod { AUTO, WIRELESS_ADB, ROOT_FORCE_STOP, BACKGROUND_KILL, OPEN_APP_INFO }
@Serializable enum class SystemSettingsTarget {
    WIFI, BLUETOOTH, WIRELESS, LOCATION, BATTERY, DISPLAY, SOUND,
    NOTIFICATIONS, ACCESSIBILITY, DATE_TIME, APPLICATION_DETAILS, DEVELOPER,
}
@Serializable enum class DarkModeSetting { NIGHT, DAY, AUTO }
@Serializable enum class SettingNamespace { SYSTEM, SECURE, GLOBAL }
@Serializable enum class GlobalKeyAction {
    SLEEP, WAKEUP, SCREENSHOT, BACK, HOME, RECENTS,
    NOTIFICATIONS, QUICK_SETTINGS, POWER_MENU, VOLUME_UP, VOLUME_DOWN, MUTE,
}

fun DarkModeSetting.label(): String = when (this) {
    DarkModeSetting.NIGHT -> "开启深色模式"
    DarkModeSetting.DAY -> "切换浅色模式"
    DarkModeSetting.AUTO -> "跟随系统"
}

fun SettingNamespace.label(): String = when (this) {
    SettingNamespace.SYSTEM -> "System"
    SettingNamespace.SECURE -> "Secure"
    SettingNamespace.GLOBAL -> "Global"
}

fun GlobalKeyAction.label(): String = when (this) {
    GlobalKeyAction.SLEEP -> "立即息屏锁屏"
    GlobalKeyAction.WAKEUP -> "唤醒点亮屏幕"
    GlobalKeyAction.SCREENSHOT -> "屏幕截图"
    GlobalKeyAction.BACK -> "返回键"
    GlobalKeyAction.HOME -> "主屏幕键"
    GlobalKeyAction.RECENTS -> "最近任务"
    GlobalKeyAction.NOTIFICATIONS -> "展开通知栏"
    GlobalKeyAction.QUICK_SETTINGS -> "展开快捷开关"
    GlobalKeyAction.POWER_MENU -> "电源菜单"
    GlobalKeyAction.VOLUME_UP -> "音量 +"
    GlobalKeyAction.VOLUME_DOWN -> "音量 -"
    GlobalKeyAction.MUTE -> "切换静音键"
}

fun AppLaunchMode.label(): String = when (this) {
    AppLaunchMode.NORMAL -> "默认复用栈"
    AppLaunchMode.NEW_TASK -> "独立新任务栈"
    AppLaunchMode.CLEAR_TASK -> "重建并清空栈"
    AppLaunchMode.EXCLUDE_RECENTS -> "无痕独立栈"
}

fun CloseAppMethod.label(): String = when (this) {
    CloseAppMethod.AUTO -> "智能强杀（无线调试/Root）"
    CloseAppMethod.WIRELESS_ADB -> "无线调试强停"
    CloseAppMethod.ROOT_FORCE_STOP -> "Root 强制停止"
    CloseAppMethod.BACKGROUND_KILL -> "仅清后台缓存（非强杀）"
    CloseAppMethod.OPEN_APP_INFO -> "打开强停设置页"
}

fun SystemSettingsTarget.label(): String = when (this) {
    SystemSettingsTarget.WIFI -> "Wi-Fi 设置"
    SystemSettingsTarget.BLUETOOTH -> "蓝牙设置"
    SystemSettingsTarget.WIRELESS -> "网络与移动数据"
    SystemSettingsTarget.LOCATION -> "定位服务"
    SystemSettingsTarget.BATTERY -> "电池与耗电"
    SystemSettingsTarget.DISPLAY -> "显示与亮度"
    SystemSettingsTarget.SOUND -> "声音与振动"
    SystemSettingsTarget.NOTIFICATIONS -> "通知管理"
    SystemSettingsTarget.ACCESSIBILITY -> "无障碍服务"
    SystemSettingsTarget.DATE_TIME -> "日期与时间"
    SystemSettingsTarget.APPLICATION_DETAILS -> "应用详情页"
    SystemSettingsTarget.DEVELOPER -> "开发者选项"
}

fun CollisionPolicy.label(): String = when (this) {
    CollisionPolicy.IGNORE_NEW -> "忽略新触发"
    CollisionPolicy.ABORT_EXISTING -> "中止旧运行并重跑"
}

fun ScreenCondition.label(): String = when (this) {
    ScreenCondition.ANY -> "不限"
    ScreenCondition.ON -> "仅亮屏时"
    ScreenCondition.OFF -> "仅息屏时"
}

fun BranchOperator.label(): String = when (this) {
    BranchOperator.EQUALS -> "等于"
    BranchOperator.NOT_EQUALS -> "不等于"
    BranchOperator.CONTAINS -> "包含"
    BranchOperator.NOT_CONTAINS -> "不包含"
    BranchOperator.REGEX_MATCH -> "正则匹配"
    BranchOperator.LESS_THAN -> "数值小于"
    BranchOperator.GREATER_THAN -> "数值大于"
    BranchOperator.IS_SET -> "已设置（非空）"
    BranchOperator.IS_NOT_SET -> "未设置（或为空）"
}

fun ArrayOperation.label(): String = when (this) {
    ArrayOperation.PUSH -> "追加元素"
    ArrayOperation.POP -> "弹出末尾元素"
    ArrayOperation.GET -> "按序号读取"
    ArrayOperation.LENGTH -> "获取长度"
    ArrayOperation.JOIN -> "拼接为文本"
    ArrayOperation.CONTAINS -> "检查是否包含"
    ArrayOperation.SORT -> "排序"
    ArrayOperation.CLEAR -> "清空数组"
}

fun BeepTone.label(): String = when (this) {
    BeepTone.NOTIFICATION -> "标准提示音"
    BeepTone.CONFIRM -> "确认短音"
    BeepTone.ALERT -> "告警高音"
    BeepTone.SOFT -> "柔和提示音"
}

fun DndFilter.label(): String = when (this) {
    DndFilter.ALL -> "关闭勿扰（全部允许）"
    DndFilter.PRIORITY -> "仅允许优先打扰"
    DndFilter.ALARMS -> "仅允许闹钟"
    DndFilter.NONE -> "完全静音"
}

fun RingerMode.label(): String = when (this) {
    RingerMode.RINGING -> "响铃"
    RingerMode.VIBRATE -> "振动"
    RingerMode.SILENT -> "静音"
}

fun TorchMode.label(): String = when (this) {
    TorchMode.ON -> "开启"
    TorchMode.OFF -> "关闭"
    TorchMode.TOGGLE -> "切换"
}

fun MediaCommand.label(): String = when (this) {
    MediaCommand.PLAY_PAUSE -> "播放 / 暂停"
    MediaCommand.NEXT -> "下一曲"
    MediaCommand.PREVIOUS -> "上一曲"
    MediaCommand.STOP -> "停止播放"
}

fun TextOperation.label(): String = when (this) {
    TextOperation.TRIM -> "去除首尾空白"
    TextOperation.UPPERCASE -> "转为大写"
    TextOperation.LOWERCASE -> "转为小写"
    TextOperation.REPLACE -> "替换文本"
    TextOperation.LENGTH -> "计算长度"
    TextOperation.SUBSTRING -> "截取子串"
    TextOperation.SPLIT_PICK -> "分割并取第 N 项"
}

fun AudioStream.label(): String = when (this) {
    AudioStream.MEDIA -> "媒体音量"
    AudioStream.RING -> "铃声音量"
    AudioStream.NOTIFICATION -> "通知音量"
    AudioStream.ALARM -> "闹钟音量"
    AudioStream.CALL -> "通话音量"
}

fun Action.Loop.listItems(): List<String> = items.lineSequence().filter { it.isNotBlank() }.toList()

@Serializable
data class Workspace(
    @Required
    val schemaVersion: Int = CURRENT_WORKSPACE_SCHEMA_VERSION,
    val automations: List<Automation> = emptyList(),
    val runs: List<RunRecord> = emptyList(),
    val paused: Boolean = false,
    val keepScreenOn: Boolean = true,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val globalVariables: Map<String, String> = emptyMap(),
)

@Serializable
data class RunRecord(
    val id: String = UUID.randomUUID().toString(),
    val automationId: String,
    val automationName: String,
    val startedAt: Long = System.currentTimeMillis(),
    val finishedAt: Long? = null,
    val status: RunStatus = RunStatus.RUNNING,
    val source: String = "手动运行",
    val message: String = "",
    val steps: List<StepLog> = emptyList(),
)

@Serializable
enum class RunStatus { RUNNING, SUCCEEDED, FAILED, SKIPPED, CANCELLED, INTERRUPTED }

@Serializable
data class StepLog(
    val path: String,
    val label: String,
    val success: Boolean,
    val message: String = "",
    @EncodeDefault(EncodeDefault.Mode.NEVER) val skipped: Boolean = false,
) {
    init { require(!(success && skipped)) { "跳过步骤不能标记为成功" } }
}

fun Action.label(): String = when (this) {
    is Action.Notify -> "发送通知"
    is Action.Wait -> "等待 ${seconds} 秒"
    is Action.Vibrate -> "振动"
    is Action.HttpRequest -> "${method.name} 请求"
    is Action.SetVariable -> "设置变量 $name"
    is Action.Branch -> "条件分支"
    is Action.Loop -> if (mode == LoopMode.COUNT) "循环 $count 次" else "循环列表（${listItems().size} 项）"
    is Action.WaitUntil -> "等待条件成立"
    is Action.Stop -> "停止"
    is Action.RingerMode -> "铃声模式"
    is Action.MediaVolume -> "媒体音量"
    is Action.ScreenBrightness -> "屏幕亮度"
    is Action.Toast -> "轻提示"
    is Action.ClipboardCopy -> "复制到剪贴板"
    is Action.LaunchApp -> if (launchMode == AppLaunchMode.NORMAL) "启动应用" else "启动应用 · ${launchMode.label()}"
    is Action.OpenUrl -> "打开网页"
    is Action.Torch -> "手电筒"
    is Action.MediaControl -> "媒体控制"
    is Action.MathEval -> "数学计算 → $saveAs"
    is Action.VariableClear -> "清除变量 $name"
    is Action.Goto -> "跳转到标签"
    is Action.SetGlobalVariable -> "设置全局变量 $name"
    is Action.ClearGlobalVariable -> "清除全局变量 $name"
    is Action.PerformTask -> "调用子任务"
    is Action.Return -> "返回结果"
    is Action.JsonExtract -> "解析 JSON → $saveAs"
    is Action.TextTransform -> "文本处理：${operation.label()}"
    is Action.StreamVolume -> "通道音量 · ${stream.label()}"
    is Action.AutoBrightness -> if (enabled) "开启自动亮度" else "关闭自动亮度"
    is Action.ScreenTimeout -> "息屏时间 ${seconds} 秒"
    is Action.ShareText -> "系统分享文本"
    is Action.BatteryRead -> "读取电池状态"
    is Action.WifiRead -> "读取 Wi-Fi 状态"
    is Action.ArrayOp -> "数组操作：${operation.label()}"
    is Action.RegexExtract -> "正则提取 → $saveAs"
    is Action.Beep -> "播放提示音 · ${tone.label()}"
    is Action.Say -> "语音播报"
    is Action.ClipboardRead -> "读取剪贴板 → $saveAs"
    is Action.FileWrite -> if (append) "追加写入文件 $fileName" else "写入文件 $fileName"
    is Action.FileRead -> "读取文件 $fileName"
    is Action.DndMode -> "勿扰模式 · ${filter.label()}"
    is Action.CloseApp -> "关闭应用 · ${method.label()}"
    is Action.GoHome -> "返回桌面"
    is Action.OpenSystemSettings -> "打开设置 · ${target.label()}"
    is Action.CancelNotifications -> "清除简流通知"
    is Action.SetAlarm -> "创建闹钟 %02d:%02d".format(hour, minute)
    is Action.SetTimer -> "创建倒计时 ${seconds} 秒"
    is Action.DialNumber -> "打开拨号盘"
    is Action.OpenDeepLink -> "打开深度链接"
    is Action.WaitRandom -> "随机等待 ${minSeconds}–${maxSeconds} 秒"
    is Action.RandomNumber -> "生成随机数 → $saveAs"
    is Action.FormatDateTime -> "格式化时间 → $saveAs"
    is Action.DeviceInfoRead -> "读取设备与网络信息"
    is Action.FileDelete -> "删除文件 $fileName"
    is Action.ScreenRotation -> if (enabled) "开启自动旋转" else "锁定屏幕方向"
    is Action.ToggleWifi -> if (enabled) "开启 Wi-Fi" else "关闭 Wi-Fi"
    is Action.ToggleBluetooth -> if (enabled) "开启蓝牙" else "关闭蓝牙"
    is Action.ToggleMobileData -> if (enabled) "开启移动数据" else "关闭移动数据"
    is Action.ToggleAirplaneMode -> if (enabled) "开启飞行模式" else "关闭飞行模式"
    is Action.ToggleLocation -> if (enabled) "开启定位服务" else "关闭定位服务"
    is Action.ToggleDarkMode -> "深色模式 · ${mode.label()}"
    is Action.TogglePowerSaver -> if (enabled) "开启省电模式" else "关闭省电模式"
    is Action.ToggleNfc -> if (enabled) "开启 NFC" else "关闭 NFC"
    is Action.GlobalKeyEvent -> "系统操作 · ${key.label()}"
    is Action.AppEnableState -> if (enabled) "启用应用" else "冻结应用"
    is Action.SystemSettingWrite -> "修改系统键值 ${key.ifBlank { "" }}"
}

fun Trigger.summary(): String = when (this) {
    Trigger.Manual -> "手动触发"
    is Trigger.Once -> {
        val local = Instant.ofEpochMilli(atEpochMillis).atZone(ZoneId.systemDefault())
        val pattern = if (local.second == 0) "yyyy-MM-dd HH:mm" else "yyyy-MM-dd HH:mm:ss"
        DateTimeFormatter.ofPattern(pattern).format(local)
    }
    is Trigger.Daily -> {
        val timeText = if (second == 0) "%02d:%02d".format(hour, minute) else "%02d:%02d:%02d".format(hour, minute, second)
        "$timeText · %s".format(when (days) {
            (1..7).toSet() -> "每天"
            (1..5).toSet() -> "工作日"
            setOf(6, 7) -> "周末"
            else -> days.sorted().joinToString("、") { "周${"一二三四五六日"[it - 1]}" }
        })
    }
    is Trigger.Interval -> "每 $minutes 分钟"
    is Trigger.DeviceEvent -> when (event) {
        EventKind.CHARGING_CONNECTED -> "接入电源时"
        EventKind.CHARGING_DISCONNECTED -> "断开电源时"
        EventKind.BOOT_COMPLETED -> "设备重启后"
        EventKind.SCREEN_OFF -> "屏幕关闭时"
        EventKind.SCREEN_ON -> "屏幕点亮时"
        EventKind.WIFI_CONNECTED -> "Wi-Fi 已连接时"
        EventKind.WIFI_DISCONNECTED -> "Wi-Fi 已断开时"
        EventKind.BATTERY_LOW -> "电量不足时"
        EventKind.BATTERY_OKAY -> "电量恢复正常时"
        EventKind.HEADSET_PLUGGED -> "插入有线耳机时"
        EventKind.HEADSET_UNPLUGGED -> "拔出有线耳机时"
        EventKind.AIRPLANE_MODE_ON -> "开启飞行模式时"
        EventKind.AIRPLANE_MODE_OFF -> "关闭飞行模式时"
        EventKind.USER_PRESENT -> "解锁屏幕时"
    }
}

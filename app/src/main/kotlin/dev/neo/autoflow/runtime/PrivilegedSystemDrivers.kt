package dev.neo.autoflow.runtime

import android.content.Context
import android.os.Build
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.AppLaunchMode
import dev.neo.autoflow.core.DarkModeSetting
import dev.neo.autoflow.core.GlobalKeyAction
import dev.neo.autoflow.core.SettingNamespace
import dev.neo.autoflow.core.label

private val privilegedPkgRegex = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
private val safeSettingKeyRegex = Regex("^[a-z][a-z0-9_]{0,63}$")
private val safeSettingValueRegex = Regex("^[A-Za-z0-9_.:/\\-]{1,128}$")

internal suspend fun tryStartComponentViaPrivilegedShell(
    context: Context,
    componentName: String,
    launchMode: AppLaunchMode,
): String? {
    val flagBits = when (launchMode) {
        AppLaunchMode.NORMAL -> "0x10200000" // NEW_TASK | RESET_TASK_IF_NEEDED
        AppLaunchMode.NEW_TASK -> "0x18080000" // NEW_TASK | MULTIPLE_TASK | NEW_DOCUMENT
        AppLaunchMode.CLEAR_TASK -> "0x10008000" // NEW_TASK | CLEAR_TASK
        AppLaunchMode.EXCLUDE_RECENTS -> "0x10A00000" // NEW_TASK | EXCLUDE_FROM_RECENTS | RESET_TASK_IF_NEEDED
    }
    val cmd = "am start -f $flagBits -n ${PrivilegedShell.quote(componentName)}"
    val result = PrivilegedShell.execute(context, cmd)
    return if (result.succeeded) result.via else null
}

internal suspend fun tryStartViewIntentViaPrivilegedShell(
    context: Context,
    actionName: String,
    uri: String? = null,
    packageName: String? = null,
    category: String? = null,
): String? {
    val parts = mutableListOf("am start", "-a ${PrivilegedShell.quote(actionName)}")
    if (!category.isNullOrBlank()) parts += "-c ${PrivilegedShell.quote(category)}"
    if (!uri.isNullOrBlank()) parts += "-d ${PrivilegedShell.quote(uri)}"
    if (!packageName.isNullOrBlank() && privilegedPkgRegex.matches(packageName)) {
        parts += "-p ${PrivilegedShell.quote(packageName)}"
    }
    parts += "-f 0x10000000" // FLAG_ACTIVITY_NEW_TASK
    val result = PrivilegedShell.execute(context, parts.joinToString(" "))
    return if (result.succeeded) result.via else null
}

internal suspend fun executeToggleWifi(context: Context, action: Action.ToggleWifi): String {
    require(action.version == 1) { "Wi-Fi 开关版本不受支持" }
    val verb = if (action.enabled) "enable" else "disable"
    val via = PrivilegedShell.requireExecute(context, "svc wifi $verb", if (action.enabled) "开启 Wi-Fi" else "关闭 Wi-Fi")
    return "已通过 $via ${if (action.enabled) "开启" else "关闭"} Wi-Fi"
}

internal suspend fun executeToggleBluetooth(context: Context, action: Action.ToggleBluetooth): String {
    require(action.version == 1) { "蓝牙开关版本不受支持" }
    val verb = if (action.enabled) "enable" else "disable"
    val via = PrivilegedShell.requireExecute(context, "svc bluetooth $verb", if (action.enabled) "开启蓝牙" else "关闭蓝牙")
    return "已通过 $via ${if (action.enabled) "开启" else "关闭"}蓝牙"
}

internal suspend fun executeToggleMobileData(context: Context, action: Action.ToggleMobileData): String {
    require(action.version == 1) { "移动数据开关版本不受支持" }
    val verb = if (action.enabled) "enable" else "disable"
    val via = PrivilegedShell.requireExecute(context, "svc data $verb", if (action.enabled) "开启移动数据" else "关闭移动数据")
    return "已通过 $via ${if (action.enabled) "开启" else "关闭"}移动数据"
}

internal suspend fun executeToggleAirplaneMode(context: Context, action: Action.ToggleAirplaneMode): String {
    require(action.version == 1) { "飞行模式开关版本不受支持" }
    val cmd = if (Build.VERSION.SDK_INT >= 30) {
        "cmd connectivity airplane-mode ${if (action.enabled) "enable" else "disable"}"
    } else {
        val flag = if (action.enabled) "1" else "0"
        val state = if (action.enabled) "true" else "false"
        "settings put global airplane_mode_on $flag && am broadcast -a android.intent.action.AIRPLANE_MODE --ez state $state"
    }
    val via = PrivilegedShell.requireExecute(context, cmd, if (action.enabled) "开启飞行模式" else "关闭飞行模式")
    return "已通过 $via ${if (action.enabled) "开启" else "关闭"}飞行模式"
}

internal suspend fun executeToggleLocation(context: Context, action: Action.ToggleLocation): String {
    require(action.version == 1) { "定位开关版本不受支持" }
    // 3 = HIGH_ACCURACY (enabled), 0 = OFF
    val value = if (action.enabled) "3" else "0"
    val via = PrivilegedShell.requireExecute(context, "settings put secure location_mode $value", if (action.enabled) "开启定位服务" else "关闭定位服务")
    return "已通过 $via ${if (action.enabled) "开启" else "关闭"}定位服务"
}

internal suspend fun executeToggleDarkMode(context: Context, action: Action.ToggleDarkMode): String {
    require(action.version == 1) { "深色模式版本不受支持" }
    val arg = when (action.mode) {
        DarkModeSetting.NIGHT -> "yes"
        DarkModeSetting.DAY -> "no"
        DarkModeSetting.AUTO -> "auto"
    }
    val via = PrivilegedShell.requireExecute(context, "cmd uimode night $arg", "切换深色模式")
    return "已通过 $via 将深色模式设为「${action.mode.label()}」"
}

internal suspend fun executeTogglePowerSaver(context: Context, action: Action.TogglePowerSaver): String {
    require(action.version == 1) { "省电模式版本不受支持" }
    val value = if (action.enabled) "1" else "0"
    val via = PrivilegedShell.requireExecute(context, "settings put global low_power $value", if (action.enabled) "开启省电模式" else "关闭省电模式")
    return "已通过 $via ${if (action.enabled) "开启" else "关闭"}省电模式"
}

internal suspend fun executeToggleNfc(context: Context, action: Action.ToggleNfc): String {
    require(action.version == 1) { "NFC 开关版本不受支持" }
    val verb = if (action.enabled) "enable" else "disable"
    val via = PrivilegedShell.requireExecute(context, "svc nfc $verb", if (action.enabled) "开启 NFC" else "关闭 NFC")
    return "已通过 $via ${if (action.enabled) "开启" else "关闭"} NFC"
}

internal suspend fun executeGlobalKeyEvent(context: Context, action: Action.GlobalKeyEvent): String {
    require(action.version == 1) { "系统按键版本不受支持" }
    val cmd = when (action.key) {
        GlobalKeyAction.SLEEP -> "input keyevent 223"
        GlobalKeyAction.WAKEUP -> "input keyevent 224"
        GlobalKeyAction.SCREENSHOT -> "input keyevent 120"
        GlobalKeyAction.BACK -> "input keyevent 4"
        GlobalKeyAction.HOME -> "input keyevent 3"
        GlobalKeyAction.RECENTS -> "input keyevent 187"
        GlobalKeyAction.NOTIFICATIONS -> "cmd statusbar expand-notifications"
        GlobalKeyAction.QUICK_SETTINGS -> "cmd statusbar expand-settings"
        GlobalKeyAction.POWER_MENU -> "input keyevent 26 --longpress"
        GlobalKeyAction.VOLUME_UP -> "input keyevent 24"
        GlobalKeyAction.VOLUME_DOWN -> "input keyevent 25"
        GlobalKeyAction.MUTE -> "input keyevent 164"
    }
    val via = PrivilegedShell.requireExecute(context, cmd, action.key.label())
    return "已通过 $via 执行「${action.key.label()}」"
}

internal suspend fun executeAppEnableState(context: Context, action: Action.AppEnableState): String {
    require(action.version == 1 && privilegedPkgRegex.matches(action.packageName) && action.packageName.length <= 256) {
        "目标应用包名无效"
    }
    require(action.packageName != context.packageName) {
        "不能冻结或修改默行自身的启用状态"
    }
    val pm = context.packageManager
    val appLabel = runCatching {
        pm.getApplicationLabel(pm.getApplicationInfo(action.packageName, 0)).toString()
    }.getOrDefault(action.packageName).ifBlank { action.packageName }
    val cmd = if (action.enabled) {
        "pm enable --user 0 ${action.packageName}"
    } else {
        "pm disable-user --user 0 ${action.packageName}"
    }
    val via = PrivilegedShell.requireExecute(context, cmd, if (action.enabled) "启用「$appLabel」" else "冻结「$appLabel」")
    return "已通过 $via ${if (action.enabled) "启用" else "冻结"}「$appLabel」"
}

internal suspend fun executeSystemSettingWrite(context: Context, action: Action.SystemSettingWrite): String {
    require(action.version == 1) { "修改系统键值版本不受支持" }
    require(safeSettingKeyRegex.matches(action.key)) { "系统设置键名格式不安全" }
    require(safeSettingValueRegex.matches(action.value)) { "系统设置值格式不安全（禁止空格与 shell 字符）" }
    val ns = when (action.namespace) {
        SettingNamespace.SYSTEM -> "system"
        SettingNamespace.SECURE -> "secure"
        SettingNamespace.GLOBAL -> "global"
    }
    val cmd = "settings put $ns ${action.key} ${action.value}"
    val via = PrivilegedShell.requireExecute(context, cmd, "修改 $ns/${action.key}")
    return "已通过 $via 设置 $ns/${action.key} = ${action.value}"
}

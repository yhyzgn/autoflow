package dev.neo.autoflow.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Http
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.neo.autoflow.core.Action

internal data class ActionCatalogCategory(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val items: List<ActionCatalogEntry>,
)

internal data class ActionCatalogEntry(
    val label: String,
    val description: String,
    val icon: ImageVector,
    val requirement: String = "无需权限",
    val keywords: String = "",
    val nested: Boolean = false,
    val create: () -> Action,
)

internal val actionCatalogCategories: List<ActionCatalogCategory> = listOf(
    ActionCatalogCategory(
        title = "应用与跳转",
        subtitle = "启动、强杀关闭、返回桌面、深度链接与系统页",
        icon = Icons.Default.Apps,
        items = listOf(
            ActionCatalogEntry("启动应用", "按包名打开应用，支持独立新任务栈 / 清空栈 / 无痕栈", Icons.Default.Apps, "后台需悬浮窗", "launch open app package stack 独立栈 任务栈 打开") { Action.LaunchApp() },
            ActionCatalogEntry("关闭应用", "通过内置无线调试 ADB / Root 执行真强杀（am force-stop）", Icons.Default.Cancel, "无线调试/Root", "close kill force stop app adb wireless 杀掉 结束 强停 强制停止 无线调试") { Action.CloseApp() },
            ActionCatalogEntry("返回桌面", "回到系统主屏幕（常用于操作完成后收尾）", Icons.Default.Home, "后台需悬浮窗", "home launcher desktop 主页 回到桌面") { Action.GoHome() },
            ActionCatalogEntry("打开深度链接", "通过 weixin://、alipays:// 等 URI 直达应用内指定页面", Icons.Default.Link, "后台需悬浮窗", "deeplink scheme uri intent 跳转 微信 支付宝 高德") { Action.OpenDeepLink() },
            ActionCatalogEntry("打开网页", "使用默认浏览器打开指定 HTTPS 链接", Icons.Default.OpenInBrowser, "后台需悬浮窗", "open url browser link web 浏览器 链接") { Action.OpenUrl() },
            ActionCatalogEntry("打开系统设置", "直达 Wi-Fi、蓝牙、定位、电池、应用详情、开发者选项等", Icons.Default.Settings, "后台需悬浮窗", "settings system wifi bluetooth battery developer 系统设置") { Action.OpenSystemSettings() },
        ),
    ),
    ActionCatalogCategory(
        title = "系统开关与高权",
        subtitle = "Wi-Fi / 蓝牙 / 流量 / 深色模式 / 冻结应用等（走无线调试 ADB）",
        icon = Icons.Default.AdminPanelSettings,
        items = listOf(
            ActionCatalogEntry("Wi-Fi 开关", "直接开启或关闭系统 Wi-Fi（无需跳转设置页）", Icons.Default.Wifi, "无线调试/Root", "wifi toggle enable disable 无线网 开关") { Action.ToggleWifi() },
            ActionCatalogEntry("蓝牙开关", "直接开启或关闭系统蓝牙（免系统确认弹窗）", Icons.Default.Bluetooth, "无线调试/Root", "bluetooth bt toggle enable disable 蓝牙 开关") { Action.ToggleBluetooth() },
            ActionCatalogEntry("移动数据开关", "直接开启或关闭蜂窝移动数据", Icons.Default.SignalCellularAlt, "无线调试/Root", "mobile data cellular 4g 5g toggle 流量 数据") { Action.ToggleMobileData() },
            ActionCatalogEntry("飞行模式开关", "直接开启或关闭飞行模式（兼容 Android 8+）", Icons.Default.AirplanemodeActive, "无线调试/Root", "airplane flight mode toggle 飞行模式") { Action.ToggleAirplaneMode() },
            ActionCatalogEntry("定位服务开关", "开启高精度定位或关闭系统定位服务", Icons.Default.LocationOn, "无线调试/Root", "location gps toggle enable disable 定位") { Action.ToggleLocation() },
            ActionCatalogEntry("深色模式开关", "切换系统深色、浅色或跟随系统", Icons.Default.DarkMode, "无线调试/Root", "dark mode night theme 暗黑 深色 夜间") { Action.ToggleDarkMode() },
            ActionCatalogEntry("省电模式开关", "直接开启或关闭系统低电量省电模式", Icons.Default.PowerSettingsNew, "无线调试/Root", "power saver battery low_power 省电") { Action.TogglePowerSaver() },
            ActionCatalogEntry("NFC 开关", "直接开启或关闭系统 NFC 功能", Icons.Default.Nfc, "无线调试/Root", "nfc toggle enable disable") { Action.ToggleNfc() },
            ActionCatalogEntry("系统按键与操作", "立即息屏锁屏、截图、展开通知栏/快捷开关、音量键等", Icons.Default.Lock, "无线调试/Root", "lock screen sleep screenshot keyevent notification statusbar 锁屏 息屏 截图") { Action.GlobalKeyEvent() },
            ActionCatalogEntry("冻结 / 启用应用", "可逆停用或恢复指定应用（不清除数据）", Icons.Default.AdminPanelSettings, "无线调试/Root", "freeze disable enable app pm 冻结 停用 解冻") { Action.AppEnableState() },
            ActionCatalogEntry("修改系统键值", "写入 system / secure / global 设置项（含动画倍速预设）", Icons.Default.Tune, "无线调试/Root", "settings put global secure system animation 键值 系统参数") { Action.SystemSettingWrite() },
        ),
    ),
    ActionCatalogCategory(
        title = "流程与计时",
        subtitle = "等待、条件分支、循环、子任务与标签跳转",
        icon = Icons.Default.AccountTree,
        items = listOf(
            ActionCatalogEntry("等待", "暂停当前流程 1–300 秒后继续", Icons.Default.Schedule, "无需权限", "wait sleep delay 延迟 暂停") { Action.Wait() },
            ActionCatalogEntry("随机等待", "在最小与最大秒数之间随机等待，避免固定节奏", Icons.Default.Shuffle, "无需权限", "wait random jitter sleep 随机延迟") { Action.WaitRandom() },
            ActionCatalogEntry("条件分支", "按变量值（等于/包含/正则/数值/已设置）分流执行", Icons.Default.AccountTree, "无需权限", "branch if else condition 判断 如果", nested = true) { Action.Branch() },
            ActionCatalogEntry("循环", "按固定次数或文本列表逐轮执行子动作", Icons.Default.Loop, "无需权限", "loop for repeat each 重复 遍历", nested = true) { Action.Loop() },
            ActionCatalogEntry("等待条件成立", "轮询充电、Wi-Fi 或电量直到满足或超时", Icons.Default.Timer, "无需权限", "wait until condition poll 轮询") { Action.WaitUntil() },
            ActionCatalogEntry("停止", "正常结束整个流程，或跳出最近一层循环", Icons.Default.Stop, "无需权限", "stop break exit 终止 退出") { Action.Stop() },
            ActionCatalogEntry("调用子任务", "调用另一条自动化并传递参数、接收返回值", Icons.Default.PlayArrow, "无需权限", "perform task call subtask 子流程") { Action.PerformTask() },
            ActionCatalogEntry("返回结果", "结束当前子任务并将结果返回给调用方", Icons.Default.AutoAwesome, "无需权限", "return result value 返回值") { Action.Return() },
            ActionCatalogEntry("跳转到标签", "按步骤标签跳转到同一列表中的指定动作", Icons.Default.AccountTree, "无需权限", "goto label jump 跳转") { Action.Goto() },
        ),
    ),
    ActionCatalogCategory(
        title = "提醒与闹钟",
        subtitle = "通知、轻提示、振动、语音与系统时钟",
        icon = Icons.Default.Notifications,
        items = listOf(
            ActionCatalogEntry("通知", "发送一条可带变量内容的本地通知", Icons.Default.Notifications, "通知权限", "notify notification alert 提醒 推送") { Action.Notify() },
            ActionCatalogEntry("清除默行通知", "一键清空默行此前发出的通知", Icons.Default.NotificationsOff, "无需权限", "cancel clear notification 清空通知") { Action.CancelNotifications() },
            ActionCatalogEntry("轻提示", "在屏幕底部弹出简短 Toast 提示", Icons.Default.AutoAwesome, "无需权限", "toast flash 提示 浮窗消息") { Action.Toast() },
            ActionCatalogEntry("振动", "触发一次 1–5000 毫秒的设备振动", Icons.Default.Vibration, "振动硬件", "vibrate haptic 震动 触感") { Action.Vibrate() },
            ActionCatalogEntry("提示音", "播放系统提示、确认或告警短音", Icons.Default.MusicNote, "无需权限", "beep tone sound audio 声音 铃音") { Action.Beep() },
            ActionCatalogEntry("语音播报", "使用系统 TTS 语音引擎朗读文本", Icons.Default.RecordVoiceOver, "系统 TTS", "say tts speak voice 朗读 播报") { Action.Say() },
            ActionCatalogEntry("创建系统闹钟", "在系统时钟应用创建指定时间的闹钟", Icons.Default.Alarm, "系统时钟", "alarm clock wake 闹钟 定时提醒") { Action.SetAlarm() },
            ActionCatalogEntry("创建系统倒计时", "在系统时钟应用启动指定秒数的倒计时 / 番茄钟", Icons.Default.Timer, "系统时钟", "timer countdown pomodoro 计时器 番茄钟") { Action.SetTimer() },
        ),
    ),
    ActionCatalogCategory(
        title = "音量与媒体",
        subtitle = "媒体/通道音量、铃声、勿扰与播放控制",
        icon = Icons.AutoMirrored.Filled.VolumeUp,
        items = listOf(
            ActionCatalogEntry("媒体音量", "按百分比调整媒体播放音量", Icons.AutoMirrored.Filled.VolumeUp, "无需权限", "media volume music audio 声音 音量") { Action.MediaVolume() },
            ActionCatalogEntry("通道音量", "分别调节媒体、铃声、通知、闹钟或通话音量", Icons.Default.Tune, "静音需勿扰", "stream volume ring alarm call 铃声音量") { Action.StreamVolume() },
            ActionCatalogEntry("铃声模式", "切换响铃、振动或静音模式", Icons.Default.Notifications, "勿扰权限", "ringer silent vibrate ring 静音 响铃") { Action.RingerMode() },
            ActionCatalogEntry("勿扰模式", "设置勿扰过滤级别（全部/优先/仅闹钟/全静音）", Icons.Default.DoNotDisturbOn, "勿扰权限", "dnd do not disturb interruption 免打扰") { Action.DndMode() },
            ActionCatalogEntry("媒体控制", "发送播放/暂停、上一曲、下一曲或停止指令", Icons.Default.MusicNote, "无需权限", "media control play pause next 切歌 暂停") { Action.MediaControl() },
        ),
    ),
    ActionCatalogCategory(
        title = "屏幕与硬件",
        subtitle = "亮度、息屏时间、自动旋转与手电筒",
        icon = Icons.Default.Tune,
        items = listOf(
            ActionCatalogEntry("屏幕亮度", "切换为手动亮度并设置屏幕亮度百分比", Icons.Default.SettingsBrightness, "修改系统设置", "screen brightness display 亮度") { Action.ScreenBrightness() },
            ActionCatalogEntry("自动亮度", "开启或关闭系统自适应亮度调节", Icons.Default.BrightnessAuto, "修改系统设置", "auto brightness adaptive 自适应亮度") { Action.AutoBrightness() },
            ActionCatalogEntry("息屏时间", "修改系统无操作自动息屏时间（15–1800 秒）", Icons.Default.Schedule, "修改系统设置", "screen timeout sleep display 休眠 锁屏时间") { Action.ScreenTimeout() },
            ActionCatalogEntry("屏幕自动旋转", "开启自动横竖屏旋转或锁定当前方向", Icons.Default.ScreenRotation, "修改系统设置", "rotation orientation portrait landscape 横屏 竖屏 旋转") { Action.ScreenRotation() },
            ActionCatalogEntry("手电筒", "开启、关闭或切换后置相机闪光灯", Icons.Default.FlashlightOn, "闪光灯硬件", "torch flashlight camera light 闪光灯 照明") { Action.Torch() },
        ),
    ),
    ActionCatalogCategory(
        title = "剪贴板与通讯",
        subtitle = "剪贴板读写、系统分享与拨号盘",
        icon = Icons.Default.Share,
        items = listOf(
            ActionCatalogEntry("复制到剪贴板", "将文本或变量值写入系统剪贴板", Icons.Default.ContentCopy, "无需权限", "clipboard copy paste 复制 粘贴") { Action.ClipboardCopy() },
            ActionCatalogEntry("读取剪贴板", "读取当前剪贴板文本存入变量（Android 10+ 限前台）", Icons.Default.ContentPaste, "前台焦点", "clipboard read get 获取剪贴板") { Action.ClipboardRead() },
            ActionCatalogEntry("系统分享文本", "调起 Android 系统分享面板发送文本", Icons.Default.Share, "后台需悬浮窗", "share send text 分享 转发") { Action.ShareText() },
            ActionCatalogEntry("打开拨号盘", "打开系统拨号盘并自动填入号码（不直接拨出）", Icons.Default.Call, "后台需悬浮窗", "dial call phone number 电话 拨号") { Action.DialNumber() },
        ),
    ),
    ActionCatalogCategory(
        title = "变量与计算",
        subtitle = "局部/全局变量、随机数、时间格式化与文本解析",
        icon = Icons.Default.DataObject,
        items = listOf(
            ActionCatalogEntry("设置变量", "设置本次运行内的局部变量", Icons.Default.DataObject, "无需权限", "set variable local var 赋值") { Action.SetVariable() },
            ActionCatalogEntry("清除变量", "删除本次运行中的某个局部变量", Icons.Default.Delete, "无需权限", "clear variable unset 删除变量") { Action.VariableClear() },
            ActionCatalogEntry("设置全局变量", "写入跨自动化持久化共享的全局变量", Icons.Default.DataObject, "无需权限", "global variable persist 持久化") { Action.SetGlobalVariable() },
            ActionCatalogEntry("清除全局变量", "删除已保存的持久化全局变量", Icons.Default.Delete, "无需权限", "clear global variable 删除全局") { Action.ClearGlobalVariable() },
            ActionCatalogEntry("数学计算", "对数学表达式求值并保存结果到变量", Icons.Default.Code, "无需权限", "math eval calc expression 加减乘除 算术") { Action.MathEval() },
            ActionCatalogEntry("生成随机数", "在指定上下限内生成随机整数写入变量", Icons.Default.Shuffle, "无需权限", "random number dice 随机数 抽签") { Action.RandomNumber() },
            ActionCatalogEntry("格式化日期时间", "按自定义格式或时间戳输出当前/偏移后的日期时间", Icons.Default.Schedule, "无需权限", "date time format timestamp epoch 日期 时间戳") { Action.FormatDateTime() },
            ActionCatalogEntry("文本处理", "去除空白、大小写、替换、截取、分割与求长度", Icons.Default.EditNote, "无需权限", "text string trim replace split 字符串") { Action.TextTransform() },
            ActionCatalogEntry("数组操作", "追加、弹出、按序号读取、排序、拼接或清空列表", Icons.Default.Code, "无需权限", "array list push pop join sort 列表") { Action.ArrayOp() },
            ActionCatalogEntry("解析 JSON", "按路径和数组索引从 JSON 中提取字段", Icons.Default.DataObject, "无需权限", "json parse extract path 接口解析") { Action.JsonExtract() },
            ActionCatalogEntry("正则提取", "按正则表达式提取整段匹配或捕获组 1–9", Icons.Default.Code, "无需权限", "regex match capture group 正则表达式") { Action.RegexExtract() },
        ),
    ),
    ActionCatalogCategory(
        title = "文件与网络状态",
        subtitle = "HTTPS 请求、设备状态读取与私有文件管理",
        icon = Icons.Default.CloudQueue,
        items = listOf(
            ActionCatalogEntry("HTTPS 请求", "发送安全的 HTTPS GET/POST/PUT/DELETE 请求", Icons.Default.Http, "网络访问", "http https api webhook request 接口 请求") { Action.HttpRequest(url = "https://") },
            ActionCatalogEntry("读取电池状态", "读取当前电量百分比与是否充电写入变量", Icons.Default.BatteryChargingFull, "无需权限", "battery level charging read 电量 充电") { Action.BatteryRead() },
            ActionCatalogEntry("读取 Wi-Fi 状态", "读取当前默认网络是否使用 Wi-Fi 写入变量", Icons.Default.Wifi, "无需权限", "wifi network connected read 无线网络") { Action.WifiRead() },
            ActionCatalogEntry("读取设备与网络信息", "读取机型、Android 版本、网络类型与当前媒体音量", Icons.Default.PhoneAndroid, "无需权限", "device model android version network volume 设备信息") { Action.DeviceInfoRead() },
            ActionCatalogEntry("写入私有文件", "覆写或追加文本到应用私有笔记目录（≤64 KiB）", Icons.Default.EditNote, "应用私有目录", "file write append note log 写文件 日志") { Action.FileWrite() },
            ActionCatalogEntry("读取私有文件", "读取应用私有笔记目录中的文本内容到变量", Icons.Default.Description, "应用私有目录", "file read load note 读文件") { Action.FileRead() },
            ActionCatalogEntry("删除私有文件", "删除应用私有笔记目录中的指定文件", Icons.Default.Delete, "应用私有目录", "file delete remove note 删文件") { Action.FileDelete() },
        ),
    ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActionLibraryDialog(
    depth: Int,
    total: Int,
    onSelect: (Action) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf("全部") }
    val totalCount = remember { actionCatalogCategories.sumOf { it.items.size } }
    val grouped = remember(query, selectedCategory) {
        val needle = query.trim()
        actionCatalogCategories
            .filter { selectedCategory == "全部" || it.title == selectedCategory }
            .mapNotNull { cat ->
                val matched = cat.items.filter { item ->
                    needle.isEmpty() ||
                        item.label.contains(needle, ignoreCase = true) ||
                        item.description.contains(needle, ignoreCase = true) ||
                        item.requirement.contains(needle, ignoreCase = true) ||
                        item.keywords.contains(needle, ignoreCase = true) ||
                        cat.title.contains(needle, ignoreCase = true) ||
                        cat.subtitle.contains(needle, ignoreCase = true)
                }
                if (matched.isEmpty()) null else cat to matched
            }
    }
    val matchedCount = remember(grouped) { grouped.sumOf { it.second.size } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("动作库（共 $totalCount 类）", style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (query.isBlank() && selectedCategory == "全部") "已按场景划分为 ${actionCatalogCategories.size} 大分类，可点选分类或直接搜索" else "当前筛选命中 $matchedCount 项动作",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                    Icon(Icons.Default.Close, "关闭动作库")
                }
            }
            val focusManager = LocalFocusManager.current
            OutlinedTextField(
                value = query,
                onValueChange = { if (it.length <= 80) query = it },
                modifier = Modifier.fillMaxWidth().bringIntoViewOnIme().onPreviewKeyEvent { event ->
                    if (event.key == Key.Tab && !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed) {
                        if (event.type == KeyEventType.KeyDown) focusManager.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
                        true
                    } else false
                },
                shape = MaterialTheme.shapes.small,
                label = { Text("搜索动作名、用途或关键词（如 关闭 / 独立栈 / 闹钟 / json）") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "清除搜索") }
                    }
                },
            )
            HorizontalFilterRail {
                AutoFlowChoiceChip(
                    selected = selectedCategory == "全部",
                    onClick = { selectedCategory = "全部" },
                    label = "全部 ($totalCount)",
                )
                actionCatalogCategories.forEach { cat ->
                    AutoFlowChoiceChip(
                        selected = selectedCategory == cat.title,
                        onClick = { selectedCategory = cat.title },
                        label = "${cat.title} (${cat.items.size})",
                        leadingIcon = { Icon(cat.icon, null, Modifier.size(16.dp)) },
                    )
                }
            }
            if (grouped.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("没有找到匹配「${query.trim()}」的动作", style = MaterialTheme.typography.titleMedium)
                    Text("试试换个关键词（如“启动”、“强杀”、“闹钟”、“随机”），或切换到“全部”分类。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth().testTag("action-library-list"),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    grouped.forEach { (cat, entries) ->
                        item(key = "cat-header:${cat.title}") {
                            Row(
                                modifier = Modifier
                                    .animateItem(
                                        fadeInSpec = AutoFlowMotion.ListFadeSpring,
                                        placementSpec = AutoFlowMotion.ListPlacementSpring,
                                        fadeOutSpec = AutoFlowMotion.ListFadeSpring,
                                    )
                                    .fillMaxWidth()
                                    .padding(top = 8.dp, bottom = 2.dp, start = 2.dp, end = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(cat.icon, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    cat.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    "· ${entries.size} 项",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        items(entries, key = { "${cat.title}:${it.label}" }) { entry ->
                            val enabled = !entry.nested || (depth < 8 && total < 199)
                            val needsElevated = entry.requirement != "无需权限" && entry.requirement != "应用私有目录"
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .animateItem(
                                        fadeInSpec = AutoFlowMotion.ListFadeSpring,
                                        placementSpec = AutoFlowMotion.ListPlacementSpring,
                                        fadeOutSpec = AutoFlowMotion.ListFadeSpring,
                                    )
                                    .fillMaxWidth()
                                    .sizeIn(minHeight = 60.dp)
                                    .clickable(enabled = enabled) {
                                        onSelect(entry.create())
                                        onDismiss()
                                    },
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    IconBadge(
                                        icon = entry.icon,
                                        containerColor = if (enabled) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surfaceContainer,
                                        contentColor = if (enabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                        size = 38.dp,
                                        iconSize = 19.dp,
                                    )
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                entry.label,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f),
                                            )
                                            StatusPill(
                                                text = if (!enabled) "嵌套已达上限" else entry.requirement,
                                                tone = when {
                                                    !enabled -> PillTone.ERROR
                                                    needsElevated -> PillTone.ACCENT
                                                    else -> PillTone.NEUTRAL
                                                },
                                            )
                                        }
                                        Text(
                                            entry.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

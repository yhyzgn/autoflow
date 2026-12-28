package dev.neo.autoflow.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.AppLaunchMode
import dev.neo.autoflow.core.ArrayOperation
import dev.neo.autoflow.core.AudioStream
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.BeepTone
import dev.neo.autoflow.core.BranchOperator
import dev.neo.autoflow.core.CloseAppMethod
import dev.neo.autoflow.core.Conditions
import dev.neo.autoflow.core.DarkModeSetting
import dev.neo.autoflow.core.DeviceCondition
import dev.neo.autoflow.core.DndFilter
import dev.neo.autoflow.core.EventKind
import dev.neo.autoflow.core.GlobalKeyAction
import dev.neo.autoflow.core.HttpMethod
import dev.neo.autoflow.core.LoopMode
import dev.neo.autoflow.core.MediaCommand
import dev.neo.autoflow.core.RingerMode
import dev.neo.autoflow.core.SettingNamespace
import dev.neo.autoflow.core.StopScope
import dev.neo.autoflow.core.SystemSettingsTarget
import dev.neo.autoflow.core.TextOperation
import dev.neo.autoflow.core.TimeoutBehavior
import dev.neo.autoflow.core.TorchMode
import dev.neo.autoflow.core.Trigger
import dev.neo.autoflow.core.Workspace
import dev.neo.autoflow.core.label
import dev.neo.autoflow.core.summary
import dev.neo.autoflow.core.validationErrors

internal enum class TemplateCategory(val label: String, val icon: ImageVector) {
    ALL("全部", Icons.Default.AutoAwesome),
    DAILY("日常提醒", Icons.Default.Notifications),
    APPS("应用跳转", Icons.Default.Apps),
    DEVICE("设备屏幕", Icons.Default.Tune),
    MEDIA_CLIP("音频剪贴板", Icons.Default.MusicNote),
    FLOW("流程逻辑", Icons.Default.AccountTree),
    DATA("数据文件", Icons.Default.Code),
    NETWORK("网络状态", Icons.Default.CloudQueue),
}

internal data class WorkflowTemplate(
    val category: TemplateCategory,
    val title: String,
    val note: String,
    val automation: Automation,
)

internal val builtInTemplates: List<WorkflowTemplate> = listOf(
    // ---- 日常提醒 (6) ----
    WorkflowTemplate(
        TemplateCategory.DAILY,
        "工作日，轻装开始",
        "通知权限 · 周一至周五 09:00",
        Automation(
            name = "工作日提醒",
            description = "每天出发前，留一点时间给自己。",
            trigger = Trigger.Daily(days = (1..5).toSet()),
            actions = listOf(Action.Notify("新的一天", "现在是 \${time}，整理好今天最重要的一件事。")),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.DAILY,
        "充电时，留个提醒",
        "通知权限 · 电源事件需要后台监听",
        Automation(
            name = "充电提醒",
            trigger = Trigger.DeviceEvent(EventKind.CHARGING_CONNECTED),
            actions = listOf(Action.Notify("已经接入电源", "休息片刻，也让设备充充电。")),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.DAILY,
        "专注片刻",
        "振动硬件与通知权限 · 手动运行",
        Automation(
            name = "专注片刻",
            trigger = Trigger.Manual,
            actions = listOf(Action.Vibrate(), Action.Wait(30), Action.Notify("这一刻，完成了", "把注意力带回手上的事。")),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.DAILY,
        "番茄专注 25 分钟",
        "勿扰权限 + 系统时钟 · 手动启动",
        Automation(
            name = "番茄专注 25 分钟",
            description = "开启优先勿扰、启动 25 分钟系统倒计时并播放确认提示音。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.DndMode(DndFilter.PRIORITY),
                Action.SetTimer(1500, "番茄专注", skipUi = false),
                Action.Beep(BeepTone.CONFIRM, 220, 65),
                Action.Toast("已开启 25 分钟专注模式"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.DAILY,
        "整点喝水并清理旧提醒",
        "通知权限 · 白天每小时触发一次",
        Automation(
            name = "整点喝水提醒",
            description = "先清除简流旧通知，避免通知栏堆积，再发送最新提醒。",
            trigger = Trigger.Interval(minutes = 60),
            conditions = Conditions(timeWindowStart = "09:00", timeWindowEnd = "21:00"),
            actions = listOf(
                Action.CancelNotifications(),
                Action.Notify("喝水时间到了", "现在是 \${time}，起身活动一下并补充水分。"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.DAILY,
        "早晨语音简报与闹钟",
        "系统 TTS + 时钟 · 每日 07:30",
        Automation(
            name = "早晨语音简报",
            description = "读取电量与网络状态，语音播报并可按需补设出门闹钟。",
            trigger = Trigger.Daily(hour = 7, minute = 30, days = (1..7).toSet()),
            actions = listOf(
                Action.BatteryRead("bat", "chg"),
                Action.DeviceInfoRead("model", "os", "net", "vol"),
                Action.SetAlarm(8, 15, "准备出门", skipUi = false),
                Action.Say("早上好，当前电量百分之\${bat}，网络为\${net}"),
            ),
        ),
    ),

    // ---- 应用跳转 (6) ----
    WorkflowTemplate(
        TemplateCategory.APPS,
        "独立栈启动并先清后台",
        "无线调试/Root + 悬浮窗 · 手动运行",
        Automation(
            name = "独立栈启动应用",
            description = "先关闭旧实例，再以独立新任务栈启动指定应用（请替换为目标包名）。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.CloseApp("com.example.demo", CloseAppMethod.AUTO),
                Action.Wait(1),
                Action.LaunchApp("com.example.demo", launchMode = AppLaunchMode.NEW_TASK),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.APPS,
        "游戏前强杀并全新启动",
        "无线调试/Root + 音量 + 旋转 · 手动运行",
        Automation(
            name = "游戏准备模式",
            description = "强制停止旧进程、调整音量、开启旋转并清空任务栈重启。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.CloseApp("com.example.game", CloseAppMethod.WIRELESS_ADB),
                Action.MediaVolume(65),
                Action.ScreenRotation(true),
                Action.LaunchApp("com.example.game", launchMode = AppLaunchMode.CLEAR_TASK),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.APPS,
        "无痕独立栈快速打开",
        "后台需悬浮窗 · 不留在最近任务列表",
        Automation(
            name = "无痕打开应用",
            description = "启动后不出现在系统最近任务卡片中（请改为常用应用包名）。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.LaunchApp("com.example.tool", launchMode = AppLaunchMode.EXCLUDE_RECENTS),
                Action.Toast("已通过无痕独立栈打开"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.APPS,
        "直达 Wi-Fi 设置后回桌面",
        "后台需悬浮窗 · 系统设置跳转",
        Automation(
            name = "快速切网回桌面",
            description = "打开 Wi-Fi 设置页供手动切换，10 秒后自动返回系统桌面。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.OpenSystemSettings(SystemSettingsTarget.WIFI),
                Action.Wait(10),
                Action.GoHome(),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.APPS,
        "微信扫一扫快捷直达",
        "后台需悬浮窗 · 深度链接 URI",
        Automation(
            name = "一键微信扫一扫",
            description = "通过 DeepLink 直接跳到应用内指定页面，可按需修改为其他 Scheme。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.OpenDeepLink("weixin://dl/scan", "com.tencent.mm"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.APPS,
        "快捷打开网页与拨号盘",
        "后台需悬浮窗 · 无需通话权限",
        Automation(
            name = "网页与客服拨号",
            description = "演示 HTTPS 网页打开与预填号码拨号盘（仅打开拨号盘不直接拨出）。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.OpenUrl("https://www.example.com"),
                Action.Wait(3),
                Action.DialNumber("10086"),
            ),
        ),
    ),

    // ---- 设备屏幕 (6) ----
    WorkflowTemplate(
        TemplateCategory.DEVICE,
        "会议一键静音",
        "勿扰权限 · 手动运行，不访问网络",
        Automation(
            name = "会议静音模式",
            description = "切换静音、关闭媒体音量并弹出轻提示。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.RingerMode(RingerMode.SILENT),
                Action.MediaVolume(0),
                Action.Toast("已切换为会议静音模式"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.DEVICE,
        "夜间勿扰与护眼降亮",
        "勿扰 + 修改系统设置 · 夜间 22:00–07:00",
        Automation(
            name = "夜间护眼勿扰",
            description = "夜间充电时切换优先勿扰并降低亮度。",
            trigger = Trigger.DeviceEvent(EventKind.CHARGING_CONNECTED),
            conditions = Conditions(timeWindowStart = "22:00", timeWindowEnd = "07:00"),
            actions = listOf(
                Action.DndMode(DndFilter.PRIORITY),
                Action.ScreenBrightness(25),
                Action.Toast("已进入夜间勿扰与低亮度模式"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.DEVICE,
        "电池状态播报",
        "无需特殊权限 · 读取实时电量与充电状态",
        Automation(
            name = "实时电量播报",
            description = "读取当前电量并按是否充电弹出提示。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.BatteryRead("bat", "chg"),
                Action.Branch(
                    "chg",
                    "true",
                    listOf(Action.Toast("正在充电 · 当前电量 \${bat}%")),
                    listOf(Action.Toast("未充电 · 当前电量 \${bat}%")),
                ),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.DEVICE,
        "低电量自动省电护航",
        "修改系统设置 · 低电量事件触发",
        Automation(
            name = "低电量省电护航",
            description = "电量不足时关闭自动亮度、调低亮度与息屏时间，并发送提醒。",
            trigger = Trigger.DeviceEvent(EventKind.BATTERY_LOW),
            actions = listOf(
                Action.AutoBrightness(false),
                Action.ScreenBrightness(20),
                Action.ScreenTimeout(30),
                Action.Notify("已开启省电调整", "亮度已降至 20%，息屏时间设为 30 秒。"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.DEVICE,
        "应急手电筒与方向锁定",
        "闪光灯 + 修改系统设置 · 手动运行",
        Automation(
            name = "照明与锁屏方向",
            description = "切换手电筒并锁定屏幕方向，附带柔和提示音。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.Torch(TorchMode.TOGGLE),
                Action.ScreenRotation(false),
                Action.Beep(BeepTone.SOFT, 180, 50),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.DEVICE,
        "解锁后恢复自动亮度",
        "修改系统设置 · 屏幕解锁事件",
        Automation(
            name = "解锁恢复自动亮度",
            description = "每次解锁时重新启用自适应亮度与自动旋转。",
            trigger = Trigger.DeviceEvent(EventKind.USER_PRESENT),
            actions = listOf(
                Action.AutoBrightness(true),
                Action.ScreenRotation(true),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.DEVICE,
        "睡前深色省电并锁屏",
        "无线调试 ADB / Root · 一键晚安模式",
        Automation(
            name = "睡前晚安模式",
            description = "开启深色模式、省电与勿扰，关闭蓝牙并立即息屏锁屏。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.ToggleDarkMode(DarkModeSetting.NIGHT),
                Action.TogglePowerSaver(true),
                Action.ToggleBluetooth(false),
                Action.DndMode(DndFilter.PRIORITY),
                Action.GlobalKeyEvent(GlobalKeyAction.SLEEP),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.DEVICE,
        "出门切流量开定位与蓝牙",
        "无线调试 ADB / Root · 外出场景切换",
        Automation(
            name = "出门通勤模式",
            description = "关闭 Wi-Fi，开启移动数据、定位服务与蓝牙耳机连接。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.ToggleWifi(false),
                Action.ToggleMobileData(true),
                Action.ToggleLocation(true),
                Action.ToggleBluetooth(true),
                Action.Toast("已切换为外出通勤模式"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.DEVICE,
        "到家开 Wi-Fi 关流量与省电",
        "无线调试 ADB / Root · 回家场景切换",
        Automation(
            name = "回家舒适模式",
            description = "开启 Wi-Fi、关闭移动数据与省电，恢复浅色/跟随系统主题。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.ToggleWifi(true),
                Action.ToggleMobileData(false),
                Action.TogglePowerSaver(false),
                Action.ToggleDarkMode(DarkModeSetting.AUTO),
                Action.Toast("已切换为回家模式"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.DEVICE,
        "系统提速动画倍速 0.5x",
        "无线调试 ADB / Root · 系统键值预设",
        Automation(
            name = "动画提速 0.5x",
            description = "将全局动画与窗口动画缩放设为 0.5 倍，让界面切换更利落。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.SystemSettingWrite(SettingNamespace.GLOBAL, "animator_duration_scale", "0.5"),
                Action.SystemSettingWrite(SettingNamespace.GLOBAL, "window_animation_scale", "0.5"),
                Action.Toast("已将系统动画设为 0.5x"),
            ),
        ),
    ),

    // ---- 音频剪贴板 (5) ----
    WorkflowTemplate(
        TemplateCategory.MEDIA_CLIP,
        "插耳机自动调音量并续播",
        "耳机事件需要后台监听 · 无需敏感权限",
        Automation(
            name = "耳机自动播放",
            description = "插入有线耳机后将媒体音量调到安全范围 40% 并发送播放指令。",
            trigger = Trigger.DeviceEvent(EventKind.HEADSET_PLUGGED),
            actions = listOf(
                Action.StreamVolume(AudioStream.MEDIA, 40),
                Action.MediaControl(MediaCommand.PLAY_PAUSE),
                Action.Toast("已调节耳机音量至 40%"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.MEDIA_CLIP,
        "多通道音量一键恢复",
        "勿扰权限 · 退出静音/会议后恢复",
        Automation(
            name = "恢复标准音量",
            description = "关闭勿扰并同时恢复响铃、铃声/通知/闹钟通道音量。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.DndMode(DndFilter.ALL),
                Action.RingerMode(RingerMode.RINGING),
                Action.StreamVolume(AudioStream.RING, 70),
                Action.StreamVolume(AudioStream.NOTIFICATION, 60),
                Action.StreamVolume(AudioStream.ALARM, 85),
                Action.Beep(BeepTone.CONFIRM, 200, 70),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.MEDIA_CLIP,
        "剪贴板一键存档笔记",
        "前台焦点读取剪贴板 · 写入私有文件",
        Automation(
            name = "剪贴板存档",
            description = "读取当前剪贴板并带格式化时间戳追加写入私有笔记文件。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.ClipboardRead("clip"),
                Action.FormatDateTime("yyyy-MM-dd HH:mm:ss", 0, "ts"),
                Action.FileWrite("clip-notes.txt", "[\${ts}] \${clip}\n", append = true),
                Action.Toast("已追加到 clip-notes.txt"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.MEDIA_CLIP,
        "复制设备状态摘要",
        "无需特殊权限 · 读取机型/版本/网络/音量",
        Automation(
            name = "复制设备信息",
            description = "采集机型、Android 版本、网络类型和音量并写入剪贴板。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.DeviceInfoRead("model", "os", "net", "vol"),
                Action.BatteryRead("bat", "chg"),
                Action.ClipboardCopy("机型：\${model}\n系统：Android \${os}\n网络：\${net}\n电量：\${bat}%\n媒体音量：\${vol}%"),
                Action.Toast("已复制设备状态摘要"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.MEDIA_CLIP,
        "语音播报并系统分享状态",
        "系统 TTS + 后台需悬浮窗",
        Automation(
            name = "播报并分享状态",
            description = "读取时间、电量与 Wi-Fi 状态，朗读后打开系统分享面板。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.FormatDateTime("HH:mm", 0, "now"),
                Action.BatteryRead("bat", "chg"),
                Action.WifiRead("wifi"),
                Action.Say("当前时间\${now}，电量百分之\${bat}"),
                Action.ShareText("时间：\${now} · 电量：\${bat}% · Wi-Fi：\${wifi}", subject = "设备状态"),
            ),
        ),
    ),

    // ---- 流程逻辑 (5) ----
    WorkflowTemplate(
        TemplateCategory.FLOW,
        "变量与分支",
        "通知权限 · 本地变量，不访问网络",
        Automation(
            name = "变量分支示例",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.SetVariable("mood", "ready"),
                Action.Branch(
                    "mood",
                    "ready",
                    listOf(Action.Notify("准备好了", "条件成立，开始今天的计划。")),
                    listOf(Action.Notify("再准备一下", "条件不成立，先检查准备情况。")),
                ),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.FLOW,
        "循环倒计时提示",
        "无需特殊权限 · 展示循环与数学计算",
        Automation(
            name = "3 步倒计时",
            description = "演示循环、数学表达式和轻提示。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.Loop(
                    mode = LoopMode.COUNT,
                    count = 3,
                    variable = "step",
                    body = listOf(
                        Action.MathEval("4 - \${step}", "left"),
                        Action.Toast("还剩 \${left} 步"),
                        Action.Wait(1),
                    ),
                ),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.FLOW,
        "随机抽签与随机等待",
        "无需特殊权限 · 随机数与随机延迟",
        Automation(
            name = "随机抽签示例",
            description = "先随机等待 1–3 秒增加仪式感，再掷出 1–6 点数通知结果。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.WaitRandom(1, 3, "slept"),
                Action.RandomNumber(1, 6, "dice"),
                Action.Notify("抽签结果", "等待 \${slept} 秒后，掷出点数：\${dice}"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.FLOW,
        "等待电量达标后告警",
        "通知 + 振动硬件 · 最长等待 180 秒",
        Automation(
            name = "充电达标提醒",
            description = "每 5 秒轮询电量，达到 80% 后播放告警音、振动并通知。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.WaitUntil(
                    condition = DeviceCondition.BATTERY_AT_LEAST,
                    minimumBattery = 80,
                    intervalSeconds = 5,
                    timeoutSeconds = 180,
                    onTimeout = TimeoutBehavior.END,
                ),
                Action.Beep(BeepTone.ALERT, 300, 80),
                Action.Vibrate(500),
                Action.Notify("电量已达 80%", "可以拔掉充电器以保护电池健康。"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.FLOW,
        "列表遍历与提前跳出",
        "无需特殊权限 · 列表循环、分支与标签跳转",
        Automation(
            name = "列表搜索示例",
            description = "遍历多行列表，命中目标后跳出循环，并演示 Goto 标签跳转。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.Loop(
                    mode = LoopMode.LIST,
                    items = "喝水\n休息\n复盘",
                    variable = "item",
                    body = listOf(
                        Action.Branch(
                            variable = "item",
                            equals = "休息",
                            operator = BranchOperator.EQUALS,
                            ifTrue = listOf(
                                Action.Toast("命中「\${item}」，提前结束循环"),
                                Action.Stop(StopScope.LOOP),
                            ),
                            ifFalse = listOf(Action.Toast("检查项：\${item}")),
                        ),
                    ),
                ),
                Action.Goto("done"),
                Action.Toast("这段会被跳转跳过"),
                Action.Toast("流程结束", stepLabel = "done"),
            ),
        ),
    ),

    // ---- 数据文件 (5) ----
    WorkflowTemplate(
        TemplateCategory.DATA,
        "正则提取并存档笔记",
        "无需存储权限 · 私有沙箱文件写入",
        Automation(
            name = "提取编号并存档",
            description = "从文本中用正则提取编号并追加保存到私有笔记文件。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.SetVariable("raw", "单号 #TKT-2026 已确认"),
                Action.RegexExtract("\${raw}", "#(TKT-\\d+)", 1, "code"),
                Action.FileWrite("records.txt", "\${date} \${time} \${code}\n", append = true),
                Action.Toast("已记录 \${code}"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.DATA,
        "JSON 提取与文本处理",
        "无需特殊权限 · 路径解析与大写转换",
        Automation(
            name = "JSON 字段解析",
            description = "从 JSON 文本提取嵌套字段，去除空白并转为大写后通知。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.SetVariable("payload", "{\"data\":{\"items\":[{\"status\":\" ok \"}]}}"),
                Action.JsonExtract("\${payload}", "data.items[0].status", "raw_status"),
                Action.TextTransform("\${raw_status}", TextOperation.TRIM, saveAs = "trimmed"),
                Action.TextTransform("\${trimmed}", TextOperation.UPPERCASE, saveAs = "upper"),
                Action.Notify("JSON 解析完成", "最终状态：\${upper}"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.DATA,
        "数组清单追加与排序",
        "无需特殊权限 · 数组操作与拼接输出",
        Automation(
            name = "数组排序示例",
            description = "向变量数组依次追加元素、排序并拼接成易读文本。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.ArrayOp("todo", ArrayOperation.PUSH, value = "banana"),
                Action.ArrayOp("todo", ArrayOperation.PUSH, value = "apple"),
                Action.ArrayOp("todo", ArrayOperation.SORT),
                Action.ArrayOp("todo", ArrayOperation.JOIN, delimiter = " · ", saveAs = "summary"),
                Action.Notify("清单已排序", "\${summary}"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.DATA,
        "私有文件写入、读取与删除",
        "应用私有目录 · 完整文件生命周期",
        Automation(
            name = "临时笔记闭环",
            description = "演示写入临时文件、读回内容展示，再安全删除临时文件。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.FileWrite("temp-note.txt", "创建于 \${date} \${time_sec}", append = false),
                Action.FileRead("temp-note.txt", "content"),
                Action.Notify("已读取临时笔记", "\${content}"),
                Action.FileDelete("temp-note.txt"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.DATA,
        "时间偏移与变量清理",
        "无需特殊权限 · 局部与全局变量演示",
        Automation(
            name = "变量与时间偏移",
            description = "计算 1 小时后的时间，写入全局变量并演示局部/全局变量清理。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.FormatDateTime("yyyy-MM-dd HH:mm", 3600, "next_hour"),
                Action.SetGlobalVariable("last_next_hour", "\${next_hour}"),
                Action.Toast("一小时后：\${next_hour}"),
                Action.VariableClear("next_hour"),
                Action.ClearGlobalVariable("last_next_hour"),
            ),
        ),
    ),

    // ---- 网络状态 (4) ----
    WorkflowTemplate(
        TemplateCategory.NETWORK,
        "Wi-Fi 连接状态与机型通知",
        "网络事件需要后台监听 · 不读 SSID",
        Automation(
            name = "Wi-Fi 已连提醒",
            description = "连接 Wi-Fi 后复核状态与设备信息，并发送通知。",
            trigger = Trigger.DeviceEvent(EventKind.WIFI_CONNECTED),
            actions = listOf(
                Action.WifiRead("wifi"),
                Action.DeviceInfoRead("model", "os", "net", "vol"),
                Action.Branch(
                    "wifi",
                    "true",
                    listOf(Action.Notify("已连上 Wi-Fi", "\${model} 当前网络：\${net}")),
                    listOf(Action.Toast("当前未检测到 Wi-Fi")),
                ),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.NETWORK,
        "HTTPS GET 健康检查",
        "网络访问 · 请替换为你的 HTTPS 地址",
        Automation(
            name = "接口健康检查",
            description = "请求指定 HTTPS 接口并把响应结果写入通知。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.HttpRequest(url = "https://example.com/health", method = HttpMethod.GET, body = "", saveAs = "resp"),
                Action.Notify("接口检查完成", "响应内容：\${resp}"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.NETWORK,
        "HTTPS POST 上报设备摘要",
        "网络访问 · 含时间戳与电量信息",
        Automation(
            name = "Webhook 状态上报",
            description = "采集电量、Wi-Fi 与秒级时间戳并 POST 到自建 HTTPS Webhook。",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.BatteryRead("bat", "chg"),
                Action.WifiRead("wifi"),
                Action.FormatDateTime("EPOCH_S", 0, "ts"),
                Action.HttpRequest(
                    url = "https://example.com/webhook",
                    method = HttpMethod.POST,
                    body = "{\"ts\":\${ts},\"battery\":\${bat},\"wifi\":\${wifi}}",
                    saveAs = "resp",
                ),
                Action.Toast("上报完成"),
            ),
        ),
    ),
    WorkflowTemplate(
        TemplateCategory.NETWORK,
        "Wi-Fi 恢复自动清除旧提醒",
        "网络事件需要后台监听 · 无需位置权限",
        Automation(
            name = "联网清理旧提醒",
            description = "重新连上 Wi-Fi 时自动清除简流通知并轻声提示。",
            trigger = Trigger.DeviceEvent(EventKind.WIFI_CONNECTED),
            actions = listOf(
                Action.CancelNotifications(),
                Action.Beep(BeepTone.SOFT, 160, 50),
                Action.Toast("Wi-Fi 已恢复，旧提醒已清除"),
            ),
        ),
    ),
).also { catalog ->
    check(catalog.all { !it.automation.enabled && it.automation.validationErrors().isEmpty() }) {
        val bad = catalog.filter { it.automation.enabled || it.automation.validationErrors().isNotEmpty() }
            .joinToString { "${it.title}: ${it.automation.validationErrors()}" }
        "内置模板必须为有效的停用配置：$bad"
    }
    check(catalog.map { it.title }.distinct().size == catalog.size) { "内置模板标题存在重复" }
}

@Composable
internal fun TemplatesScreen(workspace: Workspace, onUse: (Automation) -> Unit, busy: Boolean, modifier: Modifier) {
    var categoryName by rememberSaveable { mutableStateOf(TemplateCategory.ALL.name) }
    val selectedCategory = TemplateCategory.valueOf(categoryName)
    val selectedIndex = TemplateCategory.entries.indexOf(selectedCategory)
    val categoryCounts = remember {
        val map = mutableMapOf(TemplateCategory.ALL to builtInTemplates.size)
        builtInTemplates.groupingBy { it.category }.eachCount().forEach { (cat, count) ->
            map[cat] = count
        }
        map
    }
    val disabled = remember(workspace.automations) { workspace.automations.filterNot { it.enabled } }

    Column(modifier.fillMaxSize()) {
        Column(Modifier.padding(start = AutoFlowSpace.ScreenX, end = AutoFlowSpace.ScreenX, top = AutoFlowSpace.ScreenTop)) {
            ScreenHeading("模板", "克隆为独立的停用副本，编辑后再保存。")
        }
        PrimaryScrollableTabRow(
            selectedTabIndex = selectedIndex,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.primary,
            edgePadding = 16.dp,
            divider = { AutoFlowDivider() },
            indicator = {
                TabRowDefaults.PrimaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(selectedIndex, matchContentSize = true),
                    height = 3.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            },
        ) {
            TemplateCategory.entries.forEach { category ->
                val selected = category == selectedCategory
                val count = categoryCounts[category] ?: 0
                Tab(
                    selected = selected,
                    onClick = { categoryName = category.name },
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(category.icon, null, modifier = Modifier.size(16.dp))
                            Text(
                                "${category.label} ($count)",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                )
            }
        }
        AnimatedContent(
            targetState = selectedCategory,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = {
                val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                val fastExitOffset = spring<IntOffset>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 750f)
                (fadeIn(AutoFlowMotion.ListFadeSpring) +
                    slideInHorizontally(AutoFlowMotion.PageOffsetSpring) { dir * it / 14 }) togetherWith
                    (fadeOut(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 750f)) +
                        slideOutHorizontally(fastExitOffset) { -dir * it / 18 })
            },
            label = "模板分类切换",
        ) { shownCategory ->
            val visibleTemplates = remember(shownCategory) {
                if (shownCategory == TemplateCategory.ALL) builtInTemplates else builtInTemplates.filter { it.category == shownCategory }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(visibleTemplates, key = { it.title }) { template ->
                    TemplateCard(
                        icon = template.category.icon,
                        title = template.title,
                        note = template.note,
                        automation = template.automation,
                        busy = busy,
                        onUse = onUse,
                        modifier = Modifier.animateItem(
                            fadeInSpec = AutoFlowMotion.ListFadeSpring,
                            placementSpec = AutoFlowMotion.ListPlacementSpring,
                            fadeOutSpec = AutoFlowMotion.ListFadeSpring,
                        ),
                    )
                }
                if (disabled.isNotEmpty() && shownCategory == TemplateCategory.ALL) {
                    item(key = "disabled-heading") { SectionGroupLabel("从已停用配置克隆") }
                    items(disabled, key = { "saved-${it.id}" }) { automation ->
                        TemplateCard(
                            icon = triggerIcon(automation.trigger),
                            title = automation.name,
                            note = "保留原配置 · 新副本默认停用",
                            automation = automation,
                            busy = busy,
                            onUse = onUse,
                            modifier = Modifier.animateItem(
                                fadeInSpec = AutoFlowMotion.ListFadeSpring,
                                placementSpec = AutoFlowMotion.ListPlacementSpring,
                                fadeOutSpec = AutoFlowMotion.ListFadeSpring,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TemplateCard(
    icon: ImageVector,
    title: String,
    note: String,
    automation: Automation,
    busy: Boolean,
    onUse: (Automation) -> Unit,
    modifier: Modifier = Modifier,
) {
    val previewLimit = 4
    val shownActions = remember(automation.actions) { automation.actions.take(previewLimit) }
    val hiddenCount = (automation.actions.size - previewLimit).coerceAtLeast(0)

    AutoFlowCard(modifier = modifier, contentPadding = AutoFlowSpace.CardPadding, verticalSpacing = AutoFlowSpace.CardGapCompact + 2.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBadge(
                icon = icon,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                size = 38.dp,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                ChipFlowRow(horizontalSpacing = 6.dp, verticalSpacing = 4.dp) {
                    StatusPill(automation.trigger.summary(), PillTone.NEUTRAL)
                    StatusPill("${automation.actions.size} 步", PillTone.ACCENT)
                }
            }
        }
        if (automation.description.isNotBlank()) {
            Text(
                automation.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                shownActions.forEachIndexed { index, action ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier.size(20.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "${index + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Text(action.label(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                    if (index < shownActions.lastIndex) {
                        Box(Modifier.padding(start = 9.dp).width(1.5.dp).height(5.dp).background(MaterialTheme.colorScheme.outlineVariant))
                    }
                }
                if (hiddenCount > 0) {
                    Text(
                        "其余 $hiddenCount 步将在编辑页完整展示…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp, start = 30.dp),
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(note, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FilledTonalButton(
                onClick = { onUse(automation) },
                enabled = !busy,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier.sizeIn(minHeight = 48.dp),
            ) {
                Text("使用模板")
            }
        }
    }
}

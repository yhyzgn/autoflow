# 默行（AutoFlow）：开发设计

## 1. 产品定位

默行是一款中文优先的原生 Android 自动化应用（`minSdk = 26`，`targetSdk = 36`），使用 **Kotlin 2.2**、**Jetpack Compose** 与 **Material 3** 构建。设计重点是：
- **诚实可诊断**：权限不足、条件不满足、外部副作用不可回滚时明确告知原因，绝不伪造成功。
- **隐私默认安全**：请求地址、正文、变量、响应及无线调试凭据不写入运行日志；备份导出默认支持脱敏模式。
- **模块职责清晰**：纯 Kotlin 核心规则与流程引擎位于 `:core`，Android 调度、存储、驱动与 Compose 界面位于 `:app`。

## 2. 架构与模块边界

```text
core/src/main/kotlin/dev/neo/autoflow/core/
  Models.kt                     自动化、触发器、66 类动作、运行记录与标签模型
  Validation.kt                 输入边界、安全校验与树深度/节点预算
  Schedule.kt                   单次 / 星期重复 / 锚定间隔触发计算
  WorkflowEngine.kt             纯 Kotlin 流程引擎（分支 / 循环 / 子任务 / 跳转 / guard）
  ActionGuard*.kt               六级布尔组合字面量 guard v2 解析与有界求值
  NumericCondition.kt           安全数值表达式与奇偶判断求值器
  DataTransformations.kt        数学、文本、数组、JSON、正则处理工具
  CanonicalWorkspace*.kt        workspace v2/v3 交换格式映射、校验与脱敏导出
  WorkflowXml*.kt               安全工作流 XML（禁用 DTD/外部实体）诊断与导入
  AppUpdate.kt                  SemVer 版本比较、渠道筛选、ABI 选包与 SHA-256 规则

app/src/main/kotlin/dev/neo/autoflow/
  MainActivity.kt               前台屏幕常亮与边缘到边缘 Compose 宿主
  runtime/
    AutoFlowGraph.kt            应用级状态图与操作门面
    StateStore.kt               应用私有原子文件持久化与 v1→v2 迁移
    AndroidScheduler.kt         AlarmManager / WorkManager 精确与普通调度
    AutomationWorker.kt         后台任务执行与修订版本取消语义
    PowerMonitorService.kt      动态设备事件前台监听服务（持续可见通知）
    PlatformDriver.kt           通用系统动作与权限回退驱动
    EnhancedActionDrivers.kt    应用启动/关闭、系统跳转、通知、文件与分享驱动
    PrivilegedSystemDrivers.kt  11 类系统开关与高权操作驱动
    PrivilegedShell.kt          无线调试 ADB / Root 统一执行入口
    WirelessAdbManager.kt       内置无线调试客户端（noBackupFilesDir 密钥隔离）
    WirelessAdbPairingReceiver.kt 通知栏 RemoteInput 6 位配对码接收器
    WirelessAdbTileService.kt   下拉控制中心快捷设置磁贴
    AppUpdateManager.kt         GitHub Releases 自动检查、下载、校验与 FileProvider 安装
  ui/
    AutoFlowApp.kt              四入口导航、M3 更新提醒红点/Snackbar 与可拖动 FAB
    AutomationScreens.kt        自动化首页与可展开任务卡片
    TemplatesScreen.kt          顶部吸顶分类 Tab 与 41 套场景模板
    LogsScreen.kt               运行记录与步骤明细
    SettingsScreen.kt           外观主题、权限就绪度、运行控制与数据管理
    UpdateAndAboutSection.kt    更新渠道、发布源配置、更新详情抽屉与关于/许可
    Editor*.kt                  完整 Compose 可视化编辑器与权限诊断
```

## 3. 调度、取消与存储语义

- **精确闹钟**：仅在 `canScheduleExactAlarms()` 满足（API 31+）或 API 26–30 上登记精确闹钟；权限不足时阻塞并提示，不静默降级为弹性计划。
- **补跑与中断**：尚未认领的过期 `AlarmTicket` 在启动/恢复/时间电源事件触发的 reconcile 中最多合并补跑一次；已被认领并记为 `RUNNING` 的流程在进程被杀后标记为 `INTERRUPTED`，不从头重放。
- **版本修订取消**：停用、删除、全局暂停或保存新 revision 会取消旧版本尚未完成的动作；已发出的通知、网络请求等外部副作用不可撤销。
- **原子持久化**：`StateStore` 通过原子文件写入与回滚保护确保损坏导入不会覆盖现有已保存配置。

## 4. 安全与隐私约束

- **工作流 XML 安全解析**：禁用 DTD、外部实体与外部 schema；单文件上限 1 MiB，节点/深度/字符数均有上限。
- **无线调试密钥**：RSA-2048 密钥与证书存储于 `noBackupFilesDir`，`backup_rules.xml` 与 `data_extraction_rules.xml` 同时排除 `file` 与 `sharedpref` 域，且 `allowBackup="false"`。
- **自动更新安全**：仅允许 `https://` 与受信任 GitHub 域名（含重定向逐跳校验）；下载产物支持 `SHA256SUMS.txt` / GitHub `digest` 校验；`FileProvider` 仅暴露 `cache/updates/` 子目录且 authority 使用 `${applicationId}.fileprovider` 兼容双包并存。

## 5. 双包并存与发布体系

- Debug：`dev.neo.autoflow.debug`（桌面名 `默行 Dev`，琥珀色图标，磁贴 `默行调试无线`）。
- Release：`dev.neo.autoflow`（桌面名 `默行`，蓝色图标，磁贴 `默行无线调试`）。
- CI/Release：`.github/workflows/ci.yml` 保障每次 PR/push 绿色构建；`.github/workflows/release.yml` 在推送 `v*` 标签时自动跑测试、签名打包 `arm64-v8a` / `armeabi-v7a` / `x86_64` / `x86` / `universal` 全 5 架构 APK、生成 `SHA256SUMS.txt` 与单文件 `.sha256` 校验并发布中英双语分类 Release Notes。

## 6. 回归边界

- 动作树限 200 节点、分支与循环合计嵌套 8 层；单次运行最多记录 200 步。
- “等待条件成立”单次最长 300 秒、总配置等待上限 420 秒、单次运行预算 8 分钟。
- Guard 工作预算共享 4,000,000 计算单位，超限明确失败并停止，不反转结果。

<p align="center">
  <img src="docs/assets/banner.jpg" alt="默行 · AutoFlow 概念主视觉" width="100%" />
</p>

<h1 align="center">默行 · AutoFlow</h1>

<p align="center">
  <strong>让重复的事，按自己的节奏发生。</strong><br/>
  原生 Android 自动化应用 · Kotlin 2.2 · Jetpack Compose · Material 3
</p>

<p align="center">
  <a href="https://developer.android.com/"><img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026--36)-3DDC84?logo=android&logoColor=white" alt="Android 8.0+" /></a>
  <a href="https://kotlinlang.org/"><img src="https://img.shields.io/badge/Kotlin-2.2.21-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin 2.2.21" /></a>
  <a href="https://developer.android.com/compose"><img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white" alt="Jetpack Compose Material 3" /></a>
  <a href="https://github.com/yhyzgn/autoflow/releases"><img src="https://img.shields.io/github/v/release/yhyzgn/autoflow?include_prereleases&label=Release" alt="Release" /></a>
  <a href="https://github.com/yhyzgn/autoflow/actions/workflows/ci.yml"><img src="https://github.com/yhyzgn/autoflow/actions/workflows/ci.yml/badge.svg" alt="CI" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache--2.0-blue.svg" alt="Apache-2.0 License" /></a>
</p>

---

## 界面一览

<p align="center">
  <img src="docs/assets/showcase-strip.png" alt="默行 界面四联屏展示：深色自动化首页、模板库、无线调试 ADB 与自动更新关于" width="100%" />
</p>

## 动态演示

<table>
  <tr>
    <td width="300" align="center" valign="middle">
      <img src="docs/assets/demo.gif" alt="默行 真机界面切换演示动图" width="260" />
    </td>
    <td valign="middle">
      <h3>现代、克制、诚实可诊断</h3>
      <ul>
        <li><b>深浅主题与多套配色</b>：默认跟随系统明暗，支持多套协调色板与弹性微交互。</li>
        <li><b>吸顶分类模板库</b>：41 套内置场景模板按 8 大分类组织，一键克隆为停用副本后再编辑。</li>
        <li><b>可拖动圆形 <code>+</code> 按钮</b>：带速度感知弹性吸边，软键盘弹出与收起期间不遮挡卡片。</li>
        <li><b>前台屏幕常亮</b>：默认开启且支持首页一键切换，不修改系统息屏超时。</li>
        <li><b>免 Root 无线调试 ADB</b>：Android 11+ 通知栏 6 位配对码直连，不打断系统配对弹窗。</li>
        <li><b>GitHub 自动更新</b>：稳定版 / 抢先版 / 开发版三渠道，底栏红点 + Snackbar + 底抽屉非打断提醒，自动匹配 ABI 并校验 SHA-256。</li>
      </ul>
    </td>
  </tr>
</table>

### 界面细节画廊

<table>
  <tr>
    <td align="center" width="25%">
      <a href="docs/assets/shot-dashboard-dark.png"><img src="docs/assets/shot-dashboard-dark.png" alt="自动化首页（深色）" width="100%" /></a><br/>
      <sub><b>自动化首页（深色）</b><br/>规则状态、筛选栏与可拖动 <code>+</code></sub>
    </td>
    <td align="center" width="25%">
      <a href="docs/assets/shot-templates.png"><img src="docs/assets/shot-templates.png" alt="分类模板库" width="100%" /></a><br/>
      <sub><b>分类模板库</b><br/>吸顶 Tab 与 41 套内置模板</sub>
    </td>
    <td align="center" width="25%">
      <a href="docs/assets/shot-wireless-adb.png"><img src="docs/assets/shot-wireless-adb.png" alt="无线调试与权限" width="100%" /></a><br/>
      <sub><b>无线调试与权限</b><br/>通知栏配对与权限就绪度</sub>
    </td>
    <td align="center" width="25%">
      <a href="docs/assets/shot-update-about.png"><img src="docs/assets/shot-update-about.png" alt="更新与关于" width="100%" /></a><br/>
      <sub><b>更新与关于</b><br/>多渠道更新、诊断复制与许可</sub>
    </td>
  </tr>
</table>

---

## 工作流架构

```mermaid
flowchart LR
    T["触发器<br/>定时 / 间隔 / 14 种设备事件 / 手动"] --> C["前置条件<br/>充电 / Wi-Fi / 电量"]
    C --> E["WorkflowEngine (:core)<br/>分支 / 循环 / 子任务 / Guard v2"]
    E --> D1["常规系统驱动<br/>通知 / 媒体 / 屏幕 / 文件 / HTTPS"]
    E --> D2["高权执行层<br/>无线调试 ADB / Root 回退"]
    D1 --> S["原子存储 & 脱敏日志<br/>StateStore / LogsScreen"]
    D2 --> S
```

---

## 核心特性

- **66 类真实动作 / 9 大分类**：
  - **应用与跳转**：启动应用（含 4 种任务栈模式）、关闭应用（无线调试 ADB 真强停 / Root 强停 / 清后台 / 强停页）、返回桌面、深度链接、打开网页、12 类系统设置跳转
  - **系统开关与高权**：Wi-Fi、蓝牙、移动数据、飞行模式、定位、深色模式、省电、NFC、系统按键 / 熄屏 / 截图 / 下拉栏、可逆冻结与启用应用、安全白名单系统键值写入
  - **流程与计时**：等待、随机等待、9 种运算符条件分支、循环、等待条件成立、子任务（`PerformTask`）、返回（`Return`）、标签跳转（`Goto`）、停止
  - **提醒与闹钟**：通知、清除默行通知、轻提示、振动、提示音、TTS 语音播报、创建系统闹钟 / 倒计时
  - **音量与媒体**：铃声模式（支持无线调试/Root 回退）、勿扰过滤级别、媒体音量、多通道音量、媒体控制
  - **屏幕与硬件**：屏幕亮度、自动亮度、息屏时间、屏幕自动旋转、手电筒
  - **剪贴板与通讯**：剪贴板读写、系统分享、打开拨号盘
  - **变量与计算**：局部 / 全局变量读写与清除、数学计算、随机数、格式化日期时间、7 种文本处理、8 种数组操作、JSON 路径提取、正则捕获提取
  - **文件与网络状态**：HTTPS 请求、电量 / Wi-Fi / 设备信息读取、应用私有文件写读删
  - 所有动作支持可选**步骤标签**、**出错后继续**（写入 `${err}` / `${errmsg}`）以及 **六级布尔组合字面量 guard**
- **41 套内置场景模板**：顶部吸顶分类 Tab（8 大分类），一键克隆为停用副本后再编辑保存
- **14 种设备事件与精确调度**：
  - 时间触发：单次（含秒）、星期重复（含秒）、锚定间隔（精确权限不足时不静默降级）
  - 设备事件：电源接入 / 断开、开机、屏幕关闭 / 点亮、解锁屏幕、Wi-Fi 网络连接 / 断开、低电量警告 / 恢复正常、有线耳机插入 / 拔出、飞行模式开启 / 关闭
- **免 Root 无线调试 ADB**：内置 `libadb-android:3.1.1` + `conscrypt-android:2.5.3` + `bcpkix-jdk15to18:1.81` 客户端，支持通知栏 `RemoteInput` 6 位配对码（不打断系统配对弹窗）、mDNS 自动发现、手动配对 / TCP 直连及下拉控制中心快捷磁贴；配对密钥保存在 `noBackupFilesDir`，不导出到备份或日志
- **GitHub Releases 自动更新与多渠道**：支持 **稳定版 / 抢先版 / 开发版** 切换、12 小时节流自动检查、ABI 智能选包、受信任 GitHub HTTPS 域名校验、SHA-256 校验与 Material 3 非打断式提醒

---

## Debug 与 Release 双包并存

开发包与正式包使用不同的 `applicationId` 与视觉标识，可直接同时安装在同一台设备上（数据、权限与无线调试密钥完全隔离）：

| 构建类型 | 包名 (`applicationId`) | 桌面名称 | 图标配色 | 快捷磁贴名称 |
| --- | --- | --- | --- | --- |
| Debug | `dev.neo.autoflow.debug` | 默行 Dev | 琥珀色 | 默行调试无线 |
| Release | `dev.neo.autoflow` | 默行 | 蓝色 | 默行无线调试 |

> **提示**：双包并存时，请避免在两套包中同时启用相同的定时或设备事件自动化，以免重复触发或互相覆盖系统设置。

---

## 开发与构建

### 环境要求
- JDK 21
- Android SDK Platform 36、Build Tools 36.1.0
- 最低支持：Android 8.0（API 26）；目标版本：Android 16（API 36）
- SDK 路径通过 `ANDROID_HOME` 或未提交的 `local.properties`（`sdk.dir=...`）指定

### 常用命令

```sh
# 运行核心 JVM 单元测试
./gradlew :core:test

# 运行 Lint 静态检查与构建 Debug 包
./gradlew :app:lintDebug :app:assembleDebug

# 安装 Debug 包到设备
adb install -r app/build/outputs/apk/debug/app-debug.apk

# 构建 Release 包（启用 R8 压缩与 ABI 分包）
./gradlew :app:assembleRelease
```

### 本地 Release 签名（可选）
创建**不会被 Git 追踪**的 `keystore.properties`（已加入 `.gitignore`），或通过环境变量传入：

```properties
storeFile=path/to/release.jks
storePassword=your_store_password
keyAlias=your_key_alias
keyPassword=your_key_password
```

未提供签名配置时，本地 `:app:assembleRelease` 会自动回退为 `-unsigned.apk`。

### 无线调试 ADB 配对（Android 11+ 免 Root）
1. 打开 **设置 → 无线调试 ADB → 通知栏配对（推荐）**（需先授予通知权限）。
2. 系统跳转至开发者选项后开启「无线调试 → 使用配对码配对设备」。
3. 下拉通知栏直接输入 6 位配对码发送，应用会通过 mDNS 自动完成配对与连接。
4. Android 8–10 无原生配对码：请先用电脑执行 `adb tcpip 5555`，再使用「手动配对 / 连接 → 直连 TCP 端口」。

---

## GitHub Actions 自动打包发布

仓库内置 [`.github/workflows/release.yml`](.github/workflows/release.yml) 与 [`.github/scripts/generate_release_notes.py`](.github/scripts/generate_release_notes.py)，推送 `v*` 标签（或手动触发 `workflow_dispatch`）时自动执行：
1. 运行 `:core:test` 与 `:app:lintDebug`
2. 构建带 R8 优化的 `arm64-v8a`、`armeabi-v7a`、`x86_64`、`x86`、`universal` 全常用架构 Release APK
3. 生成 `SHA256SUMS.txt` 汇总校验文件及每个 APK 对应的 `.apk.sha256` 校验文件
4. 自动按提交类型生成 **中英文分类更新日志** 并发布 GitHub Release（含 `-alpha` / `-beta` / `-rc` / `-dev` 的标签自动标记为 `prerelease`）

### 配置签名 Secrets
在 GitHub 仓库 **Settings → Secrets and variables → Actions** 中添加：
- `AUTOFLOW_KEYSTORE_BASE64`：`release.jks` 的 Base64 编码字符串
- `AUTOFLOW_KEYSTORE_PASSWORD`：Keystore 密码
- `AUTOFLOW_KEY_ALIAS`：密钥别名
- `AUTOFLOW_KEY_PASSWORD`：密钥密码

发布新版本：
```sh
git tag v0.1.0
git push origin v0.1.0
```

---

## 工程结构与文档

```text
core/                 纯 Kotlin：配置模型、验证、触发计算、流程引擎、更新规则
app/                  Android：原子存储、调度与事件监听、动作驱动、无线 ADB、Compose 界面
.github/workflows/    GitHub Actions CI 与 Release 自动发布工作流
docs/                 开发设计文档与 README 视觉资产
```

- [开发设计（DEVELOPMENT_DESIGN.md）](docs/DEVELOPMENT_DESIGN.md)
- [设计规范（DESIGN.md）](DESIGN.md)

---

## 运行时边界与已知限制

- 精确闹钟只约束触发请求，不保证 Worker 开始或动作完成的时间；权限不足时不改成弹性调度。
- 已持久化但尚未认领的过期 AlarmTicket，在启动、恢复或时钟 / 电源事件引发的 reconcile 中最多合并为一次补跑；已认领并记为 `RUNNING` 的进程中断会标记 `INTERRUPTED`，不重放动作。
- 设备事件监听仅在至少一个启用的非开机设备事件自动化且未全局暂停时运行；Doze、强停或厂商省电策略可能延迟或中断监听。
- “等待条件成立”单次最长等待 300 秒、配置总等待上限 420 秒、单次运行预算 8 分钟；暂不支持进程被杀后可恢复的长等待。
- 动作树限 200 个节点、分支与循环合计嵌套 8 层；每次运行最多记录 200 步。
- 动作条件支持纯文字 Equals / Not Equals / Matches / Not Matches、六级组合 guard v2 与数值条件；正则模式 `~R` / `!~R` 仍在规划中。
- 工作流 XML 导入目前支持 `Wait`（code 30）与 `Vibrate`（code 61），遇到未支持字段会明确拒绝并输出诊断。
- 请求地址、正文、变量、响应及无线调试凭据属于敏感数据，不写入运行日志或备份导出。

---

## 致谢与主要依赖

- [Kotlin](https://kotlinlang.org/) & [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines) / [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization)（Apache-2.0）
- [Jetpack Compose & Material 3](https://developer.android.com/compose) / [AndroidX](https://developer.android.com/jetpack/androidx)（Apache-2.0）
- [libadb-android](https://github.com/MuntashirAkon/libadb-android)（免 Root 本机无线调试 ADB 客户端）
- [Conscrypt](https://github.com/google/conscrypt)（Apache-2.0）
- [BouncyCastle](https://www.bouncycastle.org/)（MIT-style）

---

## 开源协议

本项目采用 **[Apache License 2.0](LICENSE)** 开源。

- 所有核心依赖（Kotlin、Jetpack Compose、Material 3、AndroidX、Conscrypt、kotlinx.serialization）均为 Apache-2.0 许可；
- `libadb-android` 采用 GPL-3.0-or-later / Apache-2.0 双许可（其包含一个 LGPL 间接依赖，二次商用打包分发时请自行核查合规义务）；
- `BouncyCastle` 采用 MIT-style（Bouncy Castle Licence）。

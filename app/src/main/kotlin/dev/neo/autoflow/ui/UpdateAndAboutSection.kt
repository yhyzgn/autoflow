package dev.neo.autoflow.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.neo.autoflow.BuildConfig
import dev.neo.autoflow.core.AppUpdateRules
import dev.neo.autoflow.core.UpdateChannel
import dev.neo.autoflow.runtime.AppUpdateManager
import dev.neo.autoflow.runtime.Sha256Verification
import dev.neo.autoflow.runtime.UpdatePhase
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val updateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

private fun formatCheckedTime(epochMillis: Long): String {
    if (epochMillis <= 0L) return "尚未检查"
    return Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(updateTimeFormatter)
}

@Composable
internal fun UpdateSettingsCard(
    busy: Boolean,
    permissionRevision: Int,
    openSettings: (Intent) -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(context, permissionRevision) { AppUpdateManager.ensureLoaded(context) }
    val state by AppUpdateManager.state.collectAsStateWithLifecycle()
    val canInstall = remember(context, permissionRevision) { AppUpdateManager.canRequestPackageInstalls(context) }
    var repoSheetOpen by rememberSaveable { mutableStateOf(false) }
    var releaseSheetOpen by rememberSaveable { mutableStateOf(false) }

    val (statusLabel, statusTone) = when (state.phase) {
        UpdatePhase.Idle -> if (state.repoSlug.isBlank()) "未配置源" to PillTone.NEUTRAL else "待检查" to PillTone.NEUTRAL
        UpdatePhase.Checking -> "检查中" to PillTone.ACCENT
        is UpdatePhase.UpToDate -> "已是最新" to PillTone.POSITIVE
        is UpdatePhase.Available -> "有新版本" to PillTone.ACCENT
        is UpdatePhase.Downloading -> "下载中" to PillTone.ACCENT
        is UpdatePhase.ReadyToInstall -> "待安装" to PillTone.POSITIVE
        is UpdatePhase.Error -> "检查失败" to PillTone.ERROR
    }

    AutoFlowCard(contentPadding = 16.dp, verticalSpacing = 14.dp) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IconBadge(
                icon = Icons.Default.SystemUpdate,
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.primary,
                size = 36.dp,
                iconSize = 18.dp,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("应用更新", style = MaterialTheme.typography.titleMedium)
                Text(
                    "当前 v${BuildConfig.VERSION_NAME} · 上次检查 ${formatCheckedTime(state.lastCheckedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusPill(statusLabel, statusTone, showDot = true)
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("更新渠道", style = MaterialTheme.typography.titleSmall)
            HorizontalFilterRail {
                UpdateChannel.entries.forEach { ch ->
                    AutoFlowChoiceChip(
                        selected = state.channel == ch,
                        onClick = { AppUpdateManager.setChannel(context, ch) },
                        label = ch.label,
                        enabled = !busy && state.phase !is UpdatePhase.Downloading,
                    )
                }
            }
            Text(
                state.channel.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        AutoFlowDivider()

        Row(
            Modifier
                .fillMaxWidth()
                .sizeIn(minHeight = 48.dp)
                .toggleable(
                    value = state.autoCheckEnabled,
                    enabled = !busy,
                    role = Role.Switch,
                    onValueChange = { AppUpdateManager.setAutoCheckEnabled(context, it) },
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("启动时自动检查更新", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "每 12 小时最多后台静默检查一次，发现新版不会强制打断。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(state.autoCheckEnabled, onCheckedChange = null, enabled = !busy)
        }

        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("GitHub 发布源", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        state.repoSlug.ifBlank { "未配置（CI 自动注入或手动填写 owner/repo）" },
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = if (state.repoSlug.isNotBlank()) FontFamily.Monospace else FontFamily.Default,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = { repoSheetOpen = true },
                    enabled = !busy && state.phase !is UpdatePhase.Downloading,
                    modifier = Modifier.sizeIn(minHeight = 40.dp),
                ) {
                    Icon(Icons.Default.Edit, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("配置")
                }
            }
        }

        if (BuildConfig.DEBUG) {
            Text(
                "提示：当前为开发版（${context.packageName}）。从 GitHub 下载的正式 Release 包（dev.neo.autoflow）会并存安装，不会覆盖当前开发包。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        when (val phase = state.phase) {
            UpdatePhase.Idle -> Unit
            UpdatePhase.Checking -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("正在查询 GitHub Releases…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            is UpdatePhase.UpToDate -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                    Text(
                        if (phase.latestTag != null) "当前已是该渠道最新版本（最新 ${phase.latestTag}）。" else "该渠道暂未发布可用版本。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            is UpdatePhase.Available -> {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("发现新版本 ${phase.release.tagName}", style = MaterialTheme.typography.titleSmall)
                            StatusPill(phase.release.effectiveChannel.label, PillTone.ACCENT)
                        }
                        if (phase.release.changelog.isNotBlank()) {
                            Text(
                                phase.release.changelog,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 8,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        phase.asset?.let { apk ->
                            ChipFlowRow(horizontalSpacing = 6.dp, verticalSpacing = 4.dp) {
                                StatusPill(apk.name, PillTone.NEUTRAL)
                                StatusPill(AppUpdateRules.formatBytes(apk.sizeBytes), PillTone.NEUTRAL)
                                if (phase.expectedSha256 != null) {
                                    StatusPill("含 SHA-256 校验", PillTone.POSITIVE)
                                }
                            }
                        } ?: Text(
                            "该 Release 中未找到可安装的 APK 文件，可前往发布页手动查看。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        ActionFlowRow {
                            phase.asset?.let { apk ->
                                Button(
                                    onClick = { AppUpdateManager.startDownload(context, phase.release, apk, phase.expectedSha256) },
                                    enabled = !busy,
                                    modifier = Modifier.sizeIn(minHeight = 48.dp),
                                ) {
                                    Icon(Icons.Default.Download, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("下载并安装")
                                }
                            }
                            OutlinedButton(
                                onClick = { releaseSheetOpen = true },
                                enabled = !busy,
                                modifier = Modifier.sizeIn(minHeight = 48.dp),
                            ) {
                                Text("查看详情")
                            }
                            TextButton(
                                onClick = {
                                    AppUpdateManager.skipVersion(context, phase.release.tagName)
                                    onMessage("已忽略 ${phase.release.tagName}（仍可手动重新检查）")
                                },
                                enabled = !busy,
                                modifier = Modifier.sizeIn(minHeight = 48.dp),
                            ) {
                                Text("忽略此版本")
                            }
                        }
                    }
                }
            }
            is UpdatePhase.Downloading -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val progress = if (phase.totalBytes > 0L) (phase.downloadedBytes.toFloat() / phase.totalBytes.toFloat()).coerceIn(0f, 1f) else -1f
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("正在下载 ${phase.asset.name}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(
                            if (progress >= 0f) "${(progress * 100).toInt()}%" else AppUpdateRules.formatBytes(phase.downloadedBytes),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    if (progress >= 0f) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${AppUpdateRules.formatBytes(phase.downloadedBytes)} / ${AppUpdateRules.formatBytes(phase.totalBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontFamily = FontFamily.Monospace,
                        )
                        TextButton(onClick = { AppUpdateManager.cancelDownload() }) { Text("取消下载") }
                    }
                }
            }
            is UpdatePhase.ReadyToInstall -> {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.VerifiedUser, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                            Text("${phase.release.tagName} 已下载就绪", style = MaterialTheme.typography.titleSmall)
                        }
                        ChipFlowRow(horizontalSpacing = 6.dp, verticalSpacing = 4.dp) {
                            StatusPill(AppUpdateRules.formatBytes(phase.asset.sizeBytes), PillTone.NEUTRAL)
                            StatusPill(
                                when (phase.verification) {
                                    Sha256Verification.VERIFIED -> "SHA-256 已校验"
                                    Sha256Verification.UNAVAILABLE -> "未提供校验和"
                                    Sha256Verification.NONE -> "未校验"
                                },
                                if (phase.verification == Sha256Verification.VERIFIED) PillTone.POSITIVE else PillTone.NEUTRAL,
                            )
                        }
                        if (phase.archivePackageName != null && phase.archivePackageName != context.packageName) {
                            Text(
                                "安装包名（${phase.archivePackageName}）与当前应用（${context.packageName}）不同，系统会作为独立应用安装。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        ActionFlowRow {
                            if (!canInstall) {
                                Button(
                                    onClick = { openSettings(AppUpdateManager.buildInstallPermissionIntent(context)) },
                                    modifier = Modifier.sizeIn(minHeight = 48.dp),
                                ) {
                                    Text("允许安装未知应用")
                                }
                            }
                            Button(
                                onClick = {
                                    AppUpdateManager.launchInstaller(context, phase.filePath)
                                        .onFailure { onMessage(it.message ?: "无法拉起系统安装器") }
                                },
                                enabled = canInstall,
                                modifier = Modifier.sizeIn(minHeight = 48.dp),
                            ) {
                                Icon(Icons.Default.InstallMobile, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("安装更新")
                            }
                        }
                    }
                }
            }
            is UpdatePhase.Error -> {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        phase.message,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }

        ActionFlowRow {
            OutlinedButton(
                onClick = { AppUpdateManager.checkForUpdates(context, manual = true) },
                enabled = !busy && state.phase !is UpdatePhase.Checking && state.phase !is UpdatePhase.Downloading,
                modifier = Modifier.sizeIn(minHeight = 48.dp),
            ) {
                Icon(Icons.Default.SystemUpdate, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("检查更新")
            }
            AppUpdateManager.buildReleasesPageUrl(state.repoSlug)?.let { url ->
                OutlinedButton(
                    onClick = { openSettings(Intent(Intent.ACTION_VIEW, Uri.parse(url))) },
                    enabled = !busy,
                    modifier = Modifier.sizeIn(minHeight = 48.dp),
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("历史版本")
                }
            }
        }
    }

    if (releaseSheetOpen) {
        UpdateReleaseBottomSheet(
            permissionRevision = permissionRevision,
            openSettings = openSettings,
            onMessage = onMessage,
            onDismiss = { releaseSheetOpen = false },
        )
    }

    if (repoSheetOpen) {
        RepoConfigBottomSheet(
            currentSlug = state.repoSlug,
            defaultSlug = BuildConfig.GITHUB_REPO,
            onDismiss = { repoSheetOpen = false },
            onSave = { next ->
                AppUpdateManager.setCustomRepo(context, next)
                    .onSuccess {
                        repoSheetOpen = false
                        onMessage(if (it.isBlank()) "已清除自定义仓库源" else "已更新发布源：$it")
                    }
                    .onFailure { onMessage(it.message ?: "仓库格式无效") }
            },
        )
    }
}

@Composable
internal fun AboutSettingsCard(
    busy: Boolean,
    permissionReadyCount: Int,
    permissionTotalCount: Int,
    automationCount: Int,
    enabledCount: Int,
    openSettings: (Intent) -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(context) { AppUpdateManager.ensureLoaded(context) }
    val state by AppUpdateManager.state.collectAsStateWithLifecycle()
    var licensesOpen by rememberSaveable { mutableStateOf(false) }

    AutoFlowCard(contentPadding = 16.dp, verticalSpacing = 14.dp) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconBadge(
                icon = Icons.Default.Bolt,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                size = 44.dp,
                iconSize = 22.dp,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("简流 · AutoFlow", style = MaterialTheme.typography.titleMedium)
                Text(
                    "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · ${if (BuildConfig.DEBUG) "Debug" else "Release"}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusPill(Build.SUPPORTED_ABIS.firstOrNull() ?: "universal", PillTone.NEUTRAL)
        }

        ChipFlowRow(horizontalSpacing = 6.dp, verticalSpacing = 6.dp) {
            StatusPill("66 类动作 / 9 分类", PillTone.ACCENT)
            StatusPill("${builtInTemplates.size} 套模板", PillTone.POSITIVE)
            StatusPill("14 种设备事件", PillTone.NEUTRAL)
            StatusPill("Android 8.0+", PillTone.NEUTRAL)
        }

        Text(
            "原生 Kotlin + Jetpack Compose + Material 3 构建。所有配置、变量与无线调试凭据仅存储在当前应用沙箱中。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        ActionFlowRow {
            OutlinedButton(
                onClick = {
                    val text = AppUpdateManager.buildDiagnosticsText(
                        context = context,
                        permissionReadyCount = permissionReadyCount,
                        permissionTotalCount = permissionTotalCount,
                        automationCount = automationCount,
                        enabledCount = enabledCount,
                    )
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("AutoFlow Diagnostics", text))
                    onMessage("已复制脱敏诊断信息（不含密钥或变量）")
                },
                enabled = !busy,
                modifier = Modifier.sizeIn(minHeight = 48.dp),
            ) {
                Icon(Icons.Default.ContentCopy, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("复制诊断信息")
            }
            OutlinedButton(
                onClick = { licensesOpen = true },
                enabled = !busy,
                modifier = Modifier.sizeIn(minHeight = 48.dp),
            ) {
                Icon(Icons.Default.Policy, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("开源许可说明")
            }
            OutlinedButton(
                onClick = {
                    val freed = AppUpdateManager.clearCache(context)
                    onMessage(if (freed > 0L) "已清理更新缓存（释放 ${AppUpdateRules.formatBytes(freed)}）" else "暂无可清理的更新缓存")
                },
                enabled = !busy,
                modifier = Modifier.sizeIn(minHeight = 48.dp),
            ) {
                Icon(Icons.Default.DeleteSweep, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (state.cacheBytes > 0L) "清理缓存 (${AppUpdateRules.formatBytes(state.cacheBytes)})" else "清理更新缓存")
            }
            AppUpdateManager.buildRepoPageUrl(state.repoSlug)?.let { repoUrl ->
                OutlinedButton(
                    onClick = { openSettings(Intent(Intent.ACTION_VIEW, Uri.parse(repoUrl))) },
                    enabled = !busy,
                    modifier = Modifier.sizeIn(minHeight = 48.dp),
                ) {
                    Icon(Icons.Default.Info, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("GitHub 主页")
                }
            }
        }
    }

    if (licensesOpen) {
        OpenSourceLicensesSheet(onDismiss = { licensesOpen = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UpdateReleaseBottomSheet(
    permissionRevision: Int,
    openSettings: (Intent) -> Unit,
    onMessage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val state by AppUpdateManager.state.collectAsStateWithLifecycle()
    val canInstall = remember(context, permissionRevision) { AppUpdateManager.canRequestPackageInstalls(context) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val release = when (val phase = state.phase) {
        is UpdatePhase.Available -> phase.release
        is UpdatePhase.Downloading -> phase.release
        is UpdatePhase.ReadyToInstall -> phase.release
        else -> null
    }
    if (release == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val publishedDate = remember(release.publishedAt) {
        runCatching {
            Instant.parse(release.publishedAt).atZone(ZoneId.systemDefault()).format(updateTimeFormatter)
        }.getOrElse { release.publishedAt.take(10) }
    }
    val cleanChangelog = remember(release.changelog) {
        formatReleaseNotes(release.changelog)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconBadge(
                    icon = Icons.Default.SystemUpdate,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    size = 44.dp,
                    iconSize = 22.dp,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        if (state.phase is UpdatePhase.ReadyToInstall) "更新已就绪" else "发现新版本",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        "v${BuildConfig.VERSION_NAME} → ${release.tagName}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "关闭更新提示") }
            }

            ChipFlowRow(horizontalSpacing = 6.dp, verticalSpacing = 6.dp) {
                StatusPill(release.effectiveChannel.label, PillTone.ACCENT, showDot = true)
                if (publishedDate.isNotBlank()) StatusPill("发布于 $publishedDate", PillTone.NEUTRAL)
                when (val phase = state.phase) {
                    is UpdatePhase.Available -> {
                        phase.asset?.let { StatusPill(AppUpdateRules.formatBytes(it.sizeBytes), PillTone.NEUTRAL) }
                        if (phase.expectedSha256 != null) StatusPill("SHA-256 校验", PillTone.POSITIVE)
                    }
                    is UpdatePhase.ReadyToInstall -> {
                        StatusPill(AppUpdateRules.formatBytes(phase.asset.sizeBytes), PillTone.NEUTRAL)
                        StatusPill(
                            if (phase.verification == Sha256Verification.VERIFIED) "SHA-256 已校验" else "未提供校验和",
                            if (phase.verification == Sha256Verification.VERIFIED) PillTone.POSITIVE else PillTone.NEUTRAL,
                        )
                    }
                    else -> Unit
                }
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("更新内容", style = MaterialTheme.typography.titleSmall)
                    Text(
                        cleanChangelog.ifBlank { "此版本未附带更新说明，可前往 GitHub 发布页查看完整提交记录。" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (BuildConfig.DEBUG) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "当前运行的是开发版（${context.packageName}），安装正式 Release 包时系统会作为独立应用并存。",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }

            when (val phase = state.phase) {
                is UpdatePhase.Downloading -> {
                    val progress = if (phase.totalBytes > 0L) (phase.downloadedBytes.toFloat() / phase.totalBytes.toFloat()).coerceIn(0f, 1f) else -1f
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("正在下载 ${phase.asset.name}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(
                                if (progress >= 0f) "${(progress * 100).toInt()}%" else AppUpdateRules.formatBytes(phase.downloadedBytes),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        if (progress >= 0f) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            )
                        }
                        Text(
                            "关闭此面板不会中断下载；完成后可随时在“设置 → 应用更新”中安装。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        ActionFlowRow {
                            OutlinedButton(onClick = { AppUpdateManager.cancelDownload() }, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                                Text("取消下载")
                            }
                            TextButton(onClick = onDismiss, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                                Text("后台下载")
                            }
                        }
                    }
                }
                is UpdatePhase.ReadyToInstall -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!canInstall) {
                            Text(
                                "需要允许本应用“安装未知应用”权限后，才能拉起系统安装器完成更新。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        ActionFlowRow {
                            if (!canInstall) {
                                Button(
                                    onClick = { openSettings(AppUpdateManager.buildInstallPermissionIntent(context)) },
                                    modifier = Modifier.sizeIn(minHeight = 48.dp),
                                ) {
                                    Text("去授权安装")
                                }
                            } else {
                                Button(
                                    onClick = {
                                        AppUpdateManager.launchInstaller(context, phase.filePath)
                                            .onFailure { onMessage(it.message ?: "无法拉起系统安装器") }
                                    },
                                    modifier = Modifier.sizeIn(minHeight = 48.dp),
                                ) {
                                    Icon(Icons.Default.InstallMobile, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("立即安装")
                                }
                            }
                            TextButton(
                                onClick = {
                                    AppUpdateManager.dismissPromptForSession(release.tagName)
                                    onDismiss()
                                },
                                modifier = Modifier.sizeIn(minHeight = 48.dp),
                            ) {
                                Text("稍后")
                            }
                        }
                    }
                }
                is UpdatePhase.Available -> {
                    ActionFlowRow {
                        phase.asset?.let { apk ->
                            Button(
                                onClick = { AppUpdateManager.startDownload(context, phase.release, apk, phase.expectedSha256) },
                                modifier = Modifier.sizeIn(minHeight = 48.dp),
                            ) {
                                Icon(Icons.Default.Download, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("下载并安装")
                            }
                        }
                        if (release.htmlUrl.startsWith("https://")) {
                            OutlinedButton(
                                onClick = { openSettings(Intent(Intent.ACTION_VIEW, Uri.parse(release.htmlUrl))) },
                                modifier = Modifier.sizeIn(minHeight = 48.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("发布页")
                            }
                        }
                        TextButton(
                            onClick = {
                                AppUpdateManager.dismissPromptForSession(release.tagName)
                                onDismiss()
                            },
                            modifier = Modifier.sizeIn(minHeight = 48.dp),
                        ) {
                            Text("稍后")
                        }
                        TextButton(
                            onClick = {
                                AppUpdateManager.skipVersion(context, release.tagName)
                                onMessage("已忽略 ${release.tagName}（仍可在设置中手动检查）")
                                onDismiss()
                            },
                            modifier = Modifier.sizeIn(minHeight = 48.dp),
                        ) {
                            Text("忽略此版本")
                        }
                    }
                }
                else -> Unit
            }
        }
    }
}

private fun formatReleaseNotes(raw: String): String =
    raw.lineSequence()
        .map { line ->
            val trimmed = line.trim()
            when {
                trimmed.startsWith("### ") -> trimmed.removePrefix("### ")
                trimmed.startsWith("## ") -> trimmed.removePrefix("## ")
                trimmed.startsWith("# ") -> trimmed.removePrefix("# ")
                trimmed.startsWith("- ") -> "• ${trimmed.removePrefix("- ")}"
                trimmed.startsWith("* ") -> "• ${trimmed.removePrefix("* ")}"
                else -> trimmed
            }
        }
        .joinToString("\n")
        .trim()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RepoConfigBottomSheet(
    currentSlug: String,
    defaultSlug: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var text by rememberSaveable { mutableStateOf(currentSlug) }
    val preview = AppUpdateRules.validateRepoSlug(text)
    val invalid = text.isNotBlank() && preview == null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("配置 GitHub 发布源", style = MaterialTheme.typography.titleLarge)
                    Text("仅支持从受信任的 GitHub HTTPS 地址拉取更新", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "关闭发布源面板") }
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("仓库路径（owner/repo）") },
                placeholder = { Text("例如 yhyzgn/autoflow") },
                singleLine = true,
                isError = invalid,
                supportingText = {
                    Text(
                        when {
                            invalid -> "请输入有效的 owner/repo 或 GitHub 仓库链接"
                            preview != null -> "将请求 https://api.github.com/repos/$preview/releases"
                            defaultSlug.isNotBlank() -> "留空可恢复默认源：$defaultSlug"
                            else -> "留空将关闭更新检查"
                        },
                    )
                },
                modifier = Modifier.fillMaxWidth().bringIntoViewOnIme(),
            )
            ActionFlowRow {
                Button(
                    onClick = { onSave(text) },
                    enabled = !invalid,
                    modifier = Modifier.sizeIn(minHeight = 48.dp),
                ) {
                    Text("保存发布源")
                }
                if (currentSlug.isNotBlank()) {
                    OutlinedButton(
                        onClick = { onSave("") },
                        modifier = Modifier.sizeIn(minHeight = 48.dp),
                    ) {
                        Text(if (defaultSlug.isNotBlank()) "恢复默认" else "清空")
                    }
                }
            }
        }
    }
}

private data class LicenseEntry(val name: String, val version: String, val license: String, val purpose: String)

private val openSourceEntries = listOf(
    LicenseEntry("Kotlin & Coroutines", "2.2.21 / 1.10.2", "Apache-2.0", "语言与异步协程框架"),
    LicenseEntry("Jetpack Compose & Material 3", "BOM 2025.10.01", "Apache-2.0", "声明式原生界面与主题组件"),
    LicenseEntry("AndroidX WorkManager / Core / Lifecycle", "2.10.5 / 1.17.0 / 2.9.4", "Apache-2.0", "后台调度、兼容 API 与生命周期"),
    LicenseEntry("kotlinx.serialization", "1.9.0", "Apache-2.0", "配置与交换格式序列化"),
    LicenseEntry("libadb-android", "3.1.1", "GPL-3.0 / Apache-2.0", "免 Root 本机无线调试 ADB 客户端"),
    LicenseEntry("Conscrypt", "2.5.3", "Apache-2.0", "TLS 协议栈支持"),
    LicenseEntry("BouncyCastle (bcpkix)", "1.81", "MIT-style", "X.509 证书与密钥生成"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OpenSourceLicensesSheet(onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("开源许可说明", style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "关闭许可说明") }
            }
            Text(
                "简流 · AutoFlow 基于以下开源组件构建，感谢各位维护者。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            openSourceEntries.forEach { entry ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(entry.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            StatusPill(entry.license, PillTone.NEUTRAL)
                        }
                        Text("${entry.version} · ${entry.purpose}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

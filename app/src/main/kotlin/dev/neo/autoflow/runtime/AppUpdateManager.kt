package dev.neo.autoflow.runtime

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import dev.neo.autoflow.BuildConfig
import dev.neo.autoflow.core.AppReleaseInfo
import dev.neo.autoflow.core.AppUpdateRules
import dev.neo.autoflow.core.ReleaseAsset
import dev.neo.autoflow.core.SemanticVersion
import dev.neo.autoflow.core.UpdateChannel
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import androidx.core.content.FileProvider

enum class Sha256Verification {
    NONE,
    VERIFIED,
    UNAVAILABLE,
}

sealed interface UpdatePhase {
    data object Idle : UpdatePhase
    data object Checking : UpdatePhase
    data class UpToDate(val latestTag: String?) : UpdatePhase
    data class Available(
        val release: AppReleaseInfo,
        val asset: ReleaseAsset?,
        val expectedSha256: String?,
        val skipped: Boolean,
    ) : UpdatePhase
    data class Downloading(
        val release: AppReleaseInfo,
        val asset: ReleaseAsset,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdatePhase
    data class ReadyToInstall(
        val release: AppReleaseInfo,
        val asset: ReleaseAsset,
        val filePath: String,
        val verification: Sha256Verification,
        val archivePackageName: String?,
    ) : UpdatePhase
    data class Error(val message: String) : UpdatePhase
}

data class UpdateSettingsState(
    val channel: UpdateChannel = UpdateChannel.STABLE,
    val autoCheckEnabled: Boolean = true,
    val repoSlug: String = "",
    val lastCheckedAt: Long = 0L,
    val skippedTag: String? = null,
    val sessionDismissedTag: String? = null,
    val cacheBytes: Long = 0L,
    val phase: UpdatePhase = UpdatePhase.Idle,
) {
    val hasUpdateBadge: Boolean
        get() = when (val current = phase) {
            is UpdatePhase.Available -> !current.skipped && current.release.tagName != skippedTag
            is UpdatePhase.ReadyToInstall -> true
            else -> false
        }

    val pendingPromptTag: String?
        get() = when (val current = phase) {
            is UpdatePhase.Available -> current.release.tagName.takeIf {
                !current.skipped && it != skippedTag && it != sessionDismissedTag
            }
            is UpdatePhase.ReadyToInstall -> current.release.tagName.takeIf { it != sessionDismissedTag }
            else -> null
        }
}

object AppUpdateManager {
    private const val PREFS_NAME = "autoflow_updates"
    private const val KEY_CHANNEL = "channel"
    private const val KEY_AUTO_CHECK = "auto_check_enabled"
    private const val KEY_LAST_CHECKED = "last_checked_at"
    private const val KEY_SKIPPED_TAG = "skipped_tag"
    private const val AUTO_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val MAX_REDIRECTS = 5
    private const val MAX_JSON_BYTES = 2 * 1024 * 1024
    private const val MAX_APK_BYTES = 200L * 1024L * 1024L
    private const val UPDATE_CACHE_DIR = "updates"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow(UpdateSettingsState())
    val state: StateFlow<UpdateSettingsState> = _state.asStateFlow()

    @Volatile private var loaded = false
    @Volatile private var checkJob: Job? = null
    @Volatile private var downloadJob: Job? = null

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun updatesDir(context: Context): File =
        File(context.applicationContext.cacheDir, UPDATE_CACHE_DIR).apply { mkdirs() }

    private fun defaultRepo(): String = AppUpdateRules.validateRepoSlug(BuildConfig.GITHUB_REPO).orEmpty()

    private fun cacheSizeBytes(context: Context): Long {
        val dir = File(context.applicationContext.cacheDir, UPDATE_CACHE_DIR)
        if (!dir.exists()) return 0L
        return dir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
    }

    fun ensureLoaded(context: Context) {
        if (loaded) {
            cleanupInstalledCache(context)
            refreshCacheSize(context)
            return
        }
        synchronized(this) {
            if (loaded) return
            val p = prefs(context)
            val savedChannel = p.getString(KEY_CHANNEL, null)
                ?.let { runCatching { UpdateChannel.valueOf(it) }.getOrNull() }
                ?: UpdateChannel.STABLE
            _state.value = UpdateSettingsState(
                channel = savedChannel,
                autoCheckEnabled = p.getBoolean(KEY_AUTO_CHECK, true),
                repoSlug = defaultRepo(),
                lastCheckedAt = p.getLong(KEY_LAST_CHECKED, 0L),
                skippedTag = p.getString(KEY_SKIPPED_TAG, null),
                cacheBytes = cacheSizeBytes(context),
            )
            loaded = true
        }
        cleanupInstalledCache(context)
    }

    fun cleanupInstalledCache(context: Context) {
        val dir = File(context.applicationContext.cacheDir, UPDATE_CACHE_DIR)
        if (!dir.exists()) return
        val currentVersion = SemanticVersion.parse(BuildConfig.VERSION_NAME) ?: return
        val pm = context.applicationContext.packageManager
        var removedAny = false
        dir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            if (file.name.endsWith(".part")) return@forEach
            if (!file.name.endsWith(".apk")) return@forEach
            val info = runCatching {
                if (Build.VERSION.SDK_INT >= 33) {
                    pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(0))
                } else {
                    legacyArchiveInfo(pm, file.absolutePath)
                }
            }.getOrNull() ?: return@forEach
            if (info.packageName == context.packageName) {
                val apkVersion = info.versionName?.let { SemanticVersion.parse(it) }
                if (apkVersion != null && apkVersion <= currentVersion && file.delete()) {
                    removedAny = true
                }
            }
        }
        if (removedAny) {
            _state.update { current ->
                val nextPhase = when (val phase = current.phase) {
                    is UpdatePhase.ReadyToInstall -> {
                        if (!File(phase.filePath).exists()) UpdatePhase.Idle else phase
                    }
                    else -> current.phase
                }
                current.copy(cacheBytes = cacheSizeBytes(context), phase = nextPhase)
            }
        }
    }

    fun refreshCacheSize(context: Context) {
        val bytes = cacheSizeBytes(context)
        _state.update { it.copy(cacheBytes = bytes) }
    }

    fun setChannel(context: Context, channel: UpdateChannel) {
        ensureLoaded(context)
        prefs(context).edit().putString(KEY_CHANNEL, channel.name).apply()
        _state.update { it.copy(channel = channel, phase = UpdatePhase.Idle) }
    }

    fun setAutoCheckEnabled(context: Context, enabled: Boolean) {
        ensureLoaded(context)
        prefs(context).edit().putBoolean(KEY_AUTO_CHECK, enabled).apply()
        _state.update { it.copy(autoCheckEnabled = enabled) }
    }

    fun skipVersion(context: Context, tagName: String) {
        ensureLoaded(context)
        prefs(context).edit().putString(KEY_SKIPPED_TAG, tagName).apply()
        _state.update { current ->
            val updatedPhase = when (val phase = current.phase) {
                is UpdatePhase.Available -> if (phase.release.tagName == tagName) phase.copy(skipped = true) else phase
                else -> phase
            }
            current.copy(skippedTag = tagName, sessionDismissedTag = tagName, phase = updatedPhase)
        }
    }

    fun dismissPromptForSession(tagName: String) {
        _state.update { it.copy(sessionDismissedTag = tagName) }
    }

    fun clearCache(context: Context): Long {
        ensureLoaded(context)
        val dir = File(context.applicationContext.cacheDir, UPDATE_CACHE_DIR)
        var removedBytes = 0L
        dir.listFiles()?.forEach { file ->
            if (file.isFile) {
                val len = file.length()
                if (file.delete()) removedBytes += len
            }
        }
        _state.update { current ->
            val nextPhase = if (current.phase is UpdatePhase.ReadyToInstall) UpdatePhase.Idle else current.phase
            current.copy(cacheBytes = cacheSizeBytes(context), phase = nextPhase)
        }
        return removedBytes
    }

    fun autoCheckIfDue(context: Context) {
        ensureLoaded(context)
        val snapshot = _state.value
        if (!snapshot.autoCheckEnabled || snapshot.repoSlug.isBlank()) return
        val now = System.currentTimeMillis()
        if (snapshot.lastCheckedAt > 0L && now - snapshot.lastCheckedAt < AUTO_CHECK_INTERVAL_MS) return
        checkForUpdates(context, manual = false)
    }

    fun checkForUpdates(context: Context, manual: Boolean = true) {
        ensureLoaded(context)
        val appContext = context.applicationContext
        val snapshot = _state.value
        val repo = snapshot.repoSlug
        if (repo.isBlank()) {
            if (manual) {
                _state.update {
                    it.copy(phase = UpdatePhase.Error("当前构建未内置 GitHub 仓库源，无法检查更新。"))
                }
            }
            return
        }
        if (downloadJob?.isActive == true) return
        checkJob?.cancel()
        checkJob = scope.launch {
            _state.update { it.copy(phase = UpdatePhase.Checking) }
            try {
                val apiUrl = "https://api.github.com/repos/$repo/releases?per_page=20"
                val rawBody = httpGetText(apiUrl)
                val releases = parseGitHubReleases(rawBody)
                val now = System.currentTimeMillis()
                prefs(appContext).edit().putLong(KEY_LAST_CHECKED, now).apply()
                val latest = AppUpdateRules.selectLatestRelease(releases, _state.value.channel)
                if (latest == null) {
                    _state.update { it.copy(lastCheckedAt = now, phase = UpdatePhase.UpToDate(null)) }
                    return@launch
                }
                val parsedLatest = latest.parsedVersion
                val isNewer = parsedLatest?.isNewerThan(BuildConfig.VERSION_NAME) ?: false
                if (!isNewer) {
                    _state.update { it.copy(lastCheckedAt = now, phase = UpdatePhase.UpToDate(latest.tagName)) }
                    return@launch
                }
                val isSkipped = !manual && _state.value.skippedTag == latest.tagName
                if (isSkipped) {
                    _state.update { it.copy(lastCheckedAt = now, phase = UpdatePhase.UpToDate(latest.tagName)) }
                    return@launch
                }
                val bestApk = AppUpdateRules.selectBestApkAsset(latest.assets, Build.SUPPORTED_ABIS.toList())
                val expectedSha = bestApk?.let { apk ->
                    AppUpdateRules.normalizeSha256(apk.sha256) ?: fetchSha256FromSidecar(latest.assets, apk.name)
                }
                _state.update {
                    it.copy(
                        lastCheckedAt = now,
                        phase = UpdatePhase.Available(
                            release = latest,
                            asset = bestApk,
                            expectedSha256 = expectedSha,
                            skipped = _state.value.skippedTag == latest.tagName,
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                if (manual) {
                    _state.update {
                        it.copy(phase = UpdatePhase.Error(error.message ?: "检查更新失败，请稍后重试。"))
                    }
                } else {
                    _state.update {
                        if (it.phase is UpdatePhase.Checking) it.copy(phase = UpdatePhase.Idle) else it
                    }
                }
            }
        }
    }

    fun startDownload(context: Context, release: AppReleaseInfo, asset: ReleaseAsset, expectedSha256: String?) {
        ensureLoaded(context)
        val appContext = context.applicationContext
        if (!AppUpdateRules.isTrustedHttpsUrl(asset.downloadUrl)) {
            _state.update { it.copy(phase = UpdatePhase.Error("下载链接不是受信任的 GitHub HTTPS 地址，已拒绝下载。")) }
            return
        }
        if (asset.sizeBytes > MAX_APK_BYTES) {
            _state.update { it.copy(phase = UpdatePhase.Error("安装包体积异常（超过 200 MiB），已取消下载。")) }
            return
        }
        downloadJob?.cancel()
        downloadJob = scope.launch {
            val safeName = asset.name.replace(Regex("""[^A-Za-z0-9._-]"""), "_").take(120).ifEmpty { "autoflow-update.apk" }
            val dir = updatesDir(appContext)
            dir.listFiles()?.forEach { old -> if (old.isFile) old.delete() }
            val target = File(dir, safeName)
            val part = File(dir, "$safeName.part")
            _state.update {
                it.copy(
                    cacheBytes = 0L,
                    phase = UpdatePhase.Downloading(release, asset, 0L, asset.sizeBytes),
                )
            }
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                val totalExpected = downloadFileWithRedirects(
                    urlString = asset.downloadUrl,
                    outputFile = part,
                    digest = digest,
                    hintTotalBytes = asset.sizeBytes,
                ) { downloaded, total ->
                    _state.update {
                        it.copy(phase = UpdatePhase.Downloading(release, asset, downloaded, total))
                    }
                }
                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                val normalizedExpected = AppUpdateRules.normalizeSha256(expectedSha256)
                val verification = when {
                    normalizedExpected == null -> Sha256Verification.UNAVAILABLE
                    actualSha.equals(normalizedExpected, ignoreCase = true) -> Sha256Verification.VERIFIED
                    else -> {
                        part.delete()
                        error("安装包 SHA-256 校验失败，已自动删除损坏文件。")
                    }
                }
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                val archivePkg = readArchivePackageName(appContext, target)
                _state.update {
                    it.copy(
                        cacheBytes = cacheSizeBytes(appContext),
                        phase = UpdatePhase.ReadyToInstall(
                            release = release,
                            asset = asset.copy(sizeBytes = if (totalExpected > 0L) totalExpected else target.length()),
                            filePath = target.absolutePath,
                            verification = verification,
                            archivePackageName = archivePkg,
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                part.delete()
                _state.update {
                    it.copy(
                        cacheBytes = cacheSizeBytes(appContext),
                        phase = UpdatePhase.Available(release, asset, expectedSha256, it.skippedTag == release.tagName),
                    )
                }
                throw cancelled
            } catch (error: Throwable) {
                part.delete()
                _state.update {
                    it.copy(
                        cacheBytes = cacheSizeBytes(appContext),
                        phase = UpdatePhase.Error(error.message ?: "下载安装包失败，请检查网络后重试。"),
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
    }

    fun canRequestPackageInstalls(context: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun buildInstallPermissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    fun launchInstaller(context: Context, filePath: String): Result<Unit> {
        val file = File(filePath)
        if (!file.isFile) return Result.failure(IllegalStateException("安装包文件已不存在，请重新下载。"))
        if (!canRequestPackageInstalls(context)) {
            return Result.failure(IllegalStateException("请先允许“安装未知应用”权限后再点击安装。"))
        }
        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun buildReleasesPageUrl(repoSlug: String): String? {
        val valid = AppUpdateRules.validateRepoSlug(repoSlug) ?: return null
        return "https://github.com/$valid/releases"
    }

    fun buildRepoPageUrl(repoSlug: String): String? {
        val valid = AppUpdateRules.validateRepoSlug(repoSlug) ?: return null
        return "https://github.com/$valid"
    }

    fun buildDiagnosticsText(
        context: Context,
        permissionReadyCount: Int,
        permissionTotalCount: Int,
        automationCount: Int,
        enabledCount: Int,
    ): String {
        ensureLoaded(context)
        val s = _state.value
        return buildString {
            appendLine("默行 诊断摘要（不含敏感配置或密钥）")
            appendLine("版本：${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) / ${BuildConfig.BUILD_TYPE}")
            appendLine("包名：${context.packageName}")
            appendLine("系统：Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("架构：${Build.SUPPORTED_ABIS.joinToString(", ")}")
            appendLine("设备：${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("权限就绪：$permissionReadyCount / $permissionTotalCount")
            appendLine("规则数：$automationCount（启用 $enabledCount）")
            appendLine("更新渠道：${s.channel.label}（${s.channel.name}）")
            appendLine("仓库源：${s.repoSlug.ifBlank { "未配置" }}")
        }.trimEnd()
    }

    private fun readArchivePackageName(context: Context, apkFile: File): String? {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(0))
        } else {
            legacyArchiveInfo(pm, apkFile.absolutePath)
        }
        return info?.packageName
    }

    private fun legacyArchiveInfo(pm: PackageManager, path: String) =
        pm.getPackageArchiveInfo(path, 0)

    private suspend fun fetchSha256FromSidecar(assets: List<ReleaseAsset>, apkName: String): String? {
        val checksumAsset = AppUpdateRules.findChecksumAsset(assets, apkName) ?: return null
        return runCatching {
            val text = httpGetText(checksumAsset.downloadUrl)
            AppUpdateRules.parseSha256Sums(text, apkName)
        }.getOrNull()
    }

    private fun parseGitHubReleases(rawBody: String): List<AppReleaseInfo> {
        val root = json.parseToJsonElement(rawBody)
        val array = root as? JsonArray ?: error("GitHub Releases 响应格式异常。")
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val tag = obj["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (tag.isEmpty()) return@mapNotNull null
            val htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val assets = obj["assets"]?.jsonArray.orEmpty().mapNotNull { assetEl ->
                val aObj = assetEl as? JsonObject ?: return@mapNotNull null
                val name = aObj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val downloadUrl = aObj["browser_download_url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (name.isEmpty() || downloadUrl.isEmpty()) return@mapNotNull null
                ReleaseAsset(
                    name = name,
                    downloadUrl = downloadUrl,
                    sizeBytes = aObj["size"]?.jsonPrimitive?.longOrNull ?: 0L,
                    sha256 = aObj["digest"]?.jsonPrimitive?.contentOrNull,
                )
            }
            AppReleaseInfo(
                tagName = tag,
                title = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifEmpty { tag },
                changelog = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
                htmlUrl = htmlUrl,
                publishedAt = obj["published_at"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                isPrerelease = obj["prerelease"]?.jsonPrimitive?.booleanOrNull ?: false,
                isDraft = obj["draft"]?.jsonPrimitive?.booleanOrNull ?: false,
                assets = assets,
            )
        }
    }

    private suspend fun openTrustedConnection(initialUrl: String, accept: String): HttpURLConnection = withContext(Dispatchers.IO) {
        var currentUrl = initialUrl
        for (hop in 0..MAX_REDIRECTS) {
            if (!AppUpdateRules.isTrustedHttpsUrl(currentUrl)) {
                error("已拦截非受信任的 HTTPS 跳转地址。")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("User-Agent", "AutoFlow/${BuildConfig.VERSION_NAME}")
                setRequestProperty("Accept", accept)
                if (currentUrl.startsWith("https://api.github.com/", ignoreCase = true)) {
                    setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                }
            }
            val code = conn.responseCode
            if (code in 301..303 || code == 307 || code == 308) {
                val location = conn.getHeaderField("Location").orEmpty().trim()
                conn.disconnect()
                if (location.isEmpty()) error("服务器返回了空的重定向地址。")
                currentUrl = URL(URL(currentUrl), location).toString()
                continue
            }
            if (code == 403 || code == 429) {
                conn.disconnect()
                error("GitHub API 请求受限（HTTP $code），请稍后再试。")
            }
            if (code == 404) {
                conn.disconnect()
                error("未找到对应的 GitHub 仓库或 Release（HTTP 404）。")
            }
            if (code !in 200..299) {
                conn.disconnect()
                error("请求更新失败（HTTP $code）。")
            }
            return@withContext conn
        }
        error("更新请求重定向次数过多。")
    }

    private suspend fun httpGetText(urlString: String): String = withContext(Dispatchers.IO) {
        val conn = openTrustedConnection(urlString, "application/vnd.github+json")
        try {
            val stream = conn.inputStream
            val buffer = ByteArray(8192)
            val out = java.io.ByteArrayOutputStream()
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = stream.read(buffer)
                if (read == -1) break
                if (out.size() + read > MAX_JSON_BYTES) error("更新信息响应过大，已中止读取。")
                out.write(buffer, 0, read)
            }
            out.toString(Charsets.UTF_8.name())
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun downloadFileWithRedirects(
        urlString: String,
        outputFile: File,
        digest: MessageDigest,
        hintTotalBytes: Long,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ): Long = withContext(Dispatchers.IO) {
        val conn = openTrustedConnection(urlString, "application/octet-stream")
        try {
            val serverLength = conn.contentLengthLong
            val total = when {
                serverLength > 0L -> serverLength
                hintTotalBytes > 0L -> hintTotalBytes
                else -> -1L
            }
            if (total > MAX_APK_BYTES) error("安装包体积超过 200 MiB 安全上限。")
            var downloaded = 0L
            var lastEmitMs = 0L
            conn.inputStream.use { input ->
                FileOutputStream(outputFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        downloaded += read
                        if (downloaded > MAX_APK_BYTES) error("安装包体积超过 200 MiB 安全上限。")
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs >= 120L) {
                            lastEmitMs = now
                            onProgress(downloaded, total)
                        }
                    }
                    output.flush()
                }
            }
            onProgress(downloaded, if (total > 0L) total else downloaded)
            if (downloaded <= 0L) error("下载得到的安装包为空。")
            downloaded
        } finally {
            conn.disconnect()
        }
    }
}

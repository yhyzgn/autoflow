package dev.neo.autoflow.core

import kotlinx.serialization.Serializable

enum class UpdateChannel(val label: String, val subtitle: String) {
    STABLE("稳定版", "仅接收正式 Release 版本"),
    PRE_RELEASE("抢先版", "包含 Beta / RC 预发布"),
    CI_DEBUG("开发版", "包含 Alpha / Dev / Nightly"),
}

data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: List<String> = emptyList(),
) : Comparable<SemanticVersion> {
    val isPreRelease: Boolean get() = preRelease.isNotEmpty()

    override fun compareTo(other: SemanticVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        if (preRelease.isEmpty() && other.preRelease.isEmpty()) return 0
        if (preRelease.isEmpty()) return 1
        if (other.preRelease.isEmpty()) return -1
        val limit = minOf(preRelease.size, other.preRelease.size)
        for (i in 0 until limit) {
            val a = preRelease[i]
            val b = other.preRelease[i]
            if (a == b) continue
            val aNum = a.toLongOrNull()
            val bNum = b.toLongOrNull()
            return when {
                aNum != null && bNum != null -> aNum.compareTo(bNum)
                aNum != null -> -1
                bNum != null -> 1
                else -> preReleaseRank(a).compareTo(preReleaseRank(b)).takeIf { it != 0 } ?: a.compareTo(b, ignoreCase = true)
            }
        }
        return preRelease.size.compareTo(other.preRelease.size)
    }

    fun isNewerThan(currentRaw: String): Boolean {
        val current = parse(currentRaw) ?: return false
        return this > current
    }

    companion object {
        private val semverRegex = Regex("""^[vV]?(\d+)\.(\d+)(?:\.(\d+))?(?:-([0-9A-Za-z.-]+))?(?:\+[0-9A-Za-z.-]+)?$""")

        fun parse(raw: String): SemanticVersion? {
            val match = semverRegex.matchEntire(raw.trim()) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: return null
            val patch = match.groupValues[3].ifEmpty { "0" }.toIntOrNull() ?: return null
            val preRaw = match.groupValues[4]
            val pre = if (preRaw.isEmpty()) emptyList() else preRaw.split('.').filter { it.isNotEmpty() }
            return SemanticVersion(major, minor, patch, pre)
        }

        private fun preReleaseRank(token: String): Int = when (token.lowercase()) {
            "debug", "dev", "nightly", "canary", "snapshot" -> 1
            "alpha" -> 2
            "beta" -> 3
            "rc" -> 4
            else -> 2
        }
    }
}

@Serializable
data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long = 0L,
    val sha256: String? = null,
)

@Serializable
data class AppReleaseInfo(
    val tagName: String,
    val title: String,
    val changelog: String,
    val htmlUrl: String,
    val publishedAt: String,
    val isPrerelease: Boolean,
    val isDraft: Boolean = false,
    val assets: List<ReleaseAsset> = emptyList(),
) {
    val parsedVersion: SemanticVersion? get() = SemanticVersion.parse(tagName)

    val effectiveChannel: UpdateChannel
        get() {
            val preTokens = parsedVersion?.preRelease.orEmpty().map { it.lowercase() }
            return when {
                preTokens.any { it in devPreReleaseTokens } -> UpdateChannel.CI_DEBUG
                isPrerelease || preTokens.isNotEmpty() -> UpdateChannel.PRE_RELEASE
                else -> UpdateChannel.STABLE
            }
        }
}

private val devPreReleaseTokens = setOf("alpha", "dev", "debug", "nightly", "canary", "snapshot")
private val repoSlugRegex = Regex("""^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$""")
private val sha256HexRegex = Regex("""^[0-9a-fA-F]{64}$""")
private val trustedGitHubHosts = setOf(
    "github.com",
    "api.github.com",
    "objects.githubusercontent.com",
    "release-assets.githubusercontent.com",
    "raw.githubusercontent.com",
    "codeload.github.com",
)

object AppUpdateRules {
    fun validateRepoSlug(raw: String): String? {
        val cleaned = raw.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removeSuffix(".git")
            .trim('/')
        return cleaned.takeIf { repoSlugRegex.matches(it) && !it.contains("..") }
    }

    fun isTrustedHttpsUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        val afterScheme = trimmed.substringAfter("://")
        val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.contains('@')) return false
        val host = authority.substringBefore(':').lowercase()
        return host in trustedGitHubHosts
    }

    fun normalizeSha256(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val hex = raw.trim().removePrefix("sha256:").removePrefix("SHA256:").trim()
        return hex.lowercase().takeIf { sha256HexRegex.matches(it) }
    }

    fun parseSha256Sums(content: String, fileName: String): String? {
        val target = fileName.trim()
        for (line in content.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith('#')) continue
            val parts = trimmed.split(Regex("""\s+"""), limit = 2)
            if (parts.size == 2) {
                val hash = normalizeSha256(parts[0]) ?: continue
                val entryName = parts[1].trim().removePrefix("*").substringAfterLast('/')
                if (entryName.equals(target, ignoreCase = false)) return hash
            } else if (parts.size == 1 && target.endsWith(".sha256", ignoreCase = true)) {
                normalizeSha256(parts[0])?.let { return it }
            }
        }
        return null
    }

    fun selectLatestRelease(releases: List<AppReleaseInfo>, channel: UpdateChannel): AppReleaseInfo? {
        val eligible = releases.filter { release ->
            if (release.isDraft) return@filter false
            when (channel) {
                UpdateChannel.STABLE -> release.effectiveChannel == UpdateChannel.STABLE
                UpdateChannel.PRE_RELEASE -> release.effectiveChannel != UpdateChannel.CI_DEBUG
                UpdateChannel.CI_DEBUG -> true
            }
        }
        if (eligible.isEmpty()) return null
        return eligible.maxWithOrNull { a, b ->
            val va = a.parsedVersion
            val vb = b.parsedVersion
            when {
                va != null && vb != null -> va.compareTo(vb).takeIf { it != 0 } ?: a.publishedAt.compareTo(b.publishedAt)
                va != null -> 1
                vb != null -> -1
                else -> a.publishedAt.compareTo(b.publishedAt)
            }
        }
    }

    fun selectBestApkAsset(assets: List<ReleaseAsset>, supportedAbis: List<String>): ReleaseAsset? {
        val apks = assets.filter { asset ->
            val lower = asset.name.lowercase()
            lower.endsWith(".apk") && !lower.contains("androidtest") && !lower.contains("test")
        }
        if (apks.isEmpty()) return null
        for (abi in supportedAbis) {
            val needle = abi.trim().lowercase()
            if (needle.isEmpty()) continue
            val exact = apks.firstOrNull { it.name.lowercase().contains(needle) && !it.name.lowercase().contains("unsigned") }
                ?: apks.firstOrNull { it.name.lowercase().contains(needle) }
            if (exact != null) return exact
        }
        val universal = apks.firstOrNull { it.name.lowercase().contains("universal") && !it.name.lowercase().contains("unsigned") }
            ?: apks.firstOrNull { it.name.lowercase().contains("universal") }
        if (universal != null) return universal
        return apks.firstOrNull { !it.name.lowercase().contains("unsigned") } ?: apks.first()
    }

    fun findChecksumAsset(assets: List<ReleaseAsset>, apkName: String): ReleaseAsset? {
        val lowerApk = apkName.lowercase()
        return assets.firstOrNull { it.name.equals("SHA256SUMS.txt", ignoreCase = true) }
            ?: assets.firstOrNull { it.name.equals("SHA256SUMS", ignoreCase = true) }
            ?: assets.firstOrNull { it.name.lowercase() == "$lowerApk.sha256" }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "未知大小"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> "%.2f MiB".format(mb)
            kb >= 1.0 -> "%.1f KiB".format(kb)
            else -> "$bytes B"
        }
    }
}

package dev.neo.autoflow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateTest {
    @Test fun semanticVersionOrderingHandlesStablePreReleaseAndDebug() {
        val debug = SemanticVersion.parse("0.1.0-debug")!!
        val stable = SemanticVersion.parse("v0.1.0")!!
        val beta2 = SemanticVersion.parse("0.2.0-beta.2")!!
        val beta10 = SemanticVersion.parse("0.2.0-beta.10")!!
        val rc1 = SemanticVersion.parse("0.2.0-rc.1")!!
        val v020 = SemanticVersion.parse("0.2.0")!!

        assertTrue(stable > debug)
        assertTrue(beta2 > stable)
        assertTrue(beta10 > beta2)
        assertTrue(rc1 > beta10)
        assertTrue(v020 > rc1)
        assertTrue(v020.isNewerThan("0.1.0-debug"))
        assertFalse(debug.isNewerThan("0.1.0"))
        assertNull(SemanticVersion.parse("not-a-version"))
    }

    @Test fun selectLatestReleaseRespectsChannelAndIgnoresDrafts() {
        val releases = listOf(
            AppReleaseInfo("v0.1.0", "Stable", "notes", "https://github.com/a/b/releases/tag/v0.1.0", "2026-01-01T00:00:00Z", isPrerelease = false),
            AppReleaseInfo("v0.2.0-beta.1", "Beta", "notes", "https://github.com/a/b/releases/tag/v0.2.0-beta.1", "2026-01-05T00:00:00Z", isPrerelease = true),
            AppReleaseInfo("v0.3.0-dev.4", "Dev", "notes", "https://github.com/a/b/releases/tag/v0.3.0-dev.4", "2026-01-10T00:00:00Z", isPrerelease = true),
            AppReleaseInfo("v0.9.0", "Draft", "notes", "https://github.com/a/b/releases/tag/v0.9.0", "2026-01-20T00:00:00Z", isPrerelease = false, isDraft = true),
        )
        assertEquals("v0.1.0", AppUpdateRules.selectLatestRelease(releases, UpdateChannel.STABLE)?.tagName)
        assertEquals("v0.2.0-beta.1", AppUpdateRules.selectLatestRelease(releases, UpdateChannel.PRE_RELEASE)?.tagName)
        assertEquals("v0.3.0-dev.4", AppUpdateRules.selectLatestRelease(releases, UpdateChannel.CI_DEBUG)?.tagName)
    }

    @Test fun selectBestApkAssetPrefersMatchingAbiThenUniversal() {
        val assets = listOf(
            ReleaseAsset("app-debug-androidTest.apk", "https://github.com/a/b/1", 100),
            ReleaseAsset("app-armeabi-v7a-release.apk", "https://github.com/a/b/2", 200),
            ReleaseAsset("app-arm64-v8a-release.apk", "https://github.com/a/b/3", 300),
            ReleaseAsset("app-universal-release.apk", "https://github.com/a/b/4", 400),
        )
        assertEquals("app-arm64-v8a-release.apk", AppUpdateRules.selectBestApkAsset(assets, listOf("arm64-v8a", "armeabi-v7a"))?.name)
        assertEquals("app-armeabi-v7a-release.apk", AppUpdateRules.selectBestApkAsset(assets, listOf("armeabi-v7a"))?.name)
        assertEquals("app-universal-release.apk", AppUpdateRules.selectBestApkAsset(assets, listOf("x86_64"))?.name)
    }

    @Test fun validateRepoAndHttpsUrlsAndSha256Sums() {
        assertEquals("neo/autoflow", AppUpdateRules.validateRepoSlug("https://github.com/neo/autoflow.git"))
        assertEquals("neo/autoflow", AppUpdateRules.validateRepoSlug(" neo/autoflow/ "))
        assertNull(AppUpdateRules.validateRepoSlug("not valid/repo"))
        assertNull(AppUpdateRules.validateRepoSlug("../secret"))

        assertTrue(AppUpdateRules.isTrustedHttpsUrl("https://github.com/neo/autoflow/releases/download/v1.0.0/app.apk"))
        assertTrue(AppUpdateRules.isTrustedHttpsUrl("https://objects.githubusercontent.com/file"))
        assertFalse(AppUpdateRules.isTrustedHttpsUrl("http://github.com/neo/autoflow"))
        assertFalse(AppUpdateRules.isTrustedHttpsUrl("https://evil.example.com/app.apk"))
        assertFalse(AppUpdateRules.isTrustedHttpsUrl("https://user@github.com/app.apk"))

        val hash = "a".repeat(64)
        assertEquals(hash, AppUpdateRules.normalizeSha256("sha256:${"A".repeat(64)}"))
        val sums = """
            # comment
            ${"b".repeat(64)}  app-armeabi-v7a-release.apk
            $hash *app-arm64-v8a-release.apk
        """.trimIndent()
        assertEquals(hash, AppUpdateRules.parseSha256Sums(sums, "app-arm64-v8a-release.apk"))
        assertNotNull(AppUpdateRules.findChecksumAsset(listOf(ReleaseAsset("SHA256SUMS.txt", "https://github.com/a/b/sums", 10)), "app-arm64-v8a-release.apk"))
    }
}

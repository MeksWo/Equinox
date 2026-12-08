package com.personal.equinox.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    @Test
    fun compareVersionsOrdersSemverAndPrereleasesCorrectly() {
        assertTrue(AppUpdateChecker.compareVersions("1.0.1", "1.0.0") > 0)
        assertTrue(AppUpdateChecker.compareVersions("v1.10.0", "1.2.9") > 0)
        assertTrue(AppUpdateChecker.compareVersions("2.0.0", "1.9.9") > 0)
        assertEquals(0, AppUpdateChecker.compareVersions("v1.0.0", "1.0.0"))
        assertTrue(AppUpdateChecker.compareVersions("1.0.0", "1.0.1") < 0)
        assertTrue(AppUpdateChecker.compareVersions("1.0.0", "1.0.0-beta.1") > 0)
        assertTrue(AppUpdateChecker.compareVersions("1.0.0-beta.2", "1.0.0-beta.1") > 0)
    }

    @Test
    fun selectBestApkAssetMatchesDeviceAbiThenFallsBackToUniversal() {
        val assets = listOf(
            ReleaseAsset("checksums.txt", "https://example.com/checksums.txt", 128L),
            ReleaseAsset("Equinox-v1.0.1-armeabi-v7a.apk", "https://example.com/v7a.apk", 60_000_000L),
            ReleaseAsset("Equinox-v1.0.1-arm64-v8a.apk", "https://example.com/arm64.apk", 69_000_000L),
            ReleaseAsset("Equinox-v1.0.1-universal.apk", "https://example.com/uni.apk", 164_000_000L),
            ReleaseAsset("Equinox-v1.0.1-x86_64.apk", "https://example.com/x64.apk", 75_000_000L),
        )

        assertEquals(
            "https://example.com/arm64.apk",
            AppUpdateChecker.selectBestApkAsset(assets, listOf("arm64-v8a", "armeabi-v7a"))?.downloadUrl,
        )
        assertEquals(
            "https://example.com/x64.apk",
            AppUpdateChecker.selectBestApkAsset(assets, listOf("x86_64", "x86"))?.downloadUrl,
        )
        assertEquals(
            "https://example.com/uni.apk",
            AppUpdateChecker.selectBestApkAsset(assets, listOf("riscv64"))?.downloadUrl,
        )
    }

    @Test
    fun parseReleaseJsonReturnsUpdateInfoWhenNewerAndSkipsDraftOrSameVersion() {
        val sampleJson = """
            {
              "tag_name": "v1.0.1",
              "name": "Equinox Music v1.0.1",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/MeksWo/Equinox/releases/tag/v1.0.1",
              "body": "## Fixes\n- Faster playback",
              "assets": [
                {
                  "name": "Equinox-v1.0.1-arm64-v8a.apk",
                  "size": 68940000,
                  "browser_download_url": "https://github.com/MeksWo/Equinox/releases/download/v1.0.1/Equinox-v1.0.1-arm64-v8a.apk"
                },
                {
                  "name": "Equinox-v1.0.1-universal.apk",
                  "size": 164100000,
                  "browser_download_url": "https://github.com/MeksWo/Equinox/releases/download/v1.0.1/Equinox-v1.0.1-universal.apk"
                }
              ]
            }
        """.trimIndent()

        val update = AppUpdateChecker.parseReleaseJson(sampleJson, "1.0.0", listOf("arm64-v8a"))
        assertNotNull(update)
        assertEquals("1.0.1", update?.version)
        assertEquals("Equinox-v1.0.1-arm64-v8a.apk", update?.apkName)
        assertEquals(68940000L, update?.apkSizeBytes)

        assertNull(AppUpdateChecker.parseReleaseJson(sampleJson, "1.0.1", listOf("arm64-v8a")))
        assertNull(AppUpdateChecker.parseReleaseJson(sampleJson, "1.1.0", listOf("arm64-v8a")))

        val draftJson = sampleJson.replace("\"draft\": false", "\"draft\": true")
        assertNull(AppUpdateChecker.parseReleaseJson(draftJson, "1.0.0", listOf("arm64-v8a")))

        val preJson = sampleJson.replace("\"prerelease\": false", "\"prerelease\": true")
        assertNull(AppUpdateChecker.parseReleaseJson(preJson, "1.0.0", listOf("arm64-v8a")))
    }

    @Test
    fun sanitizeApkFileNameStripsPathTraversal() {
        assertEquals("Equinox-v1.0.1.apk", AppUpdateChecker.sanitizeApkFileName("../../Equinox-v1.0.1.apk"))
        assertEquals("safe_name.apk", AppUpdateChecker.sanitizeApkFileName("safe name.apk"))
    }

    @Test
    fun isTrustedHttpsUrlAllowsOnlyOfficialGitHubHosts() {
        assertTrue(AppUpdateChecker.isTrustedHttpsUrl("https://github.com/MeksWo/Equinox/releases/download/v1.0.1/Equinox-v1.0.1-arm64-v8a.apk"))
        assertTrue(AppUpdateChecker.isTrustedHttpsUrl("https://objects.githubusercontent.com/some-asset"))
        assertTrue(!AppUpdateChecker.isTrustedHttpsUrl("http://github.com/MeksWo/Equinox"))
        assertTrue(!AppUpdateChecker.isTrustedHttpsUrl("https://evil.example.com/fake.apk"))
    }

    @Test
    fun buildNotificationSummaryExtractsBulletsAndSkipsBoilerplate() {
        val raw = """
            ## What's New in Equinox Music v1.0.2

            Short intro line for the release.

            ### Fixes & Improvements
            - **Rich Notifications**: Shows changelog bullets in expanded `BigTextStyle` view.
            - **Cold-Start Tap Fix**: See [MainActivity](https://github.com/MeksWo/Equinox) for details.
            - *Smoked Glass* contrast polish.

            ### Upgrading from v1.0.1
            - Open Settings and tap update.

            ### Which APK Should I Download?
            | File | Target |
            | :--- | :--- |
            | `Equinox-v1.0.2-arm64-v8a.apk` | Phones |

            **Full Changelog**: https://github.com/MeksWo/Equinox/compare/v1.0.1...v1.0.2
        """.trimIndent()

        val summary = AppUpdateChecker.buildNotificationSummary(raw, "Fallback body")
        assertEquals(
            "Rich Notifications: Shows changelog bullets in expanded BigTextStyle view.",
            summary.collapsed,
        )
        assertTrue(summary.expanded.contains("• Rich Notifications: Shows changelog bullets in expanded BigTextStyle view."))
        assertTrue(summary.expanded.contains("• Cold-Start Tap Fix: See MainActivity for details."))
        assertTrue(summary.expanded.contains("• Smoked Glass contrast polish."))
        assertTrue(!summary.expanded.contains("Which APK"))
        assertTrue(!summary.expanded.contains("Open Settings"))
        assertTrue(!summary.expanded.contains("Full Changelog"))
        assertTrue(!summary.expanded.contains("arm64-v8a"))
    }

    @Test
    fun buildNotificationSummaryHandlesProseFallbackEmptyAndLimits() {
        val empty = AppUpdateChecker.buildNotificationSummary("   \n---\n  ", "Equinox v1.0.2 is ready.")
        assertEquals("Equinox v1.0.2 is ready.", empty.collapsed)
        assertEquals("Equinox v1.0.2 is ready.", empty.expanded)

        val proseOnly = AppUpdateChecker.buildNotificationSummary(
            "## What's New in Equinox Music v1.0.2\nStability improvements for USB DAC output.",
            "Fallback",
        )
        assertEquals("Stability improvements for USB DAC output.", proseOnly.collapsed)
        assertEquals("Stability improvements for USB DAC output.", proseOnly.expanded)

        val manyBullets = (1..8).joinToString("\n") { "- Improvement item number $it" }
        val capped = AppUpdateChecker.buildNotificationSummary(manyBullets, "Fallback", maxBullets = 3)
        assertTrue(capped.expanded.contains("• Improvement item number 1"))
        assertTrue(capped.expanded.contains("• Improvement item number 3"))
        assertTrue(!capped.expanded.contains("Improvement item number 4"))
        assertTrue(capped.expanded.endsWith("…"))
    }

    @Test
    fun formatReleaseNotesForDialogStripsTablesLinksAndBoilerplate() {
        val raw = """
            ## What's New in Equinox Music v1.0.2
            ### Fixes
            - Fixed **mojibake** in `values-id` ([PR](https://example.com)).
            ### Which APK Should I Download?
            | File | Arch |
            | a.apk | arm64 |
            **Full Changelog**: https://github.com/MeksWo/Equinox/compare/v1.0.1...v1.0.2
        """.trimIndent()

        val formatted = AppUpdateChecker.formatReleaseNotesForDialog(raw)
        assertTrue(formatted.contains("Fixes"))
        assertTrue(formatted.contains("• Fixed mojibake in values-id (PR)."))
        assertTrue(!formatted.contains("Which APK"))
        assertTrue(!formatted.contains("a.apk"))
        assertTrue(!formatted.contains("Full Changelog"))
    }
}

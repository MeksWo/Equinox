package com.personal.equinox.desktop

import com.personal.equinox.desktop.audio.MpvAudioEngine
import com.personal.equinox.desktop.data.DesktopLocalLibrary
import com.personal.equinox.desktop.data.DesktopReleaseAsset
import com.personal.equinox.desktop.data.DesktopUpdateChecker
import com.personal.equinox.desktop.playback.DesktopPlayerController
import com.personal.equinox.ui.player.AudioOutputKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DesktopCoreTest {

    @Test
    fun parseMpvAudioDevicesFiltersWasapiAndClassifiesKinds() {
        val raw = """
            [
              {"name": "auto", "description": "Autoselect device"},
              {"name": "wasapi/{111}", "description": "Speakers (FiiO K7 USB DAC)"},
              {"name": "wasapi/{222}", "description": "Headphones (Sony WH-1000XM5 Bluetooth)"},
              {"name": "openal/legacy", "description": "Legacy OpenAL Output"}
            ]
        """.trimIndent()
        val parsed = MpvAudioEngine.parseMpvAudioDevices(raw)
        assertEquals(3, parsed.size)
        assertEquals("auto", parsed[0].mpvName)
        assertEquals(AudioOutputKind.USB, parsed[1].kind)
        assertEquals(AudioOutputKind.BLUETOOTH, parsed[2].kind)
    }

    @Test
    fun buildLavfiEqualizerGraphProducesValidShelfAndBellChain() {
        assertEquals("", MpvAudioEngine.buildLavfiEqualizerGraph(listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f)))
        val graph = MpvAudioEngine.buildLavfiEqualizerGraph(listOf(6f, 0f, -2f, 0f, 0f, 0f, 4f))
        assertTrue(graph.startsWith("lavfi=["))
        assertTrue(graph.contains("volume=-3.30dB"))
        assertTrue(graph.contains("lowshelf=f=60"))
        assertTrue(graph.contains("equalizer=f=400"))
        assertTrue(graph.contains("highshelf=f=14000"))
    }

    @Test
    fun formatAudioParamsReportsBitPerfectWhenWasapiExclusive() {
        val fmt = MpvAudioEngine.formatAudioParams("s24", 96000, 1411, exclusive = true)
        assertTrue(fmt.bitPerfect)
        assertEquals("24-bit PCM · 96 kHz · 1411 kbps · WASAPI Exclusive", fmt.summary)

        val shared = MpvAudioEngine.formatAudioParams("floatp", 48000, 128, exclusive = false)
        assertFalse(shared.bitPerfect)
        assertEquals("32-bit Float · 48 kHz · 128 kbps", shared.summary)
    }

    @Test
    fun desktopUpdateCheckerMatchesWindowsReleaseAssetAndOrdersSemver() {
        assertTrue(DesktopUpdateChecker.compareVersions("1.0.4", "1.0.3") > 0)
        assertEquals(0, DesktopUpdateChecker.compareVersions("v1.0.3", "1.0.3"))
        assertTrue(DesktopUpdateChecker.isTrustedGitHubUrl("https://github.com/MeksWo/Equinox/releases/download/v1.0.3/Equinox-v1.0.3-windows-x64-alpha.zip"))
        assertFalse(DesktopUpdateChecker.isTrustedGitHubUrl("https://evil.example.com/Equinox.exe"))

        val assets = listOf(
            DesktopReleaseAsset("Equinox-v1.0.4-arm64-v8a.apk", "https://github.com/a.apk", 70_000_000L),
            DesktopReleaseAsset("Equinox-v1.0.4-windows-x64-alpha.zip", "https://github.com/win.zip", 95_000_000L),
        )
        assertEquals("Equinox-v1.0.4-windows-x64-alpha.zip", DesktopUpdateChecker.selectWindowsAsset(assets)?.name)

        val json = """
            {
              "tag_name": "v1.0.4",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/MeksWo/Equinox/releases/tag/v1.0.4",
              "body": "- Better desktop playback",
              "assets": [
                {"name": "Equinox-v1.0.4-windows-x64-alpha.zip", "size": 95000000, "browser_download_url": "https://github.com/MeksWo/Equinox/releases/download/v1.0.4/Equinox-v1.0.4-windows-x64-alpha.zip"}
              ]
            }
        """.trimIndent()
        val parsed = DesktopUpdateChecker.parseReleaseJson(json, "1.0.3")
        assertNotNull(parsed)
        assertEquals("1.0.4", parsed?.version)
        assertEquals("Equinox-v1.0.4-windows-x64-alpha.zip", parsed?.assetName)
        assertNull(DesktopUpdateChecker.parseReleaseJson(json, "1.0.4"))
    }

    @Test
    fun localFilenameMetaAndDurationParsingHandleStandardFormats() {
        val (artist, title) = DesktopLocalLibrary.parseFilenameMeta(File("C:/Music/01 - Daft Punk - Instant Crush.flac"))
        assertEquals("Daft Punk", artist)
        assertEquals("Instant Crush", title)

        assertEquals(225_000L, DesktopPlayerController.parseDurationText("3:45"))
        assertEquals(3_723_000L, DesktopPlayerController.parseDurationText("1:02:03"))
        assertEquals(0L, DesktopPlayerController.parseDurationText(null))
        assertEquals(
            "lavf://http://127.0.0.1:5000/stream/abc",
            MpvAudioEngine.normalizePlaybackSource("http://127.0.0.1:5000/stream/abc"),
        )
        assertEquals(
            "C:\\Music\\track.flac",
            MpvAudioEngine.normalizePlaybackSource("C:\\Music\\track.flac"),
        )
    }
}

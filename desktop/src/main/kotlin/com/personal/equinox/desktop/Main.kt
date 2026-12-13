package com.personal.equinox.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.personal.equinox.data.Http
import com.personal.equinox.data.LocalPlaylistManager
import com.personal.equinox.data.MonotonicClock
import com.personal.equinox.data.innertube.InnerTubeXResolver
import com.personal.equinox.data.innertube.StreamResolver
import com.personal.equinox.data.lyrics.LyricsTranslation
import com.personal.equinox.desktop.data.DesktopAuthStore
import com.personal.equinox.desktop.data.DesktopHosts
import com.personal.equinox.desktop.data.DesktopPaths
import com.personal.equinox.desktop.data.DesktopSettings
import com.personal.equinox.desktop.data.DesktopThemeMode
import com.personal.equinox.desktop.playback.DesktopPlayerController
import com.personal.equinox.desktop.ui.EquinoxDesktopApp
import com.personal.equinox.desktop.ui.WindowsTitleBar
import com.personal.equinox.ui.player.PlayerBack
import okio.Path.Companion.toOkioPath
import org.jetbrains.skia.Image
import java.awt.Dimension
import java.io.File
import java.util.Properties

fun main() {
    bootstrapDesktopPlatform()

    val controller = DesktopPlayerController(onShowMessage = DesktopHosts::showToast)
    DesktopHosts.install(controller)

    val appIconPainter = loadAppIconPainter()

    application {
        var windowVisible by remember { mutableStateOf(true) }
        var playerExpanded by remember { mutableStateOf(false) }
        var searchActive by remember { mutableStateOf(false) }
        val searchFocus = remember { FocusRequester() }
        val windowState = rememberWindowState(size = DpSize(1280.dp, 820.dp))

        if (appIconPainter != null) {
            Tray(
                icon = appIconPainter,
                tooltip = "Equinox Desktop ${DesktopBuildInfo.DISPLAY_VERSION}",
                onAction = { windowVisible = true },
                menu = {
                    Item(if (windowVisible) "Hide Equinox" else "Show Equinox") {
                        windowVisible = !windowVisible
                    }
                    Separator()
                    Item("Play / Pause") { controller.togglePlayPause() }
                    Item("Next Track") { controller.next() }
                    Item("Previous Track") { controller.previous() }
                    Separator()
                    Item("Quit") {
                        controller.close()
                        exitApplication()
                    }
                },
            )
        }

        if (windowVisible) {
            Window(
                onCloseRequest = {
                    controller.close()
                    exitApplication()
                },
                state = windowState,
                title = "Equinox ${DesktopBuildInfo.DISPLAY_VERSION}",
                icon = appIconPainter,
                onPreviewKeyEvent = { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@Window false
                    when {
                        ev.key == Key.Escape -> {
                            when {
                                PlayerBack.dispatch() -> true
                                playerExpanded -> {
                                    playerExpanded = false
                                    true
                                }
                                else -> false
                            }
                        }
                        ev.isCtrlPressed && ev.key == Key.K -> {
                            playerExpanded = false
                            runCatching { searchFocus.requestFocus() }
                            true
                        }
                        ev.isCtrlPressed && ev.key == Key.DirectionRight -> {
                            controller.next()
                            true
                        }
                        ev.isCtrlPressed && ev.key == Key.DirectionLeft -> {
                            controller.previous()
                            true
                        }
                        ev.isCtrlPressed && ev.key == Key.DirectionUp -> {
                            controller.setVolume(DesktopSettings.volume.value + 0.05f)
                            true
                        }
                        ev.isCtrlPressed && ev.key == Key.DirectionDown -> {
                            controller.setVolume(DesktopSettings.volume.value - 0.05f)
                            true
                        }
                        ev.key == Key.Spacebar && !searchActive -> {
                            controller.togglePlayPause()
                            true
                        }
                        else -> false
                    }
                },
            ) {
                window.minimumSize = Dimension(940, 640)
                val themeMode by DesktopSettings.themeMode.collectAsState()
                val isDarkTitle = when (themeMode) {
                    DesktopThemeMode.DARK -> true
                    DesktopThemeMode.LIGHT -> false
                    DesktopThemeMode.SYSTEM -> isSystemInDarkTheme()
                }
                LaunchedEffect(isDarkTitle) {
                    WindowsTitleBar.applyTheme(
                        window = window,
                        dark = isDarkTitle,
                        captionColorRgb = if (isDarkTitle) 0x09090D else 0xF6F6F9,
                    )
                }
                EquinoxDesktopApp(
                    controller = controller,
                    searchFocusRequester = searchFocus,
                    playerExpanded = playerExpanded,
                    onPlayerExpandedChange = { playerExpanded = it },
                    onSearchActiveChanged = { searchActive = it },
                    onBackRequested = {
                        if (!PlayerBack.dispatch() && playerExpanded) playerExpanded = false
                    },
                )
            }
        }
    }
}

private fun bootstrapDesktopPlatform() {
    MonotonicClock.nowMs = { System.nanoTime() / 1_000_000L }
    DesktopSettings.init()
    DesktopAuthStore.init()
    LocalPlaylistManager.init(DesktopPaths.dataDir)
    LyricsTranslation.cacheDir = DesktopPaths.lyricsCacheDir
    StreamResolver.maxKbps = { DesktopSettings.audioQualityWifi.value.maxKbps }

    val propsStore = PropertiesConfigStore(DesktopPaths.innerTubePropsFile)
    InnerTubeXResolver.init(
        filesDir = DesktopPaths.cacheDir,
        store = propsStore,
        poTokenProvider = null,
    )

    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { Http.client }))
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(DesktopPaths.coilCacheDir.toOkioPath())
                    .maxSizeBytes(128L * 1024L * 1024L)
                    .build()
            }
            .build()
    }
}

private fun loadAppIconPainter(): BitmapPainter? = runCatching {
    val bytes = Thread.currentThread().contextClassLoader
        ?.getResourceAsStream("icons/equinox.png")
        ?.use { it.readBytes() }
        ?: return null
    BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
}.getOrNull()

private class PropertiesConfigStore(private val file: File) : InnerTubeXResolver.ConfigStore {
    private val lock = Any()
    private val props = Properties().apply {
        if (file.isFile) {
            runCatching { file.inputStream().use(::load) }
        }
    }

    override fun getString(key: String): String? = synchronized(lock) { props.getProperty(key) }
    override fun getLong(key: String): Long? = synchronized(lock) { props.getProperty(key)?.toLongOrNull() }

    override fun putString(key: String, value: String) = synchronized(lock) {
        props.setProperty(key, value)
        flush()
    }

    override fun putLong(key: String, value: Long) = synchronized(lock) {
        props.setProperty(key, value.toString())
        flush()
    }

    private fun flush() {
        runCatching {
            file.parentFile?.mkdirs()
            file.outputStream().use { props.store(it, "Equinox Desktop InnerTubeX cache") }
        }
    }
}

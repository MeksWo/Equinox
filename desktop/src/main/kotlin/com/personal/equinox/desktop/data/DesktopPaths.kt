package com.personal.equinox.desktop.data

import java.io.File

/**
 * Standard Windows / cross-platform storage directories for Equinox Desktop:
 * - Config & user data: `%APPDATA%\Equinox` (or `~/.config/Equinox` on Linux/macOS)
 * - Cache (artwork, extracted players, translations): `%LOCALAPPDATA%\Equinox\cache`
 */
object DesktopPaths {
    val dataDir: File by lazy {
        val base = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }?.let(::File)
            ?: File(System.getProperty("user.home"), ".config")
        File(base, "Equinox").apply { mkdirs() }
    }

    val cacheDir: File by lazy {
        val base = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }?.let(::File)
            ?: File(System.getProperty("user.home"), ".cache")
        File(File(base, "Equinox"), "cache").apply { mkdirs() }
    }

    val defaultMusicDir: File by lazy {
        File(System.getProperty("user.home"), "Music")
    }

    val settingsFile: File get() = File(dataDir, "settings.json")
    val authFile: File get() = File(dataDir, "auth.json")
    val historyFile: File get() = File(dataDir, "history.json")
    val likedFile: File get() = File(dataDir, "liked.json")
    val searchHistoryFile: File get() = File(dataDir, "search_history.json")
    val innerTubePropsFile: File get() = File(cacheDir, "innertubex_config.properties")
    val coilCacheDir: File get() = File(cacheDir, "coil_images").apply { mkdirs() }
    val lyricsCacheDir: File get() = File(cacheDir, "lyrics_translation").apply { mkdirs() }
}

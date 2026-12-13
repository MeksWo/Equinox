package com.personal.equinox.desktop.ui

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import java.awt.Window

private interface DwmApi : Library {
    fun DwmSetWindowAttribute(
        hwnd: Pointer,
        dwAttribute: Int,
        pvAttribute: IntByReference,
        cbAttribute: Int,
    ): Int
}

/**
 * Applies Windows 10/11 native immersive dark title bar (`DWMWA_USE_IMMERSIVE_DARK_MODE`)
 * and optional dark obsidian caption color (`DWMWA_CAPTION_COLOR`) via `dwmapi.dll`.
 */
object WindowsTitleBar {
    private const val DWMWA_USE_IMMERSIVE_DARK_MODE = 20
    private const val DWMWA_USE_IMMERSIVE_DARK_MODE_PRE20H1 = 19
    private const val DWMWA_CAPTION_COLOR = 35

    private val dwm: DwmApi? by lazy {
        if (!System.getProperty("os.name").contains("Windows", ignoreCase = true)) return@lazy null
        runCatching { Native.load("dwmapi", DwmApi::class.java) }.getOrNull()
    }

    fun applyTheme(window: Window, dark: Boolean, captionColorRgb: Int? = null) {
        val api = dwm ?: return
        runCatching {
            val hwnd = Native.getWindowPointer(window) ?: return
            val darkVal = IntByReference(if (dark) 1 else 0)
            val rc = api.DwmSetWindowAttribute(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE, darkVal, 4)
            if (rc != 0) {
                api.DwmSetWindowAttribute(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE_PRE20H1, darkVal, 4)
            }
            if (captionColorRgb != null) {
                // COLORREF is 0x00BBGGRR on Windows
                val r = (captionColorRgb shr 16) and 0xFF
                val g = (captionColorRgb shr 8) and 0xFF
                val b = captionColorRgb and 0xFF
                val bgr = (b shl 16) or (g shl 8) or r
                api.DwmSetWindowAttribute(hwnd, DWMWA_CAPTION_COLOR, IntByReference(bgr), 4)
            }
        }
    }
}

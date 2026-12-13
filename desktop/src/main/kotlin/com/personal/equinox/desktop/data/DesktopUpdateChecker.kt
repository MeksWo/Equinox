package com.personal.equinox.desktop.data

import com.personal.equinox.data.Http
import com.personal.equinox.desktop.DesktopBuildInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Request
import java.awt.Desktop
import java.net.URI
import java.util.Locale

data class DesktopReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
)

data class DesktopUpdateInfo(
    val version: String,
    val tagName: String,
    val notes: String,
    val htmlUrl: String,
    val downloadUrl: String?,
    val assetName: String?,
    val assetSizeBytes: Long,
)

sealed interface DesktopUpdateState {
    data object Idle : DesktopUpdateState
    data object Checking : DesktopUpdateState
    data class UpToDate(val currentVersion: String) : DesktopUpdateState
    data class Available(val info: DesktopUpdateInfo) : DesktopUpdateState
    data class Error(val message: String) : DesktopUpdateState
}

/**
 * Checks GitHub Releases (`MeksWo/Equinox`) for newer Equinox Desktop Windows builds
 * and selects the matching Windows x64 package (`.msi`, `.exe`, or `.zip`).
 */
object DesktopUpdateChecker {
    const val LATEST_RELEASE_API = "https://api.github.com/repos/MeksWo/Equinox/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/MeksWo/Equinox/releases/latest"

    private val json = Json { ignoreUnknownKeys = true }

    private val _state = MutableStateFlow<DesktopUpdateState>(DesktopUpdateState.Idle)
    val state: StateFlow<DesktopUpdateState> = _state.asStateFlow()

    private val _available = MutableStateFlow<DesktopUpdateInfo?>(null)
    val available: StateFlow<DesktopUpdateInfo?> = _available.asStateFlow()

    suspend fun check(manual: Boolean = false): DesktopUpdateInfo? = withContext(Dispatchers.IO) {
        if (manual) _state.value = DesktopUpdateState.Checking
        val req = Request.Builder()
            .url(LATEST_RELEASE_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Equinox-Desktop/${DesktopBuildInfo.VERSION_NAME}")
            .build()
        val body = try {
            Http.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    if (manual) _state.value = DesktopUpdateState.Error("GitHub returned HTTP ${resp.code}")
                    return@withContext null
                }
                resp.body.string()
            }
        } catch (e: Exception) {
            if (manual) _state.value = DesktopUpdateState.Error(e.message ?: "Could not reach GitHub Releases")
            return@withContext null
        }

        val parsed = parseReleaseJson(body, DesktopBuildInfo.VERSION_NAME)
        _available.value = parsed
        if (parsed == null) {
            if (manual) _state.value = DesktopUpdateState.UpToDate(DesktopBuildInfo.VERSION_NAME)
            return@withContext null
        }
        if (manual || parsed.version != DesktopSettings.skippedUpdateVersion.value) {
            _state.value = DesktopUpdateState.Available(parsed)
        }
        parsed
    }

    fun openDownload(info: DesktopUpdateInfo, preferReleasePage: Boolean = false) {
        val raw = if (preferReleasePage) info.htmlUrl else (info.downloadUrl ?: info.htmlUrl)
        val safe = raw.takeIf(::isTrustedGitHubUrl) ?: RELEASES_PAGE_URL
        runCatching {
            if (Desktop.isDesktopSupported()) Desktop.getDesktop().browse(URI(safe))
        }
    }

    fun dismiss() {
        _state.value = DesktopUpdateState.Idle
    }

    internal fun isTrustedGitHubUrl(url: String): Boolean {
        val l = url.trim().lowercase(Locale.US)
        return l.startsWith("https://github.com/") ||
            l.startsWith("https://objects.githubusercontent.com/") ||
            l.startsWith("https://release-assets.githubusercontent.com/")
    }

    internal fun compareVersions(a: String, b: String): Int {
        val na = a.trim().removePrefix("v").removePrefix("V")
        val nb = b.trim().removePrefix("v").removePrefix("V")
        val ca = na.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val cb = nb.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(ca.size, cb.size)) {
            val d = ca.getOrElse(i) { 0 }.compareTo(cb.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        val pa = na.substringAfter('-', "")
        val pb = nb.substringAfter('-', "")
        return when {
            pa.isEmpty() && pb.isEmpty() -> 0
            pa.isEmpty() -> 1
            pb.isEmpty() -> -1
            else -> pa.compareTo(pb, ignoreCase = true)
        }
    }

    internal fun selectWindowsAsset(assets: List<DesktopReleaseAsset>): DesktopReleaseAsset? {
        val win = assets.filter {
            val l = it.name.lowercase(Locale.US)
            ("windows" in l || "win" in l) && (l.endsWith(".msi") || l.endsWith(".exe") || l.endsWith(".zip"))
        }
        return win.firstOrNull { it.name.endsWith(".msi", ignoreCase = true) }
            ?: win.firstOrNull { it.name.endsWith(".exe", ignoreCase = true) }
            ?: win.firstOrNull { it.name.endsWith(".zip", ignoreCase = true) }
    }

    internal fun parseReleaseJson(raw: String, currentVersion: String): DesktopUpdateInfo? {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        if (root["draft"]?.jsonPrimitive?.booleanOrNull == true) return null
        if (root["prerelease"]?.jsonPrimitive?.booleanOrNull == true) return null
        val tag = root["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (tag.isBlank()) return null
        val ver = tag.removePrefix("v").removePrefix("V")
        if (compareVersions(ver, currentVersion) <= 0) return null
        val htmlUrl = root["html_url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: RELEASES_PAGE_URL
        val notes = root["body"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
        val assets = root["assets"]?.jsonArray?.mapNotNull { el ->
            val o = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val name = o["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val url = o["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val sz = o["size"]?.jsonPrimitive?.longOrNull ?: 0L
            if (name.isNotBlank() && url.isNotBlank()) DesktopReleaseAsset(name, url, sz) else null
        }.orEmpty()
        val chosen = selectWindowsAsset(assets)
        return DesktopUpdateInfo(
            version = ver,
            tagName = tag,
            notes = notes,
            htmlUrl = htmlUrl,
            downloadUrl = chosen?.downloadUrl,
            assetName = chosen?.name,
            assetSizeBytes = chosen?.sizeBytes ?: 0L,
        )
    }
}

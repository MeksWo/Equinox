package com.personal.equinox.data.webdav

import java.net.URI
import java.util.Locale

/**
 * In-memory credentials for [com.personal.equinox.data.Http]'s interceptor.
 *
 * Held outside SharedPreferences so the network layer never touches prefs:
 * [com.personal.equinox.data.settings.AppSettings] publishes here on init and
 * on every WebDAV edit.
 *
 * Scoped strictly to the configured origin (scheme + host + effective port)
 * and base path prefix so credentials are never leaked to another scheme
 * (e.g. HTTP downgrade), port, or unrelated path on a shared reverse proxy.
 */
object WebDavAuth {
    private data class Scope(
        val scheme: String,
        val host: String,
        val port: Int,
        val basePath: String,
        val authHeader: String,
    )

    @Volatile private var scope: Scope? = null

    val host: String? get() = scope?.host
    val authHeader: String? get() = scope?.authHeader

    fun updateOrigin(
        scheme: String?,
        host: String?,
        port: Int,
        basePath: String?,
        header: String?,
    ) {
        val cleanScheme = scheme?.lowercase(Locale.ROOT)?.takeIf { it == "http" || it == "https" }
        val cleanHost = host?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        val cleanHeader = header?.takeIf { it.isNotBlank() }
        if (cleanScheme == null || cleanHost == null || cleanHeader == null) {
            scope = null
            return
        }
        val effectivePort = effectivePort(cleanScheme, port)
        val normalizedPath = normalizeBasePath(basePath)
        scope = Scope(cleanScheme, cleanHost, effectivePort, normalizedPath, cleanHeader)
    }

    fun shouldAuthorize(scheme: String, host: String, port: Int, path: String): Boolean {
        val current = scope ?: return false
        if (!scheme.equals(current.scheme, ignoreCase = true)) return false
        if (!host.equals(current.host, ignoreCase = true)) return false
        if (effectivePort(scheme.lowercase(Locale.ROOT), port) != current.port) return false
        return matchesBasePath(path, current.basePath)
    }

    fun shouldAuthorizeUrl(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val scheme = uri.scheme ?: return false
        val host = uri.host ?: return false
        return shouldAuthorize(scheme, host, uri.port, uri.rawPath.orEmpty())
    }

    private fun effectivePort(scheme: String, port: Int): Int = when {
        port > 0 -> port
        scheme == "https" -> 443
        else -> 80
    }

    private fun normalizeBasePath(raw: String?): String {
        val trimmed = raw.orEmpty().trim().trimEnd('/')
        return if (trimmed.isEmpty() || trimmed == "/") "" else if (trimmed.startsWith("/")) trimmed else "/$trimmed"
    }

    private fun matchesBasePath(requestPath: String, basePath: String): Boolean {
        if (basePath.isEmpty()) return true
        val normReq = if (requestPath.startsWith("/")) requestPath else "/$requestPath"
        if (normReq.equals(basePath, ignoreCase = true)) return true
        return normReq.length > basePath.length &&
            normReq.startsWith(basePath, ignoreCase = true) &&
            normReq[basePath.length] == '/'
    }
}

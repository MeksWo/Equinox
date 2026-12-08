package com.personal.equinox.auth

import android.webkit.CookieManager
import com.personal.equinox.data.DebugLog as Log

/** What the in-app browser is being opened for. */
enum class WebSessionMode {
    /** No usable session yet: sign in to Google. */
    SIGN_IN,

    /**
     * Already signed in, but on the wrong channel. Opens YouTube Music itself
     * so its own Accounts switcher can be used, and takes the session from
     * whatever page the listener ends up on.
     */
    SWITCH_CHANNEL,
}

/**
 * A session lifted out of the in-app browser: the cookie, plus who the page
 * being looked at says it is.
 *
 * The identity fields come from the live page's `ytcfg` rather than from a
 * later server-side fetch of the shell, and that is the entire point. Which
 * channel YouTube Music serves by default is not a question this app gets to
 * answer, but which channel the page in front of the listener is *currently*
 * showing is not a question at all — it is written down in the page. Reading
 * it there is what lets "switch to the channel I want, then save" work.
 *
 * Individual identity fields are nullable because a personal viewer need not
 * have a channel. The capture itself is accepted only from a page whose config
 * says it is signed in, and the API verifies it before it is persisted.
 */
data class CapturedSession(
    val cookie: String,
    /** `DELEGATED_SESSION_ID` — set only while a brand channel is selected. */
    val pageId: String?,
    /** Active identity used as `context.user.onBehalfOfUser`. */
    val dataSyncId: String?,
    /** `SESSION_INDEX` — which Google account in the cookie jar. */
    val authUser: String?,
    val visitorData: String?,
    val clientVersion: String?,
    /** Whether the page reported itself signed in at all. */
    val loggedIn: Boolean,
)

/**
 * The WebView's own cookie jar, which is not the app's.
 *
 * These are separate stores and the difference is invisible until it bites:
 * signing out of Equinox forgets the cookie the app makes requests with, and
 * leaves the browser's copy untouched. The next sign-in then loads
 * accounts.google.com, is recognised immediately, redirects straight through
 * to music.youtube.com and hands back a cookie for the account that was just
 * signed out of — a sign-in screen that cannot be used to sign in as anyone
 * else, and shows barely a flicker while refusing to.
 */
object BrowserSession {

    /**
     * Makes the in-app YouTube page use a saved account without asking Google
     * to sign any account out.
     *
     * The encrypted account registry owns independent cookie snapshots. The
     * WebView, however, has one process-wide jar, so opening the channel picker
     * after selecting an older account would otherwise show whichever account
     * happened to sign in most recently. Replace the local jar with that
     * account's snapshot before loading YouTube Music.
     */
    fun installGoogleCookies(cookieHeader: String) {
        clearGoogleCookies()
        val manager = runCatching { CookieManager.getInstance() }.getOrElse {
            Log.w("Equinox", "no cookie manager to restore: ${it.message}")
            return
        }
        manager.setAcceptCookie(true)
        val entries = cookieHeader.split(';').mapNotNull { entry ->
            val name = entry.substringBefore('=').trim()
            val value = entry.substringAfter('=', "").trim()
            if (name.isEmpty() || value.isEmpty()) null else name to value
        }
        YOUTUBE_ORIGINS.forEach { origin ->
            entries.forEach { (name, value) ->
                val cookie = if (name.startsWith("__Host-")) {
                    "$name=$value; Path=/; Secure"
                } else {
                    "$name=$value; Path=/; Secure; SameSite=None"
                }
                manager.setCookie(origin, cookie)
            }
        }
        runCatching { manager.flush() }
        Log.d("Equinox", "restored ${entries.size} browser cookies for the selected account")
    }

    /**
     * Reads and merges YouTube session cookies across `music.youtube.com`,
     * `www.youtube.com`, and `youtube.com` after flushing the WebView jar.
     *
     * Google's sign-in redirect sometimes places `SAPISID` or `__Secure-3PAPISID`
     * on `.youtube.com` / `www.youtube.com` slightly before `music.youtube.com`
     * re-reads it. Merging (with `music.youtube.com` taking precedence) ensures
     * no signing cookie is ever lost at confirmation time.
     */
    fun readMergedYouTubeCookies(): String? {
        val manager = runCatching { CookieManager.getInstance() }.getOrElse { return null }
        runCatching { manager.flush() }
        val merged = linkedMapOf<String, String>()
        YOUTUBE_ORIGINS.forEach { origin ->
            val raw = manager.getCookie(origin) ?: return@forEach
            raw.split(';').forEach { entry ->
                val name = entry.substringBefore('=').trim()
                val value = entry.substringAfter('=', "").trim()
                if (name.isNotEmpty() && value.isNotEmpty() && name !in merged) {
                    merged[name] = value
                }
            }
        }
        if (merged.isEmpty()) return null
        return merged.entries.joinToString("; ") { (k, v) -> "$k=$v" }
    }

    /**
     * Forgets the Google login the in-app browser is holding.
     *
     * Google's cookies only, by name, rather than [CookieManager.removeAllCookies]:
     * the same jar holds the Discord and Last.fm logins from their own in-app
     * browsers, and signing out of YouTube Music is not a reason to sign out of
     * those. Per RFC 6265bis (strictly enforced by Chromium WebView), `__Secure-`
     * and `__Host-` cookies cannot be expired unless `; Secure` is included (and
     * `__Host-` cookies must omit `Domain=`).
     */
    fun clearGoogleCookies() {
        val manager = runCatching { CookieManager.getInstance() }.getOrElse {
            Log.w("Equinox", "no cookie manager to clear: ${it.message}")
            return
        }
        var cleared = 0
        GOOGLE_ORIGINS.forEach { origin ->
            val jar = manager.getCookie(origin) ?: return@forEach
            val host = origin.substringAfter("://")
            val parentDomain = host.split('.').takeLast(2).joinToString(".")
            jar.split(';').forEach { entry ->
                val name = entry.substringBefore('=').trim()
                if (name.isEmpty()) return@forEach
                val expired = "$name=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Max-Age=0"
                // Host-only forms (required for __Host-* cookies as well as host-scoped cookies)
                manager.setCookie(origin, "$expired; Path=/; Secure")
                manager.setCookie(origin, "$expired; Path=/")
                // Explicit host and domain-wide forms (both Secure and non-Secure)
                if (!name.startsWith("__Host-")) {
                    manager.setCookie(origin, "$expired; Path=/; Domain=$host; Secure")
                    manager.setCookie(origin, "$expired; Path=/; Domain=.$host; Secure")
                    manager.setCookie(origin, "$expired; Path=/; Domain=.$parentDomain; Secure")
                    manager.setCookie(origin, "$expired; Path=/; Domain=$host")
                    manager.setCookie(origin, "$expired; Path=/; Domain=.$host")
                    manager.setCookie(origin, "$expired; Path=/; Domain=.$parentDomain")
                    manager.setCookie(origin, "$expired; Path=/accounts; Secure")
                    manager.setCookie(origin, "$expired; Path=/ServiceLogin; Secure")
                }
                cleared++
            }
        }
        runCatching {
            val storage = android.webkit.WebStorage.getInstance()
            GOOGLE_ORIGINS.forEach { origin -> storage.deleteOrigin(origin) }
            manager.flush()
        }
        Log.d("Equinox", "cleared $cleared browser cookies for Google")
    }

    private val GOOGLE_ORIGINS = listOf(
        "https://music.youtube.com",
        "https://www.youtube.com",
        "https://youtube.com",
        "https://accounts.youtube.com",
        "https://accounts.google.com",
        "https://www.google.com",
        "https://google.com",
    )

    private val YOUTUBE_ORIGINS = listOf(
        "https://music.youtube.com",
        "https://www.youtube.com",
        "https://youtube.com",
    )
}

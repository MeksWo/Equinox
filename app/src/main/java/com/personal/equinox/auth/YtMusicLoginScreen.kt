package com.personal.equinox.auth

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.personal.equinox.data.DebugLog as Log
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

private const val MUSIC_ORIGIN = "https://music.youtube.com"
private const val YOUTUBE_ORIGIN = "https://www.youtube.com"

/**
 * Standard Google web login routing through YouTube's official sign-in handoff
 * (`www.youtube.com/signin?action_handle_signin=true`) so `.youtube.com` and
 * `music.youtube.com` session cookies (`SAPISID`, `SID`, `LOGIN_INFO`,
 * `__Secure-3PAPISID`, etc.) are reliably minted and Brand Account selection
 * works before landing on YouTube Music.
 */
private const val LOGIN_URL =
    "https://accounts.google.com/ServiceLogin" +
        "?ltmpl=music&service=youtube&passive=true&uilel=3" +
        "&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue" +
        "%26app%3Ddesktop%26next%3Dhttps%253A%252F%252Fmusic.youtube.com%252F"

private const val FALLBACK_CHROME_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.6778.200 Mobile Safari/537.36"

private const val TAG = "Equinox"

/**
 * In-app Google sign-in for YouTube Music, and the way to change which channel
 * it listens as.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YtMusicLoginScreen(
    mode: WebSessionMode,
    /** Cookie snapshot to install before opening an existing account's channel picker. */
    initialCookie: String? = null,
    onCaptured: (CapturedSession) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Raise to take the session from the page as it stands. Ignored at its
     * initial value, so arriving on the screen doesn't capture anything.
     */
    captureRequest: Int = 0,
    /** Told when a capture was asked for and there was no session to take. */
    onCaptureUnavailable: () -> Unit = {},
    /** True once a signed-in YouTube Music page is available for confirmation. */
    onPageReady: (Boolean) -> Unit = {},
    /** Loading progress 0..100 for the host's top progress indicator. */
    onLoadingProgress: (Int) -> Unit = {},
    /** For a host that needs the WebView set up differently — the TV app, for its remote. */
    configureWebView: (WebView) -> Unit = {},
) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    val currentOnCaptured by rememberUpdatedState(onCaptured)
    val currentOnUnavailable by rememberUpdatedState(onCaptureUnavailable)
    val currentOnPageReady by rememberUpdatedState(onPageReady)
    val currentOnLoadingProgress by rememberUpdatedState(onLoadingProgress)

    // Let the hardware/gesture Back key step back inside Google's multi-step
    // login flow (email -> password -> 2FA -> channel picker) instead of
    // immediately dismissing the whole login screen.
    BackHandler(enabled = canGoBack) {
        webView?.let { view ->
            if (view.canGoBack()) {
                view.goBack()
            } else {
                canGoBack = false
            }
        }
    }

    LaunchedEffect(captureRequest) {
        if (captureRequest == 0) return@LaunchedEffect
        val view = webView
        if (view == null) currentOnUnavailable()
        else captureFrom(view, currentOnCaptured, currentOnUnavailable)
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webView?.stopLoading()
                webView?.destroy()
            }
            webView = null
        }
    }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { context ->
            val cookieManager = runCatching { CookieManager.getInstance() }.getOrNull()
            cookieManager?.setAcceptCookie(true)
            if (mode == WebSessionMode.SIGN_IN) {
                BrowserSession.clearGoogleCookies()
            } else {
                initialCookie?.let(BrowserSession::installGoogleCookies)
            }
            WebView(context).apply {
                if (mode == WebSessionMode.SIGN_IN) {
                    clearCache(true)
                    clearHistory()
                    clearFormData()
                }
                cookieManager?.setAcceptThirdPartyCookies(this, true)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    @Suppress("DEPRECATION")
                    databaseEnabled = true
                    javaScriptCanOpenWindowsAutomatically = true
                    setSupportMultipleWindows(false)
                    loadWithOverviewMode = true
                    useWideViewPort = true
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    // Google's accounts.google.com actively rejects Android WebViews
                    // exposing "; wv)" or "Version/4.0" with "This browser or app
                    // may not be secure". Present the device's real Chromium version
                    // as standard mobile Chrome instead.
                    userAgentString = sanitizeChromeUserAgent(userAgentString)
                }
                configureWebView(this)

                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        currentOnLoadingProgress(newProgress)
                    }
                }

                fun updateReadiness(view: WebView?, url: String?) {
                    canGoBack = view?.canGoBack() == true
                    val onMusicOrigin = url?.startsWith(MUSIC_ORIGIN) == true
                    val hasSessionCookie = onMusicOrigin &&
                        BrowserSession.readMergedYouTubeCookies()?.let(AuthStore::hasApiSid) == true
                    currentOnPageReady(onMusicOrigin && (mode == WebSessionMode.SWITCH_CHANNEL || hasSessionCookie))
                }

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean {
                        val target = request?.url ?: return false
                        val scheme = target.scheme?.lowercase()
                        // Keep all http(s) redirects inside the WebView and block
                        // native app intents (intent://, vnd.youtube.music://, market://)
                        // that YouTube Music's mobile banner tries to launch.
                        return scheme != "http" && scheme != "https"
                    }

                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        canGoBack = view?.canGoBack() == true
                        currentOnLoadingProgress(15)
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        currentOnLoadingProgress(100)
                        updateReadiness(view, url)
                        // If Google finished authenticating onto www.youtube.com without
                        // forwarding automatically to music.youtube.com, guide the browser
                        // to YouTube Music once valid auth cookies are present.
                        if (url != null &&
                            url.startsWith(YOUTUBE_ORIGIN) &&
                            !url.contains("/signin", ignoreCase = true) &&
                            BrowserSession.readMergedYouTubeCookies()?.let(AuthStore::hasApiSid) == true
                        ) {
                            view?.loadUrl("$MUSIC_ORIGIN/")
                        }
                    }

                    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                        super.doUpdateVisitedHistory(view, url, isReload)
                        updateReadiness(view, url)
                    }
                }

                webView = this
                loadUrl(if (mode == WebSessionMode.SIGN_IN) LOGIN_URL else "$MUSIC_ORIGIN/")
            }
        },
    )
}

/**
 * Removes Android WebView tokens (`; wv` and `Version/x.x`) from the system
 * WebView user-agent so Google Sign-In treats it as a standard Chrome browser
 * rather than blocking login with `disallowed_useragent`.
 */
private fun sanitizeChromeUserAgent(raw: String?): String {
    if (raw.isNullOrBlank()) return FALLBACK_CHROME_UA
    val cleaned = raw
        .replace(Regex(";\\s*wv\\b", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\bVersion/\\S+\\s*", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s{2,}"), " ")
        .trim()
    return cleaned.takeIf { it.contains("Chrome/", ignoreCase = true) } ?: FALLBACK_CHROME_UA
}

/**
 * Takes the session from [view], if it is holding one.
 */
private fun captureFrom(
    view: WebView,
    onCaptured: (CapturedSession) -> Unit,
    onUnavailable: () -> Unit,
) {
    val cookies = BrowserSession.readMergedYouTubeCookies()
    if (cookies == null || !AuthStore.hasApiSid(cookies)) {
        Log.w(TAG, "confirmation requested without a valid YouTube signing cookie")
        onUnavailable()
        return
    }

    view.evaluateJavascript(YTCFG_PROBE) { raw ->
        val config = raw.parseConfig()
        val loggedInFlag = config?.get("loggedIn").let {
            it is JsonPrimitive && it.content == "true"
        }
        val pageId = config?.string("pageId")
        val dataSyncId = pageId ?: normalizeDataSyncId(config?.string("dataSyncId"))
        // Some mobile shells omit LOGGED_IN even after sign-in completed and
        // valid SAPISID cookies are present; MainViewModel.onWebSession still
        // verifies the captured cookie against account/account_menu before saving.
        val effectiveLoggedIn = loggedInFlag || config == null || dataSyncId != null
        if (!effectiveLoggedIn) {
            Log.w(TAG, "confirmation requested before the page exposed a signed-in identity")
            onUnavailable()
            return@evaluateJavascript
        }
        onCaptured(
            CapturedSession(
                cookie = cookies,
                dataSyncId = dataSyncId,
                pageId = pageId,
                authUser = config?.string("authUser"),
                visitorData = config?.string("visitorData"),
                clientVersion = config?.string("clientVersion"),
                loggedIn = true,
            ),
        )
    }
}

/**
 * The identity of the page as the page itself has it.
 * Checks both `window.ytcfg.get(...)` and `window.ytcfg.data_` fallback.
 */
private const val YTCFG_PROBE = """
(function () {
  try {
    var cfg = window.ytcfg;
    if (!cfg) return null;
    var get = function (key) {
      var value = (cfg.get ? cfg.get(key) : null);
      if ((value === undefined || value === null || value === '') && cfg.data_) {
        value = cfg.data_[key];
      }
      return (value === undefined || value === null || value === '') ? null : String(value);
    };
    var loggedInRaw = cfg.get ? cfg.get('LOGGED_IN') : (cfg.data_ ? cfg.data_.LOGGED_IN : false);
    return {
      loggedIn: String(!!loggedInRaw),
      pageId: get('DELEGATED_SESSION_ID'),
      dataSyncId: get('DATASYNC_ID'),
      authUser: get('SESSION_INDEX'),
      visitorData: get('VISITOR_DATA'),
      clientVersion: get('INNERTUBE_CLIENT_VERSION')
    };
  } catch (e) {
    return null;
  }
})()
"""

private val json = Json { ignoreUnknownKeys = true }

/** The probe's result, or null for anything that isn't the object it promises. */
private fun String?.parseConfig(): JsonObject? =
    this?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }

private fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

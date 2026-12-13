package com.personal.equinox.desktop.data

import com.personal.equinox.data.YtMusicRepository
import com.personal.equinox.data.innertube.Innertube
import com.personal.equinox.data.model.Account
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class DesktopAuthSnapshot(
    val cookie: String = "",
    val accountName: String? = null,
    val email: String = "",
    val thumbnailUrl: String? = null,
)

/**
 * Persists an optional YouTube Music browser cookie in `%APPDATA%\Equinox\auth.json`
 * so desktop users can access their real YouTube Music feed, playlists, and likes,
 * or browse and stream freely as a guest without signing in.
 */
object DesktopAuthStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _signedIn = MutableStateFlow(false)
    val signedIn: StateFlow<Boolean> = _signedIn.asStateFlow()

    private val _account = MutableStateFlow<Account?>(null)
    val account: StateFlow<Account?> = _account.asStateFlow()

    fun init() {
        val file = DesktopPaths.authFile
        if (!file.isFile) return
        val snap = runCatching { json.decodeFromString<DesktopAuthSnapshot>(file.readText()) }.getOrNull() ?: return
        val cookie = snap.cookie.trim()
        if (cookie.isNotEmpty()) {
            Innertube.cookie = cookie
            _signedIn.value = true
            if (!snap.accountName.isNullOrBlank()) {
                _account.value = Account(
                    name = snap.accountName,
                    email = snap.email,
                    thumbnailUrl = snap.thumbnailUrl,
                )
            }
        }
    }

    suspend fun signInWithCookie(rawCookie: String): Result<Account> {
        val cleaned = rawCookie.trim().removePrefix("Cookie:").removePrefix("cookie:").trim()
        if (cleaned.isBlank() || (!cleaned.contains("SAPISID=") && !cleaned.contains("__Secure-3PAPISID="))) {
            return Result.failure(IllegalArgumentException("Cookie must include SAPISID from music.youtube.com."))
        }
        val prev = Innertube.cookie
        Innertube.cookie = cleaned
        val res = YtMusicRepository.account()
        return res.onSuccess { acc ->
            _signedIn.value = true
            _account.value = acc
            runCatching {
                DesktopPaths.authFile.writeText(
                    json.encodeToString(
                        DesktopAuthSnapshot(
                            cookie = cleaned,
                            accountName = acc.name,
                            email = acc.email,
                            thumbnailUrl = acc.thumbnailUrl,
                        ),
                    ),
                )
            }
        }.onFailure {
            Innertube.cookie = prev
        }
    }

    suspend fun refreshAccount() {
        if (!_signedIn.value) return
        YtMusicRepository.account().onSuccess { acc ->
            _account.value = acc
            val cookie = Innertube.cookie.orEmpty()
            if (cookie.isNotBlank()) {
                runCatching {
                    DesktopPaths.authFile.writeText(
                        json.encodeToString(
                            DesktopAuthSnapshot(
                                cookie = cookie,
                                accountName = acc.name,
                                email = acc.email,
                                thumbnailUrl = acc.thumbnailUrl,
                            ),
                        ),
                    )
                }
            }
        }
    }

    fun signOut() {
        Innertube.cookie = null
        _signedIn.value = false
        _account.value = null
        runCatching { DesktopPaths.authFile.delete() }
    }
}

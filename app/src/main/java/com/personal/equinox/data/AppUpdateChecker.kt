package com.personal.equinox.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.personal.equinox.BuildConfig
import com.personal.equinox.R
import com.personal.equinox.data.settings.AppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
)

data class UpdateNotificationText(
    val collapsed: String,
    val expanded: String,
)

data class AppUpdateInfo(
    val version: String,
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkUrl: String?,
    val apkName: String?,
    val apkSizeBytes: Long,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val currentVersion: String) : UpdateState
    data class Available(val info: AppUpdateInfo) : UpdateState
    data class Downloading(
        val info: AppUpdateInfo,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdateState {
        val progress: Float
            get() = if (totalBytes > 0L) {
                (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
    }
    data class ReadyToInstall(val info: AppUpdateInfo, val apkFile: File) : UpdateState
    data class Error(val message: String, val info: AppUpdateInfo? = null) : UpdateState
}

/**
 * Checks GitHub Releases (`MeksWo/Equinox`) for newer Equinox builds, posts a
 * one-shot notification per release tag, and offers both in-app APK download +
 * install (via `FileProvider`) and direct browser download.
 */
object AppUpdateChecker {
    const val REPO_OWNER = "MeksWo"
    const val REPO_NAME = "Equinox"
    const val LATEST_RELEASE_API = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/latest"
    const val EXTRA_OPEN_UPDATE = "com.personal.equinox.EXTRA_OPEN_UPDATE"

    private const val PREFS = "equinox_update_checker"
    private const val KEY_LAST_CHECK = "last_check_ms"
    private const val KEY_ETAG = "latest_etag"
    private const val KEY_CACHED_BODY = "cached_release_body"
    private const val KEY_LAST_NOTIFIED = "last_notified_version"

    private const val PERIODIC_WORK = "equinox_app_update_check"
    private const val CHANNEL_ID = "app_updates"
    private const val NOTIFICATION_ID = 4102

    private val CHECK_COOLDOWN_MS = TimeUnit.HOURS.toMillis(6)
    private const val PERIOD_HOURS = 24L
    private const val FLEX_HOURS = 4L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val downloadHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val _availableUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val availableUpdate: StateFlow<AppUpdateInfo?> = _availableUpdate.asStateFlow()

    private val _dialogVisible = MutableStateFlow(false)
    val dialogVisible: StateFlow<Boolean> = _dialogVisible.asStateFlow()

    private val _pendingOpenFromNotification = MutableStateFlow(false)
    val pendingOpenFromNotification: StateFlow<Boolean> = _pendingOpenFromNotification.asStateFlow()

    @Volatile
    private var downloadJob: Job? = null

    fun init(context: Context) {
        val appContext = context.applicationContext
        syncSchedule(appContext, AppSettings.autoCheckUpdates.value)
        // Clear any leftover APK files if the app was just updated to this build.
        scope.launch {
            runCatching { cleanStaleApks(appContext, keepFileName = null) }
        }
    }

    fun syncSchedule(context: Context, enabled: Boolean) {
        val work = WorkManager.getInstance(context.applicationContext)
        if (!enabled) {
            work.cancelUniqueWork(PERIODIC_WORK)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<AppUpdateWorker>(
            PERIOD_HOURS,
            TimeUnit.HOURS,
            FLEX_HOURS,
            TimeUnit.HOURS,
        ).setConstraints(constraints).build()
        work.enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun consumeIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_UPDATE, false) == true) {
            intent.removeExtra(EXTRA_OPEN_UPDATE)
            _pendingOpenFromNotification.value = true
        }
    }

    fun openDialog() {
        val info = _availableUpdate.value
        if (info != null && _state.value !is UpdateState.Downloading && _state.value !is UpdateState.ReadyToInstall) {
            _state.value = UpdateState.Available(info)
        }
        _dialogVisible.value = true
    }

    fun dismissDialog() {
        _dialogVisible.value = false
        _pendingOpenFromNotification.value = false
    }

    fun handleNotificationTap(context: Context) {
        _pendingOpenFromNotification.value = false
        val cached = _availableUpdate.value
        if (cached != null) {
            openDialog()
            return
        }
        _dialogVisible.value = true
        scope.launch {
            checkForUpdate(
                context = context.applicationContext,
                force = true,
                showDialogIfAvailable = true,
                postNotification = false,
            )
        }
    }

    fun skipVersion(version: String) {
        AppSettings.setSkippedUpdateVersion(version)
        _dialogVisible.value = false
    }

    fun checkInBackground(context: Context, force: Boolean = false, openDialogOnResult: Boolean = false) {
        val appContext = context.applicationContext
        if (openDialogOnResult) {
            _dialogVisible.value = true
        }
        scope.launch {
            checkForUpdate(
                context = appContext,
                force = force,
                showDialogIfAvailable = openDialogOnResult || !force,
                postNotification = false,
            )
        }
    }

    suspend fun checkForUpdate(
        context: Context,
        force: Boolean = false,
        showDialogIfAvailable: Boolean = false,
        postNotification: Boolean = false,
    ): AppUpdateInfo? = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastCheck = prefs.getLong(KEY_LAST_CHECK, 0L)

        // Reuse cached result inside cooldown unless user tapped Check manually.
        if (!force && now - lastCheck < CHECK_COOLDOWN_MS) {
            val cachedBody = prefs.getString(KEY_CACHED_BODY, null)
            val cachedInfo = cachedBody?.let {
                parseReleaseJson(it, BuildConfig.VERSION_NAME, Build.SUPPORTED_ABIS.toList())
            }
            _availableUpdate.value = cachedInfo
            if (cachedInfo != null && cachedInfo.version != AppSettings.skippedUpdateVersion.value) {
                if (showDialogIfAvailable) {
                    if (_state.value !is UpdateState.Downloading && _state.value !is UpdateState.ReadyToInstall) {
                        _state.value = UpdateState.Available(cachedInfo)
                    }
                    _dialogVisible.value = true
                }
                if (postNotification) {
                    maybeNotifyOnce(appContext, prefs, cachedInfo)
                }
            }
            return@withContext cachedInfo
        }

        if (force) {
            _state.value = UpdateState.Checking
        }

        val reqBuilder = Request.Builder()
            .url(LATEST_RELEASE_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Equinox/${BuildConfig.VERSION_NAME}")
        val savedEtag = prefs.getString(KEY_ETAG, null)
        if (!force && !savedEtag.isNullOrBlank()) {
            reqBuilder.header("If-None-Match", savedEtag)
        }

        val rawBody: String = try {
            http.newCall(reqBuilder.build()).execute().use { resp ->
                when (resp.code) {
                    304 -> {
                        prefs.edit().putLong(KEY_LAST_CHECK, now).apply()
                        prefs.getString(KEY_CACHED_BODY, null) ?: return@withContext null
                    }
                    in 200..299 -> {
                        val body = resp.body?.string().orEmpty()
                        val etag = resp.header("ETag")
                        prefs.edit()
                            .putLong(KEY_LAST_CHECK, now)
                            .putString(KEY_CACHED_BODY, body)
                            .apply { if (!etag.isNullOrBlank()) putString(KEY_ETAG, etag) }
                            .apply()
                        body
                    }
                    else -> {
                        if (force) {
                            _state.value = UpdateState.Error(
                                appContext.getString(R.string.update_check_failed, "HTTP ${resp.code}"),
                                _availableUpdate.value,
                            )
                        }
                        return@withContext null
                    }
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (force) {
                _state.value = UpdateState.Error(
                    e.localizedMessage ?: appContext.getString(R.string.update_check_failed_generic),
                    _availableUpdate.value,
                )
            }
            return@withContext null
        }

        val info = parseReleaseJson(rawBody, BuildConfig.VERSION_NAME, Build.SUPPORTED_ABIS.toList())
        _availableUpdate.value = info

        if (info == null) {
            if (force) {
                _state.value = UpdateState.UpToDate(BuildConfig.VERSION_NAME)
            }
            return@withContext null
        }

        val skipped = AppSettings.skippedUpdateVersion.value
        val existingApk = cachedApkFor(appContext, info)
        if (existingApk != null && isValidEquinoxApk(appContext, existingApk)) {
            _state.value = UpdateState.ReadyToInstall(info, existingApk)
        } else if (_state.value !is UpdateState.Downloading) {
            _state.value = UpdateState.Available(info)
        }

        if (force || (showDialogIfAvailable && info.version != skipped)) {
            _dialogVisible.value = true
        }

        if (postNotification && info.version != skipped) {
            maybeNotifyOnce(appContext, prefs, info)
        }

        info
    }

    /**
     * Option A: downloads the ABI-matched APK into `cacheDir/updates/` with live
     * progress and hands it to Android's package installer via `FileProvider`.
     */
    fun downloadAndInstall(context: Context, info: AppUpdateInfo) {
        val url = info.apkUrl
        if (url.isNullOrBlank() || !isTrustedHttpsUrl(url)) {
            openInBrowser(context, info, preferReleasePage = true)
            return
        }
        val appContext = context.applicationContext
        val existing = cachedApkFor(appContext, info)
        if (existing != null && isValidEquinoxApk(appContext, existing)) {
            _state.value = UpdateState.ReadyToInstall(info, existing)
            launchInstaller(context, existing)
            return
        }

        downloadJob?.cancel()
        downloadJob = scope.launch {
            val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
            val safeName = sanitizeApkFileName(info.apkName ?: "Equinox-v${info.version}.apk")
            val targetFile = File(updatesDir, safeName)
            val partFile = File(updatesDir, "$safeName.part")
            _state.value = UpdateState.Downloading(info, 0L, info.apkSizeBytes)

            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Equinox/${BuildConfig.VERSION_NAME}")
                    .build()
                downloadHttp.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        _state.value = UpdateState.Error(
                            appContext.getString(R.string.update_download_failed, "HTTP ${resp.code}"),
                            info,
                        )
                        return@launch
                    }
                    val body = resp.body ?: run {
                        _state.value = UpdateState.Error(
                            appContext.getString(R.string.update_download_failed, "Empty body"),
                            info,
                        )
                        return@launch
                    }
                    val total = body.contentLength().takeIf { it > 0L } ?: info.apkSizeBytes
                    var downloaded = 0L
                    var lastEmit = 0L
                    body.byteStream().use { input ->
                        FileOutputStream(partFile).use { output ->
                            val buffer = ByteArray(32 * 1024)
                            while (isActive) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmit >= 120L || (total > 0L && downloaded >= total)) {
                                    lastEmit = now
                                    _state.value = UpdateState.Downloading(info, downloaded, total)
                                }
                            }
                            output.fd.sync()
                        }
                    }
                    if (!isActive) {
                        partFile.delete()
                        _state.value = UpdateState.Available(info)
                        return@launch
                    }
                }

                if (!isValidEquinoxApk(appContext, partFile)) {
                    partFile.delete()
                    _state.value = UpdateState.Error(
                        appContext.getString(R.string.update_invalid_apk),
                        info,
                    )
                    return@launch
                }

                if (targetFile.exists()) targetFile.delete()
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }
                cleanStaleApks(appContext, keepFileName = targetFile.name)
                _state.value = UpdateState.ReadyToInstall(info, targetFile)

                withContext(Dispatchers.Main) {
                    launchInstaller(context, targetFile)
                }
            } catch (e: CancellationException) {
                partFile.delete()
                _state.value = UpdateState.Available(info)
            } catch (e: Exception) {
                partFile.delete()
                _state.value = UpdateState.Error(
                    e.localizedMessage ?: appContext.getString(R.string.update_download_failed_generic),
                    info,
                )
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        val current = _availableUpdate.value
        _state.value = if (current != null) UpdateState.Available(current) else UpdateState.Idle
    }

    /**
     * Hands the verified cached APK to Android's package installer via FileProvider.
     * If "Install unknown apps" is not yet granted, opens that exact system toggle
     * while keeping [UpdateState.ReadyToInstall] ready so the user does not re-download.
     */
    fun launchInstaller(context: Context, apkFile: File): Boolean {
        if (!apkFile.isFile) return false
        if (!context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(permIntent) }
            return false
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(installIntent)
            true
        }.getOrDefault(false)
    }

    /**
     * Option B: opens the direct ABI APK download URL (or GitHub Release page)
     * in the user's browser without requiring in-app package install permission.
     */
    fun openInBrowser(context: Context, info: AppUpdateInfo, preferReleasePage: Boolean = false) {
        val raw = if (preferReleasePage) info.htmlUrl else (info.apkUrl ?: info.htmlUrl)
        val url = raw.takeIf(::isTrustedHttpsUrl) ?: RELEASES_PAGE_URL
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    private fun cachedApkFor(context: Context, info: AppUpdateInfo): File? {
        val name = sanitizeApkFileName(info.apkName ?: "Equinox-v${info.version}.apk")
        val file = File(File(context.cacheDir, "updates"), name)
        return file.takeIf { it.isFile && it.length() > 1_000_000L }
    }

    private fun cleanStaleApks(context: Context, keepFileName: String?) {
        val dir = File(context.cacheDir, "updates")
        if (!dir.isDirectory) return
        dir.listFiles()?.forEach { f ->
            if (f.name != keepFileName) f.delete()
        }
    }

    private fun isValidEquinoxApk(context: Context, file: File): Boolean {
        if (!file.isFile || file.length() < 1_000_000L) return false
        val header = ByteArray(4)
        val read = runCatching { file.inputStream().use { it.read(header) } }.getOrDefault(0)
        if (read < 4 || header[0] != 0x50.toByte() || header[1] != 0x4B.toByte()) return false
        val archiveInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageArchiveInfo(
                    file.absolutePath,
                    PackageManager.PackageInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
            }
        }.getOrNull() ?: return false
        if (archiveInfo.packageName != context.packageName) return false
        val archiveCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archiveInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            archiveInfo.versionCode.toLong()
        }
        return archiveCode >= BuildConfig.VERSION_CODE.toLong()
    }

    private fun maybeNotifyOnce(
        context: Context,
        prefs: android.content.SharedPreferences,
        info: AppUpdateInfo,
    ) {
        val lastNotified = prefs.getString(KEY_LAST_NOTIFIED, null)
        if (lastNotified == info.version) return
        if (postUpdateNotification(context, info)) {
            prefs.edit().putString(KEY_LAST_NOTIFIED, info.version).apply()
        }
    }

    private fun postUpdateNotification(context: Context, info: AppUpdateInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return false
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.app_updates_channel),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        val openIntent = launchIntent.apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_UPDATE, true)
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = "Equinox v${info.version}"
        val sizeText = formatApkSize(info.apkSizeBytes)
        val subText = listOfNotNull(context.getString(R.string.software_update), sizeText).joinToString(" · ")
        val fallback = context.getString(R.string.update_ready_body, "v${info.version}")
        val summary = buildNotificationSummary(info.releaseNotes, fallback)

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_logo)
            .setContentTitle(title)
            .setSubText(subText)
            .setContentText(summary.collapsed)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle(title)
                    .bigText(summary.expanded)
                    .setSummaryText(subText),
            )
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)

        return runCatching {
            manager.notify(NOTIFICATION_ID, builder.build())
            true
        }.getOrDefault(false)
    }

    // ---- Pure testable logic ------------------------------------------------

    private val headingPattern = Regex("^#{1,6}\\s*(.+)$")
    private val bulletPattern = Regex("^(?:[-*•]|\\d+[.)])\\s+(.+)$")
    private val hrPattern = Regex("^[-*_]{3,}$")
    private val mdLinkPattern = Regex("\\[([^\\]]+)]\\([^)]+\\)")
    private val mdBoldPattern = Regex("\\*\\*(.+?)\\*\\*|__(.+?)__")
    private val mdItalicPattern = Regex("(?<!\\w)\\*([^*\\n]+)\\*(?!\\w)")
    private val htmlTagPattern = Regex("^<[^>]+>$")
    private val multiSpacePattern = Regex("\\s{2,}")
    private val skippedSectionPrefixes = listOf(
        "upgrading",
        "which apk",
        "download",
        "installation",
        "checksum",
        "sha256",
        "sha-256",
        "verification",
    )

    internal fun formatApkSize(sizeBytes: Long): String? =
        if (sizeBytes > 0L) String.format(Locale.US, "%.1f MB", sizeBytes / (1024f * 1024f)) else null

    internal fun cleanInlineMarkdown(raw: String): String = raw
        .replace(mdLinkPattern, "$1")
        .replace(mdBoldPattern) { m -> m.groupValues[1].ifEmpty { m.groupValues[2] } }
        .replace(mdItalicPattern, "$1")
        .replace("`", "")
        .replace(multiSpacePattern, " ")
        .trim()

    private fun isSkippedHeading(cleanedHeading: String): Boolean {
        val lower = cleanedHeading.lowercase(Locale.US)
        return skippedSectionPrefixes.any { lower.startsWith(it) }
    }

    private fun isBoilerplateLine(cleaned: String): Boolean {
        val lower = cleaned.lowercase(Locale.US)
        return lower.startsWith("full changelog:") ||
            lower.startsWith("full changelog ") ||
            lower.startsWith("what's new in equinox") ||
            lower.startsWith("whats new in equinox")
    }

    private fun truncateAtWord(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        if (maxChars <= 1) return "…"
        val slice = text.substring(0, maxChars - 1)
        val lastSpace = slice.lastIndexOf(' ')
        val cut = if (lastSpace >= maxChars / 2) slice.substring(0, lastSpace) else slice
        return cut.trimEnd(' ', ',', ';', ':', '-', '·') + "…"
    }

    /**
     * Extracts clean, readable changelog highlights from GitHub Release markdown
     * for both collapsed one-line preview and expanded `BigTextStyle` notifications.
     */
    internal fun buildNotificationSummary(
        rawNotes: String,
        fallbackText: String,
        maxBullets: Int = 5,
        maxExpandedChars: Int = 460,
        maxCollapsedChars: Int = 110,
    ): UpdateNotificationText {
        val bullets = mutableListOf<String>()
        val prose = mutableListOf<String>()
        var skippingSection = false

        for (rawLine in rawNotes.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || hrPattern.matches(trimmed) || htmlTagPattern.matches(trimmed)) continue

            val headingMatch = headingPattern.matchEntire(trimmed)
            if (headingMatch != null) {
                val heading = cleanInlineMarkdown(headingMatch.groupValues[1])
                skippingSection = isSkippedHeading(heading)
                continue
            }
            if (skippingSection || trimmed.startsWith("|")) continue

            val bulletMatch = bulletPattern.matchEntire(trimmed)
            if (bulletMatch != null) {
                val item = cleanInlineMarkdown(bulletMatch.groupValues[1])
                if (item.isNotEmpty() && !isBoilerplateLine(item)) {
                    bullets += item
                }
                continue
            }

            val cleaned = cleanInlineMarkdown(trimmed.removePrefix(">").trim())
            if (cleaned.isNotEmpty() && !isBoilerplateLine(cleaned)) {
                prose += cleaned
            }
        }

        val items = bullets.ifEmpty { prose }
        if (items.isEmpty()) {
            return UpdateNotificationText(collapsed = fallbackText, expanded = fallbackText)
        }

        val collapsed = truncateAtWord(items.first(), maxCollapsedChars)
        val useBulletPrefix = bullets.isNotEmpty()
        val chosen = mutableListOf<String>()
        var totalLen = 0
        var truncated = false

        for ((index, item) in items.withIndex()) {
            if (index >= maxBullets) {
                truncated = true
                break
            }
            val prefix = if (useBulletPrefix) "• " else ""
            val separatorLen = if (chosen.isEmpty()) 0 else 1
            val remaining = maxExpandedChars - totalLen - separatorLen
            if (remaining < 24) {
                truncated = true
                break
            }
            val formatted = prefix + truncateAtWord(item, remaining - prefix.length)
            if (formatted.endsWith("…")) truncated = true
            chosen += formatted
            totalLen += separatorLen + formatted.length
        }

        val expandedBody = chosen.joinToString("\n")
        val expanded = if (truncated && !expandedBody.endsWith("…") && items.size > chosen.size) {
            "$expandedBody\n…"
        } else {
            expandedBody
        }
        return UpdateNotificationText(collapsed = collapsed, expanded = expanded)
    }

    /**
     * Cleans GitHub Release markdown for the scrollable in-app update dialog,
     * omitting redundant APK tables and raw compare URLs already handled by the UI.
     */
    internal fun formatReleaseNotesForDialog(rawNotes: String): String {
        val out = mutableListOf<String>()
        var skippingSection = false

        for (rawLine in rawNotes.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || hrPattern.matches(trimmed) || htmlTagPattern.matches(trimmed)) continue

            val headingMatch = headingPattern.matchEntire(trimmed)
            if (headingMatch != null) {
                val heading = cleanInlineMarkdown(headingMatch.groupValues[1])
                skippingSection = isSkippedHeading(heading)
                if (!skippingSection && heading.isNotEmpty()) {
                    if (out.isNotEmpty()) out += ""
                    out += heading
                }
                continue
            }
            if (skippingSection || trimmed.startsWith("|")) continue

            val bulletMatch = bulletPattern.matchEntire(trimmed)
            if (bulletMatch != null) {
                val item = cleanInlineMarkdown(bulletMatch.groupValues[1])
                if (item.isNotEmpty() && !item.lowercase(Locale.US).startsWith("full changelog:")) {
                    out += "• $item"
                }
                continue
            }

            val cleaned = cleanInlineMarkdown(trimmed.removePrefix(">").trim())
            if (cleaned.isNotEmpty() && !cleaned.lowercase(Locale.US).startsWith("full changelog:")) {
                out += cleaned
            }
        }
        return out.joinToString("\n").trim()
    }

    internal fun isTrustedHttpsUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.startsWith("https://github.com/") ||
            lower.startsWith("https://objects.githubusercontent.com/") ||
            lower.startsWith("https://release-assets.githubusercontent.com/")
    }

    internal fun sanitizeApkFileName(raw: String): String =
        raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "equinox-update.apk" }

    internal fun normalizeVersion(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V")

    /**
     * Compares semver-like versions (`1.0.1 > 1.0.0`, `1.10.0 > 1.2.9`,
     * `1.0.0 > 1.0.0-beta.1`). Returns > 0 when [a] is newer than [b].
     */
    internal fun compareVersions(a: String, b: String): Int {
        val na = normalizeVersion(a)
        val nb = normalizeVersion(b)
        val coreA = na.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val coreB = nb.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(coreA.size, coreB.size)
        for (i in 0 until maxLen) {
            val pa = coreA.getOrElse(i) { 0 }
            val pb = coreB.getOrElse(i) { 0 }
            if (pa != pb) return pa.compareTo(pb)
        }
        val preA = na.substringAfter('-', "")
        val preB = nb.substringAfter('-', "")
        return when {
            preA.isEmpty() && preB.isEmpty() -> 0
            preA.isEmpty() -> 1
            preB.isEmpty() -> -1
            else -> preA.compareTo(preB, ignoreCase = true)
        }
    }

    internal fun selectBestApkAsset(
        assets: List<ReleaseAsset>,
        supportedAbis: List<String>,
    ): ReleaseAsset? {
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) && it.downloadUrl.isNotBlank() }
        if (apks.isEmpty()) return null
        for (abi in supportedAbis) {
            val norm = abi.lowercase()
            apks.firstOrNull { it.name.lowercase().contains(norm) }?.let { return it }
        }
        apks.firstOrNull { it.name.lowercase().contains("universal") }?.let { return it }
        return apks.first()
    }

    internal fun parseReleaseJson(
        body: String,
        currentVersion: String,
        supportedAbis: List<String>,
    ): AppUpdateInfo? {
        val root: JsonObject = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        if (root["draft"]?.jsonPrimitive?.booleanOrNull == true) return null
        if (root["prerelease"]?.jsonPrimitive?.booleanOrNull == true) return null
        val tagName = root["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (tagName.isBlank()) return null
        val remoteVersion = normalizeVersion(tagName)
        if (compareVersions(remoteVersion, currentVersion) <= 0) return null

        val htmlUrl = root["html_url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: RELEASES_PAGE_URL
        val title = root["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: "Equinox v$remoteVersion"
        val notes = root["body"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
        val assets = root["assets"]?.jsonArray?.mapNotNull { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val url = obj["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val size = obj["size"]?.jsonPrimitive?.longOrNull ?: 0L
            if (name.isNotBlank() && url.isNotBlank()) ReleaseAsset(name, url, size) else null
        }.orEmpty()
        val chosen = selectBestApkAsset(assets, supportedAbis)

        return AppUpdateInfo(
            version = remoteVersion,
            tagName = tagName,
            title = title,
            releaseNotes = notes,
            htmlUrl = htmlUrl,
            apkUrl = chosen?.downloadUrl,
            apkName = chosen?.name,
            apkSizeBytes = chosen?.sizeBytes ?: 0L,
        )
    }
}

/** Background periodic check that posts one notification per new GitHub Release tag. */
class AppUpdateWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!AppSettings.autoCheckUpdates.value) {
            AppUpdateChecker.syncSchedule(applicationContext, enabled = false)
            return Result.success()
        }
        AppUpdateChecker.checkForUpdate(
            context = applicationContext,
            force = false,
            showDialogIfAvailable = false,
            postNotification = true,
        )
        return Result.success()
    }
}

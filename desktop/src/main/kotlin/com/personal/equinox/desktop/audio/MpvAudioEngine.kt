package com.personal.equinox.desktop.audio

import com.personal.equinox.playback.EqLayout
import com.personal.equinox.ui.player.AudioOutputDevice
import com.personal.equinox.ui.player.AudioOutputKind
import com.personal.equinox.ui.player.OutputFormatUi
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.security.KeyStore
import java.util.Base64
import java.util.Locale
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * In-process JNA binding to official GPL-3.0 `libmpv-2.dll`.
 * Provides instant seek, native YouTube HTTPS streaming with custom headers,
 * FLAC/ALAC/Opus/MP3/WAV/DSD decoding, WASAPI Exclusive bit-perfect output,
 * hardware audio device enumeration, and live 7-band parametric EQ via `lavfi`.
 */
interface LibMpv : Library {
    fun mpv_create(): Pointer?
    fun mpv_initialize(ctx: Pointer): Int
    fun mpv_set_option_string(ctx: Pointer, name: String, data: String): Int
    fun mpv_set_property_string(ctx: Pointer, name: String, data: String): Int
    fun mpv_get_property_string(ctx: Pointer, name: String): Pointer?
    fun mpv_command(ctx: Pointer, args: Array<String?>): Int
    fun mpv_wait_event(ctx: Pointer, timeout: Double): Pointer?
    fun mpv_terminate_destroy(ctx: Pointer)
    fun mpv_free(data: Pointer)
}

data class MpvAudioDevice(
    val id: Int,
    val mpvName: String,
    val description: String,
    val kind: AudioOutputKind,
)

class MpvAudioEngine(
    private val onTrackEnded: () -> Unit,
    private val onPlaybackError: (String) -> Unit,
    private val onMetadataUpdated: (title: String?, artist: String?, durationMs: Long) -> Unit = { _, _, _ -> },
) : AutoCloseable {

    private var lib: LibMpv? = null
    private var ctx: Pointer? = null
    private val lock = Any()

    @Volatile
    var isAvailable: Boolean = false
        private set

    @Volatile
    var unavailableReason: String? = null
        private set

    @Volatile
    private var closed = false

    @Volatile
    private var lastDevices: List<MpvAudioDevice> = emptyList()

    @Volatile
    private var selectedDeviceName: String = "auto"

    @Volatile
    private var exclusiveMode: Boolean = false

    @Volatile
    private var suppressNextEndEvent: Boolean = false

    private var eventThread: Thread? = null

    init {
        initMpv()
    }

    private fun initMpv() {
        try {
            val loaded = loadLibMpv()
            val handle = loaded.mpv_create() ?: error("mpv_create() returned null")
            loaded.mpv_set_option_string(handle, "vo", "null")
            loaded.mpv_set_option_string(handle, "vid", "no")
            loaded.mpv_set_option_string(handle, "audio-display", "no")
            loaded.mpv_set_option_string(handle, "ytdl", "no")
            loaded.mpv_set_option_string(handle, "idle", "yes")
            loaded.mpv_set_option_string(handle, "keep-open", "no")
            loaded.mpv_set_option_string(handle, "cache", "yes")
            loaded.mpv_set_option_string(handle, "demuxer-max-bytes", "64MiB")
            loaded.mpv_set_option_string(handle, "demuxer-max-back-bytes", "16MiB")
            loaded.mpv_set_option_string(handle, "volume-max", "100")
            loaded.mpv_set_option_string(handle, "ao", "wasapi")
            loaded.mpv_set_option_string(handle, "terminal", "no")
            loaded.mpv_set_option_string(handle, "http-proxy", "")
            // Ensure lavf:// loopback requests to LocalStreamProxy never route through an env HTTP proxy.
            loaded.mpv_set_option_string(handle, "stream-lavf-o", "http_proxy=")
            // Supply the JVM's official trusted Root CA bundle to libmpv for any direct HTTPS calls.
            exportJvmCaBundle()?.let { caPem ->
                loaded.mpv_set_option_string(handle, "tls-verify", "yes")
                loaded.mpv_set_option_string(handle, "tls-ca-file", caPem.absolutePath)
            }
            val rc = loaded.mpv_initialize(handle)
            if (rc < 0) {
                loaded.mpv_terminate_destroy(handle)
                error("mpv_initialize failed with code $rc")
            }
            lib = loaded
            ctx = handle
            isAvailable = true
            startEventLoop()
        } catch (t: Throwable) {
            isAvailable = false
            unavailableReason = t.message ?: t.javaClass.simpleName
        }
    }

    private fun loadLibMpv(): LibMpv {
        val candidates = buildList {
            System.getProperty("compose.application.resources.dir")?.let { dir ->
                add(File(dir, "libmpv-2.dll"))
                add(File(dir, "mpv-2.dll"))
            }
            val cwd = File(System.getProperty("user.dir", "."))
            add(File(cwd, "desktop/appResources/windows-x64/libmpv-2.dll"))
            add(File(cwd, "appResources/windows-x64/libmpv-2.dll"))
            add(File(cwd, "libmpv-2.dll"))
            add(File(cwd, "app/resources/libmpv-2.dll"))
        }
        val existing = candidates.firstOrNull { it.isFile }
        return if (existing != null) {
            Native.load(existing.absolutePath, LibMpv::class.java)
        } else {
            Native.load("libmpv-2", LibMpv::class.java)
        }
    }

    private fun startEventLoop() {
        eventThread = thread(name = "equinox-mpv-events", isDaemon = true) {
            val l = lib ?: return@thread
            val c = ctx ?: return@thread
            while (!closed) {
                val evPtr = runCatching { l.mpv_wait_event(c, 0.25) }.getOrNull() ?: continue
                val eventId = evPtr.getInt(0)
                when (eventId) {
                    MPV_EVENT_SHUTDOWN -> break
                    MPV_EVENT_END_FILE -> {
                        // On 64-bit Windows mpv_event layout: int event_id(0), int error(4),
                        // uint64 reply_userdata(8), void* data(16).
                        val dataPtr = evPtr.getPointer(16)
                        val reason = if (dataPtr != null) dataPtr.getInt(0) else -1
                        if (suppressNextEndEvent && reason == MPV_END_FILE_REASON_STOP) {
                            suppressNextEndEvent = false
                        } else if (reason == MPV_END_FILE_REASON_EOF) {
                            onTrackEnded()
                        } else if (reason == MPV_END_FILE_REASON_ERROR) {
                            val errCode = if (dataPtr != null) dataPtr.getInt(4) else -1
                            onPlaybackError("Audio playback error (mpv $errCode)")
                        }
                    }
                    MPV_EVENT_FILE_LOADED -> {
                        val title = getProperty("media-title")
                        val artist = getProperty("metadata/by-key/artist")
                            ?: getProperty("metadata/by-key/ARTIST")
                        val durMs = currentDurationMs()
                        onMetadataUpdated(title, artist, durMs)
                    }
                }
            }
        }
    }

    fun load(
        source: String,
        headers: Map<String, String> = emptyMap(),
        startPaused: Boolean = false,
        mediaTitle: String? = null,
    ) {
        synchronized(lock) {
            val l = lib ?: return
            val c = ctx ?: return
            suppressNextEndEvent = true
            val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
                ?: DEFAULT_USER_AGENT
            l.mpv_set_property_string(c, "user-agent", ua)
            val extraHeaders = headers.entries
                .filterNot { it.key.equals("User-Agent", ignoreCase = true) }
                .joinToString(",") { (k, v) -> "$k: $v" }
            l.mpv_set_property_string(c, "http-header-fields", extraHeaders)
            if (!mediaTitle.isNullOrBlank()) {
                l.mpv_set_property_string(c, "force-media-title", mediaTitle)
            }
            l.mpv_set_property_string(c, "pause", if (startPaused) "yes" else "no")
            l.mpv_command(c, arrayOf("loadfile", normalizePlaybackSource(source), "replace", null))
        }
    }

    fun setPaused(paused: Boolean) {
        synchronized(lock) {
            val l = lib ?: return
            val c = ctx ?: return
            l.mpv_set_property_string(c, "pause", if (paused) "yes" else "no")
        }
    }

    fun stop() {
        synchronized(lock) {
            val l = lib ?: return
            val c = ctx ?: return
            suppressNextEndEvent = true
            l.mpv_command(c, arrayOf("stop", null))
        }
    }

    fun seekMs(positionMs: Long) {
        synchronized(lock) {
            val l = lib ?: return
            val c = ctx ?: return
            val sec = String.format(Locale.US, "%.3f", positionMs.coerceAtLeast(0L) / 1000.0)
            l.mpv_command(c, arrayOf("seek", sec, "absolute", null))
        }
    }

    fun setVolume(level: Float) {
        synchronized(lock) {
            val l = lib ?: return
            val c = ctx ?: return
            val pct = (level.coerceIn(0f, 1f) * 100f).roundToInt()
            l.mpv_set_property_string(c, "volume", pct.toString())
        }
    }

    fun setWasapiExclusive(enabled: Boolean) {
        exclusiveMode = enabled
        synchronized(lock) {
            val l = lib ?: return
            val c = ctx ?: return
            l.mpv_set_property_string(c, "audio-exclusive", if (enabled) "yes" else "no")
        }
    }

    fun setAudioDevice(mpvDeviceName: String) {
        selectedDeviceName = mpvDeviceName.ifBlank { "auto" }
        synchronized(lock) {
            val l = lib ?: return
            val c = ctx ?: return
            l.mpv_set_property_string(c, "audio-device", selectedDeviceName)
        }
    }

    fun selectAudioDeviceById(id: Int?): String {
        val target = if (id == null) "auto" else lastDevices.firstOrNull { it.id == id }?.mpvName ?: "auto"
        setAudioDevice(target)
        return target
    }

    fun applyEqualizer(enabled: Boolean, bandsDb: List<Float>) {
        synchronized(lock) {
            val l = lib ?: return
            val c = ctx ?: return
            val graph = if (enabled) buildLavfiEqualizerGraph(bandsDb) else ""
            l.mpv_set_property_string(c, "af", graph)
        }
    }

    fun listAudioDevices(): List<MpvAudioDevice> {
        val raw = getProperty("audio-device-list") ?: return emptyList()
        return parseMpvAudioDevices(raw).also { lastDevices = it }
    }

    fun toOutputDevices(): List<AudioOutputDevice> {
        val active = getProperty("audio-device") ?: selectedDeviceName
        val devices = listAudioDevices()
        return devices.map { dev ->
            AudioOutputDevice(
                id = dev.id,
                name = dev.description,
                kind = dev.kind,
                isActive = dev.mpvName == active,
            )
        }
    }

    fun currentPositionMs(): Long {
        val sec = getProperty("time-pos")?.toDoubleOrNull() ?: return 0L
        return (sec * 1000.0).toLong().coerceAtLeast(0L)
    }

    fun currentDurationMs(): Long {
        val sec = getProperty("duration")?.toDoubleOrNull() ?: return 0L
        return (sec * 1000.0).toLong().coerceAtLeast(0L)
    }

    fun isCoreIdle(): Boolean = getProperty("core-idle") == "yes"

    fun isPaused(): Boolean = getProperty("pause") == "yes"

    fun currentOutputFormat(): OutputFormatUi {
        val format = getProperty("audio-params/format")
        val sampleRate = getProperty("audio-params/samplerate")?.toIntOrNull()
        val bitrate = getProperty("audio-bitrate")?.toDoubleOrNull()?.div(1000.0)?.roundToInt()
        return formatAudioParams(format, sampleRate, bitrate, exclusiveMode)
    }

    private fun getProperty(name: String): String? = synchronized(lock) {
        val l = lib ?: return null
        val c = ctx ?: return null
        val ptr = l.mpv_get_property_string(c, name) ?: return null
        try {
            ptr.getString(0)
        } finally {
            l.mpv_free(ptr)
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        synchronized(lock) {
            val l = lib
            val c = ctx
            ctx = null
            if (l != null && c != null) {
                runCatching { l.mpv_terminate_destroy(c) }
            }
        }
    }

    companion object {
        private const val MPV_EVENT_SHUTDOWN = 1
        private const val MPV_EVENT_END_FILE = 7
        private const val MPV_EVENT_FILE_LOADED = 8
        private const val MPV_END_FILE_REASON_EOF = 0
        private const val MPV_END_FILE_REASON_STOP = 2
        private const val MPV_END_FILE_REASON_ERROR = 4
        private const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"

        private val json = Json { ignoreUnknownKeys = true }

        /**
         * Routes loopback `LocalStreamProxy` URLs through `lavf://` so FFmpeg honors
         * `stream-lavf-o=http_proxy=` and bypasses any system/env proxy on `127.0.0.1`.
         */
        internal fun normalizePlaybackSource(source: String): String =
            if (source.startsWith("http://127.0.0.1:")) "lavf://$source" else source

        /**
         * Exports trusted Root CA certificates from the bundled JDK's default
         * [X509TrustManager] into `%LOCALAPPDATA%\Equinox\cache\cacerts.pem`
         * so MinGW-built `libmpv`/`libcurl` performs full TLS verification on Windows.
         */
        internal fun exportJvmCaBundle(
            targetFile: File = File(com.personal.equinox.desktop.data.DesktopPaths.cacheDir, "cacerts.pem"),
        ): File? = runCatching {
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            tmf.init(null as KeyStore?)
            val x509 = tmf.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull() ?: return null
            val certs = x509.acceptedIssuers
            if (certs.isEmpty()) return null
            val encoder = Base64.getMimeEncoder(64, "\n".toByteArray())
            val pem = buildString(certs.size * 1500) {
                for (cert in certs) {
                    append("-----BEGIN CERTIFICATE-----\n")
                    append(encoder.encodeToString(cert.encoded))
                    append("\n-----END CERTIFICATE-----\n")
                }
            }
            targetFile.parentFile?.mkdirs()
            if (!targetFile.isFile || targetFile.length() != pem.length.toLong()) {
                targetFile.writeText(pem, Charsets.US_ASCII)
            }
            targetFile
        }.getOrNull()

        /** Parses libmpv `audio-device-list` JSON into structured Windows output entries. */
        internal fun parseMpvAudioDevices(rawJson: String): List<MpvAudioDevice> {
            val arr = runCatching { json.parseToJsonElement(rawJson).jsonArray }.getOrNull() ?: return emptyList()
            val out = mutableListOf<MpvAudioDevice>()
            arr.forEachIndexed { idx, el ->
                val obj = runCatching { el.jsonObject }.getOrNull() ?: return@forEachIndexed
                val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (name.isBlank()) return@forEachIndexed
                // Prefer WASAPI devices and Auto; skip duplicate legacy openal/sdl wrappers.
                if (name != "auto" && !name.startsWith("wasapi/")) return@forEachIndexed
                val desc = obj["description"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    .ifBlank { if (name == "auto") "System Default" else name }
                out += MpvAudioDevice(
                    id = idx + 1,
                    mpvName = name,
                    description = desc,
                    kind = classifyAudioDeviceKind(desc),
                )
            }
            return out
        }

        internal fun classifyAudioDeviceKind(description: String): AudioOutputKind {
            val lower = description.lowercase(Locale.US)
            return when {
                "bluetooth" in lower || "airpods" in lower || "buds" in lower || "hands-free" in lower -> AudioOutputKind.BLUETOOTH
                "usb" in lower || "dac" in lower || "fiio" in lower || "topping" in lower || "scarlett" in lower -> AudioOutputKind.USB
                "hdmi" in lower || "displayport" in lower || "nvidia" in lower || "amd high definition" in lower -> AudioOutputKind.HDMI
                "headphone" in lower || "headset" in lower || "earphone" in lower -> AudioOutputKind.WIRED
                else -> AudioOutputKind.OTHER
            }
        }

        /**
         * Converts Equinox's 7-band EQ gains (`EqLayout.MANUAL_BANDS_HZ`: 60..14000 Hz)
         * into a live FFmpeg `lavfi` filter chain understood by `libmpv`'s `af` property.
         * Uses lowshelf at 60 Hz, bells in the middle, and highshelf at 14 kHz (matching Android).
         */
        internal fun buildLavfiEqualizerGraph(bandsDb: List<Float>): String {
            val freqs = EqLayout.MANUAL_BANDS_HZ
            val filters = mutableListOf<String>()
            var maxBoost = 0f
            for (i in freqs.indices) {
                val gain = bandsDb.getOrElse(i) { 0f }.coerceIn(-12f, 12f)
                if (abs(gain) < 0.05f) continue
                if (gain > maxBoost) maxBoost = gain
                val f = freqs[i].roundToInt()
                val g = String.format(Locale.US, "%.2f", gain)
                val filter = when (i) {
                    0 -> "lowshelf=f=$f:t=q:w=0.9:g=$g"
                    freqs.lastIndex -> "highshelf=f=$f:t=q:w=0.9:g=$g"
                    else -> "equalizer=f=$f:t=q:w=1.0:g=$g"
                }
                filters += filter
            }
            if (filters.isEmpty()) return ""
            // Gentle preamp headroom compensation so boosting bass never clips WASAPI output.
            val preamp = -(maxBoost * 0.55f)
            if (preamp < -0.1f) {
                filters.add(0, String.format(Locale.US, "volume=%.2fdB", preamp))
            }
            return "lavfi=[${filters.joinToString(",")}]"
        }

        internal fun formatAudioParams(
            format: String?,
            sampleRateHz: Int?,
            bitrateKbps: Int?,
            exclusive: Boolean,
        ): OutputFormatUi {
            val bits = when (format?.lowercase(Locale.US)) {
                "s16", "s16p" -> "16-bit PCM"
                "s24", "s24p" -> "24-bit PCM"
                "s32", "s32p" -> "32-bit PCM"
                "float", "floatp" -> "32-bit Float"
                "double", "doublep" -> "64-bit Float"
                else -> format?.uppercase(Locale.US)
            }
            val rate = sampleRateHz?.takeIf { it > 0 }?.let { hz ->
                if (hz % 1000 == 0) "${hz / 1000} kHz"
                else String.format(Locale.US, "%.1f kHz", hz / 1000f)
            }
            val kbps = bitrateKbps?.takeIf { it > 0 }?.let { "$it kbps" }
            val parts = listOfNotNull(bits, rate, kbps)
            val summary = if (parts.isEmpty()) "" else {
                val base = parts.joinToString(" · ")
                if (exclusive) "$base · WASAPI Exclusive" else base
            }
            return OutputFormatUi(
                summary = summary,
                bitPerfect = exclusive && sampleRateHz != null && sampleRateHz >= 44_100,
                dacLimited = false,
            )
        }
    }
}

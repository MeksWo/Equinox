package com.personal.equinox.desktop.audio

import com.personal.equinox.data.Http
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import okhttp3.Request
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Loopback-only (`127.0.0.1`) HTTP Range proxy bridging `libmpv` to OkHttp/JDK 21 TLS.
 *
 * MinGW-compiled `libmpv-2.dll` builds on Windows can fail TLS checks under Windows
 * Schannel revocation rules or missing MinGW CA stores. Routing remote audio streams
 * through this localhost-only proxy preserves full JDK 21 / OkHttp certificate verification
 * to upstream hosts (`googlevideo.com`), forwards exact `InnerTubeX` headers, and supports
 * instant `Range` seeking without weakening TLS.
 */
class LocalStreamProxy : AutoCloseable {

    private data class Target(
        val url: String,
        val headers: Map<String, String>,
    )

    private val random = SecureRandom()
    private val targets = ConcurrentHashMap<String, Target>()
    private val executor = Executors.newCachedThreadPool { r ->
        Thread(r, "equinox-stream-proxy").apply { isDaemon = true }
    }
    private val server: HttpServer = HttpServer.create(
        InetSocketAddress(InetAddress.getLoopbackAddress(), 0),
        16,
    ).apply {
        createContext("/stream/", ::handleExchange)
        executor = this@LocalStreamProxy.executor
        start()
    }

    val port: Int get() = server.address.port

    fun register(upstreamUrl: String, headers: Map<String, String> = emptyMap()): String {
        // Bound map size so long sessions never accumulate stale entries
        if (targets.size > 32) targets.clear()
        val tokenBytes = ByteArray(16).also(random::nextBytes)
        val token = tokenBytes.joinToString("") { "%02x".format(it) }
        targets[token] = Target(upstreamUrl, headers)
        return "http://127.0.0.1:$port/stream/$token"
    }

    private fun handleExchange(exchange: HttpExchange) {
        try {
            val token = exchange.requestURI.path.removePrefix("/stream/").trim()
            val target = targets[token]
            if (target == null) {
                exchange.sendResponseHeaders(404, -1)
                return
            }
            val method = exchange.requestMethod.uppercase()
            if (method != "GET" && method != "HEAD") {
                exchange.sendResponseHeaders(405, -1)
                return
            }

            val reqBuilder = Request.Builder().url(target.url)
            if (method == "HEAD") reqBuilder.head() else reqBuilder.get()

            var hasUa = false
            target.headers.forEach { (k, v) ->
                if (k.equals("User-Agent", ignoreCase = true)) hasUa = true
                reqBuilder.header(k, v)
            }
            if (!hasUa) {
                reqBuilder.header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36",
                )
            }
            exchange.requestHeaders.getFirst("Range")?.let { range ->
                reqBuilder.header("Range", range)
            }

            Http.client.newCall(reqBuilder.build()).execute().use { resp ->
                resp.header("Content-Type")?.let { exchange.responseHeaders.set("Content-Type", it) }
                resp.header("Content-Range")?.let { exchange.responseHeaders.set("Content-Range", it) }
                exchange.responseHeaders.set("Accept-Ranges", resp.header("Accept-Ranges") ?: "bytes")

                val contentLength = resp.body.contentLength()
                if (method == "HEAD") {
                    if (contentLength >= 0L) {
                        exchange.responseHeaders.set("Content-Length", contentLength.toString())
                    }
                    exchange.sendResponseHeaders(resp.code, -1)
                    return
                }

                val responseLen = if (contentLength > 0L) contentLength else 0L
                exchange.sendResponseHeaders(resp.code, responseLen)
                resp.body.byteStream().use { input ->
                    exchange.responseBody.use { output ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                        }
                    }
                }
            }
        } catch (_: IOException) {
            // Normal when libmpv aborts a connection on seek or track skip
        } catch (_: Throwable) {
            runCatching { exchange.sendResponseHeaders(502, -1) }
        } finally {
            runCatching { exchange.close() }
        }
    }

    override fun close() {
        targets.clear()
        runCatching { server.stop(0) }
        runCatching { executor.shutdownNow() }
    }
}

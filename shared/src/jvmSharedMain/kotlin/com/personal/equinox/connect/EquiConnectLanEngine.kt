package com.personal.equinox.connect

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Zero-configuration same-Wi-Fi device discovery and remote control / handoff engine
 * for Equi Connect. Works identically on Equinox Desktop (Windows) and Equinox Android.
 *
 * - Discovery: UDP broadcast beacon on port 45820 every 2.5s (no QR scan needed).
 * - Control & Handoff: lightweight built-in HTTP/JSON server (`ServerSocket`).
 */
class EquiConnectLanEngine(
    private val bridge: EquiConnectBridge,
    private val activeJamCodeProvider: () -> String? = { null },
    private val localJamGetHandler: (String) -> EquiJamRoomState? = { null },
    private val localJamJoinHandler: (String, EquiJamMember) -> EquiJamRoomState? = { _, _ -> null },
    private val localJamCommandHandler: (String, EquiCommand) -> EquiJamRoomState? = { _, _ -> null },
) : AutoCloseable {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var udpSocket: DatagramSocket? = null
    private var acceptJob: Job? = null
    private var beaconSendJob: Job? = null
    private var beaconListenJob: Job? = null

    private val peersMap = ConcurrentHashMap<String, EquiPeerDevice>()

    private val _peers = MutableStateFlow<List<EquiPeerDevice>>(emptyList())
    val peers: StateFlow<List<EquiPeerDevice>> = _peers.asStateFlow()

    private val _boundPort = MutableStateFlow(0)
    val boundPort: StateFlow<Int> = _boundPort.asStateFlow()

    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active.asStateFlow()

    fun start() {
        if (!running.compareAndSet(false, true)) return
        _active.value = true
        startHttpServer()
        startUdpDiscovery()
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        _active.value = false
        acceptJob?.cancel()
        beaconSendJob?.cancel()
        beaconListenJob?.cancel()
        runCatching { serverSocket?.close() }
        runCatching { udpSocket?.close() }
        serverSocket = null
        udpSocket = null
        _boundPort.value = 0
        peersMap.clear()
        _peers.value = emptyList()
    }

    private fun startHttpServer() {
        val srv = runCatching {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress("0.0.0.0", EQUI_CONNECT_DEFAULT_HTTP_PORT))
            }
        }.getOrElse {
            runCatching {
                ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress("0.0.0.0", 0))
                }
            }.getOrNull()
        } ?: return

        serverSocket = srv
        _boundPort.value = srv.localPort

        acceptJob = scope.launch {
            while (isActive && running.get()) {
                val client = try {
                    srv.accept()
                } catch (_: Exception) {
                    if (!running.get()) break
                    delay(100)
                    continue
                }
                launch { handleHttpClient(client) }
            }
        }
    }

    private fun handleHttpClient(socket: Socket) {
        socket.use { s ->
            runCatching {
                s.soTimeout = 4_000
                val input = BufferedInputStream(s.getInputStream())
                val requestLine = readAsciiLine(input) ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val rawPath = parts[1].substringBefore('?')

                var contentLength = 0
                while (true) {
                    val line = readAsciiLine(input) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val name = line.substring(0, colon).trim()
                        if (name.equals("Content-Length", ignoreCase = true)) {
                            contentLength = line.substring(colon + 1).trim().toIntOrNull() ?: 0
                        }
                    }
                }
                val bodyBytes = if (contentLength in 1..2_097_152) {
                    val buf = ByteArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = input.read(buf, read, contentLength - read)
                        if (n <= 0) break
                        read += n
                    }
                    buf.copyOf(read)
                } else {
                    ByteArray(0)
                }
                val bodyText = bodyBytes.decodeToString()

                val (statusCode, responseBody) = routeRequest(method, rawPath, bodyText)
                val outBytes = responseBody.toByteArray(Charsets.UTF_8)
                val header = buildString {
                    append("HTTP/1.1 $statusCode ${statusReason(statusCode)}\r\n")
                    append("Content-Type: application/json; charset=utf-8\r\n")
                    append("Content-Length: ${outBytes.size}\r\n")
                    append("Connection: close\r\n")
                    append("\r\n")
                }
                val out = s.getOutputStream()
                out.write(header.toByteArray(Charsets.US_ASCII))
                out.write(outBytes)
                out.flush()
            }
        }
    }

    private fun routeRequest(method: String, path: String, body: String): Pair<Int, String> {
        return when {
            method == "GET" && path == "/equi/state" -> {
                200 to json.encodeToString(bridge.captureSnapshot())
            }
            method == "POST" && path == "/equi/command" -> {
                val cmd = runCatching { json.decodeFromString<EquiCommand>(body) }.getOrNull()
                    ?: return 400 to """{"error":"invalid_command"}"""
                bridge.applyRemoteCommand(cmd)
                200 to json.encodeToString(bridge.captureSnapshot())
            }
            method == "GET" && path.startsWith("/equi/jam/") -> {
                val code = path.removePrefix("/equi/jam/").substringBefore('/').trim()
                val room = localJamGetHandler(code)
                    ?: return 404 to """{"error":"room_not_found"}"""
                200 to json.encodeToString(room)
            }
            method == "POST" && path.startsWith("/equi/jam/") && path.endsWith("/join") -> {
                val code = path.removePrefix("/equi/jam/").removeSuffix("/join").trim()
                val member = runCatching { json.decodeFromString<EquiJamMember>(body) }.getOrNull()
                    ?: return 400 to """{"error":"invalid_member"}"""
                val room = localJamJoinHandler(code, member)
                    ?: return 404 to """{"error":"room_not_found"}"""
                200 to json.encodeToString(room)
            }
            method == "POST" && path.startsWith("/equi/jam/") && path.endsWith("/command") -> {
                val code = path.removePrefix("/equi/jam/").removeSuffix("/command").trim()
                val cmd = runCatching { json.decodeFromString<EquiCommand>(body) }.getOrNull()
                    ?: return 400 to """{"error":"invalid_command"}"""
                val room = localJamCommandHandler(code, cmd)
                    ?: return 404 to """{"error":"room_not_found"}"""
                200 to json.encodeToString(room)
            }
            else -> 404 to """{"error":"not_found"}"""
        }
    }

    private fun startUdpDiscovery() {
        val sock = runCatching {
            DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                soTimeout = 1_500
                bind(InetSocketAddress("0.0.0.0", EQUI_CONNECT_UDP_PORT))
            }
        }.getOrElse {
            // If another instance already bound 45820 on the same host, fall back to an ephemeral sender socket.
            runCatching {
                DatagramSocket().apply {
                    broadcast = true
                    soTimeout = 1_500
                }
            }.getOrNull()
        } ?: return

        udpSocket = sock

        beaconListenJob = scope.launch {
            val buf = ByteArray(4096)
            while (isActive && running.get()) {
                try {
                    val pkt = DatagramPacket(buf, buf.size)
                    sock.receive(pkt)
                    val text = String(pkt.data, pkt.offset, pkt.length, Charsets.UTF_8)
                    val beacon = runCatching { json.decodeFromString<EquiDeviceBeacon>(text) }.getOrNull()
                        ?: continue
                    if (beacon.deviceId.isBlank() || beacon.deviceId == bridge.deviceId()) continue
                    if (beacon.httpPort !in 1..65535) continue
                    val senderIp = pkt.address?.hostAddress?.takeIf { it.isNotBlank() } ?: continue
                    val now = System.currentTimeMillis()
                    peersMap[beacon.deviceId] = EquiPeerDevice(
                        beacon = beacon,
                        hostAddress = senderIp,
                        lastSeenMs = now,
                    )
                    publishPeers(now)
                } catch (_: SocketTimeoutException) {
                    publishPeers(System.currentTimeMillis())
                } catch (_: Exception) {
                    if (!running.get()) break
                    delay(400)
                }
            }
        }

        beaconSendJob = scope.launch {
            while (isActive && running.get()) {
                sendBeacon(sock)
                publishPeers(System.currentTimeMillis())
                delay(2_400L)
            }
        }
    }

    private fun sendBeacon(sock: DatagramSocket) {
        val port = _boundPort.value
        if (port <= 0) return
        val snap = bridge.captureSnapshot()
        val beacon = EquiDeviceBeacon(
            deviceId = bridge.deviceId(),
            deviceName = bridge.deviceName(),
            platform = bridge.platform(),
            httpPort = port,
            nowPlayingTitle = snap.currentTrack?.title,
            nowPlayingArtist = snap.currentTrack?.artist,
            nowPlayingVideoId = snap.currentTrack?.videoId,
            nowPlayingArt = snap.currentTrack?.thumbnailUrl,
            isPlaying = snap.isPlaying,
            positionMs = snap.positionMs,
            durationMs = snap.durationMs,
            volume = snap.volume,
            jamRoomCode = activeJamCodeProvider(),
            sentAtMs = System.currentTimeMillis(),
        )
        val payload = json.encodeToString(beacon).toByteArray(Charsets.UTF_8)
        val targets = discoverBroadcastAddresses()
        for (addr in targets) {
            runCatching {
                val pkt = DatagramPacket(payload, payload.size, addr, EQUI_CONNECT_UDP_PORT)
                sock.send(pkt)
            }
        }
    }

    private fun publishPeers(nowMs: Long) {
        val cutoff = nowMs - PEER_TTL_MS
        peersMap.entries.removeIf { it.value.lastSeenMs < cutoff }
        val sorted = peersMap.values.sortedBy { it.deviceName.lowercase() }
        _peers.value = sorted
    }

    suspend fun fetchPeerState(peer: EquiPeerDevice): Result<EquiPlaybackSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = lanHttpRequest(peer.hostAddress, peer.beacon.httpPort, "GET", "/equi/state", null)
            json.decodeFromString<EquiPlaybackSnapshot>(raw)
        }
    }

    suspend fun sendCommand(peer: EquiPeerDevice, command: EquiCommand): Result<EquiPlaybackSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(command)
            val raw = lanHttpRequest(peer.hostAddress, peer.beacon.httpPort, "POST", "/equi/command", payload)
            json.decodeFromString<EquiPlaybackSnapshot>(raw)
        }
    }

    /** Sends the local playback queue and exact timestamp to [peer] and pauses local playback. */
    suspend fun handoffToPeer(peer: EquiPeerDevice): Result<EquiPlaybackSnapshot> {
        val local = bridge.captureSnapshot()
        val track = local.currentTrack ?: return Result.failure(IllegalStateException("Nothing is playing to hand off"))
        val queue = local.queue.ifEmpty { listOf(track) }
        val idx = local.queueIndex.coerceIn(0, queue.lastIndex)
        val cmd = EquiCommand(
            type = EquiCommandType.HANDOFF,
            track = track,
            queue = queue,
            queueIndex = idx,
            positionMs = local.positionMs,
            isPlaying = true,
            senderName = bridge.deviceName(),
        )
        return sendCommand(peer, cmd).onSuccess {
            bridge.applyRemoteCommand(EquiCommand(type = EquiCommandType.PAUSE, senderName = peer.deviceName))
        }
    }

    /** Pulls playback from [peer] onto this device at the exact timestamp and pauses [peer]. */
    suspend fun pullFromPeer(peer: EquiPeerDevice): Result<EquiPlaybackSnapshot> {
        val remote = fetchPeerState(peer).getOrElse { return Result.failure(it) }
        val track = remote.currentTrack ?: return Result.failure(IllegalStateException("${peer.deviceName} is not playing anything"))
        val queue = remote.queue.ifEmpty { listOf(track) }
        val idx = remote.queueIndex.coerceIn(0, queue.lastIndex)
        bridge.applyRemoteCommand(
            EquiCommand(
                type = EquiCommandType.HANDOFF,
                track = track,
                queue = queue,
                queueIndex = idx,
                positionMs = remote.positionMs,
                isPlaying = true,
                senderName = peer.deviceName,
            ),
        )
        sendCommand(peer, EquiCommand(type = EquiCommandType.PAUSE, senderName = bridge.deviceName()))
        return Result.success(remote)
    }

    fun localLanIpHint(): String {
        return runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            for (ni in ifaces) {
                if (!ni.isUp || ni.isLoopback || ni.isVirtual) continue
                for (ia in ni.interfaceAddresses) {
                    val addr = ia.address
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        return@runCatching addr.hostAddress
                    }
                }
            }
            "127.0.0.1"
        }.getOrDefault("127.0.0.1")
    }

    override fun close() {
        stop()
    }

    companion object {
        private const val PEER_TTL_MS = 10_000L

        /**
         * Minimal HTTP/1.1 JSON client over direct TCP socket restricted to private LAN / loopback
         * IPv4 addresses. Works cleanly on Android even when `android:usesCleartextTraffic="false"`
         * blocks cleartext OkHttp calls globally.
         */
        fun lanHttpRequest(
            host: String,
            port: Int,
            method: String,
            path: String,
            jsonBody: String?,
        ): String {
            require(isPrivateLanHost(host)) { "Refusing non-LAN Equi Connect target: $host" }
            require(port in 1..65535) { "Invalid port: $port" }
            val bodyBytes = jsonBody?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 3_000)
                socket.soTimeout = 4_000
                val header = buildString {
                    append("$method $path HTTP/1.1\r\n")
                    append("Host: $host:$port\r\n")
                    append("Connection: close\r\n")
                    if (bodyBytes.isNotEmpty()) {
                        append("Content-Type: application/json; charset=utf-8\r\n")
                        append("Content-Length: ${bodyBytes.size}\r\n")
                    }
                    append("\r\n")
                }
                val out = socket.getOutputStream()
                out.write(header.toByteArray(Charsets.US_ASCII))
                if (bodyBytes.isNotEmpty()) out.write(bodyBytes)
                out.flush()

                val input = BufferedInputStream(socket.getInputStream())
                val statusLine = readAsciiLine(input) ?: error("Empty LAN response")
                val code = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: 500
                var contentLength = -1
                while (true) {
                    val line = readAsciiLine(input) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0 && line.substring(0, colon).trim().equals("Content-Length", ignoreCase = true)) {
                        contentLength = line.substring(colon + 1).trim().toIntOrNull() ?: -1
                    }
                }
                val respBytes = if (contentLength >= 0) {
                    val buf = ByteArray(contentLength.coerceAtMost(2_097_152))
                    var read = 0
                    while (read < buf.size) {
                        val n = input.read(buf, read, buf.size - read)
                        if (n <= 0) break
                        read += n
                    }
                    buf.copyOf(read)
                } else {
                    input.readBytes()
                }
                if (code !in 200..299) error("LAN HTTP $code")
                return respBytes.decodeToString()
            }
        }

        fun parseLanBaseUrl(baseUrl: String): Pair<String, Int>? {
            val cleaned = baseUrl.removePrefix("http://").substringBefore('/')
            val host = cleaned.substringBefore(':')
            val port = cleaned.substringAfter(':', "").toIntOrNull() ?: return null
            if (host.isBlank() || port !in 1..65535) return null
            return host to port
        }

        fun isPrivateLanHost(host: String): Boolean {
            val addr = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return false
            return addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress
        }

        fun discoverBroadcastAddresses(): List<InetAddress> {
            val out = LinkedHashSet<InetAddress>()
            runCatching {
                val ifaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                for (ni in ifaces) {
                    if (!ni.isUp || ni.isLoopback) continue
                    for (ia in ni.interfaceAddresses) {
                        val b = ia.broadcast
                        if (b is Inet4Address) out += b
                    }
                }
            }
            runCatching { out += InetAddress.getByName("255.255.255.255") }
            return out.toList()
        }

        fun readAsciiLine(input: BufferedInputStream): String? {
            val baos = ByteArrayOutputStream()
            while (true) {
                val b = input.read()
                if (b == -1) return if (baos.size() == 0) null else baos.toString(Charsets.US_ASCII.name())
                if (b == '\n'.code) break
                if (b != '\r'.code) baos.write(b)
                if (baos.size() > 8192) break
            }
            return baos.toString(Charsets.US_ASCII.name())
        }

        fun statusReason(code: Int): String = when (code) {
            200 -> "OK"
            400 -> "Bad Request"
            404 -> "Not Found"
            else -> "Error"
        }
    }
}

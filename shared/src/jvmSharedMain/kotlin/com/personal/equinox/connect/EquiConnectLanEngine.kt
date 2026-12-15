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
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Spotify-Connect-style local discovery, continuous live state sync, remote control,
 * and 1-click audio output switching engine for **Equi Connect**.
 *
 * Transport resilience:
 * - UDP Broadcast + IPv4 Multicast (`239.255.45.82:45820`) for zero-config home Wi-Fi discovery.
 * - Automatic gateway probe (`10.0.2.2:45821` on Android emulators) + optional saved/manual host IP.
 * - Continuous bidirectional `POST /equi/heartbeat` sync (~500ms) with a server-side command mailbox,
 *   so Desktop <-> Phone control and live player mirroring work even across NAT (e.g. MuMu) or strict phone firewalls.
 */
class EquiConnectLanEngine(
    private val bridge: EquiConnectBridge,
    private val savedHostProvider: () -> String = { "" },
    private val onHostDiscovered: (String) -> Unit = {},
    private val activeJamCodeProvider: () -> String? = { null },
    private val localJamGetHandler: (String) -> EquiJamRoomState? = { null },
    private val localJamJoinHandler: (String, EquiJamMember) -> EquiJamRoomState? = { _, _ -> null },
    private val localJamCommandHandler: (String, EquiCommand) -> EquiJamRoomState? = { _, _ -> null },
) : AutoCloseable {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var udpSocket: MulticastSocket? = null
    private var acceptJob: Job? = null
    private var beaconSendJob: Job? = null
    private var beaconListenJob: Job? = null
    private var syncLoopJob: Job? = null

    private val peersMap = ConcurrentHashMap<String, EquiPeerDevice>()
    private val pendingMailbox = ConcurrentHashMap<String, ConcurrentLinkedQueue<EquiCommand>>()

    @Volatile
    private var localOwnershipLockUntilMs: Long = 0L
    @Volatile
    private var remoteOwnershipLockUntilMs: Long = 0L
    @Volatile
    private var optimisticHoldUntilMs: Long = 0L
    @Volatile
    private var optimisticExpectedTrackId: String? = null

    private val _peers = MutableStateFlow<List<EquiPeerDevice>>(emptyList())
    val peers: StateFlow<List<EquiPeerDevice>> = _peers.asStateFlow()

    /** `null` = This device is the active audio output; non-null = controlling that remote peer. */
    private val _activeTargetPeerId = MutableStateFlow<String?>(null)
    val activeTargetPeerId: StateFlow<String?> = _activeTargetPeerId.asStateFlow()

    /** Live playback state of the active remote device when [activeTargetPeerId] is non-null. */
    private val _activeRemoteState = MutableStateFlow<EquiPlaybackSnapshot?>(null)
    val activeRemoteState: StateFlow<EquiPlaybackSnapshot?> = _activeRemoteState.asStateFlow()

    private val _boundPort = MutableStateFlow(0)
    val boundPort: StateFlow<Int> = _boundPort.asStateFlow()

    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active.asStateFlow()

    fun start() {
        if (!running.compareAndSet(false, true)) return
        _active.value = true
        startHttpServer()
        startUdpDiscovery()
        startContinuousSyncLoop()
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        _active.value = false
        acceptJob?.cancel()
        beaconSendJob?.cancel()
        beaconListenJob?.cancel()
        syncLoopJob?.cancel()
        runCatching { serverSocket?.close() }
        runCatching { udpSocket?.close() }
        serverSocket = null
        udpSocket = null
        _boundPort.value = 0
        peersMap.clear()
        pendingMailbox.clear()
        _peers.value = emptyList()
        _activeTargetPeerId.value = null
        _activeRemoteState.value = null
    }

    fun activeRemotePeer(): EquiPeerDevice? {
        val id = _activeTargetPeerId.value ?: return null
        return peersMap[id]
    }

    /** Manually probes a peer host (e.g. `192.168.100.9` or `192.168.100.9:45821`) and syncs immediately. */
    suspend fun probeDirectHost(rawHost: String): Result<EquiPeerDevice> = withContext(Dispatchers.IO) {
        val cleaned = rawHost.trim().removePrefix("http://").substringBefore('/')
        val host = cleaned.substringBefore(':')
        val port = cleaned.substringAfter(':', "").toIntOrNull() ?: EQUI_CONNECT_DEFAULT_HTTP_PORT
        if (host.isBlank() || !isPrivateLanHost(host)) {
            return@withContext Result.failure(IllegalArgumentException("Enter a local Wi-Fi IP address (e.g. 192.168.1.10)"))
        }
        runCatching {
            val peer = performHeartbeat(host, port)
                ?: error("No Equinox device responded at $host:$port")
            onHostDiscovered("$host:$port")
            peer
        }
    }

    /**
     * Switches audio output back to THIS device (Spotify Connect "This PC" / "This phone"):
     * pulls the remote device's active track, queue, and exact live millisecond timestamp,
     * starts local playback immediately, and pauses the remote device.
     */
    suspend fun switchOutputToLocal(): Result<Unit> = withContext(Dispatchers.IO) {
        val targetPeer = activeRemotePeer()
        if (targetPeer == null) {
            _activeTargetPeerId.value = null
            _activeRemoteState.value = null
            return@withContext Result.success(Unit)
        }
        val remoteSnap = (_activeRemoteState.value ?: targetPeer.snapshot)
            ?: fetchPeerState(targetPeer).getOrNull()

        localOwnershipLockUntilMs = System.currentTimeMillis() + 3_500L
        _activeTargetPeerId.value = null
        _activeRemoteState.value = null

        val track = remoteSnap?.currentTrack
        if (track != null) {
            val queue = remoteSnap.queue.ifEmpty { listOf(track) }
            val idx = queue.indexOfFirst { it.videoId == track.videoId }.takeIf { it >= 0 }
                ?: remoteSnap.queueIndex.coerceIn(0, queue.lastIndex)
            val livePos = remoteSnap.interpolatedPositionMs()
            bridge.applyRemoteCommand(
                EquiCommand(
                    type = EquiCommandType.HANDOFF,
                    track = track,
                    queue = queue,
                    queueIndex = idx,
                    positionMs = livePos,
                    isPlaying = true,
                    senderName = targetPeer.deviceName,
                ),
            )
            sendCommand(targetPeer, EquiCommand(type = EquiCommandType.PAUSE, senderName = bridge.deviceName()))
        }
        Result.success(Unit)
    }

    /**
     * Switches audio output to [peer] (Spotify Connect device switch):
     * - If local device (or another peer) has a track loaded, hands off the exact track, queue,
     *   and live millisecond timestamp to [peer] and pauses the previous output.
     * - If nothing is playing locally and [peer] already has music, attaches remote control to [peer].
     */
    suspend fun switchOutputToPeer(peer: EquiPeerDevice): Result<EquiPlaybackSnapshot> = withContext(Dispatchers.IO) {
        val prevRemote = activeRemotePeer()?.takeIf { it.deviceId != peer.deviceId }
        val localSnap = bridge.captureSnapshot()
        val sourceSnap = when {
            prevRemote != null -> _activeRemoteState.value ?: prevRemote.snapshot
            localSnap.currentTrack != null -> localSnap
            else -> null
        }

        remoteOwnershipLockUntilMs = System.currentTimeMillis() + 3_500L
        _activeTargetPeerId.value = peer.deviceId

        if (sourceSnap?.currentTrack != null) {
            val track = sourceSnap.currentTrack
            val queue = sourceSnap.queue.ifEmpty { listOf(track) }
            val idx = queue.indexOfFirst { it.videoId == track.videoId }.takeIf { it >= 0 }
                ?: sourceSnap.queueIndex.coerceIn(0, queue.lastIndex)
            val livePos = sourceSnap.interpolatedPositionMs()

            // Optimistically mirror immediately on our UI bar with zero flicker
            val now = System.currentTimeMillis()
            val optimistic = EquiPlaybackSnapshot(
                deviceId = peer.deviceId,
                deviceName = peer.deviceName,
                platform = peer.platform,
                currentTrack = track,
                queue = queue,
                queueIndex = idx,
                isPlaying = true,
                positionMs = livePos,
                durationMs = sourceSnap.durationMs,
                volume = peer.activeVolume,
                shuffleEnabled = sourceSnap.shuffleEnabled,
                repeatMode = sourceSnap.repeatMode,
                updatedAtMs = now,
            )
            optimisticHoldUntilMs = now + 3_500L
            optimisticExpectedTrackId = track.videoId
            _activeRemoteState.value = optimistic

            // Pause local / previous output right away so sound never overlaps
            if (prevRemote != null) {
                sendCommand(prevRemote, EquiCommand(type = EquiCommandType.PAUSE, senderName = bridge.deviceName()))
            } else if (localSnap.isPlaying) {
                bridge.applyRemoteCommand(EquiCommand(type = EquiCommandType.PAUSE, senderName = peer.deviceName))
            }

            val cmd = EquiCommand(
                type = EquiCommandType.HANDOFF,
                track = track,
                queue = queue,
                queueIndex = idx,
                positionMs = livePos,
                isPlaying = true,
                senderName = bridge.deviceName(),
            )
            sendCommand(peer, cmd)
        } else {
            val snap = peer.snapshot ?: fetchPeerState(peer).getOrNull()
            if (snap != null) {
                _activeRemoteState.value = snap
                Result.success(snap)
            } else {
                Result.failure(IllegalStateException("Could not read state from ${peer.deviceName}"))
            }
        }
    }

    /** Sends a remote command to the currently active remote peer (if any), with instant optimistic UI update. */
    suspend fun sendToActiveRemote(command: EquiCommand): Result<EquiPlaybackSnapshot> {
        val peer = activeRemotePeer() ?: return Result.failure(IllegalStateException("No active remote device"))
        val stamped = command.copy(senderName = bridge.deviceName())
        applyOptimisticRemoteUpdate(stamped)
        return sendCommand(peer, stamped)
    }

    /** Convenience: play a track or queue directly on the currently active remote peer. */
    suspend fun playSongsOnActiveRemote(songs: List<EquiTrackDto>, startIndex: Int): Result<EquiPlaybackSnapshot> {
        if (songs.isEmpty()) return Result.failure(IllegalArgumentException("Empty queue"))
        val idx = startIndex.coerceIn(0, songs.lastIndex)
        return sendToActiveRemote(
            EquiCommand(
                type = EquiCommandType.PLAY_SONGS,
                track = songs[idx],
                queue = songs.take(40),
                queueIndex = idx,
                positionMs = 0L,
                isPlaying = true,
            ),
        )
    }

    private fun applyOptimisticRemoteUpdate(cmd: EquiCommand) {
        val cur = _activeRemoteState.value ?: return
        val now = System.currentTimeMillis()
        val next = when (cmd.type) {
            EquiCommandType.PLAY_PAUSE -> cur.copy(
                isPlaying = !cur.isPlaying,
                positionMs = cur.interpolatedPositionMs(now),
                updatedAtMs = now,
            )
            EquiCommandType.PLAY -> cur.copy(isPlaying = true, updatedAtMs = now)
            EquiCommandType.PAUSE -> cur.copy(
                isPlaying = false,
                positionMs = cur.interpolatedPositionMs(now),
                updatedAtMs = now,
            )
            EquiCommandType.SEEK -> cur.copy(positionMs = cmd.positionMs, updatedAtMs = now)
            EquiCommandType.SET_VOLUME -> cur.copy(volume = cmd.volume.coerceIn(0f, 1f))
            EquiCommandType.TOGGLE_SHUFFLE -> cur.copy(shuffleEnabled = !cur.shuffleEnabled)
            EquiCommandType.PLAY_SONGS, EquiCommandType.HANDOFF -> {
                val track = cmd.track ?: cmd.queue.getOrNull(cmd.queueIndex) ?: cur.currentTrack
                cur.copy(
                    currentTrack = track,
                    queue = cmd.queue.ifEmpty { cur.queue },
                    queueIndex = cmd.queueIndex,
                    isPlaying = cmd.isPlaying,
                    positionMs = cmd.positionMs,
                    updatedAtMs = now,
                )
            }
            EquiCommandType.JUMP_TO -> {
                val track = cur.queue.getOrNull(cmd.queueIndex) ?: cur.currentTrack
                cur.copy(currentTrack = track, queueIndex = cmd.queueIndex, isPlaying = true, positionMs = 0L, updatedAtMs = now)
            }
            else -> cur
        }
        when (cmd.type) {
            EquiCommandType.PLAY_SONGS, EquiCommandType.HANDOFF, EquiCommandType.JUMP_TO -> {
                optimisticHoldUntilMs = now + 3_500L
                optimisticExpectedTrackId = next.currentTrack?.videoId
            }
            EquiCommandType.PLAY_PAUSE, EquiCommandType.PLAY, EquiCommandType.PAUSE,
            EquiCommandType.SEEK, EquiCommandType.SET_VOLUME, EquiCommandType.NEXT, EquiCommandType.PREVIOUS -> {
                optimisticHoldUntilMs = now + 1_200L
                optimisticExpectedTrackId = null
            }
            else -> Unit
        }
        _activeRemoteState.value = next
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
                val remoteIp = s.inetAddress?.hostAddress.orEmpty()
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
                    if (colon > 0 && line.substring(0, colon).trim().equals("Content-Length", ignoreCase = true)) {
                        contentLength = line.substring(colon + 1).trim().toIntOrNull() ?: 0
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

                val (statusCode, responseBody) = routeRequest(method, rawPath, bodyText, remoteIp)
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

    private fun routeRequest(method: String, path: String, body: String, remoteIp: String): Pair<Int, String> {
        return when {
            method == "GET" && path == "/equi/state" -> {
                200 to json.encodeToString(bridge.captureSnapshot())
            }
            method == "POST" && path == "/equi/command" -> {
                val cmd = runCatching { json.decodeFromString<EquiCommand>(body) }.getOrNull()
                    ?: return 400 to """{"error":"invalid_command"}"""
                if (cmd.type == EquiCommandType.HANDOFF || cmd.type == EquiCommandType.PLAY_SONGS) {
                    localOwnershipLockUntilMs = System.currentTimeMillis() + 3_000L
                    _activeTargetPeerId.value = null
                    _activeRemoteState.value = null
                }
                bridge.applyRemoteCommand(cmd)
                200 to json.encodeToString(bridge.captureSnapshot())
            }
            method == "POST" && path == "/equi/heartbeat" -> {
                val hb = runCatching { json.decodeFromString<EquiHeartbeatRequest>(body) }.getOrNull()
                    ?: return 400 to """{"error":"invalid_heartbeat"}"""
                if (hb.snapshot.deviceId.isNotBlank() && hb.snapshot.deviceId != bridge.deviceId()) {
                    val now = System.currentTimeMillis()
                    val existing = peersMap[hb.snapshot.deviceId]
                    val ip = existing?.hostAddress?.takeIf { it != "127.0.0.1" } ?: remoteIp.ifBlank { "127.0.0.1" }
                    val peer = EquiPeerDevice(
                        beacon = snapshotToBeacon(hb.snapshot, hb.httpPort, hb.jamRoomCode, now),
                        hostAddress = ip,
                        lastSeenMs = now,
                        snapshot = hb.snapshot.copy(updatedAtMs = now),
                        viaMailbox = true,
                    )
                    peersMap[peer.deviceId] = peer
                    publishPeersAndReconcile(now)
                }
                val queued = drainMailbox(hb.snapshot.deviceId)
                val resp = EquiHeartbeatResponse(
                    snapshot = bridge.captureSnapshot(),
                    httpPort = _boundPort.value,
                    pendingCommands = queued,
                    jamRoomCode = activeJamCodeProvider(),
                )
                200 to json.encodeToString(resp)
            }
            method == "GET" && path.startsWith("/equi/jam/") -> {
                val code = path.removePrefix("/equi/jam/").substringBefore('/').trim()
                val room = localJamGetHandler(code) ?: return 404 to """{"error":"room_not_found"}"""
                200 to json.encodeToString(room)
            }
            method == "POST" && path.startsWith("/equi/jam/") && path.endsWith("/join") -> {
                val code = path.removePrefix("/equi/jam/").removeSuffix("/join").trim()
                val member = runCatching { json.decodeFromString<EquiJamMember>(body) }.getOrNull()
                    ?: return 400 to """{"error":"invalid_member"}"""
                val room = localJamJoinHandler(code, member) ?: return 404 to """{"error":"room_not_found"}"""
                200 to json.encodeToString(room)
            }
            method == "POST" && path.startsWith("/equi/jam/") && path.endsWith("/command") -> {
                val code = path.removePrefix("/equi/jam/").removeSuffix("/command").trim()
                val cmd = runCatching { json.decodeFromString<EquiCommand>(body) }.getOrNull()
                    ?: return 400 to """{"error":"invalid_command"}"""
                val room = localJamCommandHandler(code, cmd) ?: return 404 to """{"error":"room_not_found"}"""
                200 to json.encodeToString(room)
            }
            else -> 404 to """{"error":"not_found"}"""
        }
    }

    private fun startUdpDiscovery() {
        val sock = runCatching {
            MulticastSocket(null).apply {
                reuseAddress = true
                broadcast = true
                soTimeout = 1_200
                bind(InetSocketAddress("0.0.0.0", EQUI_CONNECT_UDP_PORT))
                joinAllMulticastInterfaces(this)
            }
        }.getOrElse {
            runCatching {
                MulticastSocket().apply {
                    broadcast = true
                    soTimeout = 1_200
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
                    val prev = peersMap[beacon.deviceId]
                    peersMap[beacon.deviceId] = EquiPeerDevice(
                        beacon = beacon,
                        hostAddress = senderIp,
                        lastSeenMs = now,
                        snapshot = prev?.snapshot,
                        viaMailbox = false,
                    )
                    if (bridge.platform() == EquiDevicePlatform.ANDROID && beacon.platform == EquiDevicePlatform.WINDOWS) {
                        onHostDiscovered("$senderIp:${beacon.httpPort}")
                    }
                    publishPeersAndReconcile(now)
                } catch (_: SocketTimeoutException) {
                    publishPeersAndReconcile(System.currentTimeMillis())
                } catch (_: Exception) {
                    if (!running.get()) break
                    delay(400)
                }
            }
        }

        beaconSendJob = scope.launch {
            while (isActive && running.get()) {
                sendBeacon(sock)
                publishPeersAndReconcile(System.currentTimeMillis())
                delay(1_800L)
            }
        }
    }

    /**
     * Continuously exchanges live full snapshots + mailbox commands with discovered peers
     * (and automatically probes Android emulator host `10.0.2.2:45821` + saved Desktop IP).
     */
    private fun startContinuousSyncLoop() {
        syncLoopJob = scope.launch {
            var probeTick = 0
            while (isActive && running.get()) {
                val now = System.currentTimeMillis()

                // 1. Heartbeat all direct LAN peers we know about
                val directPeers = peersMap.values.filter { !it.viaMailbox }
                for (peer in directPeers) {
                    runCatching { performHeartbeat(peer.hostAddress, peer.beacon.httpPort) }
                }

                // 2. On Android (or when no peers found yet), also probe saved host & emulator gateway 10.0.2.2
                if (directPeers.isEmpty() || probeTick % 3 == 0) {
                    val candidates = LinkedHashSet<Pair<String, Int>>()
                    val saved = savedHostProvider().trim()
                    if (saved.isNotBlank()) {
                        val h = saved.substringBefore(':')
                        val p = saved.substringAfter(':', "").toIntOrNull() ?: EQUI_CONNECT_DEFAULT_HTTP_PORT
                        if (h.isNotBlank() && isPrivateLanHost(h)) candidates += h to p
                    }
                    if (bridge.platform() == EquiDevicePlatform.ANDROID) {
                        val localIp = localLanIpHint()
                        if (localIp.startsWith("10.0.2.")) {
                            candidates += "10.0.2.2" to EQUI_CONNECT_DEFAULT_HTTP_PORT
                        }
                    }
                    for ((host, port) in candidates) {
                        if (directPeers.any { it.hostAddress == host && it.beacon.httpPort == port }) continue
                        runCatching { performHeartbeat(host, port) }
                    }
                }

                publishPeersAndReconcile(now)
                probeTick++
                val hasPeers = peersMap.isNotEmpty()
                delay(if (hasPeers) 500L else 1_500L)
            }
        }
    }

    private fun performHeartbeat(host: String, port: Int): EquiPeerDevice? {
        val localSnap = bridge.captureSnapshot()
        val reqBody = json.encodeToString(
            EquiHeartbeatRequest(
                snapshot = localSnap,
                httpPort = _boundPort.value,
                jamRoomCode = activeJamCodeProvider(),
            ),
        )
        val raw = lanHttpRequest(host, port, "POST", "/equi/heartbeat", reqBody)
        val resp = json.decodeFromString<EquiHeartbeatResponse>(raw)
        if (resp.snapshot.deviceId.isBlank() || resp.snapshot.deviceId == bridge.deviceId()) return null

        val now = System.currentTimeMillis()
        val peer = EquiPeerDevice(
            beacon = snapshotToBeacon(resp.snapshot, resp.httpPort.takeIf { it in 1..65535 } ?: port, resp.jamRoomCode, now),
            hostAddress = host,
            lastSeenMs = now,
            snapshot = resp.snapshot.copy(updatedAtMs = now),
            viaMailbox = false,
        )
        peersMap[peer.deviceId] = peer

        // Apply any commands Desktop/peer queued in our mailbox!
        for (cmd in resp.pendingCommands) {
            if (cmd.type == EquiCommandType.HANDOFF || cmd.type == EquiCommandType.PLAY_SONGS) {
                localOwnershipLockUntilMs = System.currentTimeMillis() + 3_000L
                _activeTargetPeerId.value = null
                _activeRemoteState.value = null
            }
            bridge.applyRemoteCommand(cmd)
        }

        publishPeersAndReconcile(now)
        return peer
    }

    private fun publishPeersAndReconcile(nowMs: Long) {
        val cutoff = nowMs - PEER_TTL_MS
        peersMap.entries.removeIf { it.value.lastSeenMs < cutoff }
        val sorted = peersMap.values.sortedBy { it.deviceName.lowercase() }
        _peers.value = sorted

        val local = bridge.captureSnapshot()
        val currentTargetId = _activeTargetPeerId.value

        // If our local player started actively playing (and we didn't just initiate a handoff out),
        // THIS device is now the active output!
        if (local.isPlaying && currentTargetId != null && nowMs > remoteOwnershipLockUntilMs) {
            _activeTargetPeerId.value = null
            _activeRemoteState.value = null
            return
        }

        if (currentTargetId != null) {
            val peer = peersMap[currentTargetId]
            if (peer == null) {
                _activeTargetPeerId.value = null
                _activeRemoteState.value = null
            } else if (peer.snapshot != null) {
                val snap = peer.snapshot
                val expectedId = optimisticExpectedTrackId
                val holding = nowMs < optimisticHoldUntilMs && when {
                    expectedId != null -> snap.currentTrack?.videoId != expectedId || !snap.isPlaying
                    else -> true
                }
                if (!holding) {
                    optimisticHoldUntilMs = 0L
                    optimisticExpectedTrackId = null
                    _activeRemoteState.value = snap
                }
            }
        } else if (!local.isPlaying && nowMs > localOwnershipLockUntilMs) {
            // Auto-attach Spotify-Connect-style whenever a connected peer is actively playing!
            val playingPeer = sorted.firstOrNull { it.snapshot?.isPlaying == true && it.snapshot.currentTrack != null }
            if (playingPeer != null) {
                _activeTargetPeerId.value = playingPeer.deviceId
                _activeRemoteState.value = playingPeer.snapshot
            }
        }
    }

    private fun sendBeacon(sock: MulticastSocket) {
        val port = _boundPort.value
        if (port <= 0) return
        val snap = bridge.captureSnapshot()
        val beacon = snapshotToBeacon(snap, port, activeJamCodeProvider(), System.currentTimeMillis())
        val payload = json.encodeToString(beacon).toByteArray(Charsets.UTF_8)
        val targets = discoverBroadcastAddresses()
        for (addr in targets) {
            runCatching {
                val pkt = DatagramPacket(payload, payload.size, addr, EQUI_CONNECT_UDP_PORT)
                sock.send(pkt)
            }
        }
    }

    suspend fun fetchPeerState(peer: EquiPeerDevice): Result<EquiPlaybackSnapshot> = withContext(Dispatchers.IO) {
        peer.snapshot?.let { if (peer.viaMailbox) return@withContext Result.success(it) }
        runCatching {
            val raw = lanHttpRequest(peer.hostAddress, peer.beacon.httpPort, "GET", "/equi/state", null)
            json.decodeFromString<EquiPlaybackSnapshot>(raw)
        }.recoverCatching { err ->
            peer.snapshot ?: throw err
        }
    }

    suspend fun sendCommand(peer: EquiPeerDevice, command: EquiCommand): Result<EquiPlaybackSnapshot> = withContext(Dispatchers.IO) {
        if (peer.viaMailbox) {
            enqueueMailbox(peer.deviceId, command)
            return@withContext Result.success(peer.snapshot ?: bridge.captureSnapshot())
        }
        runCatching {
            val payload = json.encodeToString(command)
            val raw = lanHttpRequest(peer.hostAddress, peer.beacon.httpPort, "POST", "/equi/command", payload)
            val updated = json.decodeFromString<EquiPlaybackSnapshot>(raw).copy(updatedAtMs = System.currentTimeMillis())
            peersMap[peer.deviceId]?.let { existing ->
                peersMap[peer.deviceId] = existing.copy(snapshot = updated, lastSeenMs = System.currentTimeMillis())
            }
            if (_activeTargetPeerId.value == peer.deviceId) {
                val now = System.currentTimeMillis()
                val expectedId = optimisticExpectedTrackId
                val holding = now < optimisticHoldUntilMs && when {
                    expectedId != null -> updated.currentTrack?.videoId != expectedId || !updated.isPlaying
                    else -> true
                }
                if (!holding) {
                    _activeRemoteState.value = updated
                }
            }
            updated
        }.recoverCatching {
            // Direct TCP failed (NAT / phone firewall) -> deliver via mailbox on next 500ms heartbeat!
            enqueueMailbox(peer.deviceId, command)
            peer.snapshot ?: bridge.captureSnapshot()
        }
    }

    /** Backwards-compatible wrapper for direct handoff. */
    suspend fun handoffToPeer(peer: EquiPeerDevice): Result<EquiPlaybackSnapshot> = switchOutputToPeer(peer)

    /** Backwards-compatible wrapper for pulling playback locally. */
    suspend fun pullFromPeer(peer: EquiPeerDevice): Result<EquiPlaybackSnapshot> {
        _activeTargetPeerId.value = peer.deviceId
        if (peer.snapshot != null) _activeRemoteState.value = peer.snapshot
        return switchOutputToLocal().map { peer.snapshot ?: bridge.captureSnapshot() }
    }

    private fun enqueueMailbox(deviceId: String, command: EquiCommand) {
        val q = pendingMailbox.computeIfAbsent(deviceId) { ConcurrentLinkedQueue() }
        if (q.size > 16) q.poll()
        q.add(command)
    }

    private fun drainMailbox(deviceId: String): List<EquiCommand> {
        val q = pendingMailbox[deviceId] ?: return emptyList()
        val out = ArrayList<EquiCommand>()
        while (true) {
            val c = q.poll() ?: break
            out += c
        }
        return out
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

        private fun snapshotToBeacon(
            snap: EquiPlaybackSnapshot,
            httpPort: Int,
            jamCode: String?,
            nowMs: Long,
        ): EquiDeviceBeacon = EquiDeviceBeacon(
            deviceId = snap.deviceId,
            deviceName = snap.deviceName,
            platform = snap.platform,
            httpPort = httpPort,
            nowPlayingTitle = snap.currentTrack?.title,
            nowPlayingArtist = snap.currentTrack?.artist,
            nowPlayingVideoId = snap.currentTrack?.videoId,
            nowPlayingArt = snap.currentTrack?.thumbnailUrl,
            isPlaying = snap.isPlaying,
            positionMs = snap.positionMs,
            durationMs = snap.durationMs,
            volume = snap.volume,
            jamRoomCode = jamCode,
            sentAtMs = nowMs,
        )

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
                socket.connect(InetSocketAddress(host, port), 1_800)
                socket.soTimeout = 2_500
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

        private fun joinAllMulticastInterfaces(sock: MulticastSocket) {
            val group = runCatching { InetAddress.getByName(EQUI_CONNECT_MULTICAST_GROUP) }.getOrNull() ?: return
            runCatching {
                val ifaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                var joinedAny = false
                for (ni in ifaces) {
                    if (!ni.isUp || ni.isLoopback || !ni.supportsMulticast()) continue
                    if (ni.inetAddresses.toList().none { it is Inet4Address }) continue
                    runCatching {
                        sock.joinGroup(InetSocketAddress(group, EQUI_CONNECT_UDP_PORT), ni)
                        joinedAny = true
                    }
                }
                if (!joinedAny) {
                    @Suppress("DEPRECATION")
                    runCatching { sock.joinGroup(group) }
                }
            }
        }

        private fun discoverBroadcastAddresses(): List<InetAddress> {
            val out = LinkedHashSet<InetAddress>()
            runCatching { out += InetAddress.getByName(EQUI_CONNECT_MULTICAST_GROUP) }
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

        private fun readAsciiLine(input: BufferedInputStream): String? {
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

        private fun statusReason(code: Int): String = when (code) {
            200 -> "OK"
            400 -> "Bad Request"
            404 -> "Not Found"
            else -> "Error"
        }
    }
}

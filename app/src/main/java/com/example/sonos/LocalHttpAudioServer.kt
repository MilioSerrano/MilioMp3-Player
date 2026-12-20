package com.example.sonos

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import com.example.data.NasMusicClient
import com.example.data.NasPlaybackSource
import com.example.model.LocalTrack
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class ServedTrackUrls(
    val streamUrl: String,
    val albumArtUrl: String?,
    val mimeType: String
)

/**
 * Lightweight embedded HTTP/1.1 streaming server that exposes both device-local SAF MP3/audio files
 * and authenticated Synology NAS tracks to Sonos S1 and S2 hardware on the local Wi-Fi network.
 *
 * Supports concurrent connections (essential for simultaneous S1 + S2 hybrid streaming), HEAD, GET,
 * full HTTP byte-range requests (206 Partial Content), and DLNA streaming headers.
 */
class LocalHttpAudioServer(
    private val context: Context,
    private val nasMusicClient: NasMusicClient
) {
    private val tag = "LocalHttpAudioServer"
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var clientExecutor: ExecutorService? = null

    private data class RegisteredEntry(
        val token: String,
        val track: LocalTrack,
        val extension: String,
        val mimeType: String
    )

    private data class CachedNasSource(
        val source: NasPlaybackSource,
        val expiresAtMs: Long
    )

    // Keep the most recent tracks registered so S1 & S2 buffering transitions never 404 mid-skip
    private val registeredTracks = ConcurrentHashMap<String, RegisteredEntry>()
    private val trackIdToToken = ConcurrentHashMap<String, String>()
    private val nasSourceCache = ConcurrentHashMap<String, CachedNasSource>()

    private val proxyHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    val port: Int
        get() = serverSocket?.localPort ?: 0

    @Synchronized
    fun ensureStarted(): Boolean {
        if (running.get() && serverSocket != null && serverSocket?.isClosed == false) {
            return true
        }
        return runCatching {
            val socket = ServerSocket(0, 32, InetAddress.getByName("0.0.0.0"))
            socket.reuseAddress = true
            serverSocket = socket
            clientExecutor = Executors.newCachedThreadPool()
            running.set(true)

            acceptThread = Thread({
                while (running.get() && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        client.soTimeout = 30_000
                        client.tcpNoDelay = true
                        clientExecutor?.execute { handleClient(client) }
                    } catch (e: SocketException) {
                        if (running.get()) {
                            Log.w(tag, "Accept socket closed: ${e.message}")
                        }
                        break
                    } catch (e: Exception) {
                        Log.w(tag, "Accept error: ${e.message}")
                    }
                }
            }, "MilioP3-SonosHttpAccept").apply {
                isDaemon = true
                start()
            }
            true
        }.getOrElse { e ->
            Log.e(tag, "Failed to start local HTTP audio server", e)
            stop()
            false
        }
    }

    @Synchronized
    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread = null
        runCatching { clientExecutor?.shutdownNow() }
        clientExecutor = null
        registeredTracks.clear()
        trackIdToToken.clear()
        nasSourceCache.clear()
    }

    /**
     * Pre-resolves and caches the authenticated Synology NAS download URL before Sonos issues
     * concurrent HEAD/Range GET requests from S1 and S2 coordinators.
     */
    suspend fun prewarmTrack(track: LocalTrack): Boolean {
        if (!NasMusicClient.isNasUri(track.uri)) return true
        val key = track.uri.toString()
        val now = System.currentTimeMillis()
        val cached = nasSourceCache[key]
        if (cached != null && cached.expiresAtMs > now) return true
        val resolved = nasMusicClient.resolvePlaybackSource(track.uri) ?: return false
        nasSourceCache[key] = CachedNasSource(resolved, now + 90_000L)
        return true
    }

    fun registerTrack(track: LocalTrack, preferredPeerIp: String? = null): ServedTrackUrls? {
        if (!ensureStarted()) return null
        val lanIp = resolveDeviceLanIpv4(preferredPeerIp) ?: return null
        val boundPort = port
        if (boundPort <= 0) return null

        val ext = inferAudioExtension(track)
        val mime = inferMimeType(ext)
        val existingToken = trackIdToToken[track.id]
        val token = existingToken ?: UUID.randomUUID().toString().replace("-", "").take(16)

        val entry = RegisteredEntry(
            token = token,
            track = track,
            extension = ext,
            mimeType = mime
        )
        registeredTracks[token] = entry
        trackIdToToken[track.id] = token

        // Keep registry bounded while keeping recent tracks warm for S1/S2 crossover buffering
        if (registeredTracks.size > 16) {
            val keep = trackIdToToken.values.toList().takeLast(12).toSet()
            registeredTracks.keys.toList().forEach { key ->
                if (key !in keep) registeredTracks.remove(key)
            }
        }

        val streamUrl = "http://$lanIp:$boundPort/stream/$token.$ext"
        val artFile = track.albumArtPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
        val albumArtUrl = if (artFile != null) {
            "http://$lanIp:$boundPort/art/$token.jpg"
        } else {
            null
        }
        return ServedTrackUrls(
            streamUrl = streamUrl,
            albumArtUrl = albumArtUrl,
            mimeType = mime
        )
    }

    fun resolveDeviceLanIpv4(preferredPeerIp: String? = null): String? {
        val allCandidates = ArrayList<Pair<String, String>>() // (interfaceName, ipv4)

        // 1. Collect Wi-Fi / Ethernet link addresses from ConnectivityManager first
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val activeNetwork = cm?.activeNetwork
            val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
            val isLanTransport = caps != null && (
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                )
            if (isLanTransport) {
                val lp: LinkProperties? = cm.getLinkProperties(activeNetwork)
                val ifName = lp?.interfaceName.orEmpty().lowercase(Locale.US)
                lp?.linkAddresses
                    ?.mapNotNull { it.address as? Inet4Address }
                    ?.filter { !it.isLoopbackAddress && !it.isLinkLocalAddress }
                    ?.forEach { addr ->
                        addr.hostAddress?.let { ip -> allCandidates.add(ifName to ip) }
                    }
            }
        }

        // 2. Also collect all active non-loopback non-VPN IPv4 addresses from NetworkInterfaces
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
                val name = nif.name.lowercase(Locale.US)
                if (name.startsWith("tun") || name.startsWith("tap") || name.startsWith("ppp") || name.startsWith("wg")) {
                    continue
                }
                val addresses = nif.inetAddresses
                while (addresses.hasMoreElements()) {
                    val addr = addresses.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (allCandidates.none { it.second == ip }) {
                            allCandidates.add(name to ip)
                        }
                    }
                }
            }
        }

        if (allCandidates.isEmpty()) return null

        // Match exact /24 subnet of the target Sonos speaker first (critical on multi-homed phones)
        if (!preferredPeerIp.isNullOrBlank()) {
            val peer24 = preferredPeerIp.substringBeforeLast('.', "")
            if (peer24.isNotEmpty()) {
                allCandidates.firstOrNull { it.second.startsWith("$peer24.") }?.let { return it.second }
            }
            val peer16 = preferredPeerIp.split('.').take(2).joinToString(".")
            if (peer16.contains('.')) {
                allCandidates.firstOrNull { it.second.startsWith("$peer16.") }?.let { return it.second }
            }
        }

        // Prefer wlan/eth/ap private LAN interfaces
        allCandidates.firstOrNull { (name, _) ->
            name.startsWith("wlan") || name.startsWith("eth") || name.startsWith("ap")
        }?.let { return it.second }

        // Fallback to any private RFC1918 site-local address
        allCandidates.firstOrNull { (_, ip) ->
            ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")
        }?.let { return it.second }

        return allCandidates.first().second
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            try {
                val input = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.ISO_8859_1))
                val output = BufferedOutputStream(client.getOutputStream(), 32 * 1024)

                val requestLine = input.readLine() ?: return
                val parts = requestLine.trim().split(" ")
                if (parts.size < 2) {
                    writeSimpleStatus(output, "400 Bad Request")
                    return
                }
                val method = parts[0].uppercase(Locale.US)
                val rawPath = parts[1].substringBefore('?')

                val headers = HashMap<String, String>()
                while (true) {
                    val line = input.readLine() ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        val name = line.substring(0, idx).trim().lowercase(Locale.US)
                        val value = line.substring(idx + 1).trim()
                        headers[name] = value
                    }
                }

                if (method != "GET" && method != "HEAD") {
                    writeSimpleStatus(output, "405 Method Not Allowed")
                    return
                }

                when {
                    rawPath.startsWith("/stream/") -> {
                        val filename = rawPath.removePrefix("/stream/")
                        val token = filename.substringBefore('.')
                        val entry = registeredTracks[token]
                        if (entry == null) {
                            writeSimpleStatus(output, "404 Not Found")
                            return
                        }
                        serveAudioTrack(
                            entry = entry,
                            rangeHeader = headers["range"],
                            headOnly = method == "HEAD",
                            output = output
                        )
                    }

                    rawPath.startsWith("/art/") -> {
                        val filename = rawPath.removePrefix("/art/")
                        val token = filename.substringBefore('.')
                        val entry = registeredTracks[token]
                        val artFile = entry?.track?.albumArtPath?.let { File(it) }
                        if (artFile == null || !artFile.exists() || !artFile.isFile) {
                            writeSimpleStatus(output, "404 Not Found")
                            return
                        }
                        serveLocalFile(
                            file = artFile,
                            mimeType = "image/jpeg",
                            rangeHeader = headers["range"],
                            headOnly = method == "HEAD",
                            output = output
                        )
                    }

                    else -> {
                        writeSimpleStatus(output, "404 Not Found")
                    }
                }
            } catch (e: SocketException) {
                // Normal when Sonos aborts a probe/range connection or skips track
            } catch (e: Exception) {
                Log.w(tag, "HTTP client handling error: ${e.message}")
            }
        }
    }

    private fun serveAudioTrack(
        entry: RegisteredEntry,
        rangeHeader: String?,
        headOnly: Boolean,
        output: OutputStream
    ) {
        val uri = entry.track.uri
        if (NasMusicClient.isNasUri(uri)) {
            serveNasProxiedTrack(entry, rangeHeader, headOnly, output)
        } else if (uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank()) {
            val file = File(uri.path!!)
            if (!file.exists()) {
                writeSimpleStatus(output, "404 Not Found")
                return
            }
            serveLocalFile(file, entry.mimeType, rangeHeader, headOnly, output)
        } else {
            serveContentUri(uri, entry.mimeType, rangeHeader, headOnly, output)
        }
    }

    private fun serveLocalFile(
        file: File,
        mimeType: String,
        rangeHeader: String?,
        headOnly: Boolean,
        output: OutputStream
    ) {
        val totalLength = file.length()
        if (totalLength <= 0L) {
            writeSimpleStatus(output, "404 Not Found")
            return
        }
        val byteRange = parseByteRange(rangeHeader, totalLength)
        if (rangeHeader != null && byteRange == null) {
            writeRangeNotSatisfiable(output, totalLength)
            return
        }

        val start = byteRange?.first ?: 0L
        val end = byteRange?.second ?: (totalLength - 1L)
        val contentLength = (end - start) + 1L
        val isPartial = byteRange != null

        writeAudioHeaders(
            output = output,
            status = if (isPartial) "206 Partial Content" else "200 OK",
            mimeType = mimeType,
            contentLength = contentLength,
            contentRange = if (isPartial) "bytes $start-$end/$totalLength" else null
        )
        if (headOnly) {
            output.flush()
            return
        }

        FileInputStream(file).use { fis ->
            if (start > 0L) {
                fis.channel.position(start)
            }
            streamExactBytes(fis, output, contentLength)
        }
    }

    private fun serveContentUri(
        uri: Uri,
        mimeType: String,
        rangeHeader: String?,
        headOnly: Boolean,
        output: OutputStream
    ) {
        val pfd = runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
        if (pfd != null) {
            pfd.use { descriptor ->
                val statSize = descriptor.statSize
                if (statSize > 0L) {
                    val byteRange = parseByteRange(rangeHeader, statSize)
                    if (rangeHeader != null && byteRange == null) {
                        writeRangeNotSatisfiable(output, statSize)
                        return
                    }
                    val start = byteRange?.first ?: 0L
                    val end = byteRange?.second ?: (statSize - 1L)
                    val contentLength = (end - start) + 1L
                    val isPartial = byteRange != null

                    writeAudioHeaders(
                        output = output,
                        status = if (isPartial) "206 Partial Content" else "200 OK",
                        mimeType = mimeType,
                        contentLength = contentLength,
                        contentRange = if (isPartial) "bytes $start-$end/$statSize" else null
                    )
                    if (headOnly) {
                        output.flush()
                        return
                    }
                    FileInputStream(descriptor.fileDescriptor).use { fis ->
                        if (start > 0L) {
                            runCatching { fis.channel.position(start) }
                                .onFailure { skipFully(fis, start) }
                        }
                        streamExactBytes(fis, output, contentLength)
                    }
                    return
                }
            }
        }

        // Fallback if provider doesn't expose ParcelFileDescriptor statSize
        val stream = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
        if (stream == null) {
            writeSimpleStatus(output, "404 Not Found")
            return
        }
        stream.use { input ->
            writeAudioHeaders(
                output = output,
                status = "200 OK",
                mimeType = mimeType,
                contentLength = null,
                contentRange = null
            )
            if (headOnly) {
                output.flush()
                return
            }
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                output.write(buffer, 0, read)
            }
            output.flush()
        }
    }

    private fun serveNasProxiedTrack(
        entry: RegisteredEntry,
        rangeHeader: String?,
        headOnly: Boolean,
        output: OutputStream
    ) {
        val cacheKey = entry.track.uri.toString()
        val now = System.currentTimeMillis()
        val cached = nasSourceCache[cacheKey]?.takeIf { it.expiresAtMs > now }?.source
        val playbackSource = cached ?: runCatching {
            runBlocking { nasMusicClient.resolvePlaybackSource(entry.track.uri) }
        }.getOrNull()?.also { resolved ->
            nasSourceCache[cacheKey] = CachedNasSource(resolved, now + 90_000L)
        }

        if (playbackSource == null) {
            writeSimpleStatus(output, "502 Bad Gateway")
            return
        }

        val reqBuilder = Request.Builder()
            .url(playbackSource.streamUri.toString())
        if (headOnly) {
            reqBuilder.head()
        } else {
            reqBuilder.get()
        }
        playbackSource.headers.forEach { (k, v) ->
            reqBuilder.header(k, v)
        }
        if (!rangeHeader.isNullOrBlank()) {
            reqBuilder.header("Range", rangeHeader)
        }

        try {
            proxyHttpClient.newCall(reqBuilder.build()).execute().use { upstream ->
                if (!upstream.isSuccessful && upstream.code != 206) {
                    writeSimpleStatus(output, "${upstream.code} ${upstream.message.ifBlank { "Upstream Error" }}")
                    return
                }
                val statusText = if (upstream.code == 206) "206 Partial Content" else "200 OK"
                val contentLength = upstream.header("Content-Length")?.toLongOrNull()
                    ?: upstream.body?.contentLength()?.takeIf { it >= 0L }
                val contentRange = upstream.header("Content-Range")

                writeAudioHeaders(
                    output = output,
                    status = statusText,
                    mimeType = entry.mimeType,
                    contentLength = contentLength,
                    contentRange = contentRange
                )
                if (headOnly) {
                    output.flush()
                    return
                }
                val bodyStream = upstream.body?.byteStream() ?: return
                BufferedInputStream(bodyStream, 32 * 1024).use { bis ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        val read = bis.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
        } catch (e: SocketException) {
            // Speaker closed socket (seek/skip)
        } catch (e: Exception) {
            Log.w(tag, "NAS proxy stream error for ${entry.track.title}: ${e.message}")
        }
    }

    private fun writeAudioHeaders(
        output: OutputStream,
        status: String,
        mimeType: String,
        contentLength: Long?,
        contentRange: String?
    ) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(status).append("\r\n")
        sb.append("Content-Type: ").append(mimeType).append("\r\n")
        sb.append("Accept-Ranges: bytes\r\n")
        if (contentLength != null && contentLength >= 0L) {
            sb.append("Content-Length: ").append(contentLength).append("\r\n")
        }
        if (!contentRange.isNullOrBlank()) {
            sb.append("Content-Range: ").append(contentRange).append("\r\n")
        }
        sb.append("transferMode.dlna.org: Streaming\r\n")
        sb.append("contentFeatures.dlna.org: DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
        sb.append("Connection: close\r\n")
        sb.append("\r\n")
        output.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
    }

    private fun writeSimpleStatus(output: OutputStream, status: String) {
        val resp = "HTTP/1.1 $status\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        output.write(resp.toByteArray(Charsets.ISO_8859_1))
        output.flush()
    }

    private fun writeRangeNotSatisfiable(output: OutputStream, totalLength: Long) {
        val resp = "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$totalLength\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        output.write(resp.toByteArray(Charsets.ISO_8859_1))
        output.flush()
    }

    private fun parseByteRange(rangeHeader: String?, totalLength: Long): Pair<Long, Long>? {
        if (rangeHeader.isNullOrBlank()) return null
        val trimmed = rangeHeader.trim()
        if (!trimmed.startsWith("bytes=", ignoreCase = true)) return null
        val firstRange = trimmed.substring(6).substringBefore(',').trim()
        val dashIdx = firstRange.indexOf('-')
        if (dashIdx < 0) return null

        val startPart = firstRange.substring(0, dashIdx).trim()
        val endPart = firstRange.substring(dashIdx + 1).trim()

        return if (startPart.isEmpty()) {
            val suffix = endPart.toLongOrNull() ?: return null
            if (suffix <= 0L) return null
            val start = (totalLength - suffix).coerceAtLeast(0L)
            start to (totalLength - 1L)
        } else {
            val start = startPart.toLongOrNull() ?: return null
            if (start < 0L || start >= totalLength) return null
            val end = if (endPart.isEmpty()) {
                totalLength - 1L
            } else {
                (endPart.toLongOrNull() ?: return null).coerceAtMost(totalLength - 1L)
            }
            if (end < start) return null
            start to end
        }
    }

    private fun streamExactBytes(input: InputStream, output: OutputStream, bytesToCopy: Long) {
        val buffer = ByteArray(32 * 1024)
        var remaining = bytesToCopy
        while (remaining > 0L) {
            val toRead = minOf(buffer.size.toLong(), remaining).toInt()
            val read = input.read(buffer, 0, toRead)
            if (read <= 0) break
            output.write(buffer, 0, read)
            remaining -= read
        }
        output.flush()
    }

    private fun skipFully(input: InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        val scratch = ByteArray(8192)
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val read = input.read(scratch, 0, minOf(scratch.size.toLong(), remaining).toInt())
                if (read <= 0) break
                remaining -= read
            }
        }
    }

    private fun inferAudioExtension(track: LocalTrack): String {
        val candidates = listOf(track.fileName, track.uri.lastPathSegment.orEmpty())
        for (candidate in candidates) {
            val ext = candidate.substringAfterLast('.', "").lowercase(Locale.US)
            if (ext in setOf("mp3", "flac", "m4a", "aac", "ogg", "wav", "opus", "wma")) {
                return ext
            }
        }
        return "mp3"
    }

    private fun inferMimeType(ext: String): String = when (ext.lowercase(Locale.US)) {
        "mp3" -> "audio/mpeg"
        "flac" -> "audio/flac"
        "m4a", "aac" -> "audio/mp4"
        "ogg", "opus" -> "audio/ogg"
        "wav" -> "audio/wav"
        "wma" -> "audio/x-ms-wma"
        else -> "audio/mpeg"
    }
}

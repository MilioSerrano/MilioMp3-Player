package com.example.sonos

import android.content.Context
import android.net.wifi.WifiManager
import android.util.Log
import com.example.model.LocalTrack
import com.example.model.TransportState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.Locale
import java.util.concurrent.TimeUnit

data class SoapCallResult(
    val success: Boolean,
    val body: String? = null,
    val httpCode: Int = 0,
    val upnpErrorCode: String? = null,
    val errorSummary: String? = null
)

/**
 * Pure Kotlin UPnP/SSDP & SOAP client for Sonos S1 and Sonos S2 speakers on the local Wi-Fi LAN.
 * Discovers both S1 and S2 households, parses hardware generation (`swGen`), resolves full
 * ZoneGroupTopology rooms, and dispatches AVTransport & RenderingControl SOAP commands.
 */
class SonosSoapClient(private val context: Context) {

    private val tag = "SonosSoapClient"
    private val soapXmlMediaType = "text/xml; charset=utf-8".toMediaType()

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(3500, TimeUnit.MILLISECONDS)
        .readTimeout(4500, TimeUnit.MILLISECONDS)
        .writeTimeout(3500, TimeUnit.MILLISECONDS)
        .build()

    // Transport commands (SetAVTransportURI / Play) can wait while Sonos probes our local/NAS stream
    private val transportHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5000, TimeUnit.MILLISECONDS)
        .readTimeout(15000, TimeUnit.MILLISECONDS)
        .writeTimeout(5000, TimeUnit.MILLISECONDS)
        .build()

    /**
     * Discovers all playable Sonos S1 and S2 speakers on the local Wi-Fi network via SSDP multicast
     * plus any user-saved manual speaker IPs, expanding topology across every discovered household.
     */
    suspend fun discoverSpeakers(
        manualIps: Set<String> = emptySet(),
        ssdpDurationMs: Long = 2200L
    ): List<SonosSpeaker> = withContext(Dispatchers.IO) {
        val candidateIps = LinkedHashSet<String>()
        manualIps.map { it.trim() }.filter { it.isNotEmpty() }.forEach { candidateIps.add(it) }

        val ssdpIps = runSsdpDiscovery(ssdpDurationMs)
        candidateIps.addAll(ssdpIps)

        if (candidateIps.isEmpty()) {
            return@withContext emptyList()
        }

        // 1. Probe every candidate IP for device_description.xml
        val initialSpeakers = coroutineScope {
            candidateIps.map { ip ->
                async {
                    probeSpeakerByIp(ip = ip, isManual = ip in manualIps)
                }
            }.awaitAll().filterNotNull()
        }

        if (initialSpeakers.isEmpty()) {
            return@withContext emptyList()
        }

        // 2. Expand full topology from one speaker per discovered household/generation so speakers
        //    whose SSDP reply dropped are still discovered seamlessly (both S1 and S2 households).
        val topologyMembers = HashMap<String, TopologyMemberInfo>()
        val extraIps = LinkedHashSet<String>()
        val sampledSpeakers = initialSpeakers
            .groupBy { "${it.generation.name}:${it.householdId.ifBlank { it.ip }}" }
            .values
            .map { it.first() }

        coroutineScope {
            sampledSpeakers.map { seed ->
                async {
                    fetchZoneGroupTopology(seed)
                }
            }.awaitAll().flatten().forEach { info ->
                topologyMembers[info.rinconId] = info
                if (info.ip.isNotBlank() && info.ip !in candidateIps) {
                    extraIps.add(info.ip)
                }
            }
        }

        // 3. Probe any additional speakers found via topology
        val extraSpeakers = if (extraIps.isNotEmpty()) {
            coroutineScope {
                extraIps.map { ip ->
                    async {
                        probeSpeakerByIp(ip = ip, isManual = ip in manualIps)
                    }
                }.awaitAll().filterNotNull()
            }
        } else {
            emptyList()
        }

        val byId = LinkedHashMap<String, SonosSpeaker>()
        (initialSpeakers + extraSpeakers).forEach { speaker ->
            val topo = topologyMembers[speaker.id]
            val merged = speaker.copy(
                roomName = topo?.zoneName?.takeIf { it.isNotBlank() } ?: speaker.roomName,
                coordinatorId = topo?.coordinatorId?.takeIf { it.isNotBlank() } ?: speaker.coordinatorId,
                isInvisible = topo?.isInvisible ?: speaker.isInvisible,
                isManual = speaker.isManual || speaker.ip in manualIps
            )
            // Keep non-bridge, visible playable zones only
            if (!merged.isInvisible && !isNonPlayableBridgeHardware(merged)) {
                byId[merged.id] = merged
            }
        }

        // 4. Hydrate live volume & mute state concurrently
        val hydrated = coroutineScope {
            byId.values.map { speaker ->
                async {
                    val vol = getVolume(speaker) ?: speaker.volumePercent
                    val muted = getMute(speaker) ?: speaker.isMuted
                    speaker.copy(volumePercent = vol, isMuted = muted)
                }
            }.awaitAll()
        }

        hydrated.sortedWith(
            compareBy<SonosSpeaker> { it.roomName.lowercase(Locale.US) }
                .thenBy { it.generation.ordinal }
        )
    }

    /**
     * Probes a single Sonos IP address directly (used both during discovery and manual IP add).
     */
    suspend fun probeSpeakerByIp(ip: String, isManual: Boolean = false): SonosSpeaker? = withContext(Dispatchers.IO) {
        val cleanIp = ip.trim().removePrefix("http://").removePrefix("https://").substringBefore(':').substringBefore('/')
        if (cleanIp.isBlank()) return@withContext null

        val url = "http://$cleanIp:1400/xml/device_description.xml"
        val xml = runCatching {
            val req = Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()
            }
        }.getOrNull() ?: return@withContext null

        val parsed = parseDeviceDescriptionXml(xml, cleanIp, isManual) ?: return@withContext null
        val vol = getVolume(parsed) ?: parsed.volumePercent
        val muted = getMute(parsed) ?: parsed.isMuted
        parsed.copy(volumePercent = vol, isMuted = muted)
    }

    private fun runSsdpDiscovery(durationMs: Long): Set<String> {
        val foundIps = LinkedHashSet<String>()
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = runCatching {
            wifiManager?.createMulticastLock("MilioP3-SonosSSDP")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply {
                reuseAddress = true
                soTimeout = 450
            }
            val group = InetAddress.getByName("239.255.255.250")
            val mSearchPayload = (
                "M-SEARCH * HTTP/1.1\r\n" +
                    "HOST: 239.255.255.250:1900\r\n" +
                    "MAN: \"ssdp:discover\"\r\n" +
                    "MX: 2\r\n" +
                    "ST: urn:schemas-upnp-org:device:ZonePlayer:1\r\n\r\n"
                ).toByteArray(Charsets.UTF_8)

            val packet = DatagramPacket(mSearchPayload, mSearchPayload.size, group, 1900)
            // Send twice to counter Wi-Fi UDP multicast packet loss
            socket.send(packet)

            val buffer = ByteArray(4096)
            val deadline = System.currentTimeMillis() + durationMs
            var sentSecondBurst = false

            while (System.currentTimeMillis() < deadline) {
                if (!sentSecondBurst && System.currentTimeMillis() > deadline - (durationMs / 2)) {
                    sentSecondBurst = true
                    runCatching { socket.send(packet) }
                }
                val recv = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(recv)
                    val response = String(recv.data, 0, recv.length, Charsets.UTF_8)
                    if (response.contains("Sonos", ignoreCase = true) ||
                        response.contains("ZonePlayer", ignoreCase = true)
                    ) {
                        val ip = extractLocationIp(response) ?: recv.address?.hostAddress
                        if (!ip.isNullOrBlank()) {
                            foundIps.add(ip)
                        }
                    }
                } catch (_: SocketTimeoutException) {
                    // Continue waiting until deadline
                }
            }
        } catch (e: Exception) {
            Log.w(tag, "SSDP discovery warning: ${e.message}")
        } finally {
            runCatching { socket?.close() }
            runCatching {
                if (multicastLock?.isHeld == true) {
                    multicastLock.release()
                }
            }
        }
        return foundIps
    }

    private fun extractLocationIp(ssdpResponse: String): String? {
        val locationLine = ssdpResponse.lineSequence()
            .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
            ?: return null
        val url = locationLine.substringAfter(':').trim()
        val hostPort = url.removePrefix("http://").removePrefix("https://").substringBefore('/')
        return hostPort.substringBefore(':').takeIf { it.isNotBlank() }
    }

    private fun parseDeviceDescriptionXml(xml: String, ip: String, isManual: Boolean): SonosSpeaker? {
        return runCatching {
            val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))

            var inRootDevice = false
            var deviceDepth = 0
            var roomName = ""
            var modelName = ""
            var modelNumber = ""
            var softwareVersion = ""
            var swGenRaw = ""
            var udn = ""
            var friendlyName = ""

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val name = parser.name
                        if (name.equals("device", ignoreCase = true)) {
                            deviceDepth++
                            if (deviceDepth == 1) inRootDevice = true
                        } else if (inRootDevice && deviceDepth == 1) {
                            when (name) {
                                "roomName" -> roomName = safeNextText(parser).trim()
                                "modelName" -> modelName = safeNextText(parser).trim()
                                "modelNumber" -> modelNumber = safeNextText(parser).trim()
                                "softwareVersion" -> softwareVersion = safeNextText(parser).trim()
                                "swGen" -> swGenRaw = safeNextText(parser).trim()
                                "UDN" -> udn = safeNextText(parser).trim()
                                "friendlyName" -> friendlyName = safeNextText(parser).trim()
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        if (parser.name.equals("device", ignoreCase = true)) {
                            deviceDepth--
                            if (deviceDepth == 0) inRootDevice = false
                        }
                    }
                }
                eventType = parser.next()
            }

            if (udn.isBlank() && !modelName.contains("Sonos", ignoreCase = true)) {
                return@runCatching null
            }

            val rinconId = udn.removePrefix("uuid:").trim().ifBlank { "SONOS_$ip" }
            val cleanRoom = roomName.ifBlank {
                friendlyName.substringAfter(" - ", "").ifBlank { "Sonos ($ip)" }
            }
            val generation = classifyGeneration(swGenRaw, softwareVersion, modelNumber, modelName)

            SonosSpeaker(
                id = rinconId,
                ip = ip,
                port = 1400,
                roomName = cleanRoom,
                modelName = modelName.ifBlank { "Sonos Speaker" },
                modelNumber = modelNumber,
                softwareVersion = softwareVersion,
                generation = generation,
                coordinatorId = rinconId,
                isManual = isManual
            )
        }.getOrNull()
    }

    private fun classifyGeneration(
        swGenRaw: String,
        softwareVersion: String,
        modelNumber: String,
        modelName: String
    ): SonosGeneration {
        // Authoritative Sonos firmware tag: swGen == "1" for S1, "2" for S2
        when (swGenRaw.trim()) {
            "1" -> return SonosGeneration.S1
            "2" -> return SonosGeneration.S2
        }
        // Fallback: Sonos S1 firmware major version <= 57, S2 firmware major version >= 58
        val major = softwareVersion.substringBefore('.').toIntOrNull()
        if (major != null) {
            return if (major >= 58) SonosGeneration.S2 else SonosGeneration.S1
        }
        // Fallback for legacy S1-only models
        val upperModel = "$modelNumber $modelName".uppercase(Locale.US)
        if (upperModel.contains("ZP80") || upperModel.contains("ZP90") ||
            upperModel.contains("ZP100") || upperModel.contains("ZP120") ||
            upperModel.contains("S5") || upperModel.contains("PLAY:5 (GEN 1)")
        ) {
            return SonosGeneration.S1
        }
        return SonosGeneration.S2
    }

    private fun isNonPlayableBridgeHardware(speaker: SonosSpeaker): Boolean {
        val model = "${speaker.modelNumber} ${speaker.modelName}".uppercase(Locale.US)
        return model.contains("ZB100") || model.contains("BR100") ||
            model.contains("BRIDGE") || model.contains("BOOST")
    }

    private data class TopologyMemberInfo(
        val rinconId: String,
        val ip: String,
        val zoneName: String,
        val coordinatorId: String,
        val isInvisible: Boolean
    )

    private suspend fun fetchZoneGroupTopology(speaker: SonosSpeaker): List<TopologyMemberInfo> {
        val response = executeSoap(
            speaker = speaker,
            controlPath = "/ZoneGroupTopology/Control",
            serviceType = "urn:schemas-upnp-org:service:ZoneGroupTopology:1",
            action = "GetZoneGroupState",
            innerBody = ""
        ) ?: return emptyList()

        val encodedState = extractXmlTagValue(response, "ZoneGroupState") ?: return emptyList()
        val stateXml = unescapeXml(encodedState)
        return parseZoneGroupStateXml(stateXml)
    }

    private fun parseZoneGroupStateXml(stateXml: String): List<TopologyMemberInfo> {
        val members = ArrayList<TopologyMemberInfo>()
        runCatching {
            val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
            val parser = factory.newPullParser()
            parser.setInput(StringReader(stateXml))

            var currentCoordinator = ""
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG) {
                    when (parser.name) {
                        "ZoneGroup" -> {
                            currentCoordinator = parser.getAttributeValue(null, "Coordinator").orEmpty()
                        }

                        "ZoneGroupMember" -> {
                            val uuid = parser.getAttributeValue(null, "UUID").orEmpty()
                            val location = parser.getAttributeValue(null, "Location").orEmpty()
                            val zoneName = parser.getAttributeValue(null, "ZoneName").orEmpty()
                            val invisible = parser.getAttributeValue(null, "Invisible") == "1"
                            val ip = location.removePrefix("http://").removePrefix("https://")
                                .substringBefore('/').substringBefore(':')
                            if (uuid.isNotBlank() && ip.isNotBlank()) {
                                members.add(
                                    TopologyMemberInfo(
                                        rinconId = uuid,
                                        ip = ip,
                                        zoneName = zoneName,
                                        coordinatorId = currentCoordinator.ifBlank { uuid },
                                        isInvisible = invisible
                                    )
                                )
                            }
                        }
                    }
                }
                eventType = parser.next()
            }
        }
        return members
    }

    // -------------------------------------------------------------------------
    // AVTransport SOAP Controls
    // -------------------------------------------------------------------------

    suspend fun setAvTransportUri(
        speaker: SonosSpeaker,
        streamUrl: String,
        track: LocalTrack,
        albumArtUrl: String?,
        mimeType: String
    ): SoapCallResult {
        val didl = buildDidlLiteMetadata(
            streamUrl = streamUrl,
            track = track,
            albumArtUrl = albumArtUrl,
            mimeType = mimeType
        )
        val bodyWithMeta =
            "<InstanceID>0</InstanceID>" +
                "<CurrentURI>${escapeXml(streamUrl)}</CurrentURI>" +
                "<CurrentURIMetaData>${escapeXml(didl)}</CurrentURIMetaData>"

        val firstAttempt = executeSoapDetailed(
            speaker = speaker,
            controlPath = "/MediaRenderer/AVTransport/Control",
            serviceType = "urn:schemas-upnp-org:service:AVTransport:1",
            action = "SetAVTransportURI",
            innerBody = bodyWithMeta,
            useTransportTimeout = true
        )
        if (firstAttempt.success) return firstAttempt

        // Recovery 1: If speaker was still a slave in another Sonos group, detach it and retry
        if (firstAttempt.httpCode == 500) {
            becomeStandaloneCoordinator(speaker)
            kotlinx.coroutines.delay(180L)
            val retryAfterDetach = executeSoapDetailed(
                speaker = speaker,
                controlPath = "/MediaRenderer/AVTransport/Control",
                serviceType = "urn:schemas-upnp-org:service:AVTransport:1",
                action = "SetAVTransportURI",
                innerBody = bodyWithMeta,
                useTransportTimeout = true
            )
            if (retryAfterDetach.success) return retryAfterDetach

            // Recovery 2: Retry with empty DIDL-Lite metadata (always accepted by legacy S1 & S2)
            val bodyNoMeta =
                "<InstanceID>0</InstanceID>" +
                    "<CurrentURI>${escapeXml(streamUrl)}</CurrentURI>" +
                    "<CurrentURIMetaData></CurrentURIMetaData>"
            val fallbackNoMeta = executeSoapDetailed(
                speaker = speaker,
                controlPath = "/MediaRenderer/AVTransport/Control",
                serviceType = "urn:schemas-upnp-org:service:AVTransport:1",
                action = "SetAVTransportURI",
                innerBody = bodyNoMeta,
                useTransportTimeout = true
            )
            if (fallbackNoMeta.success) return fallbackNoMeta
            return fallbackNoMeta
        }

        return firstAttempt
    }

    suspend fun joinCoordinator(member: SonosSpeaker, coordinatorRinconId: String): Boolean {
        val body =
            "<InstanceID>0</InstanceID>" +
                "<CurrentURI>x-rincon:${escapeXml(coordinatorRinconId)}</CurrentURI>" +
                "<CurrentURIMetaData></CurrentURIMetaData>"
        return executeSoapDetailed(
            speaker = member,
            controlPath = "/MediaRenderer/AVTransport/Control",
            serviceType = "urn:schemas-upnp-org:service:AVTransport:1",
            action = "SetAVTransportURI",
            innerBody = body,
            useTransportTimeout = true
        ).success
    }

    suspend fun becomeStandaloneCoordinator(speaker: SonosSpeaker): Boolean {
        return executeSoapDetailed(
            speaker = speaker,
            controlPath = "/MediaRenderer/AVTransport/Control",
            serviceType = "urn:schemas-upnp-org:service:AVTransport:1",
            action = "BecomeCoordinatorOfStandaloneGroup",
            innerBody = "<InstanceID>0</InstanceID>",
            useTransportTimeout = false
        ).success
    }

    suspend fun play(speaker: SonosSpeaker): SoapCallResult {
        return executeSoapDetailed(
            speaker = speaker,
            controlPath = "/MediaRenderer/AVTransport/Control",
            serviceType = "urn:schemas-upnp-org:service:AVTransport:1",
            action = "Play",
            innerBody = "<InstanceID>0</InstanceID><Speed>1</Speed>",
            useTransportTimeout = true
        )
    }

    suspend fun pause(speaker: SonosSpeaker): Boolean {
        return executeSoap(
            speaker = speaker,
            controlPath = "/MediaRenderer/AVTransport/Control",
            serviceType = "urn:schemas-upnp-org:service:AVTransport:1",
            action = "Pause",
            innerBody = "<InstanceID>0</InstanceID>"
        ) != null
    }

    suspend fun stop(speaker: SonosSpeaker): Boolean {
        return executeSoap(
            speaker = speaker,
            controlPath = "/MediaRenderer/AVTransport/Control",
            serviceType = "urn:schemas-upnp-org:service:AVTransport:1",
            action = "Stop",
            innerBody = "<InstanceID>0</InstanceID>"
        ) != null
    }

    suspend fun seek(speaker: SonosSpeaker, positionMs: Long): Boolean {
        val target = formatSonosRelTime(positionMs.coerceAtLeast(0L))
        return executeSoap(
            speaker = speaker,
            controlPath = "/MediaRenderer/AVTransport/Control",
            serviceType = "urn:schemas-upnp-org:service:AVTransport:1",
            action = "Seek",
            innerBody = "<InstanceID>0</InstanceID><Unit>REL_TIME</Unit><Target>$target</Target>"
        ) != null
    }

    suspend fun getTransportState(speaker: SonosSpeaker): TransportState? {
        val resp = executeSoap(
            speaker = speaker,
            controlPath = "/MediaRenderer/AVTransport/Control",
            serviceType = "urn:schemas-upnp-org:service:AVTransport:1",
            action = "GetTransportInfo",
            innerBody = "<InstanceID>0</InstanceID>"
        ) ?: return null
        val raw = extractXmlTagValue(resp, "CurrentTransportState")?.trim()?.uppercase(Locale.US)
        return when (raw) {
            "PLAYING" -> TransportState.PLAYING
            "PAUSED_PLAYBACK" -> TransportState.PAUSED_PLAYBACK
            "TRANSITIONING" -> TransportState.TRANSITIONING
            "STOPPED", "NO_MEDIA_PRESENT" -> TransportState.STOPPED
            else -> TransportState.UNKNOWN
        }
    }

    suspend fun getPositionSnapshot(speaker: SonosSpeaker): SonosPositionSnapshot? {
        val transport = getTransportState(speaker) ?: return null
        val posResp = executeSoap(
            speaker = speaker,
            controlPath = "/MediaRenderer/AVTransport/Control",
            serviceType = "urn:schemas-upnp-org:service:AVTransport:1",
            action = "GetPositionInfo",
            innerBody = "<InstanceID>0</InstanceID>"
        ) ?: return SonosPositionSnapshot(transport, 0L, 0L)

        val relTime = parseSonosTimeToMs(extractXmlTagValue(posResp, "RelTime"))
        val duration = parseSonosTimeToMs(extractXmlTagValue(posResp, "TrackDuration"))
        val trackUri = unescapeXml(extractXmlTagValue(posResp, "TrackURI").orEmpty())
        return SonosPositionSnapshot(
            transportState = transport,
            positionMs = relTime,
            durationMs = duration,
            trackUri = trackUri
        )
    }

    // -------------------------------------------------------------------------
    // RenderingControl SOAP Controls (Volume & Mute)
    // -------------------------------------------------------------------------

    suspend fun getVolume(speaker: SonosSpeaker): Int? {
        val resp = executeSoap(
            speaker = speaker,
            controlPath = "/MediaRenderer/RenderingControl/Control",
            serviceType = "urn:schemas-upnp-org:service:RenderingControl:1",
            action = "GetVolume",
            innerBody = "<InstanceID>0</InstanceID><Channel>Master</Channel>"
        ) ?: return null
        return extractXmlTagValue(resp, "CurrentVolume")?.trim()?.toIntOrNull()?.coerceIn(0, 100)
    }

    suspend fun setVolume(speaker: SonosSpeaker, percent: Int): Boolean {
        val clamped = percent.coerceIn(0, 100)
        return executeSoap(
            speaker = speaker,
            controlPath = "/MediaRenderer/RenderingControl/Control",
            serviceType = "urn:schemas-upnp-org:service:RenderingControl:1",
            action = "SetVolume",
            innerBody = "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredVolume>$clamped</DesiredVolume>"
        ) != null
    }

    suspend fun getMute(speaker: SonosSpeaker): Boolean? {
        val resp = executeSoap(
            speaker = speaker,
            controlPath = "/MediaRenderer/RenderingControl/Control",
            serviceType = "urn:schemas-upnp-org:service:RenderingControl:1",
            action = "GetMute",
            innerBody = "<InstanceID>0</InstanceID><Channel>Master</Channel>"
        ) ?: return null
        val raw = extractXmlTagValue(resp, "CurrentMute")?.trim()
        return raw == "1" || raw.equals("true", ignoreCase = true)
    }

    suspend fun setMute(speaker: SonosSpeaker, muted: Boolean): Boolean {
        val value = if (muted) "1" else "0"
        return executeSoap(
            speaker = speaker,
            controlPath = "/MediaRenderer/RenderingControl/Control",
            serviceType = "urn:schemas-upnp-org:service:RenderingControl:1",
            action = "SetMute",
            innerBody = "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredMute>$value</DesiredMute>"
        ) != null
    }

    // -------------------------------------------------------------------------
    // SOAP Envelope Transport & XML Helpers
    // -------------------------------------------------------------------------

    private suspend fun executeSoap(
        speaker: SonosSpeaker,
        controlPath: String,
        serviceType: String,
        action: String,
        innerBody: String
    ): String? = executeSoapDetailed(
        speaker = speaker,
        controlPath = controlPath,
        serviceType = serviceType,
        action = action,
        innerBody = innerBody,
        useTransportTimeout = false
    ).body

    private suspend fun executeSoapDetailed(
        speaker: SonosSpeaker,
        controlPath: String,
        serviceType: String,
        action: String,
        innerBody: String,
        useTransportTimeout: Boolean
    ): SoapCallResult = withContext(Dispatchers.IO) {
        // Strict XML 1.0: NO leading whitespace before <?xml declaration!
        val envelope =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
                "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">" +
                "<s:Body>" +
                "<u:$action xmlns:u=\"$serviceType\">$innerBody</u:$action>" +
                "</s:Body>" +
                "</s:Envelope>"

        val payloadBytes = envelope.toByteArray(Charsets.UTF_8)
        val request = Request.Builder()
            .url("${speaker.controlBaseUrl}$controlPath")
            .header("SOAPACTION", "\"$serviceType#$action\"")
            .header("Connection", "close")
            .post(payloadBytes.toRequestBody(soapXmlMediaType))
            .build()

        val client = if (useTransportTimeout) transportHttpClient else httpClient

        try {
            client.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val upnpCode = extractXmlTagValue(bodyStr, "errorCode")?.trim()
                    val detail = if (!upnpCode.isNullOrBlank()) {
                        "${speaker.roomName} (${speaker.ip}): HTTP ${response.code} · UPnP $upnpCode"
                    } else {
                        "${speaker.roomName} (${speaker.ip}): HTTP ${response.code}"
                    }
                    Log.w(tag, "SOAP $action failed on $detail")
                    SoapCallResult(
                        success = false,
                        httpCode = response.code,
                        upnpErrorCode = upnpCode,
                        errorSummary = detail
                    )
                } else {
                    SoapCallResult(
                        success = true,
                        body = bodyStr,
                        httpCode = response.code
                    )
                }
            }
        } catch (e: Exception) {
            val reason = e.message?.take(60) ?: e.javaClass.simpleName
            val detail = "${speaker.roomName} (${speaker.ip}): $reason"
            Log.w(tag, "SOAP $action error on $detail")
            SoapCallResult(
                success = false,
                errorSummary = detail
            )
        }
    }

    private fun buildDidlLiteMetadata(
        streamUrl: String,
        track: LocalTrack,
        albumArtUrl: String?,
        mimeType: String
    ): String {
        val title = escapeXml(track.title.ifBlank { "Unknown Title" })
        val artist = escapeXml(track.artist.ifBlank { "Unknown Artist" })
        val album = escapeXml(track.album.ifBlank { "Unknown Album" })
        val artTag = if (!albumArtUrl.isNullOrBlank()) {
            "<upnp:albumArtURI>${escapeXml(albumArtUrl)}</upnp:albumArtURI>"
        } else {
            ""
        }
        return "<DIDL-Lite xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
            "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\" " +
            "xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\">" +
            "<item id=\"-1\" parentID=\"-1\" restricted=\"true\">" +
            "<dc:title>$title</dc:title>" +
            "<dc:creator>$artist</dc:creator>" +
            "<upnp:album>$album</upnp:album>" +
            artTag +
            "<upnp:class>object.item.audioItem.musicTrack</upnp:class>" +
            "<res protocolInfo=\"http-get:*:$mimeType:*\">${escapeXml(streamUrl)}</res>" +
            "</item>" +
            "</DIDL-Lite>"
    }

    private fun formatSonosRelTime(ms: Long): String {
        val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    }

    private fun parseSonosTimeToMs(raw: String?): Long {
        if (raw.isNullOrBlank() || raw.equals("NOT_IMPLEMENTED", ignoreCase = true)) return 0L
        val parts = raw.trim().split(':')
        if (parts.size != 3) return 0L
        val hours = parts[0].toLongOrNull() ?: return 0L
        val minutes = parts[1].toLongOrNull() ?: return 0L
        val seconds = parts[2].substringBefore('.').toLongOrNull() ?: return 0L
        return ((hours * 3600L) + (minutes * 60L) + seconds) * 1000L
    }

    private fun extractXmlTagValue(xml: String, tagName: String): String? {
        val openStart = xml.indexOf("<$tagName")
        if (openStart < 0) return null
        val contentStart = xml.indexOf('>', openStart)
        if (contentStart < 0) return null
        val closeStart = xml.indexOf("</$tagName>", contentStart + 1)
        if (closeStart < 0) return null
        return xml.substring(contentStart + 1, closeStart)
    }

    private fun safeNextText(parser: XmlPullParser): String {
        return runCatching {
            if (parser.next() == XmlPullParser.TEXT) parser.text.orEmpty() else ""
        }.getOrDefault("")
    }

    private fun escapeXml(input: String): String {
        return input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }

    private fun unescapeXml(input: String): String {
        return input
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
    }
}

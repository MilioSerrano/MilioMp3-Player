package com.example.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLException

internal data class SynologyEndpoints(
    val authPath: String = "auth.cgi",
    val authVersion: Int = 3,
    val listPath: String = "entry.cgi",
    val downloadPath: String = "entry.cgi"
)

internal data class ResolvedDsmEndpoint(
    val baseUrl: String,
    val endpoints: SynologyEndpoints,
    val viaQuickConnect: Boolean = false
)

internal data class DsmProbeResult(
    val resolved: ResolvedDsmEndpoint? = null,
    val errorMessage: String? = null
)

private data class QuickConnectServerInfo(
    val quickConnectId: String,
    val controlHost: String?,
    val relayRegion: String?,
    val ddns: String?,
    val fqdn: String?,
    val externalIp: String?,
    val lanIps: List<String>,
    val httpsPort: Int,
    val httpsExtPort: Int,
    val httpPort: Int,
    val httpExtPort: Int,
    val relayDn: String?,
    val relayIp: String?,
    val httpsRelayPort: Int,
    val httpRelayPort: Int,
    val dsState: String?
)

/**
 * Resolves Synology QuickConnect IDs (via Synology's global.quickconnect.to/Serv.php routing &
 * relay tunnel protocol), DDNS hostnames without explicit ports, and LAN IPs/hostnames into
 * a live, reachable Synology DSM File Station base URL.
 */
internal class SynologyEndpointResolver(
    private val httpClient: OkHttpClient,
    private val userAgent: String
) {
    private val quickConnectClient: OkHttpClient = httpClient.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    private val fastProbeClient: OkHttpClient = httpClient.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .writeTimeout(4, TimeUnit.SECONDS)
        .build()

    private val relayProbeClient: OkHttpClient = httpClient.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    /**
     * Resolves a user-entered server URL or QuickConnect ID into a live Synology DSM endpoint.
     */
    suspend fun resolveDsmEndpoint(rawServerUrl: String): DsmProbeResult = withContext(Dispatchers.IO) {
        val trimmed = rawServerUrl.trim()
        val qcInfo = extractQuickConnectQuery(trimmed)

        if (qcInfo != null) {
            val (qcId, isChinaRegion) = qcInfo
            val qcResult = resolveViaQuickConnect(qcId, isChinaRegion)
            if (qcResult.resolved != null) {
                return@withContext qcResult
            }

            // If user entered a bare single-label word (e.g. "threecrew" or saved "https://threecrew"),
            // it could alternatively be a local LAN hostname (e.g. threecrew:5000 / threecrew.local:5000).
            if (isSingleLabelHostInput(trimmed)) {
                val localCandidates = buildSingleLabelLocalCandidates(qcId)
                val localProbe = probeCandidatesInParallel(
                    candidates = localCandidates,
                    client = fastProbeClient,
                    viaQuickConnect = false
                )
                if (localProbe.resolved != null) {
                    return@withContext localProbe
                }
            }

            return@withContext qcResult
        }

        val parsed = normalizeDirectUrl(trimmed)
            ?: return@withContext DsmProbeResult(
                errorMessage = "Enter a valid QuickConnect ID, DDNS URL (e.g. https://name.synology.me:5001), or LAN IP."
            )

        val candidates = buildDirectDsmCandidates(trimmed, parsed)
        val probe = probeCandidatesInParallel(
            candidates = candidates,
            client = relayProbeClient,
            viaQuickConnect = false
        )
        if (probe.resolved != null) {
            return@withContext probe
        }
        return@withContext DsmProbeResult(
            errorMessage = probe.errorMessage
                ?: "Synology DSM File Station API was not reachable at ${buildBaseUrlString(parsed)}."
        )
    }

    /**
     * Builds smart WebDAV candidate URLs (trying explicit port first, then Synology WebDAV defaults 5006/5005).
     */
    fun buildWebDavCandidateUrls(rawServerUrl: String): List<HttpUrl> {
        val trimmed = rawServerUrl.trim()
        val parsed = normalizeDirectUrl(trimmed) ?: return emptyList()
        val explicitPort = hasExplicitPort(trimmed)
        val candidates = LinkedHashMap<String, HttpUrl>()

        fun addCandidate(scheme: String, host: String, port: Int) {
            val url = runCatching {
                HttpUrl.Builder()
                    .scheme(scheme)
                    .host(host)
                    .port(port)
                    .build()
            }.getOrNull() ?: return
            candidates.putIfAbsent(buildBaseUrlString(url), url)
        }

        candidates[buildBaseUrlString(parsed)] = parsed
        if (!explicitPort) {
            addCandidate("https", parsed.host, 5006)
            if (parsed.scheme == "http" || isPrivateOrLocalHost(parsed.host)) {
                addCandidate("http", parsed.host, 5005)
            }
        }
        return candidates.values.toList()
    }

    private suspend fun resolveViaQuickConnect(
        qcId: String,
        isChinaRegion: Boolean
    ): DsmProbeResult {
        val globalHost = if (isChinaRegion) "global.quickconnect.cn" else "global.quickconnect.to"
        val (serverInfo, lookupError) = fetchQuickConnectServerInfo(qcId, globalHost)

        val directCandidates = LinkedHashSet<String>()
        if (serverInfo != null) {
            // 1. Local LAN via Synology's trusted *.direct.quickconnect.to wildcard cert (HTTPS)
            for (lanIp in serverInfo.lanIps) {
                val dashedIp = lanIp.replace('.', '-')
                directCandidates.add("https://$dashedIp.$qcId.direct.quickconnect.to:${serverInfo.httpsPort}")
            }
            // 2. Local LAN HTTP fallback (instant on home Wi-Fi even with self-signed DSM cert)
            for (lanIp in serverInfo.lanIps) {
                directCandidates.add("http://$lanIp:${serverInfo.httpPort}")
            }
            // 3. FQDN / DDNS direct
            serverInfo.fqdn?.let { fqdn ->
                directCandidates.add(formatUrl("https", fqdn, serverInfo.httpsExtPort))
                if (serverInfo.httpsExtPort != 443) {
                    directCandidates.add("https://$fqdn")
                }
            }
            serverInfo.ddns?.let { ddns ->
                directCandidates.add(formatUrl("https", ddns, serverInfo.httpsExtPort))
                if (serverInfo.httpsExtPort != 443) {
                    directCandidates.add("https://$ddns")
                }
            }
            // 4. External IP via Synology's *.direct.quickconnect.to TLS cert
            serverInfo.externalIp?.let { extIp ->
                val dashedExt = extIp.replace('.', '-')
                directCandidates.add("https://$dashedExt.$qcId.direct.quickconnect.to:${serverInfo.httpsExtPort}")
                if (serverInfo.httpsPort != serverInfo.httpsExtPort) {
                    directCandidates.add("https://$dashedExt.$qcId.direct.quickconnect.to:${serverInfo.httpsPort}")
                }
            }
            // 5. Already-known relay region / relay_dn if present in get_server_info
            appendRelayCandidates(directCandidates, qcId, serverInfo, isChinaRegion)
        }

        if (directCandidates.isNotEmpty()) {
            val directProbe = probeCandidatesInParallel(
                candidates = directCandidates.toList(),
                client = fastProbeClient,
                viaQuickConnect = true
            )
            if (directProbe.resolved != null) {
                return directProbe
            }
        }

        // If QuickConnect lookup explicitly reported that the ID doesn't exist, skip tunnel request
        if (serverInfo == null && lookupError != null && lookupError.contains("not found", ignoreCase = true)) {
            return DsmProbeResult(errorMessage = lookupError)
        }

        // Request an active QuickConnect relay tunnel (works over cellular / without port forwarding)
        val tunnelCandidates = LinkedHashSet<String>()
        val controlHost = serverInfo?.controlHost?.takeIf { isTrustedQuickConnectHost(it) } ?: globalHost
        val tunnelInfo = requestQuickConnectTunnel(qcId, controlHost)
        if (tunnelInfo != null) {
            appendRelayCandidates(tunnelCandidates, qcId, tunnelInfo, isChinaRegion)
        }
        val qcRootDomain = if (isChinaRegion) "quickconnect.cn" else "quickconnect.to"
        tunnelCandidates.add("https://$qcId.$qcRootDomain")

        val relayProbe = probeCandidatesInParallel(
            candidates = tunnelCandidates.toList(),
            client = relayProbeClient,
            viaQuickConnect = true
        )
        if (relayProbe.resolved != null) {
            return relayProbe
        }

        val detail = lookupError
            ?: if (serverInfo?.dsState.equals("OFFLINE", ignoreCase = true)) {
                "QuickConnect ID \"$qcId\" appears offline. Check that your Synology NAS is powered on and QuickConnect is enabled."
            } else {
                relayProbe.errorMessage
                    ?: "Could not reach Synology QuickConnect ID \"$qcId\". Ensure QuickConnect and QuickConnect Relay Service are enabled in DSM Control Panel > External Access > QuickConnect."
            }
        return DsmProbeResult(errorMessage = detail)
    }

    private fun appendRelayCandidates(
        target: MutableSet<String>,
        qcId: String,
        info: QuickConnectServerInfo,
        isChinaRegion: Boolean
    ) {
        val qcRootDomain = if (isChinaRegion) "quickconnect.cn" else "quickconnect.to"
        info.relayRegion?.takeIf { it.isNotBlank() }?.let { region ->
            val safeRegion = region.trim().lowercase()
            if (safeRegion.all { it.isLetterOrDigit() || it == '-' }) {
                target.add("https://$qcId.$safeRegion.$qcRootDomain")
            }
        }
        if (!info.relayDn.isNullOrBlank() && info.httpsRelayPort > 0) {
            target.add("https://${info.relayDn}:${info.httpsRelayPort}")
        }
        if (!info.relayDn.isNullOrBlank() && info.httpRelayPort > 0) {
            target.add("http://${info.relayDn}:${info.httpRelayPort}")
        }
        if (!info.relayIp.isNullOrBlank() && info.httpRelayPort > 0) {
            target.add("http://${info.relayIp}:${info.httpRelayPort}")
        }
    }

    private fun fetchQuickConnectServerInfo(
        qcId: String,
        initialHost: String
    ): Pair<QuickConnectServerInfo?, String?> {
        val visitedHosts = HashSet<String>()
        val hostsToTry = ArrayDeque<String>()
        hostsToTry.add(initialHost)
        var lastError: String? = null

        while (hostsToTry.isNotEmpty() && visitedHosts.size < 4) {
            val host = hostsToTry.removeFirst()
            if (!isTrustedQuickConnectHost(host) || !visitedHosts.add(host)) continue

            val payload = JSONArray().apply {
                put(
                    JSONObject().apply {
                        put("version", 1)
                        put("command", "get_server_info")
                        put("stop_when_error", false)
                        put("stop_when_success", false)
                        put("id", "dsm_portal_https")
                        put("serverID", qcId)
                    }
                )
                put(
                    JSONObject().apply {
                        put("version", 1)
                        put("command", "get_server_info")
                        put("stop_when_error", false)
                        put("stop_when_success", false)
                        put("id", "dsm_portal")
                        put("serverID", qcId)
                    }
                )
            }

            val responseArray = postQuickConnectServ(host, payload).getOrElse { err ->
                lastError = when (err) {
                    is UnknownHostException -> "Could not reach Synology QuickConnect servers. Check your internet connection."
                    is SocketTimeoutException -> "Synology QuickConnect lookup timed out."
                    else -> "QuickConnect lookup failed: ${err.message ?: "network error"}"
                }
                continue
            }

            val parsedInfo = parseQuickConnectResponses(qcId, responseArray)
            if (parsedInfo != null) {
                return parsedInfo to null
            }

            // Check if QuickConnect redirected us to regional servers via `sites`
            val redirectSites = extractRedirectSites(responseArray)
            if (redirectSites.isNotEmpty()) {
                redirectSites.forEach { site ->
                    if (isTrustedQuickConnectHost(site) && site !in visitedHosts) {
                        hostsToTry.addLast(site)
                    }
                }
                continue
            }

            // Check explicit QuickConnect error info (e.g. errno 4 = Alias not found)
            val errDetail = extractQuickConnectError(qcId, responseArray)
            if (errDetail != null) {
                lastError = errDetail
            }
        }

        return null to lastError
    }

    private fun requestQuickConnectTunnel(
        qcId: String,
        controlHost: String
    ): QuickConnectServerInfo? {
        if (!isTrustedQuickConnectHost(controlHost)) return null
        val payload = JSONArray().apply {
            put(
                JSONObject().apply {
                    put("version", 1)
                    put("command", "request_tunnel")
                    put("stop_when_error", false)
                    put("stop_when_success", false)
                    put("id", "dsm_portal_https")
                    put("serverID", qcId)
                }
            )
            put(
                JSONObject().apply {
                    put("version", 1)
                    put("command", "request_tunnel")
                    put("stop_when_error", false)
                    put("stop_when_success", false)
                    put("id", "dsm_portal")
                    put("serverID", qcId)
                }
            )
        }
        val responseArray = postQuickConnectServ(controlHost, payload).getOrNull() ?: return null
        return parseQuickConnectResponses(qcId, responseArray)
    }

    private fun postQuickConnectServ(host: String, payload: JSONArray): Result<JSONArray> {
        return runCatching {
            val url = HttpUrl.Builder()
                .scheme("https")
                .host(host)
                .addPathSegment("Serv.php")
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Accept", "application/json")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            quickConnectClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("QuickConnect server returned HTTP ${resp.code}")
                }
                val body = resp.body?.string().orEmpty().trim()
                when {
                    body.startsWith("[") -> JSONArray(body)
                    body.startsWith("{") -> JSONArray().apply { put(JSONObject(body)) }
                    else -> throw IllegalStateException("Unexpected QuickConnect response")
                }
            }
        }
    }

    private fun parseQuickConnectResponses(
        qcId: String,
        responses: JSONArray
    ): QuickConnectServerInfo? {
        var httpsEntry: JSONObject? = null
        var httpEntry: JSONObject? = null
        var anySuccess: JSONObject? = null

        for (i in 0 until responses.length()) {
            val obj = responses.optJSONObject(i) ?: continue
            if (obj.optInt("errno", -1) != 0) continue
            if (anySuccess == null) anySuccess = obj
            val serviceId = obj.optString("id").trim()
            if (serviceId.equals("dsm_portal_https", ignoreCase = true) || (i == 0 && httpsEntry == null)) {
                httpsEntry = obj
            } else if (serviceId.equals("dsm_portal", ignoreCase = true) || (i == 1 && httpEntry == null)) {
                httpEntry = obj
            }
        }

        val primary = httpsEntry ?: httpEntry ?: anySuccess ?: return null
        val env = primary.optJSONObject("env")
        val server = primary.optJSONObject("server")
        val httpsService = httpsEntry?.optJSONObject("service")
        val httpService = httpEntry?.optJSONObject("service")
        val primaryService = primary.optJSONObject("service")

        val lanIps = LinkedHashSet<String>()
        val interfaces = server?.optJSONArray("interface")
        if (interfaces != null) {
            for (i in 0 until interfaces.length()) {
                val iface = interfaces.optJSONObject(i) ?: continue
                val ip = cleanQuickConnectField(iface.optString("ip")) ?: continue
                if (isUsableIpv4(ip) && !ip.startsWith("127.") && !ip.startsWith("169.254.")) {
                    lanIps.add(ip)
                }
            }
        }

        val extIp = cleanQuickConnectField(server?.optJSONObject("external")?.optString("ip"))
            ?.takeIf { isUsableIpv4(it) }
        val ddns = cleanQuickConnectField(server?.optString("ddns"))
        val fqdn = cleanQuickConnectField(server?.optString("fqdn"))
        val controlHost = cleanQuickConnectField(env?.optString("control_host"))
        val relayRegion = cleanQuickConnectField(env?.optString("relay_region"))
        val dsState = cleanQuickConnectField(server?.optString("ds_state"))

        val httpsPort = (httpsService?.optInt("port", 0) ?: 0)
            .takeIf { it in 1..65535 }
            ?: (primaryService?.optInt("https_port", 0) ?: 0).takeIf { it in 1..65535 }
            ?: 5001
        val httpsExtPort = (httpsService?.optInt("ext_port", 0) ?: 0)
            .takeIf { it in 1..65535 }
            ?: httpsPort

        val httpPort = (httpService?.optInt("port", 0) ?: 0)
            .takeIf { it in 1..65535 }
            ?: (primaryService?.optInt("port", 0) ?: 0).takeIf { it in 1..65535 && it != httpsPort }
            ?: 5000
        val httpExtPort = (httpService?.optInt("ext_port", 0) ?: 0)
            .takeIf { it in 1..65535 }
            ?: httpPort

        val relayDn = cleanQuickConnectField(httpsService?.optString("relay_dn"))
            ?: cleanQuickConnectField(httpService?.optString("relay_dn"))
            ?: cleanQuickConnectField(primaryService?.optString("relay_dn"))
        val relayIp = cleanQuickConnectField(httpsService?.optString("relay_ip"))
            ?: cleanQuickConnectField(httpService?.optString("relay_ip"))
            ?: cleanQuickConnectField(primaryService?.optString("relay_ip"))
        val httpsRelayPort = (httpsService?.optInt("relay_port", 0) ?: 0).takeIf { it in 1..65535 }
            ?: (primaryService?.optInt("relay_port", 0) ?: 0).takeIf { it in 1..65535 && httpService == null }
            ?: 0
        val httpRelayPort = (httpService?.optInt("relay_port", 0) ?: 0).takeIf { it in 1..65535 }
            ?: 0

        return QuickConnectServerInfo(
            quickConnectId = qcId,
            controlHost = controlHost,
            relayRegion = relayRegion,
            ddns = ddns,
            fqdn = fqdn,
            externalIp = extIp,
            lanIps = lanIps.toList(),
            httpsPort = httpsPort,
            httpsExtPort = httpsExtPort,
            httpPort = httpPort,
            httpExtPort = httpExtPort,
            relayDn = relayDn,
            relayIp = relayIp,
            httpsRelayPort = httpsRelayPort,
            httpRelayPort = httpRelayPort,
            dsState = dsState
        )
    }

    private fun extractRedirectSites(responses: JSONArray): List<String> {
        val sites = LinkedHashSet<String>()
        for (i in 0 until responses.length()) {
            val obj = responses.optJSONObject(i) ?: continue
            val siteArr = obj.optJSONArray("sites") ?: continue
            for (j in 0 until siteArr.length()) {
                val site = cleanQuickConnectField(siteArr.optString(j)) ?: continue
                sites.add(site.lowercase())
            }
        }
        return sites.toList()
    }

    private fun extractQuickConnectError(qcId: String, responses: JSONArray): String? {
        for (i in 0 until responses.length()) {
            val obj = responses.optJSONObject(i) ?: continue
            val errno = obj.optInt("errno", 0)
            if (errno == 0) continue
            val errInfo = cleanQuickConnectField(obj.optString("errinfo"))
            val subInfo = cleanQuickConnectField(obj.optString("subinfo"))
            if (errno == 4 && (errInfo?.contains("not found", ignoreCase = true) == true ||
                    subInfo?.contains("not found", ignoreCase = true) == true ||
                    obj.optJSONArray("sites") == null)
            ) {
                return "QuickConnect ID \"$qcId\" was not found on Synology QuickConnect. Double-check the QuickConnect ID or enter your full DDNS/LAN URL (e.g. http://192.168.1.50:5000)."
            }
            if (!errInfo.isNullOrBlank()) {
                return "Synology QuickConnect error for \"$qcId\": $errInfo"
            }
        }
        return null
    }

    private suspend fun probeCandidatesInParallel(
        candidates: List<String>,
        client: OkHttpClient,
        viaQuickConnect: Boolean
    ): DsmProbeResult {
        if (candidates.isEmpty()) return DsmProbeResult()

        return coroutineScope {
            val winner = CompletableDeferred<ResolvedDsmEndpoint?>()
            val remaining = AtomicInteger(candidates.size)
            val errors = java.util.Collections.synchronizedList(ArrayList<String>())
            val probeScopeJob = SupervisorJob(coroutineContext[kotlinx.coroutines.Job])

            candidates.forEachIndexed { index, candidateBaseUrl ->
                launch(Dispatchers.IO + probeScopeJob) {
                    // Slight 180ms stagger for plain HTTP LAN candidates so HTTPS direct wins when both work
                    if (candidateBaseUrl.startsWith("http://") && index > 0 && candidates.any { it.startsWith("https://") }) {
                        delay(180L)
                    }
                    val (resolved, errMsg) = probeSingleDsmCandidate(candidateBaseUrl, client, viaQuickConnect)
                    if (resolved != null) {
                        if (winner.complete(resolved)) {
                            probeScopeJob.cancelChildren()
                        }
                    } else {
                        if (!errMsg.isNullOrBlank()) {
                            errors.add(errMsg)
                        }
                        if (remaining.decrementAndGet() == 0) {
                            winner.complete(null)
                        }
                    }
                }
            }

            val found = winner.await()
            probeScopeJob.cancel()

            if (found != null) {
                DsmProbeResult(resolved = found)
            } else {
                val summaryError = pickMostActionableError(errors)
                DsmProbeResult(errorMessage = summaryError)
            }
        }
    }

    private fun probeSingleDsmCandidate(
        baseUrl: String,
        client: OkHttpClient,
        viaQuickConnect: Boolean
    ): Pair<ResolvedDsmEndpoint?, String?> {
        val url = buildDsmInfoUrl(baseUrl) ?: return null to null
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .get()
            .build()

        return try {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@use null to "Server returned HTTP ${resp.code} at $baseUrl."
                }
                val body = resp.body?.string().orEmpty()
                if (!body.trimStart().startsWith("{")) {
                    return@use null to null
                }
                val json = JSONObject(body)
                if (!json.optBoolean("success", false)) {
                    return@use null to null
                }
                val data = json.optJSONObject("data") ?: return@use null to null
                val authObj = data.optJSONObject("SYNO.API.Auth")
                val listObj = data.optJSONObject("SYNO.FileStation.List")
                val dlObj = data.optJSONObject("SYNO.FileStation.Download")
                if (authObj == null || listObj == null) {
                    return@use null to null
                }

                val maxAuthVer = authObj.optInt("maxVersion", 3).coerceIn(2, 7)
                val safeAuthPath = sanitizeDsmCgiPath(authObj.optString("path", "auth.cgi"), "auth.cgi")
                val safeListPath = sanitizeDsmCgiPath(listObj.optString("path", "entry.cgi"), "entry.cgi")
                val safeDownloadPath = sanitizeDsmCgiPath(dlObj?.optString("path", "entry.cgi").orEmpty(), "entry.cgi")

                // Use the final post-redirect host/scheme/port so POST login does not lose its body to 302 redirects
                val finalBaseUrl = buildBaseUrlString(resp.request.url)
                ResolvedDsmEndpoint(
                    baseUrl = finalBaseUrl,
                    endpoints = SynologyEndpoints(
                        authPath = safeAuthPath,
                        authVersion = maxAuthVer,
                        listPath = safeListPath,
                        downloadPath = safeDownloadPath
                    ),
                    viaQuickConnect = viaQuickConnect
                ) to null
            }
        } catch (e: SSLException) {
            null to "SSL certificate could not be verified at $baseUrl. Use QuickConnect, a trusted HTTPS certificate (e.g. Let's Encrypt on synology.me), or HTTP on LAN."
        } catch (e: SocketTimeoutException) {
            null to "Connection timed out reaching $baseUrl."
        } catch (e: UnknownHostException) {
            null to "Host not found for $baseUrl."
        } catch (e: Exception) {
            null to (e.message?.takeIf { it.isNotBlank() }?.let { "Could not reach $baseUrl ($it)." })
        }
    }

    private fun pickMostActionableError(errors: List<String>): String? {
        if (errors.isEmpty()) return null
        return errors.firstOrNull { it.contains("SSL", ignoreCase = true) }
            ?: errors.firstOrNull { it.contains("timed out", ignoreCase = true) }
            ?: errors.firstOrNull { it.contains("HTTP ", ignoreCase = true) }
            ?: errors.firstOrNull()
    }

    private fun buildDirectDsmCandidates(rawInput: String, parsed: HttpUrl): List<String> {
        val candidates = LinkedHashSet<String>()
        val explicitPort = hasExplicitPort(rawInput)
        val explicitScheme = rawInput.contains("://")
        val isLan = isPrivateOrLocalHost(parsed.host)

        if (explicitPort) {
            candidates.add(buildBaseUrlString(parsed))
            // If user wrote LAN IP:5000 without scheme or vice versa, already matched
            return candidates.toList()
        }

        // No explicit port specified: probe Synology DSM defaults intelligently
        if (explicitScheme) {
            if (parsed.scheme == "https") {
                candidates.add("https://${parsed.host}:5001")
                candidates.add("https://${parsed.host}")
                if (isLan) {
                    candidates.add("http://${parsed.host}:5000")
                }
            } else {
                candidates.add("http://${parsed.host}:5000")
                candidates.add("http://${parsed.host}")
                candidates.add("https://${parsed.host}:5001")
            }
        } else {
            if (isLan) {
                candidates.add("http://${parsed.host}:5000")
                candidates.add("https://${parsed.host}:5001")
                candidates.add("http://${parsed.host}")
            } else {
                candidates.add("https://${parsed.host}:5001")
                candidates.add("https://${parsed.host}")
            }
        }
        return candidates.toList()
    }

    private fun buildSingleLabelLocalCandidates(hostname: String): List<String> {
        return listOf(
            "http://$hostname:5000",
            "https://$hostname:5001",
            "http://$hostname.local:5000",
            "https://$hostname.local:5001",
            "http://$hostname",
            "https://$hostname"
        )
    }

    private fun buildDsmInfoUrl(baseUrl: String): HttpUrl? {
        val parsed = baseUrl.toHttpUrlOrNull() ?: return null
        return runCatching {
            parsed.newBuilder()
                .encodedPath("/")
                .query(null)
                .fragment(null)
                .addPathSegment("webapi")
                .addPathSegment("query.cgi")
                .addQueryParameter("api", "SYNO.API.Info")
                .addQueryParameter("version", "1")
                .addQueryParameter("method", "query")
                .addQueryParameter("query", "SYNO.API.Auth,SYNO.FileStation.List,SYNO.FileStation.Download")
                .build()
        }.getOrNull()
    }

    private fun sanitizeDsmCgiPath(raw: String, fallback: String): String {
        val cleaned = raw.trim().trimStart('/')
        if (cleaned.isBlank() || cleaned.contains("://") || cleaned.contains("..") ||
            cleaned.contains('?') || cleaned.contains('#') || cleaned.contains('@')
        ) {
            return fallback
        }
        val validChars = cleaned.all { it.isLetterOrDigit() || it == '/' || it == '.' || it == '_' || it == '-' }
        return if (validChars) cleaned else fallback
    }

    private fun cleanQuickConnectField(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank() || trimmed.equals("NULL", ignoreCase = true) || trimmed == "0.0.0.0") {
            return null
        }
        return trimmed
    }

    private fun isTrustedQuickConnectHost(host: String): Boolean {
        val lower = host.trim().lowercase()
        if (lower.isBlank() || lower.any { !(it.isLetterOrDigit() || it == '.' || it == '-') }) {
            return false
        }
        return lower == "quickconnect.to" ||
            lower.endsWith(".quickconnect.to") ||
            lower == "quickconnect.cn" ||
            lower.endsWith(".quickconnect.cn")
    }

    private fun formatUrl(scheme: String, host: String, port: Int): String {
        val isDefault = (scheme == "https" && port == 443) || (scheme == "http" && port == 80)
        return if (isDefault) "$scheme://$host" else "$scheme://$host:$port"
    }

    private fun buildBaseUrlString(url: HttpUrl): String {
        val defaultPort = (url.scheme == "https" && url.port == 443) || (url.scheme == "http" && url.port == 80)
        val portPart = if (defaultPort) "" else ":${url.port}"
        return "${url.scheme}://${url.host}$portPart"
    }

    companion object {
        private val QUICK_CONNECT_ID_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$")
        private val IPV4_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

        /**
         * Detects if a user-entered string represents a Synology QuickConnect ID or URL.
         * Returns Pair(quickConnectId, isChinaRegion), or null if it's a normal direct URL/IP.
         */
        fun extractQuickConnectQuery(raw: String): Pair<String, Boolean>? {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isBlank()) return null

            // Case 1: Bare QuickConnect ID like "threecrew" (no scheme, no dot, no port, no slash)
            if (!trimmed.contains("://") &&
                !trimmed.contains('.') &&
                !trimmed.contains(':') &&
                !trimmed.contains('/') &&
                !trimmed.equals("localhost", ignoreCase = true) &&
                QUICK_CONNECT_ID_REGEX.matches(trimmed)
            ) {
                return trimmed to false
            }

            // Parse as URL to inspect host and path
            val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
            val parsed = withScheme.toHttpUrlOrNull() ?: return null
            val hostLower = parsed.host.lowercase()
            val isCn = hostLower == "quickconnect.cn" || hostLower.endsWith(".quickconnect.cn")

            // Case 2: quickconnect.to/<id> or quickconnect.cn/<id>
            if (hostLower == "quickconnect.to" || hostLower == "www.quickconnect.to" ||
                hostLower == "quickconnect.cn" || hostLower == "www.quickconnect.cn"
            ) {
                val idSegment = parsed.pathSegments.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                if (QUICK_CONNECT_ID_REGEX.matches(idSegment)) {
                    return idSegment to isCn
                }
                return null
            }

            // Case 3: <id>.quickconnect.to, <id>.<region>.quickconnect.to, or <ip>.<id>.direct.quickconnect.to
            if (hostLower.endsWith(".quickconnect.to") || hostLower.endsWith(".quickconnect.cn")) {
                val suffix = if (isCn) ".quickconnect.cn" else ".quickconnect.to"
                val prefix = hostLower.removeSuffix(suffix)
                val labels = prefix.split('.').filter { it.isNotBlank() }
                if (labels.isEmpty()) return null

                val directIdx = labels.indexOf("direct")
                val candidateId = if (directIdx >= 1) {
                    labels[directIdx - 1]
                } else {
                    labels.first()
                }
                if (candidateId !in setOf("global", "www", "direct") && QUICK_CONNECT_ID_REGEX.matches(candidateId)) {
                    return candidateId to isCn
                }
                return null
            }

            // Case 4: Previously-saved single-label URL like "https://threecrew" (no dots, no custom port)
            if (!hostLower.contains('.') &&
                hostLower != "localhost" &&
                !hasExplicitPort(trimmed) &&
                QUICK_CONNECT_ID_REGEX.matches(parsed.host)
            ) {
                return parsed.host to false
            }

            return null
        }

        fun isSingleLabelHostInput(raw: String): Boolean {
            val trimmed = raw.trim().trimEnd('/')
            if (!trimmed.contains("://") && !trimmed.contains('.') && !trimmed.contains(':') && !trimmed.contains('/')) {
                return QUICK_CONNECT_ID_REGEX.matches(trimmed) && !trimmed.equals("localhost", ignoreCase = true)
            }
            val parsed = trimmed.toHttpUrlOrNull() ?: return false
            return !parsed.host.contains('.') &&
                !parsed.host.equals("localhost", ignoreCase = true) &&
                !hasExplicitPort(trimmed)
        }

        fun normalizeDirectUrl(raw: String): HttpUrl? {
            val trimmed = raw.trim()
            if (trimmed.isBlank() || trimmed.any { it.isWhitespace() || it.isISOControl() }) return null
            val withScheme = if (trimmed.contains("://")) {
                trimmed
            } else {
                val hostPart = trimmed.substringBefore('/').substringBefore(':')
                val useHttp = trimmed.contains(":5000") || trimmed.contains(":5005") || isPrivateOrLocalHost(hostPart)
                if (useHttp) "http://$trimmed" else "https://$trimmed"
            }
            val parsed = withScheme.toHttpUrlOrNull() ?: return null
            if (parsed.scheme != "http" && parsed.scheme != "https") return null
            if (parsed.host.isBlank()) return null
            return parsed
        }

        fun hasExplicitPort(raw: String): Boolean {
            val withoutScheme = raw.trim().substringAfter("://", raw.trim())
            val authority = withoutScheme.substringBefore('/')
            // IPv6 literal [::1]:5001
            if (authority.startsWith("[")) {
                return authority.substringAfter("]", "").startsWith(":")
            }
            val colonIdx = authority.lastIndexOf(':')
            if (colonIdx <= 0) return false
            val portStr = authority.substring(colonIdx + 1)
            return portStr.isNotEmpty() && portStr.all { it.isDigit() }
        }

        fun isPrivateOrLocalHost(host: String): Boolean {
            val lower = host.trim().lowercase()
            if (lower == "localhost" || lower.endsWith(".local") || lower.endsWith(".lan") || lower.endsWith(".home")) {
                return true
            }
            val match = IPV4_REGEX.matchEntire(lower) ?: return false
            val a = match.groupValues[1].toIntOrNull() ?: return false
            val b = match.groupValues[2].toIntOrNull() ?: return false
            return a == 10 ||
                (a == 192 && b == 168) ||
                (a == 172 && b in 16..31) ||
                a == 127
        }

        fun isUsableIpv4(ip: String): Boolean {
            val match = IPV4_REGEX.matchEntire(ip.trim()) ?: return false
            return (1..4).all { idx ->
                val octet = match.groupValues[idx].toIntOrNull()
                octet != null && octet in 0..255
            }
        }
    }
}

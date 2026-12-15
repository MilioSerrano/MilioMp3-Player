package com.example.data

import android.net.Uri
import android.util.Xml
import com.example.model.NasProtocol
import com.example.model.NasRepositoryConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.Dispatcher
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLException

data class NasAudioFileEntry(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val folderPathSegments: List<String>,
    val folderCoverUri: Uri?,
    val artistLogoUri: Uri?
)

data class NasPlaybackSource(
    val streamUri: Uri,
    val headers: Map<String, String>
)

data class NasConnectionTestResult(
    val success: Boolean,
    val message: String,
    val detectedProtocol: NasProtocol? = null,
    val discoveredFolders: List<String> = emptyList()
)

data class NasScanOutcome(
    val tracksFound: Int = 0,
    val foldersScanned: Int = 0,
    val errorMessage: String? = null
)

private data class SynologySession(
    val baseUrl: String,
    val username: String,
    val sid: String,
    val synoToken: String?,
    val endpoints: SynologyEndpoints
)

private data class DsmLoginResult(
    val sid: String?,
    val synoToken: String?,
    val errorCode: Int? = null,
    val errorMessage: String? = null
)

private data class DsmFolderResult(
    val items: List<RemoteDirItem>?,
    val errorCode: Int? = null,
    val errorMessage: String? = null
)

private data class RemoteDirItem(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val sizeBytes: Long,
    val mimeType: String
)

/**
 * Real Synology DSM File Station + WebDAV client supporting dynamic DNS URLs (e.g., *.synology.me,
 * DuckDNS, No-IP, or LAN IPs) with encrypted credential lookup, concurrent recursive MP3/cover/logo
 * scanning, byte-range ID3 reads, and authenticated HTTP/HTTPS streaming.
 */
class NasMusicClient(
    private val credentialStore: NasCredentialStore
) {

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .dispatcher(
            Dispatcher().apply {
                maxRequests = 32
                maxRequestsPerHost = 8
            }
        )
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val userAgent = "MilioP3Player/1.0"
    private val endpointResolver = SynologyEndpointResolver(httpClient, userAgent)
    private val dsmSessions = ConcurrentHashMap<String, SynologySession>()
    private val resolvedDsmEndpoints = ConcurrentHashMap<String, ResolvedDsmEndpoint>()
    private val resolvedWebDavUrls = ConcurrentHashMap<String, HttpUrl>()
    private val resolvedProtocols = ConcurrentHashMap<String, NasProtocol>()
    private val registeredConfigs = ConcurrentHashMap<String, NasRepositoryConfig>()

    private val supportedAudioExtensions = setOf("mp3", "flac", "m4a", "aac", "wav", "ogg")
    private val supportedImageExtensions = setOf("jpg", "jpeg", "png", "webp")
    private val preferredCoverNames = setOf("cover", "folder", "front", "album", "albumart", "artwork")
    private val artistLogoFileNames = setOf("logo", "artist_logo", "band_logo", "artist-logo", "band-logo")
    private val maxScanDepth = 10
    private val maxConcurrentFolders = 6

    fun registerRepositories(repos: Collection<NasRepositoryConfig>) {
        val activeIds = repos.map { it.id }.toSet()
        registeredConfigs.keys.toList().forEach { id ->
            if (id !in activeIds) {
                registeredConfigs.remove(id)
                dsmSessions.remove(id)
                resolvedDsmEndpoints.remove(id)
                resolvedWebDavUrls.remove(id)
                resolvedProtocols.remove(id)
            }
        }
        repos.forEach { repo ->
            val previous = registeredConfigs.put(repo.id, repo)
            if (previous != null && (
                    previous.serverUrl != repo.serverUrl ||
                        previous.username != repo.username ||
                        previous.protocol != repo.protocol
                    )
            ) {
                dsmSessions.remove(repo.id)
                resolvedDsmEndpoints.remove(repo.id)
                resolvedWebDavUrls.remove(repo.id)
                resolvedProtocols.remove(repo.id)
            }
        }
    }

    fun invalidateSession(repoId: String) {
        dsmSessions.remove(repoId)
        resolvedDsmEndpoints.remove(repoId)
        resolvedWebDavUrls.remove(repoId)
        resolvedProtocols.remove(repoId)
    }

    suspend fun testConnection(
        rawServerUrl: String,
        rawRemotePath: String,
        username: String,
        password: String,
        protocol: NasProtocol
    ): NasConnectionTestResult = withContext(Dispatchers.IO) {
        normalizeAndValidateServerUrl(rawServerUrl).getOrElse { err ->
            return@withContext NasConnectionTestResult(
                success = false,
                message = err.message ?: "Enter a valid QuickConnect ID, DDNS URL, or LAN IP."
            )
        }
        val cleanPath = normalizeRemotePath(rawRemotePath)
        val cleanUser = username.trim()
        if (cleanUser.isBlank()) {
            return@withContext NasConnectionTestResult(
                success = false,
                message = "Enter your NAS username."
            )
        }

        val isQuickConnect = SynologyEndpointResolver.extractQuickConnectQuery(rawServerUrl) != null

        try {
            when (protocol) {
                NasProtocol.SYNOLOGY_DSM -> testSynologyDsm(rawServerUrl, cleanPath, cleanUser, password)
                NasProtocol.WEBDAV -> {
                    if (isQuickConnect && !SynologyEndpointResolver.isSingleLabelHostInput(rawServerUrl)) {
                        NasConnectionTestResult(
                            success = false,
                            message = "Synology QuickConnect uses DSM File Station. Switch protocol to Auto or Synology DSM."
                        )
                    } else {
                        testWebDavCandidates(rawServerUrl, cleanPath, cleanUser, password)
                    }
                }
                NasProtocol.AUTO -> {
                    val dsmResult = testSynologyDsm(rawServerUrl, cleanPath, cleanUser, password)
                    if (dsmResult.success) {
                        dsmResult
                    } else if (dsmResult.detectedProtocol == NasProtocol.SYNOLOGY_DSM || isQuickConnect) {
                        // Server IS a Synology DSM API or QuickConnect ID — return its specific error directly
                        dsmResult
                    } else {
                        val davResult = testWebDavCandidates(rawServerUrl, cleanPath, cleanUser, password)
                        if (davResult.success) davResult else {
                            NasConnectionTestResult(
                                success = false,
                                message = "Could not connect via Synology DSM or WebDAV. ${dsmResult.message}"
                            )
                        }
                    }
                }
            }
        } catch (e: UnknownHostException) {
            NasConnectionTestResult(
                success = false,
                message = "Host not found. Check your QuickConnect ID, DDNS URL, or internet connection."
            )
        } catch (e: SocketTimeoutException) {
            NasConnectionTestResult(
                success = false,
                message = "Connection timed out. Verify your NAS is online, QuickConnect is enabled, or check port forwarding."
            )
        } catch (e: SSLException) {
            NasConnectionTestResult(
                success = false,
                message = "SSL certificate could not be verified. Use QuickConnect, a trusted HTTPS certificate (e.g., Let's Encrypt on synology.me), or HTTP on LAN."
            )
        } catch (e: Exception) {
            NasConnectionTestResult(
                success = false,
                message = "Connection failed: ${e.message ?: "Unable to reach NAS"}"
            )
        }
    }

    suspend fun scanRepositoryAudio(
        repo: NasRepositoryConfig,
        onFolderLogoFound: (folderName: String, logoUri: Uri) -> Unit,
        onEntryFound: (NasAudioFileEntry) -> Unit,
        onProgress: ((folderName: String, foldersScanned: Int, tracksFound: Int) -> Unit)? = null
    ): NasScanOutcome = withContext(Dispatchers.IO) {
        registeredConfigs[repo.id] = repo
        val password = credentialStore.getPassword(repo.id).orEmpty()
        normalizeAndValidateServerUrl(repo.serverUrl).getOrElse { err ->
            return@withContext NasScanOutcome(errorMessage = err.message ?: "Invalid NAS URL.")
        }
        val (effectiveProtocol, protocolError) = try {
            resolveEffectiveProtocolWithError(repo, password)
        } catch (e: UnknownHostException) {
            return@withContext NasScanOutcome(
                errorMessage = "Could not resolve ${repo.name}. Check your QuickConnect ID, DDNS URL, or internet connection."
            )
        } catch (e: SocketTimeoutException) {
            return@withContext NasScanOutcome(
                errorMessage = "Connection to ${repo.name} timed out. Check your NAS connection or QuickConnect status."
            )
        } catch (e: SSLException) {
            return@withContext NasScanOutcome(
                errorMessage = "SSL certificate error on ${repo.name}. Use QuickConnect, a trusted HTTPS certificate, or HTTP on LAN."
            )
        } catch (e: Exception) {
            return@withContext NasScanOutcome(
                errorMessage = "Unable to connect to ${repo.name}: ${e.message ?: "network error"}"
            )
        }
        if (effectiveProtocol == null) {
            return@withContext NasScanOutcome(
                errorMessage = protocolError ?: "Could not connect to ${repo.name}."
            )
        }

        val startPath = normalizeRemotePath(repo.remotePath)
        val foldersScanned = AtomicInteger(0)
        val tracksFound = AtomicInteger(0)
        val semaphore = Semaphore(maxConcurrentFolders)
        val rootError = AtomicReference<String?>(null)

        when (effectiveProtocol) {
            NasProtocol.SYNOLOGY_DSM -> {
                val (session, loginErr) = getOrLoginDsmSessionWithError(repo, password)
                if (session == null) {
                    return@withContext NasScanOutcome(
                        errorMessage = loginErr ?: "Synology DSM login failed for ${repo.name}."
                    )
                }
                val sessionRef = AtomicReference(session)

                if (startPath == "/") {
                    val shares = listDsmShares(sessionRef.get())
                    if (shares.isEmpty()) {
                        return@withContext NasScanOutcome(
                            errorMessage = "Signed in to ${repo.name}, but no shared folders are visible to this user."
                        )
                    }
                    val preferredShares = shares.filter {
                        val lower = it.name.lowercase()
                        lower == "music" || lower == "mp3" || lower == "audio"
                    }.ifEmpty { shares }
                    coroutineScope {
                        preferredShares.map { share ->
                            async {
                                walkDsmDirectory(
                                    repo = repo,
                                    sessionRef = sessionRef,
                                    password = password,
                                    dirPath = share.path,
                                    folderStack = listOf(share.name),
                                    inheritedArtistLogoUri = null,
                                    semaphore = semaphore,
                                    foldersScanned = foldersScanned,
                                    tracksFound = tracksFound,
                                    rootError = rootError,
                                    onFolderLogoFound = onFolderLogoFound,
                                    onEntryFound = onEntryFound,
                                    onProgress = onProgress,
                                    depth = 0
                                )
                            }
                        }.awaitAll()
                    }
                } else {
                    val effectiveStartPath = resolveDsmStartPath(sessionRef.get(), startPath)
                    val rootName = effectiveStartPath.trim('/').substringAfterLast('/', "")
                    walkDsmDirectory(
                        repo = repo,
                        sessionRef = sessionRef,
                        password = password,
                        dirPath = effectiveStartPath,
                        folderStack = if (rootName.isNotBlank()) listOf(rootName) else emptyList(),
                        inheritedArtistLogoUri = null,
                        semaphore = semaphore,
                        foldersScanned = foldersScanned,
                        tracksFound = tracksFound,
                        rootError = rootError,
                        onFolderLogoFound = onFolderLogoFound,
                        onEntryFound = onEntryFound,
                        onProgress = onProgress,
                        depth = 0
                    )
                }
            }

            NasProtocol.WEBDAV -> {
                val webDavBaseUrl = resolveWebDavBaseUrl(repo, password)
                    ?: return@withContext NasScanOutcome(
                        errorMessage = "Could not connect to WebDAV server for ${repo.name}."
                    )
                val rootName = startPath.trim('/').substringAfterLast('/', "")
                walkWebDavDirectory(
                    repo = repo,
                    baseUrl = webDavBaseUrl,
                    password = password,
                    dirPath = startPath,
                    folderStack = if (rootName.isNotBlank()) listOf(rootName) else emptyList(),
                    inheritedArtistLogoUri = null,
                    semaphore = semaphore,
                    foldersScanned = foldersScanned,
                    tracksFound = tracksFound,
                    rootError = rootError,
                    onFolderLogoFound = onFolderLogoFound,
                    onEntryFound = onEntryFound,
                    onProgress = onProgress,
                    depth = 0
                )
            }

            NasProtocol.AUTO -> Unit
        }

        NasScanOutcome(
            tracksFound = tracksFound.get(),
            foldersScanned = foldersScanned.get(),
            errorMessage = if (tracksFound.get() == 0) rootError.get() else null
        )
    }

    suspend fun scanRepositoryLogosOnly(
        repo: NasRepositoryConfig
    ): Map<String, Uri> = withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, Uri>()
        registeredConfigs[repo.id] = repo
        val password = credentialStore.getPassword(repo.id).orEmpty()
        normalizeAndValidateServerUrl(repo.serverUrl).getOrNull() ?: return@withContext found
        val effectiveProtocol = resolveEffectiveProtocol(repo, password) ?: return@withContext found
        val startPath = normalizeRemotePath(repo.remotePath)

        when (effectiveProtocol) {
            NasProtocol.SYNOLOGY_DSM -> {
                val session = getOrLoginDsmSession(repo, password)
                    ?: return@withContext found
                val roots = if (startPath == "/") {
                    val shares = listDsmShares(session)
                    shares.filter {
                        val lower = it.name.lowercase()
                        lower == "music" || lower == "mp3" || lower == "audio"
                    }.ifEmpty { shares }.map { it.path to it.name }
                } else {
                    listOf(startPath to startPath.trim('/').substringAfterLast('/', ""))
                }
                for ((dirPath, name) in roots) {
                    walkDsmLogosOnly(
                        repo = repo,
                        session = session,
                        password = password,
                        dirPath = dirPath,
                        currentFolderName = name.ifBlank { null },
                        found = found,
                        depth = 0
                    )
                }
            }

            NasProtocol.WEBDAV -> {
                val webDavBaseUrl = resolveWebDavBaseUrl(repo, password) ?: return@withContext found
                val rootName = startPath.trim('/').substringAfterLast('/', "").ifBlank { null }
                walkWebDavLogosOnly(
                    repo = repo,
                    baseUrl = webDavBaseUrl,
                    password = password,
                    dirPath = startPath,
                    currentFolderName = rootName,
                    found = found,
                    depth = 0
                )
            }

            NasProtocol.AUTO -> Unit
        }

        found
    }

    /**
     * Resolves a synthetic nas://<repoId>/<encodedPath> URI into a live authenticated HTTP/HTTPS
     * streaming URL and headers for Android MediaPlayer / MediaMetadataRetriever.
     */
    suspend fun resolvePlaybackSource(nasUri: Uri): NasPlaybackSource? = withContext(Dispatchers.IO) {
        val (repoId, remotePath) = parseNasUri(nasUri) ?: return@withContext null
        val repo = registeredConfigs[repoId] ?: return@withContext null
        val password = credentialStore.getPassword(repoId).orEmpty()
        normalizeAndValidateServerUrl(repo.serverUrl).getOrNull() ?: return@withContext null
        val effectiveProtocol = resolveEffectiveProtocol(repo, password) ?: return@withContext null

        when (effectiveProtocol) {
            NasProtocol.SYNOLOGY_DSM -> {
                val session = getOrLoginDsmSession(repo, password)
                    ?: return@withContext null
                val downloadUrl = buildDsmDownloadUrl(session, remotePath) ?: return@withContext null
                val headers = LinkedHashMap<String, String>().apply {
                    put("Cookie", "id=${session.sid}")
                    put("User-Agent", userAgent)
                    if (!session.synoToken.isNullOrBlank()) {
                        put("X-SYNO-TOKEN", session.synoToken)
                    }
                }
                NasPlaybackSource(
                    streamUri = Uri.parse(downloadUrl.toString()),
                    headers = headers
                )
            }

            NasProtocol.WEBDAV -> {
                val webDavBaseUrl = resolveWebDavBaseUrl(repo, password) ?: return@withContext null
                val fileUrl = buildWebDavUrl(webDavBaseUrl, remotePath) ?: return@withContext null
                NasPlaybackSource(
                    streamUri = Uri.parse(fileUrl.toString()),
                    headers = mapOf(
                        "Authorization" to Credentials.basic(repo.username, password, StandardCharsets.UTF_8),
                        "User-Agent" to userAgent
                    )
                )
            }

            NasProtocol.AUTO -> null
        }
    }

    /**
     * Fetches the leading bytes (or full small image) of a NAS file for ID3 tag parsing,
     * embedded artwork extraction, folder cover loading, or artist logo import.
     */
    fun openByteRangeStream(nasUri: Uri, maxBytes: Long): InputStream? {
        val bytes = fetchBytes(nasUri, maxBytes = maxBytes) ?: return null
        return ByteArrayInputStream(bytes)
    }

    fun fetchBytes(nasUri: Uri, maxBytes: Long = 8L * 1024L * 1024L): ByteArray? {
        val (repoId, remotePath) = parseNasUri(nasUri) ?: return null
        val repo = registeredConfigs[repoId] ?: return null
        val password = credentialStore.getPassword(repoId).orEmpty()
        normalizeAndValidateServerUrl(repo.serverUrl).getOrNull() ?: return null
        val effectiveProtocol = resolveEffectiveProtocolSync(repo, password) ?: return null

        return when (effectiveProtocol) {
            NasProtocol.SYNOLOGY_DSM -> fetchDsmBytes(repo, password, remotePath, maxBytes)
            NasProtocol.WEBDAV -> {
                val webDavBaseUrl = resolveWebDavBaseUrlSync(repo, password) ?: return null
                fetchWebDavBytes(repo, webDavBaseUrl, password, remotePath, maxBytes)
            }
            NasProtocol.AUTO -> null
        }
    }

    // -------------------------------------------------------------------------
    // Synology DSM File Station Implementation
    // -------------------------------------------------------------------------

    private suspend fun testSynologyDsm(
        rawServerUrl: String,
        remotePath: String,
        username: String,
        password: String
    ): NasConnectionTestResult {
        val probe = endpointResolver.resolveDsmEndpoint(rawServerUrl)
        val resolved = probe.resolved
            ?: return NasConnectionTestResult(
                success = false,
                message = probe.errorMessage
                    ?: "Synology DSM File Station API was not reachable at $rawServerUrl."
            )

        val baseUrl = resolved.baseUrl
        val endpoints = resolved.endpoints
        val loginOutcome = loginDsm(baseUrl, endpoints, username, password)
        val sid = loginOutcome.sid
        if (sid.isNullOrBlank()) {
            return NasConnectionTestResult(
                success = false,
                message = loginOutcome.errorMessage ?: "Synology DSM login failed.",
                detectedProtocol = NasProtocol.SYNOLOGY_DSM
            )
        }

        val session = SynologySession(baseUrl, username, sid, loginOutcome.synoToken, endpoints)
        val shares = listDsmShares(session)
        val sharePaths = shares.map { it.path }.sorted()

        if (remotePath != "/") {
            val effectivePath = resolveDsmStartPath(session, remotePath)
            val listing = listDsmFolder(session, effectivePath)
            if (listing.items == null) {
                val hint = if (sharePaths.isNotEmpty()) {
                    " Available folders: ${sharePaths.take(5).joinToString(", ")}"
                } else {
                    ""
                }
                return NasConnectionTestResult(
                    success = false,
                    message = listing.errorMessage?.let { "$it$hint" }
                        ?: "Signed in to Synology DSM, but folder \"$remotePath\" was not found.$hint",
                    detectedProtocol = NasProtocol.SYNOLOGY_DSM,
                    discoveredFolders = sharePaths
                )
            }
        }

        val viaLabel = if (resolved.viaQuickConnect) " via QuickConnect" else ""
        val summary = if (sharePaths.isNotEmpty()) {
            "Connected to Synology DSM$viaLabel (${sharePaths.size} shared ${if (sharePaths.size == 1) "folder" else "folders"} available)."
        } else {
            "Connected to Synology DSM$viaLabel."
        }
        return NasConnectionTestResult(
            success = true,
            message = summary,
            detectedProtocol = NasProtocol.SYNOLOGY_DSM,
            discoveredFolders = sharePaths
        )
    }

    private fun buildDsmApiUrl(
        baseUrl: String,
        cgiPath: String,
        params: Map<String, String>
    ): HttpUrl? {
        val parsed = baseUrl.toHttpUrlOrNull() ?: return null
        val builder = parsed.newBuilder()
            .encodedPath("/")
            .query(null)
            .fragment(null)
            .addPathSegment("webapi")
        cgiPath.split('/').filter { it.isNotBlank() }.forEach { builder.addPathSegment(it) }
        params.forEach { (key, value) -> builder.addQueryParameter(key, value) }
        return runCatching { builder.build() }.getOrNull()
    }

    private fun Request.Builder.withDsmAuth(session: SynologySession): Request.Builder {
        header("Cookie", "id=${session.sid}")
        header("User-Agent", userAgent)
        if (!session.synoToken.isNullOrBlank()) {
            header("X-SYNO-TOKEN", session.synoToken)
        }
        return this
    }

    private fun loginDsm(
        baseUrl: String,
        endpoints: SynologyEndpoints,
        username: String,
        password: String
    ): DsmLoginResult {
        val primary = executeDsmLoginAttempt(baseUrl, endpoints.authPath, endpoints.authVersion, username, password)
        if (!primary.sid.isNullOrBlank()) return primary
        // Fallback to v3 if a newer DSM version or reverse proxy rejects v6/v7 login parameters
        if (endpoints.authVersion > 3 && primary.errorCode in setOf(102, 103, 104, 117)) {
            return executeDsmLoginAttempt(baseUrl, endpoints.authPath, 3, username, password)
        }
        return primary
    }

    private fun executeDsmLoginAttempt(
        baseUrl: String,
        authPath: String,
        authVersion: Int,
        username: String,
        password: String
    ): DsmLoginResult {
        val formBuilder = FormBody.Builder()
            .add("api", "SYNO.API.Auth")
            .add("version", authVersion.toString())
            .add("method", "login")
            .add("account", username)
            .add("passwd", password)
            .add("session", "FileStation")
            .add("format", "cookie")
        if (authVersion >= 3) {
            formBuilder.add("enable_syno_token", "yes")
        }

        val url = buildDsmApiUrl(baseUrl, authPath, emptyMap())
            ?: return DsmLoginResult(null, null, errorMessage = "Invalid Synology login URL.")

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .post(formBuilder.build())
            .build()

        return httpClient.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful || !body.trimStart().startsWith("{")) {
                return@use DsmLoginResult(
                    sid = null,
                    synoToken = null,
                    errorMessage = "Synology login endpoint returned HTTP ${resp.code}."
                )
            }
            val json = JSONObject(body)
            if (json.optBoolean("success", false)) {
                val data = json.optJSONObject("data")
                val sidFromBody = data?.optString("sid").orEmpty().trim()
                val sidFromCookie = extractCookieValue(resp.headers("Set-Cookie"), "id").orEmpty().trim()
                val sid = sidFromBody.ifBlank { sidFromCookie }
                val synoToken = data?.optString("synotoken")?.trim()?.takeIf { it.isNotBlank() }
                if (sid.isNotBlank()) {
                    DsmLoginResult(sid = sid, synoToken = synoToken)
                } else {
                    DsmLoginResult(
                        sid = null,
                        synoToken = null,
                        errorMessage = "Synology login succeeded without a session cookie."
                    )
                }
            } else {
                val code = json.optJSONObject("error")?.optInt("code", -1) ?: -1
                DsmLoginResult(
                    sid = null,
                    synoToken = null,
                    errorCode = code,
                    errorMessage = mapSynologyError(code)
                )
            }
        }
    }

    private fun extractCookieValue(setCookieHeaders: List<String>, cookieName: String): String? {
        val prefix = "$cookieName="
        for (header in setCookieHeaders) {
            val firstPart = header.substringBefore(';').trim()
            if (firstPart.startsWith(prefix, ignoreCase = true)) {
                return firstPart.substring(prefix.length).trim()
            }
        }
        return null
    }

    private suspend fun resolveDsmEndpointForRepo(
        repo: NasRepositoryConfig,
        forceRefresh: Boolean = false
    ): DsmProbeResult {
        if (!forceRefresh) {
            resolvedDsmEndpoints[repo.id]?.let { cached ->
                return DsmProbeResult(resolved = cached)
            }
        }
        val probe = endpointResolver.resolveDsmEndpoint(repo.serverUrl)
        probe.resolved?.let { resolvedDsmEndpoints[repo.id] = it }
        return probe
    }

    private suspend fun getOrLoginDsmSession(
        repo: NasRepositoryConfig,
        password: String,
        forceRefresh: Boolean = false
    ): SynologySession? {
        return getOrLoginDsmSessionWithError(repo, password, forceRefresh).first
    }

    private fun getOrLoginDsmSessionSync(
        repo: NasRepositoryConfig,
        password: String,
        forceRefresh: Boolean = false
    ): SynologySession? {
        if (!forceRefresh) {
            val existing = dsmSessions[repo.id]
            if (existing != null && existing.username == repo.username) {
                return existing
            }
        }
        return runBlocking(Dispatchers.IO) {
            getOrLoginDsmSessionWithError(repo, password, forceRefresh).first
        }
    }

    private suspend fun getOrLoginDsmSessionWithError(
        repo: NasRepositoryConfig,
        password: String,
        forceRefresh: Boolean = false
    ): Pair<SynologySession?, String?> {
        if (!forceRefresh) {
            val existing = dsmSessions[repo.id]
            if (existing != null && existing.username == repo.username) {
                return existing to null
            }
        }
        val probe = resolveDsmEndpointForRepo(repo, forceRefresh = forceRefresh)
        val resolved = probe.resolved
            ?: return null to (probe.errorMessage ?: "Synology DSM File Station API was not reachable at ${repo.serverUrl}.")
        val loginResult = runCatching {
            loginDsm(resolved.baseUrl, resolved.endpoints, repo.username, password)
        }.getOrElse { err ->
            return null to "Could not sign in to ${repo.name}: ${err.message ?: "network error"}"
        }
        if (loginResult.sid.isNullOrBlank()) {
            return null to (loginResult.errorMessage ?: "Synology DSM login failed.")
        }
        val session = SynologySession(
            baseUrl = resolved.baseUrl,
            username = repo.username,
            sid = loginResult.sid,
            synoToken = loginResult.synoToken,
            endpoints = resolved.endpoints
        )
        dsmSessions[repo.id] = session
        return session to null
    }

    private fun resolveDsmStartPath(session: SynologySession, startPath: String): String {
        val strippedVolume = stripLeadingVolumeSegment(startPath)
        if (strippedVolume == startPath) return startPath
        val directCheck = listDsmFolder(session, startPath)
        if (directCheck.items != null) return startPath
        if (directCheck.errorCode == 408) {
            val fallbackCheck = listDsmFolder(session, strippedVolume)
            if (fallbackCheck.items != null) return strippedVolume
        }
        return startPath
    }

    private fun stripLeadingVolumeSegment(path: String): String {
        val normalized = normalizeRemotePath(path)
        val match = Regex("^/volume\\d+(/.*)$", RegexOption.IGNORE_CASE).matchEntire(normalized)
        return match?.groupValues?.getOrNull(1) ?: normalized
    }

    private fun listDsmShares(session: SynologySession): List<RemoteDirItem> {
        val url = buildDsmApiUrl(
            baseUrl = session.baseUrl,
            cgiPath = session.endpoints.listPath,
            params = mapOf(
                "api" to "SYNO.FileStation.List",
                "version" to "2",
                "method" to "list_share"
            )
        ) ?: return emptyList()
        val request = Request.Builder()
            .url(url)
            .withDsmAuth(session)
            .get()
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val json = JSONObject(resp.body?.string().orEmpty())
                if (!json.optBoolean("success", false)) return@use emptyList()
                val shares = json.optJSONObject("data")?.optJSONArray("shares") ?: return@use emptyList()
                val list = ArrayList<RemoteDirItem>(shares.length())
                for (i in 0 until shares.length()) {
                    val obj = shares.optJSONObject(i) ?: continue
                    val name = obj.optString("name").trim()
                    val path = obj.optString("path").trim()
                    if (name.isBlank() || path.isBlank()) continue
                    list.add(
                        RemoteDirItem(
                            name = name,
                            path = normalizeRemotePath(path),
                            isDir = true,
                            sizeBytes = 0L,
                            mimeType = ""
                        )
                    )
                }
                list
            }
        }.getOrDefault(emptyList())
    }

    private fun listDsmFolder(
        session: SynologySession,
        folderPath: String
    ): DsmFolderResult {
        val allItems = ArrayList<RemoteDirItem>()
        var offset = 0
        val pageSize = 1000

        while (true) {
            val url = buildDsmApiUrl(
                baseUrl = session.baseUrl,
                cgiPath = session.endpoints.listPath,
                params = mapOf(
                    "api" to "SYNO.FileStation.List",
                    "version" to "2",
                    "method" to "list",
                    "folder_path" to folderPath,
                    "additional" to "[\"size\"]",
                    "limit" to pageSize.toString(),
                    "offset" to offset.toString()
                )
            ) ?: return DsmFolderResult(null, errorMessage = "Invalid NAS folder URL.")

            val request = Request.Builder()
                .url(url)
                .withDsmAuth(session)
                .get()
                .build()

            val pageOutcome = runCatching {
                httpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@use Triple(null as Pair<Int, List<RemoteDirItem>>?, resp.code, "NAS returned HTTP ${resp.code}.")
                    }
                    val body = resp.body?.string().orEmpty()
                    if (!body.trimStart().startsWith("{")) {
                        return@use Triple(null, null, "Unexpected response from Synology File Station.")
                    }
                    val json = JSONObject(body)
                    if (!json.optBoolean("success", false)) {
                        val errCode = json.optJSONObject("error")?.optInt("code", -1) ?: -1
                        return@use Triple(null, errCode, mapFileStationError(errCode, folderPath))
                    }
                    val data = json.optJSONObject("data")
                        ?: return@use Triple(null, null, "Missing folder data from NAS.")
                    val total = data.optInt("total", 0)
                    val files = data.optJSONArray("files")
                        ?: return@use Triple(total to emptyList<RemoteDirItem>(), null, null)
                    val items = ArrayList<RemoteDirItem>(files.length())
                    for (i in 0 until files.length()) {
                        val obj = files.optJSONObject(i) ?: continue
                        val name = obj.optString("name").trim()
                        val path = obj.optString("path").trim()
                        if (name.isBlank() || path.isBlank()) continue
                        val isDir = obj.optBoolean("isdir", false)
                        val size = obj.optJSONObject("additional")?.optLong("size", 0L) ?: 0L
                        items.add(
                            RemoteDirItem(
                                name = name,
                                path = normalizeRemotePath(path),
                                isDir = isDir,
                                sizeBytes = size,
                                mimeType = guessMimeType(name)
                            )
                        )
                    }
                    Triple(total to items, null, null)
                }
            }.getOrElse { err ->
                return DsmFolderResult(null, errorMessage = "Failed reading \"$folderPath\": ${err.message ?: "network error"}")
            }

            val pageData = pageOutcome.first
                ?: return DsmFolderResult(null, errorCode = pageOutcome.second, errorMessage = pageOutcome.third)

            allItems.addAll(pageData.second)
            offset += pageData.second.size
            if (pageData.second.isEmpty() || offset >= pageData.first) {
                break
            }
        }
        return DsmFolderResult(items = allItems)
    }

    private suspend fun walkDsmDirectory(
        repo: NasRepositoryConfig,
        sessionRef: AtomicReference<SynologySession>,
        password: String,
        dirPath: String,
        folderStack: List<String>,
        inheritedArtistLogoUri: Uri?,
        semaphore: Semaphore,
        foldersScanned: AtomicInteger,
        tracksFound: AtomicInteger,
        rootError: AtomicReference<String?>,
        onFolderLogoFound: (folderName: String, logoUri: Uri) -> Unit,
        onEntryFound: (NasAudioFileEntry) -> Unit,
        onProgress: ((folderName: String, foldersScanned: Int, tracksFound: Int) -> Unit)?,
        depth: Int
    ) {
        if (depth > maxScanDepth) return

        // Hold semaphore ONLY for the HTTP listing call, never while awaiting recursive children
        val listing = semaphore.withPermit {
            val activeSession = sessionRef.get()
            val firstTry = listDsmFolder(activeSession, dirPath)
            if (firstTry.items != null) {
                firstTry
            } else if (
                firstTry.errorCode in setOf(105, 106, 107, 119, 401, 403) ||
                (depth == 0 && firstTry.errorCode == null)
            ) {
                val refreshed = getOrLoginDsmSession(repo, password, forceRefresh = true)
                if (refreshed != null) {
                    sessionRef.set(refreshed)
                    listDsmFolder(refreshed, dirPath)
                } else {
                    firstTry
                }
            } else {
                firstTry
            }
        }

        val items = listing.items
        if (items == null) {
            if (depth == 0) {
                rootError.compareAndSet(null, listing.errorMessage ?: "Could not open folder \"$dirPath\" on NAS.")
            }
            return
        }

        val subDirs = ArrayList<RemoteDirItem>()
        val audioFiles = ArrayList<RemoteDirItem>()
        var preferredCoverUri: Uri? = null
        var fallbackCoverUri: Uri? = null
        var dirArtistLogoUri: Uri? = null

        for (item in items) {
            if (item.name.startsWith(".") || item.name.equals("@eaDir", ignoreCase = true)) continue
            if (item.isDir) {
                subDirs.add(item)
            } else if (isSupportedAudioFile(item.name)) {
                audioFiles.add(item)
            } else if (isImageFile(item.name)) {
                val baseName = item.name.substringBeforeLast(".").trim().lowercase()
                val nasUri = buildNasUri(repo.id, item.path)
                if (baseName in artistLogoFileNames) {
                    if (dirArtistLogoUri == null) dirArtistLogoUri = nasUri
                } else if (baseName in preferredCoverNames) {
                    if (preferredCoverUri == null) preferredCoverUri = nasUri
                } else if (fallbackCoverUri == null) {
                    fallbackCoverUri = nasUri
                }
            }
        }

        if (dirArtistLogoUri != null) {
            folderStack.lastOrNull()?.takeIf { it.isNotBlank() }?.let { folderName ->
                onFolderLogoFound(folderName, dirArtistLogoUri)
            }
        }
        val effectiveLogoUri = dirArtistLogoUri ?: inheritedArtistLogoUri
        val folderCoverUri = preferredCoverUri ?: fallbackCoverUri

        for (audio in audioFiles) {
            tracksFound.incrementAndGet()
            onEntryFound(
                NasAudioFileEntry(
                    uri = buildNasUri(repo.id, audio.path),
                    displayName = audio.name,
                    mimeType = audio.mimeType,
                    sizeBytes = audio.sizeBytes,
                    folderPathSegments = folderStack,
                    folderCoverUri = folderCoverUri,
                    artistLogoUri = effectiveLogoUri
                )
            )
        }

        val scannedNow = foldersScanned.incrementAndGet()
        val displayFolder = folderStack.lastOrNull()?.takeIf { it.isNotBlank() } ?: dirPath
        onProgress?.invoke(displayFolder, scannedNow, tracksFound.get())

        if (subDirs.isNotEmpty() && depth < maxScanDepth) {
            coroutineScope {
                subDirs.map { sub ->
                    async {
                        walkDsmDirectory(
                            repo = repo,
                            sessionRef = sessionRef,
                            password = password,
                            dirPath = sub.path,
                            folderStack = folderStack + sub.name,
                            inheritedArtistLogoUri = effectiveLogoUri,
                            semaphore = semaphore,
                            foldersScanned = foldersScanned,
                            tracksFound = tracksFound,
                            rootError = rootError,
                            onFolderLogoFound = onFolderLogoFound,
                            onEntryFound = onEntryFound,
                            onProgress = onProgress,
                            depth = depth + 1
                        )
                    }
                }.awaitAll()
            }
        }
    }

    private suspend fun walkDsmLogosOnly(
        repo: NasRepositoryConfig,
        session: SynologySession,
        password: String,
        dirPath: String,
        currentFolderName: String?,
        found: MutableMap<String, Uri>,
        depth: Int
    ) {
        if (depth > maxScanDepth) return
        var activeSession = session
        val items = listDsmFolder(activeSession, dirPath).items ?: run {
            val refreshed = getOrLoginDsmSession(repo, password, forceRefresh = true)
                ?: return
            activeSession = refreshed
            listDsmFolder(activeSession, dirPath).items ?: return
        }

        val subDirs = ArrayList<RemoteDirItem>()
        var dirLogoUri: Uri? = null
        for (item in items) {
            if (item.name.startsWith(".") || item.name.equals("@eaDir", ignoreCase = true)) continue
            if (item.isDir) {
                subDirs.add(item)
            } else if (dirLogoUri == null && isImageFile(item.name)) {
                val baseName = item.name.substringBeforeLast(".").trim().lowercase()
                if (baseName in artistLogoFileNames) {
                    dirLogoUri = buildNasUri(repo.id, item.path)
                }
            }
        }

        if (dirLogoUri != null && !currentFolderName.isNullOrBlank()) {
            val key = normalizeArtistLogoKey(currentFolderName)
            if (key.isNotBlank()) {
                found.putIfAbsent(key, dirLogoUri)
            }
        }

        for (sub in subDirs) {
            walkDsmLogosOnly(
                repo = repo,
                session = activeSession,
                password = password,
                dirPath = sub.path,
                currentFolderName = sub.name.ifBlank { currentFolderName },
                found = found,
                depth = depth + 1
            )
        }
    }

    private fun buildDsmDownloadUrl(session: SynologySession, remotePath: String): HttpUrl? {
        return buildDsmApiUrl(
            baseUrl = session.baseUrl,
            cgiPath = session.endpoints.downloadPath,
            params = mapOf(
                "api" to "SYNO.FileStation.Download",
                "version" to "2",
                "method" to "download",
                "path" to remotePath,
                "mode" to "open"
            )
        )
    }

    private fun fetchDsmBytes(
        repo: NasRepositoryConfig,
        password: String,
        remotePath: String,
        maxBytes: Long
    ): ByteArray? {
        for (attempt in 0..1) {
            val session = getOrLoginDsmSessionSync(repo, password, forceRefresh = attempt > 0)
                ?: return null
            val url = buildDsmDownloadUrl(session, remotePath) ?: return null
            val reqBuilder = Request.Builder()
                .url(url)
                .withDsmAuth(session)
                .get()
            if (maxBytes > 0L) {
                reqBuilder.header("Range", "bytes=0-${maxBytes - 1}")
            }
            val result = runCatching {
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    val contentType = resp.header("Content-Type").orEmpty()
                    if (resp.isSuccessful && !contentType.contains("application/json", ignoreCase = true)) {
                        readBoundedBytes(resp.body?.byteStream(), maxBytes)
                    } else {
                        null
                    }
                }
            }.getOrNull()
            if (result != null) return result
        }
        return null
    }

    // -------------------------------------------------------------------------
    // WebDAV Implementation
    // -------------------------------------------------------------------------

    private fun testWebDavCandidates(
        rawServerUrl: String,
        remotePath: String,
        username: String,
        password: String
    ): NasConnectionTestResult {
        val candidates = endpointResolver.buildWebDavCandidateUrls(rawServerUrl)
        if (candidates.isEmpty()) {
            return NasConnectionTestResult(
                success = false,
                message = "Enter a valid WebDAV server URL (e.g. https://myname.synology.me:5006)."
            )
        }
        var bestFailure: NasConnectionTestResult? = null
        for (candidate in candidates) {
            val result = runCatching {
                testWebDav(candidate, remotePath, username, password)
            }.getOrElse { err ->
                NasConnectionTestResult(
                    success = false,
                    message = err.message ?: "Unable to reach WebDAV server."
                )
            }
            if (result.success) return result
            if (result.detectedProtocol == NasProtocol.WEBDAV) {
                return result
            }
            if (bestFailure == null) bestFailure = result
        }
        return bestFailure ?: NasConnectionTestResult(
            success = false,
            message = "Could not connect to WebDAV server."
        )
    }

    private fun resolveWebDavBaseUrlSync(
        repo: NasRepositoryConfig,
        password: String
    ): HttpUrl? {
        resolvedWebDavUrls[repo.id]?.let { return it }
        val candidates = endpointResolver.buildWebDavCandidateUrls(repo.serverUrl)
        if (candidates.isEmpty()) return null
        if (candidates.size == 1) {
            resolvedWebDavUrls[repo.id] = candidates.first()
            return candidates.first()
        }
        val cleanPath = normalizeRemotePath(repo.remotePath)
        for (candidate in candidates) {
            val probe = runCatching {
                testWebDav(candidate, cleanPath, repo.username, password)
            }.getOrNull()
            if (probe != null && (probe.success || probe.detectedProtocol == NasProtocol.WEBDAV)) {
                resolvedWebDavUrls[repo.id] = candidate
                return candidate
            }
        }
        return candidates.first()
    }

    private suspend fun resolveWebDavBaseUrl(
        repo: NasRepositoryConfig,
        password: String
    ): HttpUrl? = withContext(Dispatchers.IO) {
        resolveWebDavBaseUrlSync(repo, password)
    }

    private fun testWebDav(
        baseUrl: HttpUrl,
        remotePath: String,
        username: String,
        password: String
    ): NasConnectionTestResult {
        val targetUrl = buildWebDavUrl(baseUrl, remotePath)
            ?: return NasConnectionTestResult(
                success = false,
                message = "Invalid remote folder path."
            )
        val authHeader = Credentials.basic(username, password, StandardCharsets.UTF_8)
        val req = Request.Builder()
            .url(targetUrl)
            .header("Authorization", authHeader)
            .header("Depth", "1")
            .header("User-Agent", userAgent)
            .method("PROPFIND", WEBDAV_PROPFIND_BODY.toRequestBody("application/xml; charset=utf-8".toMediaType()))
            .build()

        return httpClient.newCall(req).execute().use { resp ->
            when {
                resp.code == 207 || resp.isSuccessful -> {
                    val xml = resp.body?.string().orEmpty()
                    val entries = parseWebDavPropfind(xml, targetUrl.encodedPath)
                    val subFolders = entries.filter { it.isDir }.map { it.path }.sorted()
                    NasConnectionTestResult(
                        success = true,
                        message = "Connected via WebDAV (${entries.size} items visible in folder).",
                        detectedProtocol = NasProtocol.WEBDAV,
                        discoveredFolders = subFolders
                    )
                }
                resp.code == 401 || resp.code == 403 -> NasConnectionTestResult(
                    success = false,
                    message = "Authentication failed (HTTP ${resp.code}). Check username and password.",
                    detectedProtocol = NasProtocol.WEBDAV
                )
                resp.code == 404 -> NasConnectionTestResult(
                    success = false,
                    message = "Folder \"$remotePath\" was not found on WebDAV server (HTTP 404).",
                    detectedProtocol = NasProtocol.WEBDAV
                )
                else -> NasConnectionTestResult(
                    success = false,
                    message = "Server responded with HTTP ${resp.code}."
                )
            }
        }
    }

    private fun listWebDavFolderWithError(
        baseUrl: HttpUrl,
        dirPath: String,
        username: String,
        password: String
    ): DsmFolderResult {
        val targetUrl = buildWebDavUrl(baseUrl, dirPath)
            ?: return DsmFolderResult(null, errorMessage = "Invalid WebDAV folder path \"$dirPath\".")
        val authHeader = Credentials.basic(username, password, StandardCharsets.UTF_8)
        val req = Request.Builder()
            .url(targetUrl)
            .header("Authorization", authHeader)
            .header("Depth", "1")
            .header("User-Agent", userAgent)
            .method("PROPFIND", WEBDAV_PROPFIND_BODY.toRequestBody("application/xml; charset=utf-8".toMediaType()))
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                when {
                    resp.code == 207 || resp.isSuccessful -> {
                        val xml = resp.body?.string().orEmpty()
                        DsmFolderResult(items = parseWebDavPropfind(xml, targetUrl.encodedPath))
                    }
                    resp.code == 401 || resp.code == 403 -> DsmFolderResult(
                        items = null,
                        errorCode = resp.code,
                        errorMessage = "WebDAV authentication failed (HTTP ${resp.code}). Check username and password."
                    )
                    resp.code == 404 -> DsmFolderResult(
                        items = null,
                        errorCode = resp.code,
                        errorMessage = "Folder \"$dirPath\" was not found on WebDAV server (HTTP 404)."
                    )
                    else -> DsmFolderResult(
                        items = null,
                        errorCode = resp.code,
                        errorMessage = "WebDAV server returned HTTP ${resp.code} for \"$dirPath\"."
                    )
                }
            }
        }.getOrElse { err ->
            DsmFolderResult(null, errorMessage = "WebDAV error on \"$dirPath\": ${err.message ?: "network error"}")
        }
    }

    private fun listWebDavFolder(
        baseUrl: HttpUrl,
        dirPath: String,
        username: String,
        password: String
    ): List<RemoteDirItem>? {
        return listWebDavFolderWithError(baseUrl, dirPath, username, password).items
    }

    private suspend fun walkWebDavDirectory(
        repo: NasRepositoryConfig,
        baseUrl: HttpUrl,
        password: String,
        dirPath: String,
        folderStack: List<String>,
        inheritedArtistLogoUri: Uri?,
        semaphore: Semaphore,
        foldersScanned: AtomicInteger,
        tracksFound: AtomicInteger,
        rootError: AtomicReference<String?>,
        onFolderLogoFound: (folderName: String, logoUri: Uri) -> Unit,
        onEntryFound: (NasAudioFileEntry) -> Unit,
        onProgress: ((folderName: String, foldersScanned: Int, tracksFound: Int) -> Unit)?,
        depth: Int
    ) {
        if (depth > maxScanDepth) return
        val listing = semaphore.withPermit {
            listWebDavFolderWithError(baseUrl, dirPath, repo.username, password)
        }
        val items = listing.items
        if (items == null) {
            if (depth == 0) {
                rootError.compareAndSet(null, listing.errorMessage ?: "Could not open WebDAV folder \"$dirPath\".")
            }
            return
        }

        val subDirs = ArrayList<RemoteDirItem>()
        val audioFiles = ArrayList<RemoteDirItem>()
        var preferredCoverUri: Uri? = null
        var fallbackCoverUri: Uri? = null
        var dirArtistLogoUri: Uri? = null

        for (item in items) {
            if (item.name.startsWith(".") || item.name.equals("@eaDir", ignoreCase = true)) continue
            if (item.isDir) {
                subDirs.add(item)
            } else if (isSupportedAudioFile(item.name)) {
                audioFiles.add(item)
            } else if (isImageFile(item.name)) {
                val baseName = item.name.substringBeforeLast(".").trim().lowercase()
                val nasUri = buildNasUri(repo.id, item.path)
                if (baseName in artistLogoFileNames) {
                    if (dirArtistLogoUri == null) dirArtistLogoUri = nasUri
                } else if (baseName in preferredCoverNames) {
                    if (preferredCoverUri == null) preferredCoverUri = nasUri
                } else if (fallbackCoverUri == null) {
                    fallbackCoverUri = nasUri
                }
            }
        }

        if (dirArtistLogoUri != null) {
            folderStack.lastOrNull()?.takeIf { it.isNotBlank() }?.let { folderName ->
                onFolderLogoFound(folderName, dirArtistLogoUri)
            }
        }
        val effectiveLogoUri = dirArtistLogoUri ?: inheritedArtistLogoUri
        val folderCoverUri = preferredCoverUri ?: fallbackCoverUri

        for (audio in audioFiles) {
            tracksFound.incrementAndGet()
            onEntryFound(
                NasAudioFileEntry(
                    uri = buildNasUri(repo.id, audio.path),
                    displayName = audio.name,
                    mimeType = audio.mimeType,
                    sizeBytes = audio.sizeBytes,
                    folderPathSegments = folderStack,
                    folderCoverUri = folderCoverUri,
                    artistLogoUri = effectiveLogoUri
                )
            )
        }

        val scannedNow = foldersScanned.incrementAndGet()
        val displayFolder = folderStack.lastOrNull()?.takeIf { it.isNotBlank() } ?: dirPath
        onProgress?.invoke(displayFolder, scannedNow, tracksFound.get())

        if (subDirs.isNotEmpty() && depth < maxScanDepth) {
            coroutineScope {
                subDirs.map { sub ->
                    async {
                        walkWebDavDirectory(
                            repo = repo,
                            baseUrl = baseUrl,
                            password = password,
                            dirPath = sub.path,
                            folderStack = folderStack + sub.name,
                            inheritedArtistLogoUri = effectiveLogoUri,
                            semaphore = semaphore,
                            foldersScanned = foldersScanned,
                            tracksFound = tracksFound,
                            rootError = rootError,
                            onFolderLogoFound = onFolderLogoFound,
                            onEntryFound = onEntryFound,
                            onProgress = onProgress,
                            depth = depth + 1
                        )
                    }
                }.awaitAll()
            }
        }
    }

    private fun walkWebDavLogosOnly(
        repo: NasRepositoryConfig,
        baseUrl: HttpUrl,
        password: String,
        dirPath: String,
        currentFolderName: String?,
        found: MutableMap<String, Uri>,
        depth: Int
    ) {
        if (depth > 8) return
        val items = listWebDavFolder(baseUrl, dirPath, repo.username, password) ?: return

        val subDirs = ArrayList<RemoteDirItem>()
        var dirLogoUri: Uri? = null
        for (item in items) {
            if (item.name.startsWith(".") || item.name.equals("@eaDir", ignoreCase = true)) continue
            if (item.isDir) {
                subDirs.add(item)
            } else if (dirLogoUri == null && isImageFile(item.name)) {
                val baseName = item.name.substringBeforeLast(".").trim().lowercase()
                if (baseName in artistLogoFileNames) {
                    dirLogoUri = buildNasUri(repo.id, item.path)
                }
            }
        }

        if (dirLogoUri != null && !currentFolderName.isNullOrBlank()) {
            val key = normalizeArtistLogoKey(currentFolderName)
            if (key.isNotBlank()) {
                found.putIfAbsent(key, dirLogoUri)
            }
        }

        for (sub in subDirs) {
            walkWebDavLogosOnly(
                repo = repo,
                baseUrl = baseUrl,
                password = password,
                dirPath = sub.path,
                currentFolderName = sub.name.ifBlank { currentFolderName },
                found = found,
                depth = depth + 1
            )
        }
    }

    private fun fetchWebDavBytes(
        repo: NasRepositoryConfig,
        baseUrl: HttpUrl,
        password: String,
        remotePath: String,
        maxBytes: Long
    ): ByteArray? {
        val targetUrl = buildWebDavUrl(baseUrl, remotePath) ?: return null
        val authHeader = Credentials.basic(repo.username, password, StandardCharsets.UTF_8)
        val reqBuilder = Request.Builder()
            .url(targetUrl)
            .header("Authorization", authHeader)
            .header("User-Agent", userAgent)
            .get()
        if (maxBytes > 0L) {
            reqBuilder.header("Range", "bytes=0-${maxBytes - 1}")
        }
        return runCatching {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                readBoundedBytes(resp.body?.byteStream(), maxBytes)
            }
        }.getOrNull()
    }

    private fun parseWebDavPropfind(xmlContent: String, requestEncodedPath: String): List<RemoteDirItem> {
        val results = ArrayList<RemoteDirItem>()
        val normalizedRequestPath = normalizeDecodedPath(requestEncodedPath)

        runCatching {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            parser.setInput(xmlContent.reader())

            var inResponse = false
            var currentTag = ""
            var href: String? = null
            var displayName: String? = null
            var contentLength = 0L
            var contentType = ""
            var isCollection = false

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val localName = parser.name?.lowercase().orEmpty()
                        currentTag = localName
                        if (localName == "response") {
                            inResponse = true
                            href = null
                            displayName = null
                            contentLength = 0L
                            contentType = ""
                            isCollection = false
                        } else if (inResponse && localName == "collection") {
                            isCollection = true
                        }
                    }

                    XmlPullParser.TEXT -> {
                        if (inResponse) {
                            val text = parser.text?.trim().orEmpty()
                            if (text.isNotEmpty()) {
                                when (currentTag) {
                                    "href" -> href = (href.orEmpty() + text)
                                    "displayname" -> displayName = text
                                    "getcontentlength" -> contentLength = text.toLongOrNull() ?: contentLength
                                    "getcontenttype" -> contentType = text
                                }
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        val localName = parser.name?.lowercase().orEmpty()
                        if (localName == "response" && inResponse) {
                            val rawHref = href.orEmpty().trim()
                            val extractedPath = extractPathFromHref(rawHref)
                            val decodedPath = normalizeDecodedPath(extractedPath)
                            if (decodedPath.isNotBlank() && decodedPath != normalizedRequestPath) {
                                val fallbackName = decodedPath.trimEnd('/').substringAfterLast('/', "")
                                val resolvedName = displayName?.takeIf { it.isNotBlank() } ?: fallbackName
                                if (resolvedName.isNotBlank()) {
                                    results.add(
                                        RemoteDirItem(
                                            name = resolvedName,
                                            path = decodedPath,
                                            isDir = isCollection || rawHref.endsWith("/"),
                                            sizeBytes = contentLength,
                                            mimeType = contentType.ifBlank { guessMimeType(resolvedName) }
                                        )
                                    )
                                }
                            }
                            inResponse = false
                        }
                        currentTag = ""
                    }
                }
                eventType = parser.next()
            }
        }
        return results
    }

    // -------------------------------------------------------------------------
    // Protocol Detection & Helpers
    // -------------------------------------------------------------------------

    private suspend fun resolveEffectiveProtocol(
        repo: NasRepositoryConfig,
        password: String
    ): NasProtocol? = withContext(Dispatchers.IO) {
        resolveEffectiveProtocolWithError(repo, password).first
    }

    private fun resolveEffectiveProtocolSync(
        repo: NasRepositoryConfig,
        password: String
    ): NasProtocol? {
        if (repo.protocol != NasProtocol.AUTO) return repo.protocol
        resolvedProtocols[repo.id]?.let { return it }
        return runBlocking(Dispatchers.IO) {
            resolveEffectiveProtocolWithError(repo, password).first
        }
    }

    private suspend fun resolveEffectiveProtocolWithError(
        repo: NasRepositoryConfig,
        password: String
    ): Pair<NasProtocol?, String?> {
        if (repo.protocol != NasProtocol.AUTO) return repo.protocol to null
        resolvedProtocols[repo.id]?.let { return it to null }

        val probe = resolveDsmEndpointForRepo(repo, forceRefresh = false)
        val resolved = probe.resolved
        if (resolved != null) {
            val loginResult = loginDsm(resolved.baseUrl, resolved.endpoints, repo.username, password)
            if (!loginResult.sid.isNullOrBlank()) {
                dsmSessions[repo.id] = SynologySession(
                    baseUrl = resolved.baseUrl,
                    username = repo.username,
                    sid = loginResult.sid,
                    synoToken = loginResult.synoToken,
                    endpoints = resolved.endpoints
                )
                resolvedProtocols[repo.id] = NasProtocol.SYNOLOGY_DSM
                return NasProtocol.SYNOLOGY_DSM to null
            }
            // Server IS a Synology DSM endpoint, so surface the real DSM login error instead of masking it
            return null to (loginResult.errorMessage ?: "Synology DSM login failed.")
        }

        // If user configured a QuickConnect ID, do not silently fall back to WebDAV (which fails with a confusing error)
        if (SynologyEndpointResolver.extractQuickConnectQuery(repo.serverUrl) != null) {
            return null to (probe.errorMessage ?: "Could not reach Synology QuickConnect for ${repo.name}.")
        }

        resolvedProtocols[repo.id] = NasProtocol.WEBDAV
        return NasProtocol.WEBDAV to null
    }

    private fun buildBaseUrlString(url: HttpUrl): String {
        val defaultPort = (url.scheme == "https" && url.port == 443) || (url.scheme == "http" && url.port == 80)
        val portPart = if (defaultPort) "" else ":${url.port}"
        return "${url.scheme}://${url.host}$portPart"
    }

    private fun buildWebDavUrl(baseUrl: HttpUrl, remotePath: String): HttpUrl? {
        val cleanPath = normalizeRemotePath(remotePath)
        val builder = baseUrl.newBuilder()
            .encodedPath("/")
            .query(null)
            .fragment(null)
        cleanPath.split('/')
            .filter { it.isNotBlank() && it != "." && it != ".." }
            .forEach { segment -> builder.addPathSegment(segment) }
        return runCatching { builder.build() }.getOrNull()
    }

    private fun extractPathFromHref(href: String): String {
        if (href.startsWith("http://", ignoreCase = true) || href.startsWith("https://", ignoreCase = true)) {
            return href.toHttpUrlOrNull()?.encodedPath ?: "/"
        }
        return href.substringBefore('?').substringBefore('#')
    }

    private fun normalizeDecodedPath(rawPath: String): String {
        val decoded = runCatching {
            URLDecoder.decode(rawPath.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        }.getOrDefault(rawPath)
        return normalizeRemotePath(decoded)
    }

    private fun isSupportedAudioFile(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in supportedAudioExtensions
    }

    private fun isImageFile(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in supportedImageExtensions
    }

    private fun guessMimeType(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase()) {
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "m4a", "aac" -> "audio/mp4"
            "wav" -> "audio/wav"
            "ogg" -> "audio/ogg"
            else -> "audio/mpeg"
        }
    }

    private fun readBoundedBytes(stream: InputStream?, maxBytes: Long): ByteArray? {
        if (stream == null) return null
        val limit = maxBytes.coerceIn(1L, 8L * 1024L * 1024L).toInt()
        val buffer = ByteArray(16 * 1024)
        val out = java.io.ByteArrayOutputStream()
        var total = 0
        while (total < limit) {
            val toRead = minOf(buffer.size, limit - total)
            val n = stream.read(buffer, 0, toRead)
            if (n <= 0) break
            out.write(buffer, 0, n)
            total += n
        }
        return out.toByteArray()
    }

    private fun mapSynologyError(code: Int): String = when (code) {
        400 -> "Invalid username or password."
        401 -> "This NAS account is disabled."
        402 -> "This NAS account does not have File Station permission."
        403, 404 -> "2-step verification (OTP) is enabled on this account. Use a dedicated read-only NAS user for music playback."
        406 -> "Enforce 2-step verification is enabled on this account."
        407 -> "This device's IP is currently blocked by DSM Auto Block."
        else -> "Synology DSM login failed (error $code)."
    }

    private fun mapFileStationError(code: Int, folderPath: String): String = when (code) {
        105, 106, 107, 119 -> "Synology session expired. Please try rescanning."
        400, 401 -> "Invalid NAS folder path \"$folderPath\"."
        402, 403 -> "Permission denied for folder \"$folderPath\" on NAS."
        408 -> "Folder \"$folderPath\" was not found on your Synology NAS."
        else -> "Synology File Station error $code on \"$folderPath\"."
    }

    companion object {
        const val NAS_URI_SCHEME = "nas"

        private const val WEBDAV_PROPFIND_BODY = """<?xml version="1.0" encoding="utf-8"?>
<D:propfind xmlns:D="DAV:">
  <D:prop>
    <D:resourcetype/>
    <D:getcontentlength/>
    <D:getcontenttype/>
    <D:displayname/>
  </D:prop>
</D:propfind>"""

        fun isNasUri(uri: Uri?): Boolean {
            return uri?.scheme.equals(NAS_URI_SCHEME, ignoreCase = true)
        }

        fun buildNasUri(repoId: String, remotePath: String): Uri {
            val cleanPath = normalizeRemotePath(remotePath)
            val encodedPath = Uri.encode(cleanPath)
            return Uri.parse("$NAS_URI_SCHEME://$repoId/$encodedPath")
        }

        fun parseNasUri(uri: Uri?): Pair<String, String>? {
            if (!isNasUri(uri)) return null
            val repoId = uri?.host?.trim().orEmpty()
            val rawPath = uri?.encodedPath?.trimStart('/').orEmpty()
            if (repoId.isBlank() || rawPath.isBlank()) return null
            val decoded = normalizeRemotePath(Uri.decode(rawPath))
            return repoId to decoded
        }

        /**
         * Validates and normalizes a user-entered NAS QuickConnect ID, DDNS domain, or LAN IP.
         * Restricts strictly to http:// or https:// schemes.
         */
        fun normalizeAndValidateServerUrl(raw: String): Result<HttpUrl> {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) {
                return Result.failure(IllegalArgumentException("Enter your Synology QuickConnect ID, DDNS URL, or LAN IP."))
            }
            if (trimmed.any { it.isWhitespace() || it.isISOControl() }) {
                return Result.failure(IllegalArgumentException("Server address cannot contain spaces or control characters."))
            }
            val qcQuery = SynologyEndpointResolver.extractQuickConnectQuery(trimmed)
            if (qcQuery != null) {
                val (qcId, isChina) = qcQuery
                val host = if (isChina) "quickconnect.cn" else "quickconnect.to"
                val qcUrl = HttpUrl.Builder()
                    .scheme("https")
                    .host(host)
                    .addPathSegment(qcId)
                    .build()
                return Result.success(qcUrl)
            }
            val parsed = SynologyEndpointResolver.normalizeDirectUrl(trimmed)
                ?: return Result.failure(
                    IllegalArgumentException("Enter a QuickConnect ID (e.g. threecrew) or a valid URL like https://myname.synology.me:5001")
                )
            return Result.success(parsed)
        }

        /**
         * Formats a validated server URL or QuickConnect ID for persistent repository storage.
         */
        fun formatServerUrlForStorage(raw: String): Result<String> {
            val trimmed = raw.trim()
            val validated = normalizeAndValidateServerUrl(trimmed).getOrElse { return Result.failure(it) }
            val qcQuery = SynologyEndpointResolver.extractQuickConnectQuery(trimmed)
            if (qcQuery != null) {
                val (qcId, isChina) = qcQuery
                val host = if (isChina) "quickconnect.cn" else "quickconnect.to"
                return Result.success("https://$host/$qcId")
            }
            val formatted = buildString {
                append(validated.scheme)
                append("://")
                append(validated.host)
                val isDefaultPort = (validated.scheme == "https" && validated.port == 443) ||
                    (validated.scheme == "http" && validated.port == 80)
                if (!isDefaultPort) {
                    append(":")
                    append(validated.port)
                }
            }
            return Result.success(formatted)
        }

        fun defaultDisplayName(raw: String): String {
            val qcQuery = SynologyEndpointResolver.extractQuickConnectQuery(raw)
            if (qcQuery != null) return qcQuery.first
            return normalizeAndValidateServerUrl(raw).getOrNull()?.host ?: raw.trim()
        }

        /**
         * Normalizes a remote NAS folder path and strips any path-traversal segments.
         */
        fun normalizeRemotePath(raw: String): String {
            val cleaned = raw.trim().replace('\\', '/')
            if (cleaned.isBlank() || cleaned == "/") return "/"
            val safeSegments = cleaned.split('/')
                .filter { it.isNotBlank() && it != "." && it != ".." }
            return if (safeSegments.isEmpty()) "/" else "/" + safeSegments.joinToString("/")
        }
    }
}

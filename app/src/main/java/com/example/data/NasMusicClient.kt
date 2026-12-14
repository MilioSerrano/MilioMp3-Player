package com.example.data

import android.net.Uri
import android.util.Xml
import com.example.model.NasProtocol
import com.example.model.NasRepositoryConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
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
import java.net.URLEncoder
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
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

private data class SynologyEndpoints(
    val authPath: String = "auth.cgi",
    val authVersion: Int = 3,
    val listPath: String = "entry.cgi",
    val downloadPath: String = "entry.cgi"
)

private data class SynologySession(
    val baseUrl: String,
    val username: String,
    val sid: String,
    val endpoints: SynologyEndpoints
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
 * DuckDNS, No-IP, or LAN IPs) with encrypted credential lookup, recursive MP3/cover/logo scanning,
 * byte-range ID3 reads, and authenticated HTTP/HTTPS streaming.
 */
class NasMusicClient(
    private val credentialStore: NasCredentialStore
) {

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val dsmSessions = ConcurrentHashMap<String, SynologySession>()
    private val resolvedProtocols = ConcurrentHashMap<String, NasProtocol>()
    private val registeredConfigs = ConcurrentHashMap<String, NasRepositoryConfig>()

    private val supportedAudioExtensions = setOf("mp3", "flac", "m4a", "aac", "wav", "ogg")
    private val supportedImageExtensions = setOf("jpg", "jpeg", "png", "webp")
    private val preferredCoverNames = setOf("cover", "folder", "front", "album", "albumart", "artwork")
    private val artistLogoFileNames = setOf("logo", "artist_logo", "band_logo", "artist-logo", "band-logo")
    private val userAgent = "MilioP3Player/1.0"

    fun registerRepositories(repos: Collection<NasRepositoryConfig>) {
        val activeIds = repos.map { it.id }.toSet()
        registeredConfigs.keys.toList().forEach { id ->
            if (id !in activeIds) {
                registeredConfigs.remove(id)
                dsmSessions.remove(id)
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
                resolvedProtocols.remove(repo.id)
            }
        }
    }

    fun invalidateSession(repoId: String) {
        dsmSessions.remove(repoId)
        resolvedProtocols.remove(repoId)
    }

    suspend fun testConnection(
        rawServerUrl: String,
        rawRemotePath: String,
        username: String,
        password: String,
        protocol: NasProtocol
    ): NasConnectionTestResult = withContext(Dispatchers.IO) {
        val parsedUrl = normalizeAndValidateServerUrl(rawServerUrl).getOrElse { err ->
            return@withContext NasConnectionTestResult(
                success = false,
                message = err.message ?: "Enter a valid HTTP or HTTPS server URL."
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

        val baseUrlStr = buildBaseUrlString(parsedUrl)

        try {
            when (protocol) {
                NasProtocol.SYNOLOGY_DSM -> testSynologyDsm(baseUrlStr, cleanPath, cleanUser, password)
                NasProtocol.WEBDAV -> testWebDav(parsedUrl, cleanPath, cleanUser, password)
                NasProtocol.AUTO -> {
                    val dsmResult = testSynologyDsm(baseUrlStr, cleanPath, cleanUser, password)
                    if (dsmResult.success) {
                        dsmResult
                    } else if (dsmResult.detectedProtocol == NasProtocol.SYNOLOGY_DSM) {
                        // Server IS a Synology DSM API, so return the specific auth/path error
                        dsmResult
                    } else {
                        val davResult = testWebDav(parsedUrl, cleanPath, cleanUser, password)
                        if (davResult.success) davResult else {
                            NasConnectionTestResult(
                                success = false,
                                message = "Could not connect via Synology DSM or WebDAV. ${davResult.message}"
                            )
                        }
                    }
                }
            }
        } catch (e: UnknownHostException) {
            NasConnectionTestResult(
                success = false,
                message = "Host not found. Check your dynamic DNS URL or internet connection."
            )
        } catch (e: SocketTimeoutException) {
            NasConnectionTestResult(
                success = false,
                message = "Connection timed out. Verify your port forwarding and NAS firewall."
            )
        } catch (e: SSLException) {
            NasConnectionTestResult(
                success = false,
                message = "SSL certificate could not be verified. Use a trusted HTTPS certificate (e.g., Let's Encrypt on synology.me) or HTTP on LAN."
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
        onEntryFound: (NasAudioFileEntry) -> Unit
    ) = withContext(Dispatchers.IO) {
        registeredConfigs[repo.id] = repo
        val password = credentialStore.getPassword(repo.id).orEmpty()
        val parsedUrl = normalizeAndValidateServerUrl(repo.serverUrl).getOrNull() ?: return@withContext
        val effectiveProtocol = resolveEffectiveProtocol(repo, parsedUrl, password) ?: return@withContext
        val startPath = normalizeRemotePath(repo.remotePath)

        when (effectiveProtocol) {
            NasProtocol.SYNOLOGY_DSM -> {
                val session = getOrLoginDsmSession(repo, buildBaseUrlString(parsedUrl), password)
                    ?: return@withContext
                if (startPath == "/") {
                    val shares = listDsmShares(session)
                    val preferredShares = shares.filter {
                        val lower = it.name.lowercase()
                        lower == "music" || lower == "mp3" || lower == "audio"
                    }.ifEmpty { shares }
                    for (share in preferredShares) {
                        walkDsmDirectory(
                            repo = repo,
                            session = session,
                            password = password,
                            dirPath = share.path,
                            folderStack = listOf(share.name),
                            inheritedArtistLogoUri = null,
                            onFolderLogoFound = onFolderLogoFound,
                            onEntryFound = onEntryFound,
                            depth = 0
                        )
                    }
                } else {
                    val rootName = startPath.trim('/').substringAfterLast('/', "")
                    walkDsmDirectory(
                        repo = repo,
                        session = session,
                        password = password,
                        dirPath = startPath,
                        folderStack = if (rootName.isNotBlank()) listOf(rootName) else emptyList(),
                        inheritedArtistLogoUri = null,
                        onFolderLogoFound = onFolderLogoFound,
                        onEntryFound = onEntryFound,
                        depth = 0
                    )
                }
            }

            NasProtocol.WEBDAV -> {
                val rootName = startPath.trim('/').substringAfterLast('/', "")
                walkWebDavDirectory(
                    repo = repo,
                    baseUrl = parsedUrl,
                    password = password,
                    dirPath = startPath,
                    folderStack = if (rootName.isNotBlank()) listOf(rootName) else emptyList(),
                    inheritedArtistLogoUri = null,
                    onFolderLogoFound = onFolderLogoFound,
                    onEntryFound = onEntryFound,
                    depth = 0
                )
            }

            NasProtocol.AUTO -> Unit
        }
    }

    suspend fun scanRepositoryLogosOnly(
        repo: NasRepositoryConfig
    ): Map<String, Uri> = withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, Uri>()
        registeredConfigs[repo.id] = repo
        val password = credentialStore.getPassword(repo.id).orEmpty()
        val parsedUrl = normalizeAndValidateServerUrl(repo.serverUrl).getOrNull() ?: return@withContext found
        val effectiveProtocol = resolveEffectiveProtocol(repo, parsedUrl, password) ?: return@withContext found
        val startPath = normalizeRemotePath(repo.remotePath)

        when (effectiveProtocol) {
            NasProtocol.SYNOLOGY_DSM -> {
                val session = getOrLoginDsmSession(repo, buildBaseUrlString(parsedUrl), password)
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
                val rootName = startPath.trim('/').substringAfterLast('/', "").ifBlank { null }
                walkWebDavLogosOnly(
                    repo = repo,
                    baseUrl = parsedUrl,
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
        val parsedUrl = normalizeAndValidateServerUrl(repo.serverUrl).getOrNull() ?: return@withContext null
        val effectiveProtocol = resolveEffectiveProtocol(repo, parsedUrl, password) ?: return@withContext null

        when (effectiveProtocol) {
            NasProtocol.SYNOLOGY_DSM -> {
                val session = getOrLoginDsmSession(repo, buildBaseUrlString(parsedUrl), password)
                    ?: return@withContext null
                val downloadUrl = buildDsmDownloadUrl(session, remotePath)
                NasPlaybackSource(
                    streamUri = Uri.parse(downloadUrl),
                    headers = mapOf(
                        "Cookie" to "id=${session.sid}",
                        "User-Agent" to userAgent
                    )
                )
            }

            NasProtocol.WEBDAV -> {
                val fileUrl = buildWebDavUrl(parsedUrl, remotePath) ?: return@withContext null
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
        val parsedUrl = normalizeAndValidateServerUrl(repo.serverUrl).getOrNull() ?: return null
        val effectiveProtocol = resolveEffectiveProtocolSync(repo, parsedUrl, password) ?: return null

        return when (effectiveProtocol) {
            NasProtocol.SYNOLOGY_DSM -> fetchDsmBytes(repo, buildBaseUrlString(parsedUrl), password, remotePath, maxBytes)
            NasProtocol.WEBDAV -> fetchWebDavBytes(repo, parsedUrl, password, remotePath, maxBytes)
            NasProtocol.AUTO -> null
        }
    }

    // -------------------------------------------------------------------------
    // Synology DSM File Station Implementation
    // -------------------------------------------------------------------------

    private fun testSynologyDsm(
        baseUrl: String,
        remotePath: String,
        username: String,
        password: String
    ): NasConnectionTestResult {
        val endpoints = queryDsmEndpoints(baseUrl)
            ?: return NasConnectionTestResult(
                success = false,
                message = "Synology DSM File Station API was not found at this URL."
            )

        val loginOutcome = loginDsm(baseUrl, endpoints, username, password)
        val sid = loginOutcome.first
        if (sid == null) {
            return NasConnectionTestResult(
                success = false,
                message = loginOutcome.second ?: "Synology DSM login failed.",
                detectedProtocol = NasProtocol.SYNOLOGY_DSM
            )
        }

        val session = SynologySession(baseUrl, username, sid, endpoints)
        val shares = listDsmShares(session)
        val sharePaths = shares.map { it.path }.sorted()

        if (remotePath != "/") {
            val listing = listDsmFolder(session, remotePath)
            if (listing == null) {
                val hint = if (sharePaths.isNotEmpty()) {
                    " Available folders: ${sharePaths.take(5).joinToString(", ")}"
                } else {
                    ""
                }
                return NasConnectionTestResult(
                    success = false,
                    message = "Signed in to Synology DSM, but folder \"$remotePath\" was not found.$hint",
                    detectedProtocol = NasProtocol.SYNOLOGY_DSM,
                    discoveredFolders = sharePaths
                )
            }
        }

        val summary = if (sharePaths.isNotEmpty()) {
            "Connected to Synology DSM (${sharePaths.size} shared ${if (sharePaths.size == 1) "folder" else "folders"} available)."
        } else {
            "Connected to Synology DSM."
        }
        return NasConnectionTestResult(
            success = true,
            message = summary,
            detectedProtocol = NasProtocol.SYNOLOGY_DSM,
            discoveredFolders = sharePaths
        )
    }

    private fun queryDsmEndpoints(baseUrl: String): SynologyEndpoints? {
        val url = "$baseUrl/webapi/query.cgi?api=SYNO.API.Info&version=1&method=query&query=SYNO.API.Auth,SYNO.FileStation.List,SYNO.FileStation.Download"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .get()
            .build()
        return runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                if (!body.trimStart().startsWith("{")) return@use null
                val json = JSONObject(body)
                if (!json.optBoolean("success", false)) return@use null
                val data = json.optJSONObject("data") ?: return@use null
                val authObj = data.optJSONObject("SYNO.API.Auth")
                val listObj = data.optJSONObject("SYNO.FileStation.List")
                val dlObj = data.optJSONObject("SYNO.FileStation.Download")
                if (authObj == null || listObj == null) return@use null
                val maxAuthVer = authObj.optInt("maxVersion", 3).coerceIn(2, 3)
                val safeAuthPath = sanitizeDsmCgiPath(authObj.optString("path", "auth.cgi"), "auth.cgi")
                val safeListPath = sanitizeDsmCgiPath(listObj.optString("path", "entry.cgi"), "entry.cgi")
                val safeDownloadPath = sanitizeDsmCgiPath(dlObj?.optString("path", "entry.cgi").orEmpty(), "entry.cgi")
                SynologyEndpoints(
                    authPath = safeAuthPath,
                    authVersion = maxAuthVer,
                    listPath = safeListPath,
                    downloadPath = safeDownloadPath
                )
            }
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

    private fun loginDsm(
        baseUrl: String,
        endpoints: SynologyEndpoints,
        username: String,
        password: String
    ): Pair<String?, String?> {
        val formBody = FormBody.Builder()
            .add("api", "SYNO.API.Auth")
            .add("version", endpoints.authVersion.toString())
            .add("method", "login")
            .add("account", username)
            .add("passwd", password)
            .add("session", "FileStation")
            .add("format", "sid")
            .build()

        val request = Request.Builder()
            .url("$baseUrl/webapi/${endpoints.authPath}")
            .header("User-Agent", userAgent)
            .post(formBody)
            .build()

        return httpClient.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful || !body.trimStart().startsWith("{")) {
                return@use null to "Synology login endpoint returned HTTP ${resp.code}."
            }
            val json = JSONObject(body)
            if (json.optBoolean("success", false)) {
                val sid = json.optJSONObject("data")?.optString("sid").orEmpty()
                if (sid.isNotBlank()) {
                    sid to null
                } else {
                    null to "Synology login succeeded without a session token."
                }
            } else {
                val code = json.optJSONObject("error")?.optInt("code", -1) ?: -1
                null to mapSynologyError(code)
            }
        }
    }

    private fun getOrLoginDsmSession(
        repo: NasRepositoryConfig,
        baseUrl: String,
        password: String,
        forceRefresh: Boolean = false
    ): SynologySession? {
        if (!forceRefresh) {
            val existing = dsmSessions[repo.id]
            if (existing != null && existing.baseUrl == baseUrl && existing.username == repo.username) {
                return existing
            }
        }
        val endpoints = queryDsmEndpoints(baseUrl) ?: return null
        val (sid, _) = runCatching {
            loginDsm(baseUrl, endpoints, repo.username, password)
        }.getOrDefault(null to null)
        if (sid.isNullOrBlank()) return null
        val session = SynologySession(baseUrl, repo.username, sid, endpoints)
        dsmSessions[repo.id] = session
        return session
    }

    private fun listDsmShares(session: SynologySession): List<RemoteDirItem> {
        val url = "${session.baseUrl}/webapi/${session.endpoints.listPath}" +
            "?api=SYNO.FileStation.List&version=2&method=list_share"
        val request = Request.Builder()
            .url(url)
            .header("Cookie", "id=${session.sid}")
            .header("User-Agent", userAgent)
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
    ): List<RemoteDirItem>? {
        val allItems = ArrayList<RemoteDirItem>()
        var offset = 0
        val pageSize = 1000
        val encodedPath = URLEncoder.encode(folderPath, StandardCharsets.UTF_8.name())
        val encodedAdditional = URLEncoder.encode("[\"size\"]", StandardCharsets.UTF_8.name())

        while (true) {
            val url = "${session.baseUrl}/webapi/${session.endpoints.listPath}" +
                "?api=SYNO.FileStation.List&version=2&method=list" +
                "&folder_path=$encodedPath&additional=$encodedAdditional" +
                "&limit=$pageSize&offset=$offset"
            val request = Request.Builder()
                .url(url)
                .header("Cookie", "id=${session.sid}")
                .header("User-Agent", userAgent)
                .get()
                .build()

            val pageResult = runCatching {
                httpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val json = JSONObject(resp.body?.string().orEmpty())
                    if (!json.optBoolean("success", false)) return@use null
                    val data = json.optJSONObject("data") ?: return@use null
                    val total = data.optInt("total", 0)
                    val files = data.optJSONArray("files") ?: return@use (total to emptyList<RemoteDirItem>())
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
                    total to items
                }
            }.getOrNull() ?: return null

            allItems.addAll(pageResult.second)
            offset += pageResult.second.size
            if (pageResult.second.isEmpty() || offset >= pageResult.first) {
                break
            }
        }
        return allItems
    }

    private fun walkDsmDirectory(
        repo: NasRepositoryConfig,
        session: SynologySession,
        password: String,
        dirPath: String,
        folderStack: List<String>,
        inheritedArtistLogoUri: Uri?,
        onFolderLogoFound: (folderName: String, logoUri: Uri) -> Unit,
        onEntryFound: (NasAudioFileEntry) -> Unit,
        depth: Int
    ) {
        if (depth > 8) return
        var activeSession = session
        val items = listDsmFolder(activeSession, dirPath) ?: run {
            val refreshed = getOrLoginDsmSession(repo, activeSession.baseUrl, password, forceRefresh = true)
                ?: return
            activeSession = refreshed
            listDsmFolder(activeSession, dirPath) ?: return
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

        for (sub in subDirs) {
            walkDsmDirectory(
                repo = repo,
                session = activeSession,
                password = password,
                dirPath = sub.path,
                folderStack = folderStack + sub.name,
                inheritedArtistLogoUri = effectiveLogoUri,
                onFolderLogoFound = onFolderLogoFound,
                onEntryFound = onEntryFound,
                depth = depth + 1
            )
        }
    }

    private fun walkDsmLogosOnly(
        repo: NasRepositoryConfig,
        session: SynologySession,
        password: String,
        dirPath: String,
        currentFolderName: String?,
        found: MutableMap<String, Uri>,
        depth: Int
    ) {
        if (depth > 8) return
        var activeSession = session
        val items = listDsmFolder(activeSession, dirPath) ?: run {
            val refreshed = getOrLoginDsmSession(repo, activeSession.baseUrl, password, forceRefresh = true)
                ?: return
            activeSession = refreshed
            listDsmFolder(activeSession, dirPath) ?: return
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

    private fun buildDsmDownloadUrl(session: SynologySession, remotePath: String): String {
        val encodedPath = URLEncoder.encode(remotePath, StandardCharsets.UTF_8.name())
        return "${session.baseUrl}/webapi/${session.endpoints.downloadPath}" +
            "?api=SYNO.FileStation.Download&version=2&method=download&path=$encodedPath&mode=open"
    }

    private fun fetchDsmBytes(
        repo: NasRepositoryConfig,
        baseUrl: String,
        password: String,
        remotePath: String,
        maxBytes: Long
    ): ByteArray? {
        for (attempt in 0..1) {
            val session = getOrLoginDsmSession(repo, baseUrl, password, forceRefresh = attempt > 0)
                ?: return null
            val url = buildDsmDownloadUrl(session, remotePath)
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Cookie", "id=${session.sid}")
                .header("User-Agent", userAgent)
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

    private fun listWebDavFolder(
        baseUrl: HttpUrl,
        dirPath: String,
        username: String,
        password: String
    ): List<RemoteDirItem>? {
        val targetUrl = buildWebDavUrl(baseUrl, dirPath) ?: return null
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
                if (resp.code != 207 && !resp.isSuccessful) return@use null
                val xml = resp.body?.string().orEmpty()
                parseWebDavPropfind(xml, targetUrl.encodedPath)
            }
        }.getOrNull()
    }

    private fun walkWebDavDirectory(
        repo: NasRepositoryConfig,
        baseUrl: HttpUrl,
        password: String,
        dirPath: String,
        folderStack: List<String>,
        inheritedArtistLogoUri: Uri?,
        onFolderLogoFound: (folderName: String, logoUri: Uri) -> Unit,
        onEntryFound: (NasAudioFileEntry) -> Unit,
        depth: Int
    ) {
        if (depth > 8) return
        val items = listWebDavFolder(baseUrl, dirPath, repo.username, password) ?: return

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

        for (sub in subDirs) {
            walkWebDavDirectory(
                repo = repo,
                baseUrl = baseUrl,
                password = password,
                dirPath = sub.path,
                folderStack = folderStack + sub.name,
                inheritedArtistLogoUri = effectiveLogoUri,
                onFolderLogoFound = onFolderLogoFound,
                onEntryFound = onEntryFound,
                depth = depth + 1
            )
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
        parsedUrl: HttpUrl,
        password: String
    ): NasProtocol? = withContext(Dispatchers.IO) {
        resolveEffectiveProtocolSync(repo, parsedUrl, password)
    }

    private fun resolveEffectiveProtocolSync(
        repo: NasRepositoryConfig,
        parsedUrl: HttpUrl,
        password: String
    ): NasProtocol? {
        if (repo.protocol != NasProtocol.AUTO) return repo.protocol
        resolvedProtocols[repo.id]?.let { return it }

        val baseUrlStr = buildBaseUrlString(parsedUrl)
        val endpoints = queryDsmEndpoints(baseUrlStr)
        if (endpoints != null) {
            val (sid, _) = runCatching {
                loginDsm(baseUrlStr, endpoints, repo.username, password)
            }.getOrDefault(null to null)
            if (!sid.isNullOrBlank()) {
                dsmSessions[repo.id] = SynologySession(baseUrlStr, repo.username, sid, endpoints)
                resolvedProtocols[repo.id] = NasProtocol.SYNOLOGY_DSM
                return NasProtocol.SYNOLOGY_DSM
            }
        }
        resolvedProtocols[repo.id] = NasProtocol.WEBDAV
        return NasProtocol.WEBDAV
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
         * Validates and normalizes a user-entered NAS server URL (DDNS domain, IP, optional port).
         * Restricts strictly to http:// or https:// schemes.
         */
        fun normalizeAndValidateServerUrl(raw: String): Result<HttpUrl> {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) {
                return Result.failure(IllegalArgumentException("Enter your Synology NAS URL or dynamic IP."))
            }
            if (trimmed.any { it.isWhitespace() || it.isISOControl() }) {
                return Result.failure(IllegalArgumentException("Server URL cannot contain spaces or control characters."))
            }
            val withScheme = if (trimmed.contains("://")) {
                trimmed
            } else {
                val useHttp = trimmed.contains(":5000") || trimmed.contains(":5005")
                if (useHttp) "http://$trimmed" else "https://$trimmed"
            }
            val parsed = withScheme.toHttpUrlOrNull()
                ?: return Result.failure(IllegalArgumentException("Enter a valid URL like https://myname.synology.me:5001"))
            if (parsed.scheme != "http" && parsed.scheme != "https") {
                return Result.failure(IllegalArgumentException("Only HTTP and HTTPS NAS URLs are supported."))
            }
            if (parsed.host.isBlank()) {
                return Result.failure(IllegalArgumentException("Server URL must include a hostname or IP address."))
            }
            return Result.success(parsed)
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

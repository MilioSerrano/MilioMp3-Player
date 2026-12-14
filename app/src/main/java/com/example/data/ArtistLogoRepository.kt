package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.ui.components.isIronMaidenArtist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

fun normalizeArtistLogoKey(artistName: String?): String {
    return artistName
        .orEmpty()
        .trim()
        .lowercase()
        .replace(Regex("\\s+"), " ")
}

class ArtistLogoRepository(private val context: Context) {

    private val logoCacheDir: File by lazy {
        File(context.filesDir, "artist_logos").apply { mkdirs() }
    }

    private val missCacheDir: File by lazy {
        File(context.filesDir, "artist_logo_misses").apply { mkdirs() }
    }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val userAgent = "MilioP3Player/1.0 (Android Music Player)"
    private val missTtlMs = TimeUnit.DAYS.toMillis(7)
    private val ignoredArtists = setOf(
        "",
        "unknown",
        "unknown artist",
        "various",
        "various artists",
        "va",
        "local library"
    )
    private val musicEntityKeywords = listOf(
        "band",
        "music",
        "rock",
        "metal",
        "singer",
        "musician",
        "vocalist",
        "rapper",
        "group",
        "duo",
        "trio",
        "quartet",
        "orchestra",
        "artist",
        "dj",
        "composer",
        "songwriter",
        "punk",
        "jazz",
        "pop",
        "hip hop",
        "electronic"
    )

    /**
     * Instantly returns any artist logos already cached on disk (works 100% offline),
     * automatically migrating legacy dark cached logos so black wordmarks appear crisp white.
     */
    suspend fun loadCachedLogosInstant(artistNames: Collection<String>): Map<String, String> =
        withContext(Dispatchers.IO) {
            val result = LinkedHashMap<String, String>()
            for (name in artistNames) {
                val key = normalizeArtistLogoKey(name)
                if (key in ignoredArtists) continue
                val existing = findLatestLogoFileForKey(key) ?: migrateLegacyLogoIfPresent(key)
                if (existing != null && existing.exists() && existing.length() > 0L) {
                    result[key] = existing.absolutePath
                }
            }
            result
        }

    /**
     * Imports local logo.png files discovered inside connected artist folders on the device
     * (e.g., created by desktop folder-logo scripts), trimming borders and auto-inverting dark logos.
     */
    suspend fun importLocalFolderLogos(
        artistLogoUris: Map<String, Uri>,
        overwriteExisting: Boolean = false,
        nasClient: NasMusicClient? = null,
        onLogoReady: (artistKey: String, filePath: String) -> Unit
    ) = withContext(Dispatchers.IO) {
        if (artistLogoUris.isEmpty()) return@withContext
        for ((rawKey, uri) in artistLogoUris) {
            val key = normalizeArtistLogoKey(rawKey)
            if (key in ignoredArtists) continue
            if (isIronMaidenArtist(key)) continue
            if (!overwriteExisting && findLatestLogoFileForKey(key) != null) continue

            val bytes = runCatching {
                if (NasMusicClient.isNasUri(uri)) {
                    nasClient?.fetchBytes(uri, maxBytes = 8L * 1024L * 1024L)
                } else {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }
            }.getOrNull() ?: continue
            if (bytes.isEmpty() || bytes.size > 8 * 1024 * 1024) continue

            val savedPath = decodeTrimAndSavePng(bytes, key, autoInvertDark = true)
            if (savedPath != null) {
                clearMissMarker(key)
                onLogoReady(key, savedPath)
            }
        }
    }

    /**
     * Fetches missing artist logos in parallel from TheAudioDB (transparent HD PNG logos)
     * with a Wikidata P154 / Wikimedia Commons PNG fallback, automatically inverting dark/black
     * logos so they remain vivid against the dark UI, and caching them locally for offline use.
     */
    suspend fun fetchMissingLogosInBackground(
        artistNames: Collection<String>,
        onLogoReady: (artistKey: String, filePath: String) -> Unit
    ) = withContext(Dispatchers.IO) {
        val uniqueByKey = LinkedHashMap<String, String>()
        for (raw in artistNames) {
            val key = normalizeArtistLogoKey(raw)
            if (key in ignoredArtists) continue
            if (isIronMaidenArtist(raw)) continue
            if (findLatestLogoFileForKey(key) != null) continue
            if (hasFreshMissMarker(key)) continue
            uniqueByKey.putIfAbsent(key, raw.trim())
        }
        if (uniqueByKey.isEmpty()) return@withContext

        val semaphore = Semaphore(3)
        coroutineScope {
            uniqueByKey.entries.map { (key, displayName) ->
                async {
                    semaphore.withPermit {
                        val savedPath = fetchAndCacheArtistLogo(key, displayName)
                        if (savedPath != null) {
                            clearMissMarker(key)
                            onLogoReady(key, savedPath)
                        } else {
                            writeMissMarker(key)
                        }
                    }
                }
            }.awaitAll()
        }
    }

    suspend fun removeCachedLogo(artistName: String) = withContext(Dispatchers.IO) {
        val key = normalizeArtistLogoKey(artistName)
        if (key in ignoredArtists) return@withContext
        deleteAllLogoFilesForKey(key)
        clearMissMarker(key)
    }

    suspend fun clearMissCache() = withContext(Dispatchers.IO) {
        runCatching { missCacheDir.listFiles()?.forEach { it.delete() } }
    }

    suspend fun clearAllCachedLogos() = withContext(Dispatchers.IO) {
        runCatching { logoCacheDir.listFiles()?.forEach { it.delete() } }
        runCatching { missCacheDir.listFiles()?.forEach { it.delete() } }
    }

    private fun fetchAndCacheArtistLogo(artistKey: String, artistName: String): String? {
        val audioDbUrl = queryTheAudioDbLogoUrl(artistName)
        if (!audioDbUrl.isNullOrBlank()) {
            val bytes = downloadImageBytes(audioDbUrl)
            if (bytes != null) {
                val saved = decodeTrimAndSavePng(bytes, artistKey, autoInvertDark = true)
                if (saved != null) return saved
            }
        }

        val wikidataLogoUrl = queryWikidataLogoPngUrl(artistName)
        if (!wikidataLogoUrl.isNullOrBlank()) {
            val bytes = downloadImageBytes(wikidataLogoUrl)
            if (bytes != null) {
                val saved = decodeTrimAndSavePng(bytes, artistKey, autoInvertDark = true)
                if (saved != null) return saved
            }
        }

        return null
    }

    private fun migrateLegacyLogoIfPresent(key: String): File? {
        val legacyFile = File(logoCacheDir, "${stableHash(key)}.png")
        if (!legacyFile.exists() || legacyFile.length() == 0L) return null
        val bytes = runCatching { legacyFile.readBytes() }.getOrNull() ?: return null
        val savedPath = decodeTrimAndSavePng(bytes, key, autoInvertDark = true)
        runCatching { legacyFile.delete() }
        return savedPath?.let { File(it) }
    }

    /**
     * Source 1: TheAudioDB free public endpoint returning official transparent PNG band logos (strArtistLogo),
     * trying multiple public keys with RFC-3986 %20 encoding for maximum reliability.
     */
    private fun queryTheAudioDbLogoUrl(artistName: String): String? {
        val encoded = URLEncoder.encode(artistName, "UTF-8").replace("+", "%20")
        val targetNorm = normalizeForComparison(artistName)
        for (apiKey in listOf("2", "123", "1")) {
            val url = "https://www.theaudiodb.com/api/v1/json/$apiKey/search.php?s=$encoded"
            val body = executeGetString(url) ?: continue
            val resolved = runCatching {
                val root = JSONObject(body)
                val artists = root.optJSONArray("artists") ?: return@runCatching null
                for (i in 0 until artists.length()) {
                    val item = artists.optJSONObject(i) ?: continue
                    val foundName = item.optString("strArtist", "")
                    val foundNorm = normalizeForComparison(foundName)
                    val isCloseMatch = foundNorm == targetNorm ||
                        foundNorm.removePrefix("the ") == targetNorm.removePrefix("the ")
                    if (!isCloseMatch && i > 0) continue

                    val logoUrl = item.optString("strArtistLogo", "").trim()
                        .ifBlank { item.optString("strArtistClearart", "").trim() }
                    if (logoUrl.startsWith("http://") || logoUrl.startsWith("https://")) {
                        return@runCatching logoUrl.replaceFirst("http://", "https://")
                    }
                }
                null
            }.getOrNull()
            if (!resolved.isNullOrBlank()) return resolved
        }
        return null
    }

    /**
     * Source 2: Wikidata P154 (logo image) + Wikimedia Commons 800px PNG thumbnail render.
     */
    private fun queryWikidataLogoPngUrl(artistName: String): String? {
        val encoded = URLEncoder.encode(artistName, "UTF-8")
        val searchUrl =
            "https://www.wikidata.org/w/api.php?action=wbsearchentities&search=$encoded&language=en&format=json&limit=5"
        val searchBody = executeGetString(searchUrl) ?: return null

        val entityId = runCatching {
            val results = JSONObject(searchBody).optJSONArray("search") ?: return null
            val targetNorm = normalizeForComparison(artistName)
            var fallbackExactId: String? = null
            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                val id = item.optString("id", "").takeIf { it.isNotBlank() } ?: continue
                val label = normalizeForComparison(item.optString("label", ""))
                val desc = item.optString("description", "").lowercase()
                val nameMatches = label == targetNorm ||
                    label.removePrefix("the ") == targetNorm.removePrefix("the ")
                val isMusicEntity = musicEntityKeywords.any { desc.contains(it) }
                if (nameMatches && isMusicEntity) {
                    return@runCatching id
                }
                if (fallbackExactId == null && nameMatches) {
                    fallbackExactId = id
                }
            }
            fallbackExactId
        }.getOrNull() ?: return null

        val claimsUrl =
            "https://www.wikidata.org/w/api.php?action=wbgetclaims&entity=$entityId&property=P154&format=json"
        val claimsBody = executeGetString(claimsUrl) ?: return null
        val fileName = runCatching {
            val claims = JSONObject(claimsBody)
                .optJSONObject("claims")
                ?.optJSONArray("P154") ?: return null
            if (claims.length() == 0) return null
            claims.optJSONObject(0)
                ?.optJSONObject("mainsnak")
                ?.optJSONObject("datavalue")
                ?.optString("value", "")
                ?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: return null

        val encodedFile = URLEncoder.encode("File:$fileName", "UTF-8")
        val commonsUrl =
            "https://commons.wikimedia.org/w/api.php?action=query&titles=$encodedFile&prop=imageinfo&iiprop=url|mime&iiurlwidth=800&format=json"
        val commonsBody = executeGetString(commonsUrl) ?: return null
        return runCatching {
            val pages = JSONObject(commonsBody)
                .optJSONObject("query")
                ?.optJSONObject("pages") ?: return null
            val keys = pages.keys()
            while (keys.hasNext()) {
                val page = pages.optJSONObject(keys.next()) ?: continue
                val infoArray = page.optJSONArray("imageinfo") ?: continue
                if (infoArray.length() == 0) continue
                val info = infoArray.optJSONObject(0) ?: continue
                val thumbUrl = info.optString("thumburl", "").trim()
                if (thumbUrl.startsWith("https://") || thumbUrl.startsWith("http://")) {
                    return@runCatching thumbUrl.replaceFirst("http://", "https://")
                }
                val directUrl = info.optString("url", "").trim()
                val mime = info.optString("mime", "").lowercase()
                if (
                    (directUrl.startsWith("https://") || directUrl.startsWith("http://")) &&
                    !mime.contains("svg")
                ) {
                    return@runCatching directUrl.replaceFirst("http://", "https://")
                }
            }
            null
        }.getOrNull()
    }

    private fun executeGetString(url: String): String? {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Accept", "application/json")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.string()
            }
        }.getOrNull()
    }

    private fun downloadImageBytes(url: String): ByteArray? {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body ?: return null
                val contentLength = body.contentLength()
                if (contentLength > 4 * 1024 * 1024) return null
                val bytes = body.bytes()
                bytes.takeIf { it.isNotEmpty() && it.size <= 4 * 1024 * 1024 }
            }
        }.getOrNull()
    }

    private fun decodeTrimAndSavePng(
        bytes: ByteArray,
        artistKey: String,
        autoInvertDark: Boolean
    ): String? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val width = bounds.outWidth
            val height = bounds.outHeight
            if (width <= 0 || height <= 0) return null

            var sampleSize = 1
            val maxEdge = 900
            while ((width / sampleSize) > maxEdge * 2 || (height / sampleSize) > maxEdge * 2) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
            val trimmed = trimTransparentPadding(decoded)
            if (trimmed !== decoded) {
                decoded.recycle()
            }

            val scaled = if (trimmed.width > maxEdge) {
                val ratio = maxEdge.toFloat() / trimmed.width.toFloat()
                val targetHeight = (trimmed.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(trimmed, maxEdge, targetHeight, true).also {
                    if (it !== trimmed) trimmed.recycle()
                }
            } else {
                trimmed
            }

            val finalBitmap = if (autoInvertDark && isPredominantlyDarkLogo(scaled)) {
                invertBitmapRgb(scaled).also {
                    if (it !== scaled) scaled.recycle()
                }
            } else {
                scaled
            }

            try {
                saveBitmapReplacingOld(finalBitmap, artistKey)
            } finally {
                finalBitmap.recycle()
            }
        }.getOrNull()
    }

    /**
     * Detects black or very dark logos (common for band SVGs/PNGs designed for white backgrounds)
     * so they can be automatically inverted to luminous white/light ink on our dark theme, while
     * preserving bright, white, or brightly colored logos untouched.
     */
    private fun isPredominantlyDarkLogo(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return false
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        var visibleCount = 0
        var darkCount = 0
        var brightCount = 0
        var luminanceSum = 0.0

        for (px in pixels) {
            val alpha = (px ushr 24) and 0xFF
            if (alpha <= 40) continue
            visibleCount++
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val lum = 0.299 * r + 0.587 * g + 0.114 * b
            luminanceSum += lum
            if (lum < 95.0) darkCount++
            if (lum >= 145.0) brightCount++
        }

        if (visibleCount == 0) return false
        val avgLuminance = luminanceSum / visibleCount
        val darkRatio = darkCount.toDouble() / visibleCount
        val brightRatio = brightCount.toDouble() / visibleCount
        return avgLuminance < 105.0 && darkRatio > 0.60 && brightRatio < 0.25
    }

    private fun invertBitmapRgb(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val px = pixels[i]
            val alpha = px and 0xFF000000.toInt()
            if (alpha == 0) continue
            val r = 255 - ((px ushr 16) and 0xFF)
            val g = 255 - ((px ushr 8) and 0xFF)
            val b = 255 - (px and 0xFF)
            pixels[i] = alpha or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    private fun saveBitmapReplacingOld(bitmap: Bitmap, artistKey: String): String? {
        deleteAllLogoFilesForKey(artistKey)
        val outFile = File(logoCacheDir, "v2_${stableHash(artistKey)}_${System.currentTimeMillis()}.png")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        return outFile.takeIf { it.exists() && it.length() > 0L }?.absolutePath
    }

    private fun findLatestLogoFileForKey(key: String): File? {
        val prefix = "v2_${stableHash(key)}_"
        return logoCacheDir.listFiles()
            ?.filter { it.isFile && it.name.startsWith(prefix) && it.name.endsWith(".png") && it.length() > 0L }
            ?.maxByOrNull { it.lastModified() }
    }

    private fun deleteAllLogoFilesForKey(key: String) {
        val hash = stableHash(key)
        val prefix = "v2_${hash}_"
        runCatching {
            logoCacheDir.listFiles()?.forEach { file ->
                if (file.name == "$hash.png" || file.name.startsWith(prefix)) {
                    file.delete()
                }
            }
        }
    }

    private fun trimTransparentPadding(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= 2 || h <= 2) return source
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                val alpha = (pixels[rowOffset + x] ushr 24) and 0xFF
                if (alpha > 12) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        if (maxX < minX || maxY < minY) return source
        val trimW = maxX - minX + 1
        val trimH = maxY - minY + 1
        if (trimW == w && trimH == h) return source
        return Bitmap.createBitmap(source, minX, minY, trimW, trimH)
    }

    private fun normalizeForComparison(name: String): String {
        return name
            .trim()
            .lowercase()
            .replace(Regex("[^a-z0-9\\s]"), "")
            .replace(Regex("\\s+"), " ")
    }

    private fun missFileForKey(key: String): File = File(missCacheDir, "${stableHash(key)}.miss")

    private fun hasFreshMissMarker(key: String): Boolean {
        val marker = missFileForKey(key)
        if (!marker.exists()) return false
        val age = System.currentTimeMillis() - marker.lastModified()
        return age in 0..missTtlMs
    }

    private fun writeMissMarker(key: String) {
        runCatching { missFileForKey(key).writeText("1") }
    }

    private fun clearMissMarker(key: String) {
        runCatching { missFileForKey(key).delete() }
    }

    private fun stableHash(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
}

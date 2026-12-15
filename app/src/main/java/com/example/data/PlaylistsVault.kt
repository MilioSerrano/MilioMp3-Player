package com.example.data

import android.content.Context
import com.example.model.LocalTrack
import com.example.model.PlaylistTrackEntry
import com.example.model.UserPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

object PlaylistsSerializer {

    const val VAULT_FILE_NAME = "miliop3_playlists_vault.json"

    fun toJsonArray(playlists: List<UserPlaylist>): JSONArray {
        val array = JSONArray()
        playlists.forEach { playlist ->
            val obj = JSONObject()
            obj.put("id", playlist.id)
            obj.put("name", playlist.name)
            obj.put("description", playlist.description)
            obj.put("createdAtEpochMs", playlist.createdAtEpochMs)
            obj.put("updatedAtEpochMs", playlist.updatedAtEpochMs)
            val entriesArray = JSONArray()
            playlist.entries.forEach { entry ->
                val eObj = JSONObject()
                eObj.put("trackId", entry.trackId)
                eObj.put("signature", entry.signature)
                entriesArray.put(eObj)
            }
            obj.put("entries", entriesArray)
            array.put(obj)
        }
        return array
    }

    fun toJson(playlists: List<UserPlaylist>): String {
        val root = JSONObject()
        root.put("app", "MilioP3 Player")
        root.put("schemaVersion", 1)
        root.put("updatedAtEpochMs", System.currentTimeMillis())
        root.put("playlists", toJsonArray(playlists))
        return root.toString(2)
    }

    fun fromJsonArray(array: JSONArray?): List<UserPlaylist> {
        if (array == null) return emptyList()
        val result = ArrayList<UserPlaylist>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val name = obj.optString("name").trim()
            if (id.isEmpty() || name.isEmpty()) continue
            val description = obj.optString("description").trim()
            val createdAt = obj.optLong("createdAtEpochMs", System.currentTimeMillis())
            val updatedAt = obj.optLong("updatedAtEpochMs", createdAt)
            val entriesArray = obj.optJSONArray("entries")
            val entries = ArrayList<PlaylistTrackEntry>()
            if (entriesArray != null) {
                for (j in 0 until entriesArray.length()) {
                    val eObj = entriesArray.optJSONObject(j) ?: continue
                    val trackId = eObj.optString("trackId").trim()
                    val signature = eObj.optString("signature").trim()
                    if (trackId.isNotEmpty() || signature.isNotEmpty()) {
                        entries.add(PlaylistTrackEntry(trackId = trackId, signature = signature))
                    }
                }
            }
            result.add(
                UserPlaylist(
                    id = id,
                    name = name,
                    description = description,
                    entries = entries,
                    createdAtEpochMs = createdAt,
                    updatedAtEpochMs = updatedAt
                )
            )
        }
        return result
    }

    fun fromJson(raw: String): List<UserPlaylist>? {
        if (raw.isBlank()) return null
        return runCatching {
            val trimmed = raw.trim()
            if (trimmed.startsWith("[")) {
                fromJsonArray(JSONArray(trimmed))
            } else {
                val root = JSONObject(trimmed)
                if (!root.has("playlists")) return@runCatching null
                fromJsonArray(root.optJSONArray("playlists"))
            }
        }.getOrNull()
    }

    fun merge(primary: List<UserPlaylist>, incoming: List<UserPlaylist>): List<UserPlaylist> {
        if (primary.isEmpty()) return incoming
        if (incoming.isEmpty()) return primary
        val mergedById = LinkedHashMap<String, UserPlaylist>()
        primary.forEach { mergedById[it.id] = it }
        incoming.forEach { inc ->
            val existing = mergedById[inc.id]
            if (existing == null) {
                mergedById[inc.id] = inc
            } else if (inc.updatedAtEpochMs > existing.updatedAtEpochMs) {
                mergedById[inc.id] = inc
            } else if (existing.entries.isEmpty() && inc.entries.isNotEmpty()) {
                mergedById[inc.id] = existing.copy(entries = inc.entries)
            }
        }
        return mergedById.values.toList()
    }

    fun entryForTrack(track: LocalTrack): PlaylistTrackEntry {
        return PlaylistTrackEntry(
            trackId = track.id,
            signature = buildTrackFavoriteSignature(track)
        )
    }

    fun matchesTrack(entry: PlaylistTrackEntry, track: LocalTrack): Boolean {
        if (entry.trackId.isNotEmpty() && entry.trackId == track.id) return true
        if (entry.signature.isEmpty()) return false
        return entry.signature == buildTrackFavoriteSignature(track)
    }
}

class PlaylistsVault(private val context: Context) {

    private val vaultFile: File by lazy {
        File(context.filesDir, PlaylistsSerializer.VAULT_FILE_NAME)
    }

    suspend fun readInternalVault(): List<UserPlaylist>? = withContext(Dispatchers.IO) {
        if (!vaultFile.exists() || vaultFile.length() <= 0L) return@withContext null
        runCatching {
            PlaylistsSerializer.fromJson(vaultFile.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    suspend fun writeInternalVault(playlists: List<UserPlaylist>): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val json = PlaylistsSerializer.toJson(playlists)
            val parent = vaultFile.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }
            val tempFile = File(vaultFile.parentFile, "${vaultFile.name}.tmp")
            FileOutputStream(tempFile).use { fos ->
                fos.write(json.toByteArray(Charsets.UTF_8))
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            if (!tempFile.renameTo(vaultFile)) {
                tempFile.copyTo(vaultFile, overwrite = true)
                tempFile.delete()
            }
            true
        }.getOrDefault(false)
    }
}

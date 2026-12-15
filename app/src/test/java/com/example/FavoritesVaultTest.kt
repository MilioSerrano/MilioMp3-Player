package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.FavoritesSerializer
import com.example.data.FavoritesSnapshot
import com.example.data.FavoritesVault
import com.example.data.PlaylistsSerializer
import com.example.data.PlaylistsVault
import com.example.data.buildTrackFavoriteSignature
import com.example.model.LibraryFilterTab
import com.example.model.LocalTrack
import com.example.model.PlaylistSortOrder
import com.example.model.PlaylistTrackEntry
import com.example.model.UserPlaylist
import com.example.viewmodel.PlayerUiState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FavoritesVaultTest {

    private fun sampleTrack(
        id: String,
        artist: String = "Iron Maiden",
        album: String = "Powerslave",
        title: String = "Aces High",
        year: Int = 1984,
        fileName: String = "01 - Aces High.mp3"
    ): LocalTrack {
        return LocalTrack(
            id = id,
            streamToken = "tok_${id.hashCode()}",
            uri = Uri.parse(id),
            title = title,
            artist = artist,
            album = album,
            year = year,
            trackNumber = 1,
            durationMs = 271_000L,
            bitrateKbps = 320,
            mimeType = "audio/mpeg",
            fileSizeBytes = 10_000_000L,
            fileName = fileName
        )
    }

    @Test
    fun `serializer round-trip preserves artists albums track signatures and ids`() {
        val original = FavoritesSnapshot(
            schemaVersion = 1,
            updatedAtEpochMs = 1_735_000_000_000L,
            artistKeys = setOf("iron maiden", "judas priest"),
            albumKeys = setOf("powerslave", "painkiller"),
            trackIds = setOf("nas://repo1/music/aces_high.mp3"),
            trackSignatures = setOf("meta::iron maiden|powerslave|aces high")
        )

        val json = FavoritesSerializer.toJson(original)
        val restored = FavoritesSerializer.fromJson(json)

        assertNotNull(restored)
        assertEquals(original.artistKeys, restored!!.artistKeys)
        assertEquals(original.albumKeys, restored.albumKeys)
        assertEquals(original.trackIds, restored.trackIds)
        assertEquals(original.trackSignatures, restored.trackSignatures)
    }

    @Test
    fun `merge never drops existing favourites when restoring a backup`() {
        val existing = FavoritesSnapshot(
            artistKeys = setOf("iron maiden"),
            albumKeys = setOf("powerslave"),
            trackIds = setOf("id_1"),
            trackSignatures = setOf("meta::iron maiden|powerslave|aces high")
        )
        val incoming = FavoritesSnapshot(
            artistKeys = setOf("metallica"),
            albumKeys = setOf("master of puppets"),
            trackIds = setOf("id_2"),
            trackSignatures = setOf("meta::metallica|master of puppets|battery")
        )

        val merged = FavoritesSerializer.merge(existing, incoming)
        assertEquals(setOf("iron maiden", "metallica"), merged.artistKeys)
        assertEquals(setOf("powerslave", "master of puppets"), merged.albumKeys)
        assertEquals(setOf("id_1", "id_2"), merged.trackIds)
        assertEquals(
            setOf(
                "meta::iron maiden|powerslave|aces high",
                "meta::metallica|master of puppets|battery"
            ),
            merged.trackSignatures
        )
    }

    @Test
    fun `portable track signature keeps track favourited when URI or NAS repo changes`() {
        val oldNasTrack = sampleTrack(id = "nas://old-uuid/music/Iron Maiden/Powerslave/01 - Aces High.mp3")
        val signature = buildTrackFavoriteSignature(oldNasTrack)

        val reinstalledLocalTrack = sampleTrack(
            id = "content://com.android.externalstorage.documents/tree/primary/document/AcesHigh.mp3"
        )
        val otherTrack = sampleTrack(
            id = "content://other/track.mp3",
            title = "2 Minutes to Midnight"
        )

        val uiState = PlayerUiState(
            tracks = listOf(reinstalledLocalTrack, otherTrack),
            filterTab = LibraryFilterTab.TRACKS,
            showFavoritesOnly = true,
            favoriteTrackIds = setOf(oldNasTrack.id),
            favoriteTrackSignatures = setOf(signature)
        )

        assertTrue(uiState.isTrackFavorite(reinstalledLocalTrack))
        assertTrue(uiState.isFavoriteTrack(reinstalledLocalTrack.id))
        assertFalse(uiState.isTrackFavorite(otherTrack))
        assertEquals(listOf(reinstalledLocalTrack), uiState.filteredTracks)
    }

    @Test
    fun `atomic internal vault persists and reloads snapshot cleanly`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vault = FavoritesVault(context)
        val snapshot = FavoritesSnapshot(
            artistKeys = setOf("iron maiden"),
            albumKeys = setOf("somewhere in time"),
            trackIds = setOf("content://track/1"),
            trackSignatures = setOf("meta::iron maiden|somewhere in time|wasted years")
        )

        assertTrue(vault.writeInternalVault(snapshot))
        val reloaded = vault.readInternalVault()
        assertNotNull(reloaded)
        assertEquals(snapshot.artistKeys, reloaded!!.artistKeys)
        assertEquals(snapshot.albumKeys, reloaded.albumKeys)
        assertEquals(snapshot.trackIds, reloaded.trackIds)
        assertEquals(snapshot.trackSignatures, reloaded.trackSignatures)
    }

    @Test
    fun `playlists vault persists merges and resolves portable track signatures`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vault = PlaylistsVault(context)

        val oldTrack = sampleTrack(id = "nas://old/aces.mp3", year = 1984)
        val newTrack = sampleTrack(id = "content://local/aces.mp3", year = 1984)
        val playlist = UserPlaylist(
            id = "pl_1",
            name = "80s Metal",
            description = "Classic riffs",
            entries = listOf(PlaylistsSerializer.entryForTrack(oldTrack)),
            createdAtEpochMs = 1_000L,
            updatedAtEpochMs = 2_000L
        )

        assertTrue(vault.writeInternalVault(listOf(playlist)))
        val reloaded = vault.readInternalVault()
        assertNotNull(reloaded)
        val restoredList = reloaded!!
        assertEquals(1, restoredList.size)
        assertEquals("80s Metal", restoredList.first().name)
        assertEquals("Classic riffs", restoredList.first().description)

        val uiState = PlayerUiState(
            tracks = listOf(newTrack),
            playlists = restoredList
        )
        assertEquals(listOf(newTrack), uiState.resolvePlaylistTracks(restoredList.first()))
    }

    @Test
    fun `playlists sort alphabetically and by release year`() {
        val track1980 = sampleTrack(id = "t1", title = "Prowler", album = "Iron Maiden", year = 1980)
        val track1990 = sampleTrack(id = "t2", title = "Painkiller", artist = "Judas Priest", album = "Painkiller", year = 1990)

        val zetaClassic = UserPlaylist(
            id = "pl_z",
            name = "Zeta Classics",
            entries = listOf(PlaylistTrackEntry(track1980.id, buildTrackFavoriteSignature(track1980)))
        )
        val alphaModern = UserPlaylist(
            id = "pl_a",
            name = "Alpha Thunder",
            entries = listOf(PlaylistTrackEntry(track1990.id, buildTrackFavoriteSignature(track1990)))
        )

        val azState = PlayerUiState(
            tracks = listOf(track1980, track1990),
            playlists = listOf(zetaClassic, alphaModern),
            playlistSortOrder = PlaylistSortOrder.NAME_AZ
        )
        assertEquals(listOf("pl_a", "pl_z"), azState.sortedPlaylists.map { it.id })

        val yearState = azState.copy(playlistSortOrder = PlaylistSortOrder.YEAR)
        assertEquals(listOf("pl_z", "pl_a"), yearState.sortedPlaylists.map { it.id })
    }
}

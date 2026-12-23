package com.jecfalo.music.home

import com.jecfalo.music.library.model.Artist
import com.jecfalo.music.library.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentCarouselBuilderTest {

    private fun song(id: Long, artist: String, album: String) = Song(
        id = id,
        title = "Song $id",
        artist = artist,
        album = album,
        durationMs = 180_000L,
        dataPath = "/music/$id.flac",
        albumId = id,
        albumArtist = artist
    )

    @Test
    fun capsAt4x4GridAndInterleavesSongsWithUniqueArtists() {
        val recentSongs = (1..20).map { i ->
            song(i.toLong(), artist = "Artist ${i % 6}", album = "Album ${i % 6}")
        }
        val catalog = (0 until 6).map { Artist(name = "Artist $it", songCount = 5, albumId = it.toLong()) }
        val owners = recentSongs.associate { it.album to it.artist }

        val items = buildRecentCarouselItems(
            recentlyPlayedSongs = recentSongs,
            artistCatalog = catalog,
            albumOwners = owners
        )

        assertEquals(16, items.size)
        val artistEntries = items.filterIsInstance<RecentCarouselItem.ArtistEntry>()
        assertTrue(artistEntries.isNotEmpty())
        assertEquals(artistEntries.size, artistEntries.map { it.artist.name }.toSet().size)
        // First column: 3 songs + 1 artist
        assertTrue(items[0] is RecentCarouselItem.SongEntry)
        assertTrue(items[1] is RecentCarouselItem.SongEntry)
        assertTrue(items[2] is RecentCarouselItem.SongEntry)
        assertTrue(items[3] is RecentCarouselItem.ArtistEntry)
    }

    @Test
    fun handlesSmallHistoryWithoutDuplicatesOrCrash() {
        val recentSongs = listOf(
            song(1L, artist = "Pablo Alborán", album = "Terral"),
            song(2L, artist = "Pablo Alboran", album = "Prometo")
        )
        val catalog = listOf(Artist(name = "Pablo Alborán", songCount = 2, albumId = 1L))
        val owners = mapOf("Terral" to "Pablo Alborán", "Prometo" to "Pablo Alborán")

        val items = buildRecentCarouselItems(recentSongs, catalog, owners)
        assertEquals(3, items.size)
        assertEquals(2, items.filterIsInstance<RecentCarouselItem.SongEntry>().size)
        val artists = items.filterIsInstance<RecentCarouselItem.ArtistEntry>()
        assertEquals(1, artists.size)
        assertEquals("Pablo Alborán", artists.first().artist.name)
    }
}

package com.jecfalo.music.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryNavigationHistoryTest {

    @Test
    fun albumDetailBackReturnsToAlbumsPreservingScrollAndRejectsStaleSave() {
        val history = LibraryNavigationHistory(LibraryFilter.Albums)
        val albumsKey = LibraryNavigationHistory.scrollKeyFor(LibraryFilter.Albums)
        val albumDetail = LibraryFilter.ByAlbum("00:00")
        val albumKey = LibraryNavigationHistory.scrollKeyFor(albumDetail)

        history.saveScrollPosition(albumsKey, index = 12, offset = 45)
        history.push(albumDetail)
        history.saveScrollPosition(albumKey, index = 4, offset = 20)

        assertTrue(history.canNavigateBack())
        val popped = history.pop()
        assertEquals(LibraryFilter.Albums, popped)
        assertEquals(ScrollPosition(12, 45), history.getScrollPosition(albumsKey))
        assertEquals(ScrollPosition(0, 0), history.getScrollPosition(albumKey))

        // Simulate DisposableEffect.onDispose firing after pop for the closed detail screen
        history.saveScrollPosition(albumKey, index = 4, offset = 20)
        assertEquals(ScrollPosition(0, 0), history.getScrollPosition(albumKey))
        assertFalse(history.canNavigateBack())
        assertNull(history.pop())
    }

    @Test
    fun artistsToArtistToAlbumBackStackRestoresBothScrollAxes() {
        val history = LibraryNavigationHistory(LibraryFilter.Artists)
        val artistsKey = LibraryNavigationHistory.scrollKeyFor(LibraryFilter.Artists)
        val artistFilter = LibraryFilter.ByArtist("Ricardo Arjona")
        val artistKey = LibraryNavigationHistory.scrollKeyFor(artistFilter)
        val artistAlbumsRowKey = LibraryNavigationHistory.artistAlbumsRowScrollKey("Ricardo Arjona")
        val albumFilter = LibraryFilter.ByAlbum("SECO")
        val albumKey = LibraryNavigationHistory.scrollKeyFor(albumFilter)

        history.saveScrollPosition(artistsKey, index = 25, offset = 10)
        history.push(artistFilter)
        history.saveScrollPosition(artistKey, index = 3, offset = 120)
        history.saveScrollPosition(artistAlbumsRowKey, index = 2, offset = 60)

        history.push(albumFilter)
        history.saveScrollPosition(albumKey, index = 5, offset = 30)

        // Back from Album returns to Artist with vertical AND horizontal row scroll intact
        assertEquals(artistFilter, history.pop())
        assertEquals(ScrollPosition(3, 120), history.getScrollPosition(artistKey))
        assertEquals(ScrollPosition(2, 60), history.getScrollPosition(artistAlbumsRowKey))
        assertEquals(ScrollPosition(0, 0), history.getScrollPosition(albumKey))

        // Back from Artist returns to Artists with scroll intact
        assertEquals(LibraryFilter.Artists, history.pop())
        assertEquals(ScrollPosition(25, 10), history.getScrollPosition(artistsKey))
        assertEquals(ScrollPosition(0, 0), history.getScrollPosition(artistKey))
        assertEquals(ScrollPosition(0, 0), history.getScrollPosition(artistAlbumsRowKey))
    }

    @Test
    fun homeAndFavoritesOriginsArePreservedOnBack() {
        val history = LibraryNavigationHistory(LibraryFilter.AllSongs)
        history.push(LibraryFilter.ByAlbum("11 RAZONES"))
        assertEquals(LibraryFilter.AllSongs, history.pop())

        history.selectRoot(LibraryFilter.Favorites)
        history.push(LibraryFilter.ByArtist("Aitana"))
        assertEquals(LibraryFilter.Favorites, history.pop())
    }

    @Test
    fun selectRootClearsDetailStackAndDetailScrollWhileKeepingRootScrolls() {
        val history = LibraryNavigationHistory(LibraryFilter.Albums)
        val albumsKey = LibraryNavigationHistory.scrollKeyFor(LibraryFilter.Albums)
        val artistsKey = LibraryNavigationHistory.scrollKeyFor(LibraryFilter.Artists)
        val albumFilter = LibraryFilter.ByAlbum("Negro")
        val albumKey = LibraryNavigationHistory.scrollKeyFor(albumFilter)

        history.saveScrollPosition(albumsKey, index = 18, offset = 88)
        history.saveScrollPosition(artistsKey, index = 7, offset = 15)
        history.push(albumFilter)
        history.saveScrollPosition(albumKey, index = 9, offset = 5)

        history.selectRoot(LibraryFilter.Artists)
        assertFalse(history.canNavigateBack())
        assertEquals(ScrollPosition(18, 88), history.getScrollPosition(albumsKey))
        assertEquals(ScrollPosition(7, 15), history.getScrollPosition(artistsKey))
        assertEquals(ScrollPosition(0, 0), history.getScrollPosition(albumKey))
    }

    @Test
    fun inicioToSongsListAndTopSongsReturnsToInicio() {
        val history = LibraryNavigationHistory(LibraryFilter.AllSongs)
        history.push(LibraryFilter.SongsList)
        assertEquals(LibraryFilter.AllSongs, history.pop())

        history.push(LibraryFilter.TopSongs)
        assertEquals(LibraryFilter.AllSongs, history.pop())
    }
}

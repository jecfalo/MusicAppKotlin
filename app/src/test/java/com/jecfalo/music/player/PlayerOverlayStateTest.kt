package com.jecfalo.music.player

import androidx.media3.common.Player
import com.jecfalo.music.library.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerOverlayStateTest {

    private fun song(id: Long, title: String = "Song $id", isFavorite: Boolean = false) = Song(
        id = id,
        title = title,
        artist = "Artist $id",
        album = "Album $id",
        durationMs = 180_000L,
        dataPath = "/music/$id.flac",
        albumId = id,
        isFavorite = isFavorite
    )

    @Test
    fun openForPlaybackOpensSynchronouslyAndRejectsDuplicateLaunches() {
        val initial = PlayerOverlayState()
        val firstSong = song(1L)
        val secondSong = song(2L)

        val (opened, firstAccepted) = initial.openForPlayback(firstSong, currentMediaId = null)
        assertTrue(firstAccepted)
        assertTrue(opened.isOpen)
        assertEquals(1L, opened.pendingSongId)
        assertEquals(firstSong, opened.pendingSong)
        assertEquals(1L, opened.launchId)

        val (duplicateAttempt, secondAccepted) = opened.openForPlayback(secondSong, currentMediaId = null)
        assertFalse(secondAccepted)
        assertEquals(opened, duplicateAttempt)
        assertEquals(1L, duplicateAttempt.launchId)
        assertEquals(firstSong, duplicateAttempt.pendingSong)
    }

    @Test
    fun dismissClosesInOneShotIsIdempotentAndAllowsReopen() {
        val (opened, _) = PlayerOverlayState().openForPlayback(song(1L), currentMediaId = null)

        val closed = opened.dismiss()
        assertFalse(closed.isOpen)

        val closedAgain = closed.dismiss()
        assertEquals(closed, closedAgain)

        val (reopened, accepted) = closed.openForPlayback(song(2L), currentMediaId = "1")
        assertTrue(accepted)
        assertTrue(reopened.isOpen)
        assertEquals(2L, reopened.pendingSongId)
        assertEquals(2L, reopened.launchId)
    }

    @Test
    fun onMediaIdUpdatedClearsPendingOnlyForNewTrackAndIgnoresStalePreLaunchId() {
        val (fromNull, _) = PlayerOverlayState().openForPlayback(song(10L), currentMediaId = null)
        assertEquals(fromNull, fromNull.onMediaIdUpdated(null))
        val clearedFromNull = fromNull.onMediaIdUpdated("10")
        assertNull(clearedFromNull.pendingSongId)
        assertNull(clearedFromNull.pendingSong)
        assertNull(clearedFromNull.preLaunchMediaId)

        val (replacing, _) = PlayerOverlayState().openForPlayback(song(20L), currentMediaId = "10")
        // Stale pre-launch track id must not clear pending state
        val stillPending = replacing.onMediaIdUpdated("10")
        assertEquals(20L, stillPending.pendingSongId)
        assertNotNull(stillPending.pendingSong)

        val clearedByTarget = replacing.onMediaIdUpdated("20")
        assertNull(clearedByTarget.pendingSongId)
        assertNull(clearedByTarget.pendingSong)

        // Any other new media id (e.g., auto-skipped track) also clears pending
        val clearedByDifferent = replacing.onMediaIdUpdated("21")
        assertNull(clearedByDifferent.pendingSongId)
        assertNull(clearedByDifferent.pendingSong)
    }

    @Test
    fun resolveDisplayedSongPrefersPendingWithLiveFavoriteThenFallsBackToCurrentMediaId() {
        val song1 = song(1L, isFavorite = false)
        val song2 = song(2L, isFavorite = false)
        val (opened, _) = PlayerOverlayState().openForPlayback(song1, currentMediaId = "2")

        val displayedPending = opened.resolveDisplayedSong(
            currentMediaId = "2",
            currentPlaylist = listOf(song1, song2),
            songsById = mapOf(1L to song1, 2L to song2),
            favoriteIds = setOf(1L)
        )
        assertEquals(1L, displayedPending?.id)
        assertEquals(true, displayedPending?.isFavorite)

        val cleared = opened.onMediaIdUpdated("1")
        val displayedCurrent = cleared.resolveDisplayedSong(
            currentMediaId = "2",
            currentPlaylist = listOf(song1, song2),
            songsById = mapOf(1L to song1, 2L to song2),
            favoriteIds = setOf(2L)
        )
        assertEquals(2L, displayedCurrent?.id)
        assertEquals(true, displayedCurrent?.isFavorite)
    }

    @Test
    fun openExistingRequiresCurrentMediaIdAndIgnoresWhenOpen() {
        val initial = PlayerOverlayState()
        assertEquals(initial, initial.openExisting(null))

        val opened = initial.openExisting("42")
        assertTrue(opened.isOpen)
        assertNull(opened.pendingSongId)

        assertEquals(opened, opened.openExisting("99"))
    }

    @Test
    fun onPlaybackLaunchFailedClosesOnlyMatchingLaunchWithNoActiveMedia() {
        val (opened, _) = PlayerOverlayState().openForPlayback(song(1L), currentMediaId = null)

        // Wrong launchId does nothing
        assertEquals(opened, opened.onPlaybackLaunchFailed(failedLaunchId = 999L, currentMediaId = null))

        // Active media present does nothing
        assertEquals(opened, opened.onPlaybackLaunchFailed(failedLaunchId = opened.launchId, currentMediaId = "1"))

        val failed = opened.onPlaybackLaunchFailed(failedLaunchId = opened.launchId, currentMediaId = null)
        assertFalse(failed.isOpen)
        assertNull(failed.pendingSongId)
        assertNull(failed.pendingSong)
    }

    @Test
    fun computeEffectiveIsPlayingHandlesBufferingAndPausedStates() {
        assertTrue(computeEffectiveIsPlaying(isPlaying = true, playWhenReady = false, playbackState = Player.STATE_READY))
        assertTrue(computeEffectiveIsPlaying(isPlaying = false, playWhenReady = true, playbackState = Player.STATE_BUFFERING))
        assertFalse(computeEffectiveIsPlaying(isPlaying = false, playWhenReady = false, playbackState = Player.STATE_BUFFERING))
        assertFalse(computeEffectiveIsPlaying(isPlaying = false, playWhenReady = true, playbackState = Player.STATE_IDLE))
        assertFalse(computeEffectiveIsPlaying(isPlaying = false, playWhenReady = true, playbackState = Player.STATE_ENDED))
        assertFalse(computeEffectiveIsPlaying(isPlaying = false, playWhenReady = false, playbackState = Player.STATE_READY))
    }
}

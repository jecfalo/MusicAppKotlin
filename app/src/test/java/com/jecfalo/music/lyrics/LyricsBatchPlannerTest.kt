package com.jecfalo.music.lyrics

import com.jecfalo.music.library.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsBatchPlannerTest {

    private fun song(id: Long) = Song(
        id = id,
        title = "Song $id",
        artist = "Artist",
        album = "Album",
        durationMs = 180_000L,
        dataPath = "/music/$id.flac"
    )

    @Test
    fun filterMissingSongsSkipsAlreadyDownloadedIds() {
        val songs = (1L..5L).map { song(it) }
        val existing = setOf(2L, 4L)
        val missing = LyricsBatchPlanner.filterMissingSongs(songs, existing)
        assertEquals(listOf(1L, 3L, 5L), missing.map { it.id })
    }

    @Test
    fun splitIntoBatchesUsesDefaultSizeTenAndHandlesEmptyList() {
        val songs = (1L..25L).map { song(it) }
        val batches = LyricsBatchPlanner.splitIntoBatches(songs)
        assertEquals(3, batches.size)
        assertEquals(10, batches[0].size)
        assertEquals(10, batches[1].size)
        assertEquals(5, batches[2].size)

        assertTrue(LyricsBatchPlanner.splitIntoBatches(emptyList()).isEmpty())
    }

    @Test
    fun computeRateLimitBackoffRespectsExponentialRetryAfterAndCap() {
        assertEquals(15_000L, LyricsBatchPlanner.computeRateLimitBackoffMs(consecutiveHits = 1))
        assertEquals(30_000L, LyricsBatchPlanner.computeRateLimitBackoffMs(consecutiveHits = 2))
        assertEquals(60_000L, LyricsBatchPlanner.computeRateLimitBackoffMs(consecutiveHits = 3))
        assertEquals(120_000L, LyricsBatchPlanner.computeRateLimitBackoffMs(consecutiveHits = 5))
        assertEquals(45_000L, LyricsBatchPlanner.computeRateLimitBackoffMs(consecutiveHits = 1, retryAfterSeconds = 45L))
        assertEquals(120_000L, LyricsBatchPlanner.computeRateLimitBackoffMs(consecutiveHits = 1, retryAfterSeconds = 300L))
        assertEquals(15_000L, LyricsBatchPlanner.computeRateLimitBackoffMs(consecutiveHits = 1, retryAfterSeconds = 2L))
    }
}

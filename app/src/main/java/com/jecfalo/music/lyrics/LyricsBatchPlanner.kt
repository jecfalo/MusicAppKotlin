package com.jecfalo.music.lyrics

import com.jecfalo.music.library.model.Song

object LyricsBatchPlanner {
    const val DEFAULT_BATCH_SIZE = 10
    const val INTER_ITEM_DELAY_MS = 1_200L
    const val INTER_BATCH_COOLDOWN_MS = 10_000L
    const val BASE_RATE_LIMIT_BACKOFF_MS = 15_000L
    const val MAX_RATE_LIMIT_BACKOFF_MS = 120_000L
    const val MAX_CONSECUTIVE_RATE_LIMITS = 3

    fun filterMissingSongs(
        allSongs: List<Song>,
        existingLyricSongIds: Set<Long>
    ): List<Song> {
        if (allSongs.isEmpty()) return emptyList()
        return allSongs.filter { it.id !in existingLyricSongIds }
    }

    fun splitIntoBatches(
        missingSongs: List<Song>,
        batchSize: Int = DEFAULT_BATCH_SIZE
    ): List<List<Song>> {
        if (missingSongs.isEmpty() || batchSize <= 0) return emptyList()
        return missingSongs.chunked(batchSize)
    }

    fun computeRateLimitBackoffMs(
        consecutiveHits: Int,
        retryAfterSeconds: Long? = null
    ): Long {
        if (retryAfterSeconds != null && retryAfterSeconds > 0L) {
            return (retryAfterSeconds * 1_000L)
                .coerceIn(BASE_RATE_LIMIT_BACKOFF_MS, MAX_RATE_LIMIT_BACKOFF_MS)
        }
        val exponent = (consecutiveHits - 1).coerceIn(0, 4)
        val backoff = BASE_RATE_LIMIT_BACKOFF_MS * (1L shl exponent)
        return backoff.coerceAtMost(MAX_RATE_LIMIT_BACKOFF_MS)
    }
}

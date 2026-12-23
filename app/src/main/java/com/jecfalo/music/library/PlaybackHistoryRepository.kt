package com.jecfalo.music.library

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Repositorio reactivo del historial de reproducción:
 * - [playCounts]: conteo de reproducciones calificadas (>= 80% de duración reproducida)
 * - [recentlyPlayedIds]: lista ordenada de más reciente a más antigua (sin duplicados, máx. 100)
 */
class PlaybackHistoryRepository internal constructor(
    private val prefs: SharedPreferences
) {
    private val lock = Any()
    private val _playCounts = MutableStateFlow(readPlayCounts())
    val playCounts: StateFlow<Map<Long, Int>> = _playCounts.asStateFlow()

    private val _recentlyPlayedIds = MutableStateFlow(readRecentlyPlayed())
    val recentlyPlayedIds: StateFlow<List<Long>> = _recentlyPlayedIds.asStateFlow()

    // Propiedad fuerte para evitar GC por WeakHashMap de SharedPreferences
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            KEY_PLAY_COUNTS -> _playCounts.value = readPlayCounts()
            KEY_RECENTLY_PLAYED -> _recentlyPlayedIds.value = readRecentlyPlayed()
            null -> {
                _playCounts.value = readPlayCounts()
                _recentlyPlayedIds.value = readRecentlyPlayed()
            }
        }
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
    }

    fun recordRecentlyPlayed(songId: Long) {
        synchronized(lock) {
            val updated = buildUpdatedRecentList(readRecentlyPlayed(), songId)
            prefs.edit()
                .putString(KEY_RECENTLY_PLAYED, updated.joinToString(","))
                .apply()
            _recentlyPlayedIds.value = updated
        }
    }

    fun recordQualifiedPlay(songId: Long) {
        synchronized(lock) {
            val counts = readPlayCounts().toMutableMap()
            counts[songId] = (counts[songId] ?: 0) + 1
            val updatedRecent = buildUpdatedRecentList(readRecentlyPlayed(), songId)

            val serializedCounts = counts.entries.joinToString(",") { (id, count) -> "$id:$count" }
            prefs.edit()
                .putString(KEY_PLAY_COUNTS, serializedCounts)
                .putString(KEY_RECENTLY_PLAYED, updatedRecent.joinToString(","))
                .apply()

            _playCounts.value = counts.toMap()
            _recentlyPlayedIds.value = updatedRecent
        }
    }

    private fun buildUpdatedRecentList(current: List<Long>, songId: Long): List<Long> {
        val result = ArrayList<Long>((current.size + 1).coerceAtMost(MAX_RECENT_ITEMS))
        result.add(songId)
        for (id in current) {
            if (id != songId) {
                result.add(id)
                if (result.size >= MAX_RECENT_ITEMS) break
            }
        }
        return result
    }

    private fun readPlayCounts(): Map<Long, Int> {
        val raw = try {
            prefs.getString(KEY_PLAY_COUNTS, null).orEmpty()
        } catch (_: ClassCastException) {
            ""
        }
        if (raw.isBlank()) return emptyMap()
        val result = LinkedHashMap<Long, Int>()
        for (entry in raw.split(",")) {
            val parts = entry.split(":")
            if (parts.size == 2) {
                val id = parts[0].trim().toLongOrNull()
                val count = parts[1].trim().toIntOrNull()
                if (id != null && count != null && count > 0) {
                    result[id] = count
                }
            }
        }
        return result
    }

    private fun readRecentlyPlayed(): List<Long> {
        val raw = try {
            prefs.getString(KEY_RECENTLY_PLAYED, null).orEmpty()
        } catch (_: ClassCastException) {
            ""
        }
        if (raw.isBlank()) return emptyList()
        val seen = LinkedHashSet<Long>()
        for (token in raw.split(",")) {
            val id = token.trim().toLongOrNull()
            if (id != null) {
                seen.add(id)
                if (seen.size >= MAX_RECENT_ITEMS) break
            }
        }
        return seen.toList()
    }

    companion object {
        const val PREFS_NAME = "music_playback_history"
        const val KEY_PLAY_COUNTS = "play_counts_v1"
        const val KEY_RECENTLY_PLAYED = "recently_played_v1"
        const val MAX_RECENT_ITEMS = 100

        fun hasReachedQualifiedThreshold(accumulatedPlayedMs: Long, durationMs: Long): Boolean {
            return durationMs > 0L && accumulatedPlayedMs >= (durationMs * 0.80).toLong()
        }

        @Volatile
        private var instance: PlaybackHistoryRepository? = null

        fun getInstance(context: Context): PlaybackHistoryRepository {
            return instance ?: synchronized(this) {
                instance ?: PlaybackHistoryRepository(
                    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                ).also { instance = it }
            }
        }
    }
}

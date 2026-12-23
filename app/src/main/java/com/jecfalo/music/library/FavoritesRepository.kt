package com.jecfalo.music.library

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Fuente única de verdad reactiva para las canciones favoritas compartida entre
 * [LibraryViewModel] y [com.jecfalo.music.player.PlaybackService].
 */
class FavoritesRepository internal constructor(
    private val prefs: SharedPreferences
) {
    private val lock = Any()
    private val _favoriteIds = MutableStateFlow(readFavoritesFromPrefs())
    val favoriteIds: StateFlow<Set<Long>> = _favoriteIds.asStateFlow()

    // Se mantiene como propiedad fuerte porque Android registra listeners en un WeakHashMap.
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == KEY_FAV_IDS) {
            _favoriteIds.value = readFavoritesFromPrefs()
        }
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
    }

    private fun readFavoritesFromPrefs(): Set<Long> {
        return try {
            prefs.getStringSet(KEY_FAV_IDS, emptySet())
                ?.toList()
                ?.mapNotNull { it.toLongOrNull() }
                ?.toSet()
                ?: emptySet()
        } catch (_: ClassCastException) {
            emptySet()
        }
    }

    fun isFavorite(songId: Long): Boolean = _favoriteIds.value.contains(songId)

    fun isFavorite(mediaId: String?): Boolean =
        mediaId?.toLongOrNull()?.let { isFavorite(it) } ?: false

    fun toggleFavorite(songId: Long): Boolean {
        synchronized(lock) {
            val updated = readFavoritesFromPrefs().toMutableSet()
            val added = if (updated.contains(songId)) {
                updated.remove(songId)
                false
            } else {
                updated.add(songId)
                true
            }
            prefs.edit()
                .putStringSet(KEY_FAV_IDS, HashSet(updated.map { it.toString() }))
                .apply()
            _favoriteIds.value = updated.toSet()
            return added
        }
    }

    fun toggleFavorite(mediaId: String?): Boolean {
        val songId = mediaId?.toLongOrNull() ?: return false
        return toggleFavorite(songId)
    }

    companion object {
        const val PREFS_NAME = "music_favorites"
        const val KEY_FAV_IDS = "fav_ids"

        @Volatile
        private var instance: FavoritesRepository? = null

        fun getInstance(context: Context): FavoritesRepository {
            return instance ?: synchronized(this) {
                instance ?: FavoritesRepository(
                    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                ).also { instance = it }
            }
        }
    }
}

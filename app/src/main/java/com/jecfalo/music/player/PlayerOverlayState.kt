package com.jecfalo.music.player

import com.jecfalo.music.library.model.Song

/**
 * Estado único del overlay del reproductor para garantizar:
 * - Apertura inmediata (sincrónica) antes de cargar los MediaItems en IO.
 * - Prevención de reentradas/doble lanzamiento mientras ya está abierto.
 * - Cierre en un solo toque atrás o botón de colapsar sin duplicados en back stack.
 */
data class PlayerOverlayState(
    val isOpen: Boolean = false,
    val pendingSongId: Long? = null,
    val pendingSong: Song? = null,
    val preLaunchMediaId: String? = null,
    val launchId: Long = 0L
) {
    fun openForPlayback(song: Song, currentMediaId: String?): Pair<PlayerOverlayState, Boolean> {
        if (isOpen) {
            return this to false
        }
        return copy(
            isOpen = true,
            pendingSongId = song.id,
            pendingSong = song,
            preLaunchMediaId = currentMediaId,
            launchId = launchId + 1L
        ) to true
    }

    fun openExisting(currentMediaId: String?): PlayerOverlayState {
        if (isOpen || currentMediaId == null) {
            return this
        }
        return copy(
            isOpen = true,
            pendingSongId = null,
            pendingSong = null,
            preLaunchMediaId = null
        )
    }

    fun dismiss(): PlayerOverlayState {
        if (!isOpen) {
            return this
        }
        return copy(isOpen = false)
    }

    fun onMediaIdUpdated(currentMediaId: String?): PlayerOverlayState {
        if (pendingSongId == null) {
            return this
        }
        if (currentMediaId != null &&
            (currentMediaId == pendingSongId.toString() || currentMediaId != preLaunchMediaId)
        ) {
            return copy(
                pendingSongId = null,
                pendingSong = null,
                preLaunchMediaId = null
            )
        }
        return this
    }

    fun onPlaybackLaunchFailed(failedLaunchId: Long, currentMediaId: String?): PlayerOverlayState {
        if (launchId == failedLaunchId && pendingSongId != null && currentMediaId == null) {
            return copy(
                isOpen = false,
                pendingSongId = null,
                pendingSong = null,
                preLaunchMediaId = null
            )
        }
        return this
    }

    fun resolveDisplayedSong(
        currentMediaId: String?,
        currentPlaylist: List<Song>,
        songsById: Map<Long, Song>,
        favoriteIds: Set<Long>
    ): Song? {
        pendingSong?.let { pending ->
            val isFav = favoriteIds.contains(pending.id)
            return if (pending.isFavorite == isFav) pending else pending.copy(isFavorite = isFav)
        }
        val songId = currentMediaId?.toLongOrNull() ?: return null
        val baseSong = songsById[songId] ?: currentPlaylist.find { it.id == songId } ?: return null
        val isFav = favoriteIds.contains(songId)
        return if (baseSong.isFavorite == isFav) baseSong else baseSong.copy(isFavorite = isFav)
    }
}

package com.jecfalo.music.library

import com.jecfalo.music.library.model.Album
import com.jecfalo.music.library.model.Artist
import com.jecfalo.music.library.model.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

class LibraryRepository {
    // Dummy Data source for now
    private val allSongs = listOf(
        Song(1, "Hotel California", "Eagles", "Hotel California", 390000, "/storage/emulated/0/Music/hotel_california.flac", isHiRes = true, isFavorite = true),
        Song(2, "Stairway to Heaven", "Led Zeppelin", "Led Zeppelin IV", 482000, "/storage/emulated/0/Music/stairway.flac", isHiRes = true, isFavorite = false),
        Song(3, "Bohemian Rhapsody", "Queen", "A Night at the Opera", 354000, "/storage/emulated/0/Music/bohemian.flac", isHiRes = false, isFavorite = true)
    )

    fun getSongs(): Flow<List<Song>> = flow {
        emit(allSongs)
    }

    fun getFavorites(): Flow<List<Song>> = flow {
        emit(allSongs.filter { it.isFavorite })
    }

    fun getArtists(): Flow<List<Artist>> = flow {
        emit(allSongs.groupBy { it.artist }.map { Artist(it.key, it.value.size) })
    }

    fun getAlbums(): Flow<List<Album>> = flow {
        emit(allSongs.groupBy { it.album }.map { Album(it.key, it.value.first().artist) })
    }
}

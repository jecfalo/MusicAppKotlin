package com.jecfalo.music.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jecfalo.music.library.model.Album
import com.jecfalo.music.library.model.Artist
import com.jecfalo.music.library.model.Song
import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val scanner = MediaStoreScanner(application)
    private val prefs: SharedPreferences = application.getSharedPreferences("music_favorites", Context.MODE_PRIVATE)

    private val _allSongs = MutableStateFlow<List<Song>>(emptyList())
    
    // Read favorites from SharedPreferences
    private val _favorites = MutableStateFlow<Set<Long>>(
        prefs.getStringSet("fav_ids", emptySet())?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet()
    )

    private val _currentFilter = MutableStateFlow<LibraryFilter>(LibraryFilter.AllSongs)
    val currentFilter: StateFlow<LibraryFilter> = _currentFilter.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()
    
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    // Derived: list of unique albums
    val albums: StateFlow<List<Album>> = combine(_allSongs, _searchQuery) { allSongs, query ->
        allSongs.groupBy { it.album }.map { (albumName, songs) ->
            Album(
                title = albumName,
                artist = songs.first().artist,
                albumId = songs.first().albumId
            )
        }.filter { it.title.contains(query, ignoreCase = true) || it.artist.contains(query, ignoreCase = true) }
         .sortedBy { it.title }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // Derived: list of unique artists
    val artists: StateFlow<List<Artist>> = combine(_allSongs, _searchQuery) { allSongs, query ->
        allSongs.groupBy { it.artist }.map { (artistName, songs) ->
            Artist(
                name = artistName,
                songCount = songs.size,
                albumId = songs.first().albumId
            )
        }.filter { it.name.contains(query, ignoreCase = true) }
         .sortedBy { it.name }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // Combined Flow: local songs + favorites
    private val songsWithFavorites = combine(_allSongs, _favorites) { songs, favorites ->
        songs.map { song ->
            song.copy(isFavorite = favorites.contains(song.id))
        }
    }

    // Filtered songs based on current filter
    val songs: StateFlow<List<Song>> = combine(songsWithFavorites, _currentFilter, _searchQuery) { allSongsWithFavs, filter, query ->
        val filtered = when (filter) {
            is LibraryFilter.AllSongs -> allSongsWithFavs
            is LibraryFilter.Favorites -> allSongsWithFavs.filter { it.isFavorite }
            is LibraryFilter.ByArtist -> allSongsWithFavs.filter { it.artist == filter.artistName }
            is LibraryFilter.ByAlbum -> allSongsWithFavs.filter { it.album == filter.albumName }
            is LibraryFilter.Albums -> allSongsWithFavs
            is LibraryFilter.Artists -> allSongsWithFavs
        }
        if (query.isBlank()) filtered else filtered.filter { 
            it.title.contains(query, ignoreCase = true) || 
            it.artist.contains(query, ignoreCase = true) || 
            it.album.contains(query, ignoreCase = true) 
        }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun loadLocalMusic() {
        viewModelScope.launch {
            _isLoading.value = true
            val localSongs = scanner.scanLocalAudioFiles()
            _allSongs.value = localSongs
            _isLoading.value = false
        }
    }

    fun setFilter(filter: LibraryFilter) {
        _currentFilter.value = filter
    }

    fun toggleFavorite(songId: Long) {
        val currentFavs = _favorites.value.toMutableSet()
        if (currentFavs.contains(songId)) {
            currentFavs.remove(songId)
        } else {
            currentFavs.add(songId)
        }
        
        prefs.edit().putStringSet("fav_ids", currentFavs.map { it.toString() }.toSet()).apply()
        _favorites.value = currentFavs
    }

    private val _isDownloadingCovers = MutableStateFlow(false)
    val isDownloadingCovers: StateFlow<Boolean> = _isDownloadingCovers.asStateFlow()

    private val _downloadProgress = MutableStateFlow(0f)
    val downloadProgress: StateFlow<Float> = _downloadProgress.asStateFlow()

    fun downloadAllMissingCovers(context: Context) {
        if (_isDownloadingCovers.value) return
        viewModelScope.launch {
            _isDownloadingCovers.value = true
            _downloadProgress.value = 0f
            val uniqueAlbums = albums.value
            val allSongsList = _allSongs.value
            AlbumArtDownloader.downloadMissingCovers(context, uniqueAlbums, allSongsList) { processed, total ->
                _downloadProgress.value = if (total > 0) processed.toFloat() / total.toFloat() else 1f
            }
            _isDownloadingCovers.value = false
        }
    }

    // Lyrics Sync State
    private val _isSyncingLyrics = MutableStateFlow(false)
    val isSyncingLyrics: StateFlow<Boolean> = _isSyncingLyrics.asStateFlow()

    private val _syncProgress = MutableStateFlow(0)
    val syncProgress: StateFlow<Int> = _syncProgress.asStateFlow()

    private val _syncTotal = MutableStateFlow(0)
    val syncTotal: StateFlow<Int> = _syncTotal.asStateFlow()

    fun syncAllLyrics() {
        if (_isSyncingLyrics.value) return
        
        viewModelScope.launch {
            _isSyncingLyrics.value = true
            val repository = com.jecfalo.music.lyrics.LyricsRepository(getApplication())
            val allLocalSongs = _allSongs.value
            _syncTotal.value = allLocalSongs.size
            _syncProgress.value = 0

            for (song in allLocalSongs) {
                if (!repository.hasLyrics(song.id)) {
                    val fetched = com.jecfalo.music.lyrics.LrcApiClient.fetchSyncedLyrics(song.title, song.artist, song.album)
                    if (fetched != null) {
                        repository.saveLyrics(song.id, fetched)
                    }
                    // Breve pausa para no saturar la API
                    kotlinx.coroutines.delay(1000)
                }
                _syncProgress.value++
            }
            _isSyncingLyrics.value = false
        }
    }
}

sealed class LibraryFilter {
    object AllSongs : LibraryFilter()
    object Favorites : LibraryFilter()
    object Albums : LibraryFilter()
    object Artists : LibraryFilter()
    data class ByArtist(val artistName: String) : LibraryFilter()
    data class ByAlbum(val albumName: String) : LibraryFilter()
}

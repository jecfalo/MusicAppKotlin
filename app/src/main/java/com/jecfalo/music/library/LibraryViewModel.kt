package com.jecfalo.music.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jecfalo.music.home.RecentCarouselItem
import com.jecfalo.music.home.buildRecentCarouselItems
import com.jecfalo.music.library.model.Album
import com.jecfalo.music.library.model.Artist
import com.jecfalo.music.library.model.Song
import com.jecfalo.music.lyrics.LyricsRepository
import com.jecfalo.music.lyrics.LyricsSearchHelper
import com.jecfalo.music.settings.SettingsManager
import kotlinx.coroutines.Dispatchers
import android.content.Context
import coil.imageLoader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val scanner = MediaStoreScanner(application)
    private val settingsManager = SettingsManager(application)
    private val favoritesRepository = FavoritesRepository.getInstance(application)
    private val historyRepository = PlaybackHistoryRepository.getInstance(application)
    private val lyricsRepository = LyricsRepository(application)
    val favoriteIds: StateFlow<Set<Long>> = favoritesRepository.favoriteIds
    val playCounts: StateFlow<Map<Long, Int>> = historyRepository.playCounts

    private val _lyricsIndex = MutableStateFlow<Map<Long, String>>(emptyMap())
    @Volatile
    private var hasLoadedLyricsIndex = false

    private val _isHomeShuffleEnabled = MutableStateFlow(false)
    val isHomeShuffleEnabled: StateFlow<Boolean> = _isHomeShuffleEnabled.asStateFlow()

    fun toggleHomeShuffle() {
        _isHomeShuffleEnabled.value = !_isHomeShuffleEnabled.value
    }

    private val _allSongs = MutableStateFlow<List<Song>>(emptyList())

    private val _minSongDurationSeconds = MutableStateFlow(settingsManager.minSongDurationSeconds)
    val minSongDurationSeconds: StateFlow<Int> = _minSongDurationSeconds.asStateFlow()

    fun setMinSongDurationSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(0, 120)
        settingsManager.minSongDurationSeconds = clamped
        _minSongDurationSeconds.value = clamped
    }

    private val visibleSongs = combine(_allSongs, _minSongDurationSeconds) { allSongs, minSec ->
        val minMs = minSec * 1000L
        if (minMs <= 0L) allSongs else allSongs.filter { it.durationMs >= minMs }
    }

    private val navigationHistory = LibraryNavigationHistory(LibraryFilter.AllSongs)

    private val _currentFilter = MutableStateFlow<LibraryFilter>(navigationHistory.currentFilter)
    val currentFilter: StateFlow<LibraryFilter> = _currentFilter.asStateFlow()

    private val _canNavigateBack = MutableStateFlow(navigationHistory.canNavigateBack())
    val canNavigateBack: StateFlow<Boolean> = _canNavigateBack.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()
    
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
        if (query.isBlank()) {
            trimMemoryForBackground()
        } else if (query.trim().length >= 2) {
            ensureLyricsIndexLoaded()
        }
    }

    fun trimMemoryForBackground() {
        if (hasLoadedLyricsIndex || _lyricsIndex.value.isNotEmpty()) {
            hasLoadedLyricsIndex = false
            _lyricsIndex.value = emptyMap()
        }
    }

    fun restoreSearchIndexIfNeeded() {
        if (_searchQuery.value.trim().length >= 2) {
            ensureLyricsIndexLoaded()
        }
    }

    private fun ensureLyricsIndexLoaded() {
        if (hasLoadedLyricsIndex) return
        hasLoadedLyricsIndex = true
        viewModelScope.launch(Dispatchers.IO) {
            _lyricsIndex.value = lyricsRepository.loadSearchableLyricsIndex()
        }
    }

    fun refreshLyricsIndex() {
        hasLoadedLyricsIndex = true
        viewModelScope.launch(Dispatchers.IO) {
            _lyricsIndex.value = lyricsRepository.loadSearchableLyricsIndex()
        }
    }

    // Precomputed album owners shared across albums, artists, and detail screens (runs off Main thread)
    val albumOwners: StateFlow<Map<String, String?>> = visibleSongs
        .map { allSongs -> ArtistParser.computeAlbumOwners(allSongs) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000L), emptyMap())

    // Derived: list of unique albums (computed off Main thread)
    val albums: StateFlow<List<Album>> = combine(visibleSongs, albumOwners, _searchQuery) { allSongs, owners, query ->
        val normalizedQuery = ArtistParser.canonicalArtistKey(query)
        allSongs.groupBy { it.album }.map { (albumName, songs) ->
            val owner = owners[albumName]
            Album(
                title = albumName,
                artist = owner ?: ArtistParser.resolveAlbumPrincipalArtist(songs),
                albumId = songs.first().albumId,
                year = songs.firstOrNull { it.year > 0 }?.year ?: 0
            )
        }.filter {
            normalizedQuery.isBlank() ||
                ArtistParser.canonicalArtistKey(it.title).contains(normalizedQuery) ||
                ArtistParser.canonicalArtistKey(it.artist).contains(normalizedQuery) ||
                (it.year > 0 && it.year.toString().contains(normalizedQuery))
        }.map { ArtistParser.canonicalArtistKey(it.title) to it }
            .sortedBy { it.first }
            .map { it.second }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000L), emptyList())

    // Derived: list of unique principal artists (only artists owning >= 2 songs, computed off Main thread)
    val artists: StateFlow<List<Artist>> = combine(visibleSongs, albumOwners, _searchQuery) { allSongs, owners, query ->
        val normalizedQuery = ArtistParser.canonicalArtistKey(query)
        ArtistParser.buildArtistCatalog(allSongs, precomputedAlbumOwners = owners)
            .filter {
                normalizedQuery.isBlank() ||
                    ArtistParser.canonicalArtistKey(it.name).contains(normalizedQuery)
            }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000L), emptyList())

    // Single shared upstream list of visible songs with live favorites (avoids 6x duplicate copies)
    val allLibrarySongs: StateFlow<List<Song>> = combine(visibleSongs, favoriteIds) { songs, favorites ->
        songs.map { song ->
            val isFav = favorites.contains(song.id)
            if (song.isFavorite == isFav) song else song.copy(isFavorite = isFav)
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000L), emptyList())

    // Filtered songs based on current filter (including lyric search, computed off Main thread)
    val songs: StateFlow<List<Song>> = combine(
        allLibrarySongs,
        albumOwners,
        _currentFilter,
        _searchQuery,
        _lyricsIndex
    ) { allSongsWithFavs, owners, filter, query, lyricsIndex ->
        when (filter) {
            is LibraryFilter.ByAlbum -> allSongsWithFavs
                .filter { it.album == filter.albumName }
                .sortedWith(
                    compareBy<Song>(
                        { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE },
                        { it.title.lowercase() }
                    )
                )
            is LibraryFilter.ByArtist -> {
                ArtistParser.resolveArtistProfile(
                    artistName = filter.artistName,
                    allSongs = allSongsWithFavs,
                    precomputedAlbumOwners = owners
                ).songs
            }
            else -> {
                val filtered = when (filter) {
                    is LibraryFilter.AllSongs,
                    is LibraryFilter.SongsList,
                    is LibraryFilter.TopSongs,
                    is LibraryFilter.RecentlyPlayedAll,
                    is LibraryFilter.RecentlyAdded -> allSongsWithFavs
                    is LibraryFilter.Favorites -> allSongsWithFavs.filter { it.isFavorite }
                    is LibraryFilter.ByArtist -> allSongsWithFavs
                    is LibraryFilter.ByAlbum -> allSongsWithFavs
                    is LibraryFilter.Albums -> allSongsWithFavs
                    is LibraryFilter.Artists -> allSongsWithFavs
                }
                val trimmedQuery = query.trim()
                val normalizedQuery = ArtistParser.canonicalArtistKey(trimmedQuery)
                if (trimmedQuery.isBlank()) {
                    filtered
                } else {
                    filtered.filter { song ->
                        ArtistParser.canonicalArtistKey(song.title).contains(normalizedQuery) ||
                            ArtistParser.canonicalArtistKey(song.artist).contains(normalizedQuery) ||
                            ArtistParser.canonicalArtistKey(song.album).contains(normalizedQuery) ||
                            LyricsSearchHelper.matchesLyrics(lyricsIndex[song.id], trimmedQuery)
                    }
                }
            }
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000L), emptyList())

    val matchedLyricSnippets: StateFlow<Map<Long, String>> = combine(
        _searchQuery,
        _lyricsIndex
    ) { query, lyricsIndex ->
        val trimmed = query.trim()
        if (trimmed.length < 2 || lyricsIndex.isEmpty()) {
            emptyMap()
        } else {
            val snippets = HashMap<Long, String>()
            for ((songId, stripped) in lyricsIndex) {
                val line = LyricsSearchHelper.findMatchingLyricLine(stripped, trimmed)
                if (line != null) {
                    snippets[songId] = line
                }
            }
            snippets
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000L), emptyMap())

    val songsById: StateFlow<Map<Long, Song>> = allLibrarySongs
        .map { list -> list.associateBy(Song::id) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000L), emptyMap())

    // Top canciones: solo canciones reproducidas al menos al 80% de su duración (máx. 100)
    val topSongs: StateFlow<List<Song>> = combine(
        allLibrarySongs,
        historyRepository.playCounts,
        historyRepository.recentlyPlayedIds
    ) { allSongs, counts, recentIds ->
        val recentRank = HashMap<Long, Int>(recentIds.size)
        recentIds.forEachIndexed { idx, id -> recentRank[id] = idx }
        allSongs
            .filter { (counts[it.id] ?: 0) > 0 }
            .sortedWith(
                compareByDescending<Song> { counts[it.id] ?: 0 }
                    .thenBy { recentRank[it.id] ?: Int.MAX_VALUE }
                    .thenBy { it.title.lowercase() }
            )
            .take(100)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000L), emptyList())

    val recentlyPlayedSongs: StateFlow<List<Song>> = combine(
        allLibrarySongs,
        historyRepository.recentlyPlayedIds
    ) { allSongs, recentIds ->
        val songById = allSongs.associateBy { it.id }
        recentIds.mapNotNull { songById[it] }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000L), emptyList())

    val recentlyAddedSongs: StateFlow<List<Song>> = allLibrarySongs
        .map { allSongs ->
            allSongs.sortedWith(
                compareByDescending<Song> { it.dateAddedSec }
                    .thenByDescending { it.id }
            ).take(50)
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000L), emptyList())

    val recentCarouselItems: StateFlow<List<RecentCarouselItem>> = combine(
        recentlyPlayedSongs,
        artists,
        albumOwners
    ) { recentSongs, artistCatalog, owners ->
        buildRecentCarouselItems(
            recentlyPlayedSongs = recentSongs,
            artistCatalog = artistCatalog,
            albumOwners = owners
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000L), emptyList())

    private var hasLoadedLocalMusic = false

    fun loadLocalMusicIfNeeded() {
        if (!hasLoadedLocalMusic) {
            loadLocalMusic()
        }
    }

    fun loadLocalMusic() {
        hasLoadedLocalMusic = true
        viewModelScope.launch {
            _isLoading.value = true
            kotlinx.coroutines.withContext(Dispatchers.IO) {
                LocalArtworkIndex.warmUp(getApplication())
            }
            val localSongs = scanner.scanLocalAudioFiles()
            _allSongs.value = localSongs
            _isLoading.value = false
        }
    }

    fun selectRootFilter(filter: LibraryFilter) {
        _currentFilter.value = navigationHistory.selectRoot(filter)
        _canNavigateBack.value = navigationHistory.canNavigateBack()
    }

    fun pushFilter(filter: LibraryFilter) {
        _currentFilter.value = navigationHistory.push(filter)
        _canNavigateBack.value = navigationHistory.canNavigateBack()
    }

    fun navigateBack(): Boolean {
        val target = navigationHistory.pop() ?: return false
        _currentFilter.value = target
        _canNavigateBack.value = navigationHistory.canNavigateBack()
        return true
    }

    fun setFilter(filter: LibraryFilter) {
        if (LibraryNavigationHistory.isRootFilter(filter)) {
            selectRootFilter(filter)
        } else {
            pushFilter(filter)
        }
    }

    fun getScrollPosition(key: String): ScrollPosition = navigationHistory.getScrollPosition(key)

    fun saveScrollPosition(key: String, index: Int, offset: Int) =
        navigationHistory.saveScrollPosition(key, index, offset)

    fun toggleFavorite(songId: Long) {
        favoritesRepository.toggleFavorite(songId)
    }

    private val _isDownloadingCovers = MutableStateFlow(false)
    val isDownloadingCovers: StateFlow<Boolean> = _isDownloadingCovers.asStateFlow()

    private val _downloadProgress = MutableStateFlow(0f)
    val downloadProgress: StateFlow<Float> = _downloadProgress.asStateFlow()

    private val _coverProcessed = MutableStateFlow(0)
    val coverProcessed: StateFlow<Int> = _coverProcessed.asStateFlow()

    private val _coverTotal = MutableStateFlow(0)
    val coverTotal: StateFlow<Int> = _coverTotal.asStateFlow()

    fun downloadAllMissingCovers(context: Context) {
        if (_isDownloadingCovers.value) return
        viewModelScope.launch {
            _isDownloadingCovers.value = true
            _downloadProgress.value = 0f
            val allSongsList = _allSongs.value
            val uniqueAlbums = allSongsList.groupBy { it.albumId }.map { (_, groupSongs) ->
                val first = groupSongs.first()
                Album(
                    title = first.album,
                    artist = ArtistParser.resolveAlbumPrincipalArtist(groupSongs),
                    albumId = first.albumId
                )
            }
            _coverProcessed.value = 0
            _coverTotal.value = uniqueAlbums.size
            AlbumArtDownloader.downloadMissingCovers(context, uniqueAlbums, allSongsList) { processed, total ->
                _coverProcessed.value = processed
                _coverTotal.value = total
                _downloadProgress.value = if (total > 0) processed.toFloat() / total.toFloat() else 1f
            }
            _isDownloadingCovers.value = false
        }
    }

    private val _isDownloadingArtistImages = MutableStateFlow(false)
    val isDownloadingArtistImages: StateFlow<Boolean> = _isDownloadingArtistImages.asStateFlow()

    private val _artistImageProgress = MutableStateFlow(0f)
    val artistImageProgress: StateFlow<Float> = _artistImageProgress.asStateFlow()

    private val _artistImageProcessed = MutableStateFlow(0)
    val artistImageProcessed: StateFlow<Int> = _artistImageProcessed.asStateFlow()

    private val _artistImageTotal = MutableStateFlow(0)
    val artistImageTotal: StateFlow<Int> = _artistImageTotal.asStateFlow()

    fun downloadAllMissingArtistImages(context: Context) {
        if (_isDownloadingArtistImages.value) return
        viewModelScope.launch {
            _isDownloadingArtistImages.value = true
            _artistImageProgress.value = 0f
            val requests = ArtistImageMatcher.buildDownloadRequests(_allSongs.value)
            _artistImageProcessed.value = 0
            _artistImageTotal.value = requests.size
            ArtistImageDownloader.downloadMissingArtistImages(context, requests) { processed, total ->
                _artistImageProcessed.value = processed
                _artistImageTotal.value = total
                _artistImageProgress.value = if (total > 0) processed.toFloat() / total.toFloat() else 1f
            }
            context.imageLoader.memoryCache?.clear()
            _isDownloadingArtistImages.value = false
        }
    }

    // Lyrics Sync State
    private val _isSyncingLyrics = MutableStateFlow(false)
    val isSyncingLyrics: StateFlow<Boolean> = _isSyncingLyrics.asStateFlow()

    private val _syncProgress = MutableStateFlow(0)
    val syncProgress: StateFlow<Int> = _syncProgress.asStateFlow()

    private val _syncTotal = MutableStateFlow(0)
    val syncTotal: StateFlow<Int> = _syncTotal.asStateFlow()

    private val _syncStatusMessage = MutableStateFlow("")
    val syncStatusMessage: StateFlow<String> = _syncStatusMessage.asStateFlow()

    fun syncAllLyrics() {
        if (_isSyncingLyrics.value) return

        viewModelScope.launch {
            _isSyncingLyrics.value = true
            val repository = com.jecfalo.music.lyrics.LyricsRepository(getApplication())
            val existingIds = repository.getDownloadedLyricSongIds()
            val missingSongs = com.jecfalo.music.lyrics.LyricsBatchPlanner.filterMissingSongs(
                allSongs = _allSongs.value,
                existingLyricSongIds = existingIds
            )

            _syncTotal.value = missingSongs.size
            _syncProgress.value = 0

            if (missingSongs.isEmpty()) {
                _syncStatusMessage.value = "Todas las canciones ya tienen letra descargada."
                _isSyncingLyrics.value = false
                return@launch
            }

            val batches = com.jecfalo.music.lyrics.LyricsBatchPlanner.splitIntoBatches(missingSongs)
            var downloadedCount = 0
            var consecutiveRateLimits = 0
            var pausedByRateLimit = false

            batchLoop@ for ((batchIndex, batch) in batches.withIndex()) {
                for ((itemIndex, song) in batch.withIndex()) {
                    _syncStatusMessage.value =
                        "Lote ${batchIndex + 1}/${batches.size} • Faltantes: ${_syncProgress.value} / ${missingSongs.size}"

                    if (!repository.hasLyrics(song.id)) {
                        val artistQuery = ArtistParser.extractPrincipalArtist(song.artist)
                        var result = com.jecfalo.music.lyrics.LrcApiClient.fetchSyncedLyricsWithStatus(
                            title = song.title,
                            artist = artistQuery,
                            album = song.album
                        )

                        if (result is com.jecfalo.music.lyrics.LyricsFetchResult.RateLimited) {
                            consecutiveRateLimits++
                            if (consecutiveRateLimits >= com.jecfalo.music.lyrics.LyricsBatchPlanner.MAX_CONSECUTIVE_RATE_LIMITS) {
                                pausedByRateLimit = true
                                break@batchLoop
                            }
                            val waitMs = com.jecfalo.music.lyrics.LyricsBatchPlanner.computeRateLimitBackoffMs(
                                consecutiveHits = consecutiveRateLimits,
                                retryAfterSeconds = result.retryAfterSeconds
                            )
                            _syncStatusMessage.value =
                                "Límite del servidor detectado • Esperando ${waitMs / 1000L}s..."
                            kotlinx.coroutines.delay(waitMs)
                            result = com.jecfalo.music.lyrics.LrcApiClient.fetchSyncedLyricsWithStatus(
                                title = song.title,
                                artist = artistQuery,
                                album = song.album
                            )
                        }

                        when (result) {
                            is com.jecfalo.music.lyrics.LyricsFetchResult.Found -> {
                                repository.saveLyrics(song.id, result.lyrics)
                                downloadedCount++
                                consecutiveRateLimits = 0
                            }
                            is com.jecfalo.music.lyrics.LyricsFetchResult.RateLimited -> {
                                consecutiveRateLimits++
                                if (consecutiveRateLimits >= com.jecfalo.music.lyrics.LyricsBatchPlanner.MAX_CONSECUTIVE_RATE_LIMITS) {
                                    pausedByRateLimit = true
                                    break@batchLoop
                                }
                            }
                            is com.jecfalo.music.lyrics.LyricsFetchResult.NotFound,
                            is com.jecfalo.music.lyrics.LyricsFetchResult.NetworkError -> {
                                consecutiveRateLimits = 0
                            }
                        }

                        if (itemIndex < batch.lastIndex) {
                            kotlinx.coroutines.delay(com.jecfalo.music.lyrics.LyricsBatchPlanner.INTER_ITEM_DELAY_MS)
                        }
                    }

                    _syncProgress.value++
                }

                // Actualizar índice incrementalmente después de cada lote
                refreshLyricsIndex()

                if (batchIndex < batches.lastIndex) {
                    val cooldownSec = com.jecfalo.music.lyrics.LyricsBatchPlanner.INTER_BATCH_COOLDOWN_MS / 1000L
                    _syncStatusMessage.value =
                        "Lote ${batchIndex + 1}/${batches.size} listo • Pausa de seguridad (${cooldownSec}s)..."
                    kotlinx.coroutines.delay(com.jecfalo.music.lyrics.LyricsBatchPlanner.INTER_BATCH_COOLDOWN_MS)
                }
            }

            refreshLyricsIndex()
            _syncStatusMessage.value = if (pausedByRateLimit) {
                "Pausado por límite del servidor ($downloadedCount descargadas). Vuelve a intentar más tarde."
            } else {
                "Completado: $downloadedCount letras nuevas descargadas."
            }
            _isSyncingLyrics.value = false
        }
    }
}

sealed class LibraryFilter {
    object AllSongs : LibraryFilter()
    object SongsList : LibraryFilter()
    object TopSongs : LibraryFilter()
    object RecentlyPlayedAll : LibraryFilter()
    object RecentlyAdded : LibraryFilter()
    object Favorites : LibraryFilter()
    object Albums : LibraryFilter()
    object Artists : LibraryFilter()
    data class ByArtist(val artistName: String) : LibraryFilter()
    data class ByAlbum(val albumName: String) : LibraryFilter()
}

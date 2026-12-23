package com.jecfalo.music.library

import com.jecfalo.music.home.AllSongsScreen
import com.jecfalo.music.home.HomeScreen
import com.jecfalo.music.home.RecentlyAddedScreen
import com.jecfalo.music.home.RecentlyPlayedAllScreen
import com.jecfalo.music.home.TopSongsScreen
import com.jecfalo.music.share.ShareCardPreviewDialog
import com.jecfalo.music.share.ShareTarget

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.core.content.ContextCompat
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jecfalo.music.library.model.Album
import com.jecfalo.music.library.model.Artist
import com.jecfalo.music.library.model.Song
import com.jecfalo.music.library.model.getArtModel
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.LinearProgressIndicator
import com.jecfalo.music.player.rememberAlbumTintColor
import com.jecfalo.music.theme.AuraYellow
import com.jecfalo.music.theme.DividerGray
import com.jecfalo.music.theme.HiResGold
import com.jecfalo.music.theme.MutedGray
import com.jecfalo.music.theme.SearchBarBg
import com.jecfalo.music.theme.TrueBlack
import kotlinx.coroutines.launch

/**
 * LibraryScreen
 * 
 * Pantalla principal que muestra la biblioteca de música. Permite filtrar por Canciones,
 * Álbumes, Artistas y Favoritos. Incluye búsqueda en tiempo real y una lista con "fast scroll"
 * alfabético para navegar eficientemente por bibliotecas grandes.
 * 
 * También gestiona los permisos de lectura de almacenamiento (READ_MEDIA_AUDIO o READ_EXTERNAL_STORAGE).
 * 
 * @param onSongSelected Callback al seleccionar una canción para reproducirla.
 * @param onNavigateToAlbum Callback para navegar a la vista detallada de un álbum.
 * @param onNavigateToArtist Callback para navegar a la vista detallada de un artista.
 * @param onShuffleClick Callback para reproducir toda la lista filtrada de forma aleatoria.
 * @param viewModel El ViewModel que provee el estado reactivo de la biblioteca.
 */
@Composable
fun LibraryScreen(
    onSongSelected: (Song, List<Song>, Boolean?) -> Unit,
    onNavigateToAlbum: (String) -> Unit,
    onNavigateToArtist: (String) -> Unit,
    onShuffleClick: (List<Song>) -> Unit,
    viewModel: LibraryViewModel = viewModel()
) {
    val context = LocalContext.current
    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val requiredPermissions = remember(audioPermission) {
        buildList {
            add(audioPermission)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val audioGranted = results[audioPermission] == true ||
            ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
        hasPermission = audioGranted
        if (audioGranted) {
            viewModel.loadLocalMusicIfNeeded()
        }
    }

    LaunchedEffect(Unit) {
        if (hasPermission) {
            viewModel.loadLocalMusicIfNeeded()
        }
        val missingPermissions = requiredPermissions.filter { perm ->
            ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED
        }
        if (missingPermissions.isNotEmpty()) {
            permissionLauncher.launch(missingPermissions.toTypedArray())
        }
    }

    val isHomeShuffleEnabled by viewModel.isHomeShuffleEnabled.collectAsState()
    val playListWithHomeMode: (List<Song>) -> Unit = { list ->
        if (list.isNotEmpty()) {
            val startSong = if (isHomeShuffleEnabled) list.random() else list.first()
            onSongSelected(startSong, list, isHomeShuffleEnabled)
        }
    }
    val isLoading by viewModel.isLoading.collectAsState()
    val currentFilter by viewModel.currentFilter.collectAsState()
    val isDownloading by viewModel.isDownloadingCovers.collectAsState()
    val downloadProgress by viewModel.downloadProgress.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()

    if (hasPermission && !isLoading && currentFilter is LibraryFilter.ByAlbum) {
        val allLibrarySongs by viewModel.allLibrarySongs.collectAsState()
        val albumName = (currentFilter as LibraryFilter.ByAlbum).albumName
        val albumSongs = remember(allLibrarySongs, albumName) {
            allLibrarySongs
                .filter { it.album == albumName }
                .sortedWith(
                    compareBy<Song>(
                        { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE },
                        { it.title.lowercase() }
                    )
                )
        }
        val listState = rememberPersistentLazyListState(
            key = LibraryNavigationHistory.scrollKeyFor(LibraryFilter.ByAlbum(albumName)),
            viewModel = viewModel
        )
        AlbumDetailScreen(
            albumName = albumName,
            songs = albumSongs,
            onBack = { viewModel.navigateBack() },
            onSongSelected = { song, list -> onSongSelected(song, list, null) },
            onShuffleClick = onShuffleClick,
            onFavoriteToggle = { viewModel.toggleFavorite(it) },
            onArtistClick = onNavigateToArtist,
            listState = listState
        )
        return
    }

    if (hasPermission && !isLoading && currentFilter is LibraryFilter.ByArtist) {
        val allLibrarySongs by viewModel.allLibrarySongs.collectAsState()
        val albumOwners by viewModel.albumOwners.collectAsState()
        val artistName = (currentFilter as LibraryFilter.ByArtist).artistName
        val artistProfile = remember(allLibrarySongs, albumOwners, artistName) {
            ArtistParser.resolveArtistProfile(
                artistName = artistName,
                allSongs = allLibrarySongs,
                precomputedAlbumOwners = albumOwners
            )
        }
        val listState = rememberPersistentLazyListState(
            key = LibraryNavigationHistory.scrollKeyFor(LibraryFilter.ByArtist(artistName)),
            viewModel = viewModel
        )
        val albumsRowState = rememberPersistentLazyListState(
            key = LibraryNavigationHistory.artistAlbumsRowScrollKey(artistName),
            viewModel = viewModel
        )
        ArtistDetailScreen(
            artistName = artistProfile.artistName,
            songs = artistProfile.songs,
            ownedAlbums = artistProfile.ownedAlbums,
            fallbackAlbumId = artistProfile.fallbackAlbumId,
            onBack = { viewModel.navigateBack() },
            onSongSelected = { song, list -> onSongSelected(song, list, null) },
            onShuffleClick = onShuffleClick,
            onFavoriteToggle = { viewModel.toggleFavorite(it) },
            onAlbumClick = onNavigateToAlbum,
            listState = listState,
            albumsRowState = albumsRowState
        )
        return
    }

    if (hasPermission && !isLoading && currentFilter is LibraryFilter.SongsList) {
        val songs by viewModel.songs.collectAsState()
        val matchedLyricSnippets by viewModel.matchedLyricSnippets.collectAsState()
        val listState = rememberPersistentLazyListState(
            key = LibraryNavigationHistory.scrollKeyFor(LibraryFilter.SongsList),
            viewModel = viewModel
        )
        AllSongsScreen(
            songs = songs,
            searchQuery = searchQuery,
            matchedLyricSnippets = matchedLyricSnippets,
            isShuffleEnabled = isHomeShuffleEnabled,
            onSearchQueryChange = { viewModel.setSearchQuery(it) },
            onPlayClick = { playListWithHomeMode(songs) },
            onToggleShuffle = { viewModel.toggleHomeShuffle() },
            onBack = { viewModel.navigateBack() },
            onSongSelected = { song, list -> onSongSelected(song, list, isHomeShuffleEnabled) },
            onFavoriteToggle = { viewModel.toggleFavorite(it) },
            onGoToAlbum = onNavigateToAlbum,
            onGoToArtist = onNavigateToArtist,
            listState = listState
        )
        return
    }

    if (hasPermission && !isLoading && currentFilter is LibraryFilter.TopSongs) {
        val topSongs by viewModel.topSongs.collectAsState()
        val playCounts by viewModel.playCounts.collectAsState()
        val listState = rememberPersistentLazyListState(
            key = LibraryNavigationHistory.scrollKeyFor(LibraryFilter.TopSongs),
            viewModel = viewModel
        )
        TopSongsScreen(
            topSongs = topSongs,
            playCounts = playCounts,
            onShuffleClick = onShuffleClick,
            onBack = { viewModel.navigateBack() },
            onSongSelected = { song, list -> onSongSelected(song, list, null) },
            onFavoriteToggle = { viewModel.toggleFavorite(it) },
            onGoToAlbum = onNavigateToAlbum,
            onGoToArtist = onNavigateToArtist,
            listState = listState
        )
        return
    }

    if (hasPermission && !isLoading && currentFilter is LibraryFilter.RecentlyPlayedAll) {
        val recentlyPlayedSongs by viewModel.recentlyPlayedSongs.collectAsState()
        val listState = rememberPersistentLazyListState(
            key = LibraryNavigationHistory.scrollKeyFor(LibraryFilter.RecentlyPlayedAll),
            viewModel = viewModel
        )
        RecentlyPlayedAllScreen(
            recentSongs = recentlyPlayedSongs,
            isShuffleEnabled = isHomeShuffleEnabled,
            onPlayClick = { playListWithHomeMode(recentlyPlayedSongs) },
            onToggleShuffle = { viewModel.toggleHomeShuffle() },
            onBack = { viewModel.navigateBack() },
            onSongSelected = { song, list -> onSongSelected(song, list, isHomeShuffleEnabled) },
            onFavoriteToggle = { viewModel.toggleFavorite(it) },
            onGoToAlbum = onNavigateToAlbum,
            onGoToArtist = onNavigateToArtist,
            listState = listState
        )
        return
    }

    if (hasPermission && !isLoading && currentFilter is LibraryFilter.RecentlyAdded) {
        val recentlyAddedSongs by viewModel.recentlyAddedSongs.collectAsState()
        val listState = rememberPersistentLazyListState(
            key = LibraryNavigationHistory.scrollKeyFor(LibraryFilter.RecentlyAdded),
            viewModel = viewModel
        )
        RecentlyAddedScreen(
            recentAddedSongs = recentlyAddedSongs,
            isShuffleEnabled = isHomeShuffleEnabled,
            onPlayClick = { playListWithHomeMode(recentlyAddedSongs) },
            onToggleShuffle = { viewModel.toggleHomeShuffle() },
            onBack = { viewModel.navigateBack() },
            onSongSelected = { song, list -> onSongSelected(song, list, isHomeShuffleEnabled) },
            onFavoriteToggle = { viewModel.toggleFavorite(it) },
            onGoToAlbum = onNavigateToAlbum,
            onGoToArtist = onNavigateToArtist,
            listState = listState
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TrueBlack)
    ) {
        // Title row with optional back arrow when filtering
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 48.dp, start = 24.dp, end = 24.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val filterTitle = when (currentFilter) {
                is LibraryFilter.AllSongs -> "Inicio"
                is LibraryFilter.ByAlbum -> (currentFilter as LibraryFilter.ByAlbum).albumName
                is LibraryFilter.ByArtist -> (currentFilter as LibraryFilter.ByArtist).artistName
                else -> "Biblioteca"
            }
            if (currentFilter is LibraryFilter.ByAlbum || currentFilter is LibraryFilter.ByArtist) {
                Text(
                    text = "←",
                    fontSize = 28.sp,
                    color = Color.White,
                    modifier = Modifier
                        .clickable {
                            viewModel.navigateBack()
                        }
                        .padding(end = 16.dp)
                )
            }
            Text(
                text = filterTitle,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        
        // Search bar (hidden on Inicio; lives inside "Todas las canciones")
        if (currentFilter !is LibraryFilter.AllSongs) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.setSearchQuery(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                placeholder = { Text("Buscar...", color = MutedGray) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Buscar", tint = MutedGray) },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = SearchBarBg,
                    unfocusedContainerColor = SearchBarBg,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                shape = RoundedCornerShape(28.dp),
                singleLine = true
            )
        }
        
        if (isDownloading) {
            LinearProgressIndicator(
                progress = { downloadProgress },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                color = HiResGold,
                trackColor = Color.DarkGray
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        if (!hasPermission) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Permisos requeridos para leer la música", color = Color.White)
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            val missingPermissions = requiredPermissions.filter { perm ->
                                ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED
                            }
                            permissionLauncher.launch(
                                (if (missingPermissions.isNotEmpty()) missingPermissions else listOf(audioPermission))
                                    .toTypedArray()
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = HiResGold)
                    ) {
                        Text("Otorgar Permiso", color = TrueBlack, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Escaneando archivos FLAC...", color = Color.LightGray)
            }
        } else {
            when (currentFilter) {
                is LibraryFilter.Albums -> {
                    val albums by viewModel.albums.collectAsState()
                    val albumsListState = rememberPersistentLazyListState(
                        key = LibraryNavigationHistory.scrollKeyFor(LibraryFilter.Albums),
                        viewModel = viewModel
                    )
                    if (albums.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No se encontraron álbumes.", color = Color.LightGray)
                        }
                    } else {
                        AlphabetFastScrollList(
                            items = albums,
                            nameExtractor = { it.title },
                            keyExtractor = { "${it.albumId}_${it.title}" },
                            listState = albumsListState,
                            itemContent = { album ->
                                AlbumItem(album = album, onClick = {
                                    viewModel.pushFilter(LibraryFilter.ByAlbum(album.title))
                                })
                            }
                        )
                    }
                }
                is LibraryFilter.Artists -> {
                    val artists by viewModel.artists.collectAsState()
                    val artistsListState = rememberPersistentLazyListState(
                        key = LibraryNavigationHistory.scrollKeyFor(LibraryFilter.Artists),
                        viewModel = viewModel
                    )
                    if (artists.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No se encontraron artistas.", color = Color.LightGray)
                        }
                    } else {
                        AlphabetFastScrollList(
                            items = artists,
                            nameExtractor = { it.name },
                            keyExtractor = { it.name },
                            listState = artistsListState,
                            itemContent = { artist ->
                                ArtistItem(artist = artist, onClick = {
                                    viewModel.pushFilter(LibraryFilter.ByArtist(artist.name))
                                })
                            }
                        )
                    }
                }
                is LibraryFilter.AllSongs -> {
                    val allLibrarySongs by viewModel.allLibrarySongs.collectAsState()
                    val topSongs by viewModel.topSongs.collectAsState()
                    val recentlyPlayedSongs by viewModel.recentlyPlayedSongs.collectAsState()
                    val recentCarouselItems by viewModel.recentCarouselItems.collectAsState()
                    val homeListState = rememberPersistentLazyListState(
                        key = LibraryNavigationHistory.scrollKeyFor(LibraryFilter.AllSongs),
                        viewModel = viewModel
                    )
                    HomeScreen(
                        totalSongsCount = allLibrarySongs.size,
                        topSongsCount = topSongs.size,
                        recentCarouselItems = recentCarouselItems,
                        recentlyPlayedSongs = recentlyPlayedSongs,
                        onOpenAllSongs = { viewModel.pushFilter(LibraryFilter.SongsList) },
                        onOpenTopSongs = { viewModel.pushFilter(LibraryFilter.TopSongs) },
                        onSongSelected = { song, list ->
                            onSongSelected(song, list, null)
                        },
                        onArtistClick = onNavigateToArtist,
                        onShowAllRecent = { viewModel.pushFilter(LibraryFilter.RecentlyPlayedAll) },
                        onOpenRecentlyAdded = { viewModel.pushFilter(LibraryFilter.RecentlyAdded) },
                        listState = homeListState
                    )
                }
                else -> {
                    val songs by viewModel.songs.collectAsState()
                    val favoritesListState = rememberPersistentLazyListState(
                        key = LibraryNavigationHistory.scrollKeyFor(currentFilter),
                        viewModel = viewModel
                    )
                    if (songs.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No se encontraron canciones.", color = Color.LightGray)
                        }
                    } else {
                        AlphabetFastScrollList(
                            items = songs,
                            nameExtractor = { it.title },
                            keyExtractor = { it.id },
                            onShuffle = { onShuffleClick(songs) },
                            listState = favoritesListState,
                            itemContent = { song ->
                                SongItem(
                                    song = song,
                                    onClick = { onSongSelected(song, songs, null) },
                                    onFavoriteToggle = { viewModel.toggleFavorite(song.id) },
                                    onGoToAlbum = { onNavigateToAlbum(song.album) },
                                    onGoToArtist = { onNavigateToArtist(ArtistParser.resolveSongOwner(song)) }
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun rememberPersistentLazyListState(
    key: String,
    viewModel: LibraryViewModel
): LazyListState {
    val listState = remember(key) {
        val saved = viewModel.getScrollPosition(key)
        LazyListState(
            firstVisibleItemIndex = saved.index,
            firstVisibleItemScrollOffset = saved.offset
        )
    }

    LaunchedEffect(key, listState) {
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }
            .distinctUntilChanged()
            .collect { (index, offset) ->
                viewModel.saveScrollPosition(key, index, offset)
            }
    }

    DisposableEffect(key, listState) {
        onDispose {
            viewModel.saveScrollPosition(
                key,
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset
            )
        }
    }

    return listState
}

@Composable
fun <T> AlphabetFastScrollList(
    items: List<T>,
    nameExtractor: (T) -> String,
    keyExtractor: (T) -> Any,
    onShuffle: (() -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    itemContent: @Composable (T) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val alphabet = remember { listOf("#") + ('A'..'Z').map { it.toString() } }
    val letterIndexMap = remember(items) {
        val map = HashMap<String, Int>(28)
        items.forEachIndexed { index, item ->
            val key = ArtistParser.firstIndexLetter(nameExtractor(item))
            if (key != null && !map.containsKey(key)) {
                map[key] = index
            }
        }
        map
    }

    Row(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f)
        ) {
            if (onShuffle != null) {
                item {
                    Button(
                        onClick = onShuffle,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 24.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)
                            .height(46.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AuraYellow)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MusicNote,
                            contentDescription = "Shuffle",
                            tint = TrueBlack
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Reproducción Aleatoria", color = TrueBlack, fontWeight = FontWeight.Bold)
                    }
                }
            }

            items(
                items = items,
                key = { item -> keyExtractor(item) },
                contentType = { "list_item" }
            ) { item ->
                itemContent(item)
                HorizontalDivider(
                    color = DividerGray,
                    thickness = 0.7.dp,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
            }
        }

        // Fast scroll column
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(32.dp)
                .background(TrueBlack)
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(vertical = 16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            alphabet.forEach { letter ->
                Text(
                    text = letter,
                    color = HiResGold,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clickable {
                            if (letter == "#") {
                                coroutineScope.launch { listState.scrollToItem(0) }
                            } else {
                                val offset = if (onShuffle != null) 1 else 0
                                val index = letterIndexMap[letter] ?: -1
                                if (index != -1) {
                                    coroutineScope.launch {
                                        listState.scrollToItem(index + offset)
                                    }
                                }
                            }
                        }
                        .padding(vertical = 4.dp, horizontal = 8.dp)
                )
            }
        }
    }
}

@Composable
fun AlbumItem(album: Album, onClick: () -> Unit) {
    val context = LocalContext.current
    val artRequest = remember(album.albumId, album.coverUri) {
        ImageRequest.Builder(context)
            .data(album.getArtModel(context))
            .size(160, 160)
            .crossfade(true)
            .build()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.DarkGray),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = artRequest,
                contentDescription = "Album Art",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = album.title,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            val subtitle = if (album.year > 0) "${album.artist} • ${album.year}" else album.artist
            Text(
                text = subtitle,
                color = Color(0xFFA0A0A0),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ArtistItem(artist: Artist, onClick: () -> Unit) {
    val context = LocalContext.current
    val artRequest = remember(artist.name, artist.albumId) {
        ImageRequest.Builder(context)
            .data(artist.getArtModel(context))
            .size(160, 160)
            .crossfade(true)
            .build()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.DarkGray),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = artRequest,
                contentDescription = "Artist Cover",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artist.name,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (artist.songCount == 1) "1 canción" else "${artist.songCount} canciones",
                color = Color(0xFFA0A0A0),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongItem(
    song: Song,
    onClick: () -> Unit,
    onFavoriteToggle: () -> Unit,
    onGoToAlbum: () -> Unit,
    onGoToArtist: () -> Unit,
    matchedLyricSnippet: String? = null
) {
    var showMenu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val artRequest = remember(song.id, song.albumId) {
        ImageRequest.Builder(context)
            .data(song.getArtModel(context))
            .size(160, 160)
            .crossfade(true)
            .build()
    }
    val formattedSubtitle = remember(song.id, song.artist, song.album) {
        "${ArtistParser.formatArtistForDisplay(song.artist)} • ${song.album}"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = { showMenu = true }
            )
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.DarkGray),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = artRequest,
                contentDescription = "Song Art",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                error = null,
                fallback = null
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Text(
                text = formattedSubtitle,
                color = Color(0xFFA0A0A0),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            if (!matchedLyricSnippet.isNullOrBlank()) {
                Text(
                    text = "♪ \"$matchedLyricSnippet\"",
                    color = AuraYellow.copy(alpha = 0.88f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }

            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false },
                modifier = Modifier.background(Color.DarkGray)
            ) {
                DropdownMenuItem(
                    text = { Text(if (song.isFavorite) "Quitar de Favoritos" else "Añadir a Favoritos", color = Color.White) },
                    onClick = {
                        onFavoriteToggle()
                        showMenu = false
                    }
                )
                DropdownMenuItem(
                    text = { Text("Ir al Álbum", color = Color.White) },
                    onClick = {
                        onGoToAlbum()
                        showMenu = false
                    }
                )
                DropdownMenuItem(
                    text = { Text("Ir al Artista", color = Color.White) },
                    onClick = {
                        onGoToArtist()
                        showMenu = false
                    }
                )
            }
        }
        if (song.isHiRes) {
            Text(text = "Hi-Res", color = HiResGold, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
fun AlbumDetailScreen(
    albumName: String,
    songs: List<Song>,
    onBack: () -> Unit,
    onSongSelected: (Song, List<Song>) -> Unit,
    onShuffleClick: (List<Song>) -> Unit,
    onFavoriteToggle: (Long) -> Unit,
    onArtistClick: (String) -> Unit,
    listState: LazyListState = rememberLazyListState()
) {
    val context = LocalContext.current
    val firstSong = songs.firstOrNull()
    val artistName = remember(songs) { ArtistParser.resolveAlbumPrincipalArtist(songs) }
    val year = songs.firstOrNull { it.year > 0 }?.year ?: 0
    val artModel: Any = remember(firstSong?.id, firstSong?.albumId) {
        firstSong?.getArtModel(context) ?: ""
    }
    val albumArtRequest = remember(artModel) {
        ImageRequest.Builder(context)
            .data(artModel)
            .size(512, 512)
            .crossfade(true)
            .build()
    }
    val tintColor by animateColorAsState(
        targetValue = rememberAlbumTintColor(artModel),
        animationSpec = tween(400),
        label = "albumTint"
    )
    var showShareDialog by remember(albumName) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tintColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 40.dp, start = 12.dp, end = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Atrás",
                    tint = Color.White
                )
            }
            Text(
                text = artistName,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .clickable(enabled = artistName.isNotBlank()) {
                        onArtistClick(artistName)
                    }
            )
            IconButton(
                onClick = { showShareDialog = true }
            ) {
                Icon(
                    imageVector = Icons.Filled.Share,
                    contentDescription = "Compartir",
                    tint = Color.White
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(224.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.DarkGray),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = albumArtRequest,
                            contentDescription = albumName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    Text(
                        text = albumName,
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    val countLabel = if (songs.size == 1) "1 canción" else "${songs.size} canciones"
                    val meta = if (year > 0) "Álbum • $countLabel • $year" else "Álbum • $countLabel"
                    Text(
                        text = meta,
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(22.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = {
                                if (songs.isNotEmpty()) {
                                    onSongSelected(songs.first(), songs)
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AuraYellow,
                                contentColor = TrueBlack
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = TrueBlack,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Reproducir",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }

                        Button(
                            onClick = {
                                if (songs.isNotEmpty()) {
                                    onShuffleClick(songs)
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White.copy(alpha = 0.16f),
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shuffle,
                                contentDescription = null,
                                tint = AuraYellow,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Aleatorio",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))
                }
            }

            itemsIndexed(items = songs, key = { _, song -> song.id }) { index, song ->
                val rawTrack = song.trackNumber % 1000
                val displayNumber = if (song.trackNumber > 0 && rawTrack > 0) rawTrack else index + 1
                AlbumTrackItem(
                    trackNumber = displayNumber,
                    song = song,
                    albumPrincipalArtist = artistName,
                    onClick = { onSongSelected(song, songs) },
                    onFavoriteToggle = { onFavoriteToggle(song.id) },
                    onGoToArtist = {
                        val owner = ArtistParser.resolveSongOwner(
                            song,
                            albumOwner = artistName.takeIf { it != "Varios artistas" }
                        )
                        onArtistClick(owner)
                    }
                )
                HorizontalDivider(
                    color = Color.White.copy(alpha = 0.10f),
                    thickness = 0.7.dp,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
            }
        }
    }

    if (showShareDialog) {
        ShareCardPreviewDialog(
            target = ShareTarget.AlbumCard(
                title = albumName,
                artist = artistName,
                year = year,
                songCount = songs.size,
                artModel = artModel
            ),
            onDismiss = { showShareDialog = false }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumTrackItem(
    trackNumber: Int,
    song: Song,
    albumPrincipalArtist: String,
    onClick: () -> Unit,
    onFavoriteToggle: () -> Unit,
    onGoToArtist: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    val subtitle = remember(song.artist, albumPrincipalArtist) {
        if (ArtistParser.isCollaboration(song.artist, albumPrincipalArtist)) {
            ArtistParser.formatArtistForDisplay(song.artist)
        } else {
            albumPrincipalArtist.ifBlank { ArtistParser.formatArtistForDisplay(song.artist) }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = { showMenu = true }
            )
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = trackNumber.toString(),
            color = Color.White.copy(alpha = 0.55f),
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(28.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false },
                modifier = Modifier.background(Color.DarkGray)
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            if (song.isFavorite) "Quitar de Favoritos" else "Añadir a Favoritos",
                            color = Color.White
                        )
                    },
                    onClick = {
                        onFavoriteToggle()
                        showMenu = false
                    }
                )
                DropdownMenuItem(
                    text = { Text("Ir al Artista", color = Color.White) },
                    onClick = {
                        onGoToArtist()
                        showMenu = false
                    }
                )
            }
        }
        if (song.isHiRes) {
            Text(
                text = "Hi-Res",
                color = HiResGold,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

@Composable
fun ArtistDetailScreen(
    artistName: String,
    songs: List<Song>,
    ownedAlbums: List<Album>,
    fallbackAlbumId: Long,
    onBack: () -> Unit,
    onSongSelected: (Song, List<Song>) -> Unit,
    onShuffleClick: (List<Song>) -> Unit,
    onFavoriteToggle: (Long) -> Unit,
    onAlbumClick: (String) -> Unit,
    listState: LazyListState = rememberLazyListState(),
    albumsRowState: LazyListState = rememberLazyListState()
) {
    val context = LocalContext.current
    val artistModel = remember(artistName, fallbackAlbumId) {
        Artist(
            name = artistName,
            songCount = songs.size,
            albumId = fallbackAlbumId
        ).getArtModel(context)
    }
    val artistArtRequest = remember(artistModel) {
        ImageRequest.Builder(context)
            .data(artistModel)
            .size(512, 512)
            .crossfade(true)
            .build()
    }

    val artistAlbums = ownedAlbums
    var showShareDialog by remember(artistName) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TrueBlack)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp)
                ) {
                    AsyncImage(
                        model = artistArtRequest,
                        contentDescription = artistName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to TrueBlack.copy(alpha = 0.25f),
                                    0.42f to Color.Transparent,
                                    0.78f to TrueBlack.copy(alpha = 0.75f),
                                    1.0f to TrueBlack
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 24.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = artistName,
                            color = Color.White,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val songsLabel = if (songs.size == 1) "1 canción" else "${songs.size} canciones"
                        val subtitle = if (artistAlbums.isNotEmpty()) {
                            val albumsLabel = if (artistAlbums.size == 1) "1 álbum" else "${artistAlbums.size} álbumes"
                            "$songsLabel • $albumsLabel"
                        } else {
                            songsLabel
                        }
                        Text(
                            text = subtitle,
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = {
                            if (songs.isNotEmpty()) {
                                onSongSelected(songs.first(), songs)
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AuraYellow,
                            contentColor = TrueBlack
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = TrueBlack,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Reproducir",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }

                    Button(
                        onClick = {
                            if (songs.isNotEmpty()) {
                                onShuffleClick(songs)
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF363638),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shuffle,
                            contentDescription = null,
                            tint = AuraYellow,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Aleatorio",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    }
                }
            }

            if (artistAlbums.isNotEmpty()) {
                item {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Álbumes",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 14.dp)
                        )
                        LazyRow(
                            state = albumsRowState,
                            contentPadding = PaddingValues(horizontal = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(
                                items = artistAlbums,
                                key = { "${it.albumId}_${it.title}" }
                            ) { album ->
                                Column(
                                    modifier = Modifier
                                        .width(148.dp)
                                        .clickable { onAlbumClick(album.title) }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(148.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color.DarkGray),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        val albumArtRequest = remember(album.albumId, album.coverUri) {
                                            ImageRequest.Builder(context)
                                                .data(album.getArtModel(context))
                                                .size(360, 360)
                                                .crossfade(true)
                                                .build()
                                        }
                                        AsyncImage(
                                            model = albumArtRequest,
                                            contentDescription = album.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = album.title,
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (album.year > 0) {
                                        Text(
                                            text = album.year.toString(),
                                            color = MutedGray,
                                            fontSize = 12.sp,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Canciones",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp)
                )
            }

            items(items = songs, key = { it.id }) { song ->
                SongItem(
                    song = song,
                    onClick = { onSongSelected(song, songs) },
                    onFavoriteToggle = { onFavoriteToggle(song.id) },
                    onGoToAlbum = { onAlbumClick(song.album) },
                    onGoToArtist = {}
                )
                HorizontalDivider(
                    color = DividerGray,
                    thickness = 0.7.dp,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
            }
        }

        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 40.dp, start = 12.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Atrás",
                tint = Color.White
            )
        }

        IconButton(
            onClick = { showShareDialog = true },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 40.dp, end = 12.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Share,
                contentDescription = "Compartir artista",
                tint = Color.White
            )
        }
    }

    if (showShareDialog) {
        ShareCardPreviewDialog(
            target = ShareTarget.ArtistCard(
                name = artistName,
                albumCount = artistAlbums.size,
                artModel = artistModel
            ),
            onDismiss = { showShareDialog = false }
        )
    }
}

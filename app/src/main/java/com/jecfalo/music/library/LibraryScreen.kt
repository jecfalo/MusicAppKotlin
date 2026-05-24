package com.jecfalo.music.library

import android.Manifest
import android.content.ContentUris
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.LinearProgressIndicator
import com.jecfalo.music.theme.HiResGold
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
 * @param onSettingsClick Callback para abrir la pantalla de ajustes.
 * @param viewModel El ViewModel que provee el estado reactivo de la biblioteca.
 */
@Composable
fun LibraryScreen(
    onSongSelected: (Song, List<Song>) -> Unit,
    onNavigateToAlbum: (String) -> Unit,
    onNavigateToArtist: (String) -> Unit,
    onShuffleClick: (List<Song>) -> Unit,
    onSettingsClick: () -> Unit,
    viewModel: LibraryViewModel = viewModel()
) {
    val context = LocalContext.current
    val permissionToRequest = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    var hasPermission by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasPermission = isGranted
        if (isGranted) {
            viewModel.loadLocalMusic()
        }
    }

    LaunchedEffect(Unit) {
        permissionLauncher.launch(permissionToRequest)
    }

    val songs by viewModel.songs.collectAsState()
    val albums by viewModel.albums.collectAsState()
    val artists by viewModel.artists.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val currentFilter by viewModel.currentFilter.collectAsState()
    val isDownloading by viewModel.isDownloadingCovers.collectAsState()
    val downloadProgress by viewModel.downloadProgress.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TrueBlack)
    ) {
        // Title row with optional back arrow when filtering
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 48.dp, start = 24.dp, end = 24.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val filterTitle = when (currentFilter) {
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
                        .clickable { viewModel.setFilter(LibraryFilter.AllSongs) }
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
            // Botón movido a ajustes

            androidx.compose.material3.IconButton(onClick = onSettingsClick) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Ajustes",
                    tint = Color.White
                )
            }
        }
        
        // Search bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { viewModel.setSearchQuery(it) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            placeholder = { Text("Buscar...", color = Color.Gray) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Buscar", tint = Color.Gray) },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.DarkGray.copy(alpha = 0.5f),
                unfocusedContainerColor = Color.DarkGray.copy(alpha = 0.5f),
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent
            ),
            shape = RoundedCornerShape(24.dp),
            singleLine = true
        )
        
        if (isDownloading) {
            LinearProgressIndicator(
                progress = { downloadProgress },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                color = HiResGold,
                trackColor = Color.DarkGray
            )
        }

        // Categories row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CategoryChip(
                title = "Canciones",
                isSelected = currentFilter is LibraryFilter.AllSongs,
                onClick = { viewModel.setFilter(LibraryFilter.AllSongs) }
            )
            CategoryChip(
                title = "Álbumes",
                isSelected = currentFilter is LibraryFilter.Albums || currentFilter is LibraryFilter.ByAlbum,
                onClick = { viewModel.setFilter(LibraryFilter.Albums) }
            )
            CategoryChip(
                title = "Artistas",
                isSelected = currentFilter is LibraryFilter.Artists || currentFilter is LibraryFilter.ByArtist,
                onClick = { viewModel.setFilter(LibraryFilter.Artists) }
            )
            CategoryChip(
                title = "Favoritos",
                isSelected = currentFilter is LibraryFilter.Favorites,
                onClick = { viewModel.setFilter(LibraryFilter.Favorites) }
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (!hasPermission) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Permisos requeridos para leer la música", color = Color.White)
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { permissionLauncher.launch(permissionToRequest) },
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
                    if (albums.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No se encontraron álbumes.", color = Color.LightGray)
                        }
                    } else {
                        AlphabetFastScrollList(
                            items = albums,
                            nameExtractor = { it.title },
                            itemContent = { album ->
                                AlbumItem(album = album, onClick = {
                                    viewModel.setFilter(LibraryFilter.ByAlbum(album.title))
                                })
                            }
                        )
                    }
                }
                is LibraryFilter.Artists -> {
                    if (artists.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No se encontraron artistas.", color = Color.LightGray)
                        }
                    } else {
                        AlphabetFastScrollList(
                            items = artists,
                            nameExtractor = { it.name },
                            itemContent = { artist ->
                                ArtistItem(artist = artist, onClick = {
                                    viewModel.setFilter(LibraryFilter.ByArtist(artist.name))
                                })
                            }
                        )
                    }
                }
                else -> {
                    if (songs.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No se encontraron canciones.", color = Color.LightGray)
                        }
                    } else {
                        AlphabetFastScrollList(
                            items = songs,
                            nameExtractor = { it.title },
                            onShuffle = { onShuffleClick(songs) },
                            itemContent = { song ->
                                SongItem(
                                    song = song,
                                    onClick = { onSongSelected(song, songs) },
                                    onFavoriteToggle = { viewModel.toggleFavorite(song.id) },
                                    onGoToAlbum = { onNavigateToAlbum(song.album) },
                                    onGoToArtist = { onNavigateToArtist(song.artist) }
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
fun <T> AlphabetFastScrollList(
    items: List<T>,
    nameExtractor: (T) -> String,
    onShuffle: (() -> Unit)? = null,
    itemContent: @Composable (T) -> Unit
) {
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val alphabet = listOf("#") + ('A'..'Z').map { it.toString() }

    Row(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f)
        ) {
            if (onShuffle != null) {
                item {
                    Button(
                        onClick = onShuffle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = HiResGold)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MusicNote, // Using MusicNote as a generic play/shuffle icon for now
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
                contentType = { "list_item" }
            ) { item ->
                itemContent(item)
                HorizontalDivider(color = Color.DarkGray, modifier = Modifier.padding(horizontal = 24.dp))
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
                                val index = items.indexOfFirst {
                                    val name = nameExtractor(it)
                                    name.isNotEmpty() && name.startsWith(letter, ignoreCase = true)
                                }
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
fun CategoryChip(title: String, isSelected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(
                if (isSelected) HiResGold else Color.DarkGray,
                shape = MaterialTheme.shapes.small
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = title,
            color = if (isSelected) TrueBlack else Color.White,
            fontSize = 14.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
fun AlbumItem(album: Album, onClick: () -> Unit) {
    val context = LocalContext.current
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
                model = ImageRequest.Builder(context).data(album.getArtModel(context)).crossfade(true).build(),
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
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Text(
                text = album.artist,
                color = Color.LightGray,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ArtistItem(artist: Artist, onClick: () -> Unit) {
    val context = LocalContext.current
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
                .clip(RoundedCornerShape(24.dp))
                .background(Color.DarkGray),
            contentAlignment = Alignment.Center
        ) {
            val file = java.io.File(context.filesDir, "album_art/${artist.albumId}.jpg")
            val artModel = if (file.exists()) file else ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), artist.albumId)
            AsyncImage(
                model = ImageRequest.Builder(context).data(artModel).crossfade(true).build(),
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
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Text(
                text = "${artist.songCount} canciones",
                color = Color.LightGray,
                fontSize = 14.sp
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
    onGoToArtist: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }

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
                model = ImageRequest.Builder(LocalContext.current)
                    .data(song.albumArtUri)
                    .crossfade(true)
                    .build(),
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
                text = "${song.artist} • ${song.album}",
                color = Color.LightGray,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )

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

package com.jecfalo.music.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.ui.draw.scale
import kotlinx.coroutines.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jecfalo.music.library.model.Song
import com.jecfalo.music.theme.HiResGold
import com.jecfalo.music.theme.TrueBlack

/**
 * PlayerScreen
 * 
 * Pantalla principal de reproducción que muestra la carátula, controles de reproducción,
 * barra de progreso y letras sincronizadas. Soporta layouts para portrait y landscape.
 * 
 * @param song Canción actual seleccionada.
 * @param isHiRes Indica si el archivo de audio es de alta resolución (p.ej. FLAC 24-bit/96kHz).
 * @param mediaController Controlador de Media3 para interactuar con el [PlaybackService].
 * @param playerState Estado reactivo del reproductor (isPlaying, repeatMode, etc.).
 * @param onBack Callback para volver a la pantalla anterior.
 * @param onToggleFavorite Callback invocado cuando se marca/desmarca como favorita.
 */
@Composable
fun PlayerScreen(
    song: Song,
    isHiRes: Boolean,
    mediaController: MediaController?,
    playerState: PlayerState,
    onBack: () -> Unit = {},
    onToggleFavorite: () -> Unit = {}
) {
    val context = LocalContext.current
    var isFavorite by remember(song.id, song.isFavorite) { mutableStateOf(song.isFavorite) }
    var lyricsText by remember(song.id) { mutableStateOf<String?>(null) }
    var isFetchingLyrics by remember(song.id) { mutableStateOf(false) }
    var hasAttemptedFetch by remember(song.id) { mutableStateOf(false) }
    var fetchJob by remember(song.id) { mutableStateOf<Job?>(null) }

    val coroutineScope = rememberCoroutineScope()
    var showDetailsMenu by remember { mutableStateOf(false) }
    var showDetailsDialog by remember { mutableStateOf(false) }

    LaunchedEffect(song.id) {
        // Cancel any in-flight fetch from a previous song
        fetchJob?.cancel()
        fetchJob = null

        val repository = com.jecfalo.music.lyrics.LyricsRepository(context)
        val localLyrics = repository.getLyrics(song.id)
        
        if (localLyrics != null) {
            lyricsText = localLyrics
            hasAttemptedFetch = true
        } else {
            lyricsText = null
            isFetchingLyrics = false
            hasAttemptedFetch = false
        }
    }

    val fetchLyrics = {
        fetchJob?.cancel()
        fetchJob = coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            isFetchingLyrics = true
            try {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    android.widget.Toast.makeText(context, "Buscando letra...", android.widget.Toast.LENGTH_SHORT).show()
                }
                val fetched = com.jecfalo.music.lyrics.LrcApiClient.fetchSyncedLyrics(song.title, song.artist, song.album)
                if (fetched != null) {
                    val repository = com.jecfalo.music.lyrics.LyricsRepository(context)
                    repository.saveLyrics(song.id, fetched)
                    lyricsText = fetched
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        android.widget.Toast.makeText(context, "Letra guardada exitosamente", android.widget.Toast.LENGTH_SHORT).show()
                    }
                } else {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        android.widget.Toast.makeText(context, "No se encontró letra", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    android.widget.Toast.makeText(context, "Error de red: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
                }
            } finally {
                isFetchingLyrics = false
                hasAttemptedFetch = true
            }
        }
    }

    var showLyrics by remember(song.id) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TrueBlack)
    ) {
        // Blurred Background Art
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(song.albumArtUri)
                .crossfade(true)
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .blur(radiusX = 40.dp, radiusY = 40.dp)
        )

        // Dark gradient overlay
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            TrueBlack.copy(alpha = 0.4f),
                            TrueBlack.copy(alpha = 0.85f),
                            TrueBlack
                        )
                    )
                )
        )

        // Foreground Content
        val configuration = androidx.compose.ui.platform.LocalConfiguration.current
        val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

        if (isLandscape) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left side: Cover Art
                Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    AsyncImage(
                        model = ImageRequest.Builder(context).data(song.albumArtUri).crossfade(true).build(),
                        contentDescription = "Album Art",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .aspectRatio(1f, matchHeightConstraintsFirst = true)
                            .clip(RoundedCornerShape(16.dp))
                    )
                }
                Spacer(modifier = Modifier.width(24.dp))
                // Right side: Top Bar, Title, Controls (or Lyrics)
                Column(modifier = Modifier.weight(1.2f).fillMaxHeight()) {
                    // Top Bar
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) {
                            Icon(imageVector = Icons.Filled.KeyboardArrowDown, contentDescription = "Volver", tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        Text("REPRODUCIENDO AHORA", color = Color.LightGray, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.weight(1f))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (lyricsText != null) {
                                IconButton(onClick = { showLyrics = !showLyrics }) {
                                    Icon(imageVector = Icons.Filled.List, contentDescription = "Letras", tint = if (showLyrics) HiResGold else Color.White, modifier = Modifier.size(28.dp))
                                }
                            }
                            Box {
                                IconButton(onClick = { showDetailsMenu = true }) {
                                    Icon(imageVector = Icons.Filled.MoreVert, contentDescription = "Opciones", tint = Color.White, modifier = Modifier.size(28.dp))
                                }
                                androidx.compose.material3.DropdownMenu(
                                    expanded = showDetailsMenu,
                                    onDismissRequest = { showDetailsMenu = false },
                                    modifier = Modifier.background(Color.DarkGray)
                                ) {
                                    if (lyricsText == null && !isFetchingLyrics) {
                                        androidx.compose.material3.DropdownMenuItem(
                                            text = { Text("Sincronizar Letra", color = Color.White) },
                                            onClick = { showDetailsMenu = false; fetchLyrics() }
                                        )
                                    }
                                    androidx.compose.material3.DropdownMenuItem(
                                        text = { Text("Detalles de Pista", color = Color.White) },
                                        onClick = { showDetailsMenu = false; showDetailsDialog = true }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    AnimatedContent(
                        targetState = showLyrics,
                        label = "lyrics_transition_landscape",
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) { isLyricsVisible ->
                        if (isLyricsVisible) {
                            if (isFetchingLyrics) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    LoadingDots()
                                }
                            } else if (lyricsText != null) {
                                LyricsView(
                                    lyrics = lyricsText ?: "", 
                                    mediaController = mediaController,
                                    isPlaying = playerState.isPlaying,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("No hay letra disponible", color = Color.Gray, fontSize = 18.sp)
                                }
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = song.title,
                                        color = Color.White,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (isHiRes) {
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Box(modifier = Modifier.background(HiResGold.copy(alpha = 0.2f), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                                            Text("Hi-Res", color = HiResGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "${song.artist} • ${song.album}",
                                    color = Color.LightGray,
                                    fontSize = 16.sp,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    PlayerSeekBar(song, playerState.isPlaying, mediaController)
                    Spacer(modifier = Modifier.height(8.dp))

                    // Playback Controls
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { mediaController?.shuffleModeEnabled = !(mediaController?.shuffleModeEnabled ?: false) }) {
                            Icon(imageVector = Icons.Filled.Shuffle, contentDescription = "Shuffle", tint = if (playerState.shuffleModeEnabled) HiResGold else Color.LightGray, modifier = Modifier.size(28.dp))
                        }
                        IconButton(onClick = { mediaController?.seekToPreviousMediaItem() }) {
                            Icon(imageVector = Icons.Filled.SkipPrevious, contentDescription = "Anterior", tint = Color.White, modifier = Modifier.size(40.dp))
                        }
                        Box(
                            modifier = Modifier.size(64.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.White).clickable {
                                mediaController?.let { if (it.isPlaying) it.pause() else it.play() }
                            },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(imageVector = if (playerState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = "Play/Pause", tint = TrueBlack, modifier = Modifier.size(36.dp))
                        }
                        IconButton(onClick = { mediaController?.seekToNextMediaItem() }) {
                            Icon(imageVector = Icons.Filled.SkipNext, contentDescription = "Siguiente", tint = Color.White, modifier = Modifier.size(40.dp))
                        }
                        IconButton(onClick = {
                            mediaController?.let {
                                it.repeatMode = when (it.repeatMode) {
                                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
                                    Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
                                    else -> Player.REPEAT_MODE_OFF
                                }
                            }
                        }) {
                            Icon(
                                imageVector = when (playerState.repeatMode) {
                                    Player.REPEAT_MODE_ONE -> Icons.Filled.RepeatOne
                                    else -> Icons.Filled.Repeat
                                },
                                contentDescription = "Repetir",
                                tint = if (playerState.repeatMode != Player.REPEAT_MODE_OFF) HiResGold else Color.LightGray,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    AudioOutputDeviceText()
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
            // Top Bar
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = "Volver",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "REPRODUCIENDO AHORA",
                    color = Color.LightGray,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (lyricsText != null) {
                        IconButton(onClick = { showLyrics = !showLyrics }) {
                            Icon(
                                imageVector = Icons.Filled.List,
                                contentDescription = "Letras",
                                tint = if (showLyrics) HiResGold else Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { showDetailsMenu = true }) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "Opciones",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        androidx.compose.material3.DropdownMenu(
                            expanded = showDetailsMenu,
                            onDismissRequest = { showDetailsMenu = false },
                            modifier = Modifier.background(Color.DarkGray)
                        ) {
                            if (lyricsText == null && !isFetchingLyrics) {
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text("Sincronizar Letra", color = Color.White) },
                                    onClick = { 
                                        showDetailsMenu = false
                                        fetchLyrics() 
                                    }
                                )
                            }
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text("Detalles de Pista", color = Color.White) },
                                onClick = { 
                                    showDetailsMenu = false
                                    showDetailsDialog = true
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            AnimatedContent(
                targetState = showLyrics,
                label = "lyrics_transition",
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) { isLyricsVisible ->
                if (isLyricsVisible) {
                    // MODO LETRAS: Carátula pequeña a la izquierda, título a la derecha, letras abajo
                    Column(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        // Header compacto estilo Apple Music
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(song.albumArtUri)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "Album Art",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = song.title,
                                        color = Color.White,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (isHiRes) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Box(
                                            modifier = Modifier
                                                .background(HiResGold.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
                                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "Hi-Res",
                                                color = HiResGold,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "${song.artist} • ${song.album}",
                                    color = Color.LightGray,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = {
                                isFavorite = !isFavorite
                                onToggleFavorite()
                            }) {
                                Icon(
                                    imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                    contentDescription = "Favorito",
                                    tint = if (isFavorite) Color.Red else Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }

                        if (isFetchingLyrics) {
                            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                LoadingDots()
                            }
                        } else if (lyricsText != null) {
                            // Vista de letras usando todo el espacio inferior
                            LyricsView(
                                lyrics = lyricsText ?: "", 
                                mediaController = mediaController,
                                isPlaying = playerState.isPlaying,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Text("No hay letra disponible", color = Color.Gray, fontSize = 18.sp)
                            }
                        }
                    }
                } else {
                    // MODO NORMAL: Carátula grande, Título/Artista abajo
                    Column(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(song.albumArtUri)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "Album Art",
                                contentScale = ContentScale.Crop, // Esto evita los marcos negros si la imagen no es cuadrada
                                modifier = Modifier
                                    .aspectRatio(1f, matchHeightConstraintsFirst = true)
                                    .clip(RoundedCornerShape(16.dp))
                            )
                        }

                        Spacer(modifier = Modifier.height(32.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = song.title,
                                        color = Color.White,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )

                                    if (isHiRes) {
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Box(
                                            modifier = Modifier
                                                .background(HiResGold.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "Hi-Res",
                                                color = HiResGold,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "${song.artist} • ${song.album}",
                                    color = Color.LightGray,
                                    fontSize = 16.sp,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }

                            IconButton(onClick = {
                                isFavorite = !isFavorite
                                onToggleFavorite()
                            }) {
                                Icon(
                                    imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                    contentDescription = "Favorito",
                                    tint = if (isFavorite) Color.Red else Color.White,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            PlayerSeekBar(song, playerState.isPlaying, mediaController)
            Spacer(modifier = Modifier.height(16.dp))

            // Playback Controls - all driven by playerState (reactive)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    mediaController?.shuffleModeEnabled = !(mediaController?.shuffleModeEnabled ?: false)
                }) {
                    Icon(
                        imageVector = Icons.Filled.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (playerState.shuffleModeEnabled) HiResGold else Color.LightGray,
                        modifier = Modifier.size(28.dp)
                    )
                }
                IconButton(onClick = { mediaController?.seekToPreviousMediaItem() }) {
                    Icon(
                        imageVector = Icons.Filled.SkipPrevious,
                        contentDescription = "Anterior",
                        tint = Color.White,
                        modifier = Modifier.size(40.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(Color.White)
                        .clickable {
                            mediaController?.let {
                                if (it.isPlaying) it.pause() else it.play()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (playerState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = TrueBlack,
                        modifier = Modifier.size(40.dp)
                    )
                }
                IconButton(onClick = { mediaController?.seekToNextMediaItem() }) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
                        contentDescription = "Siguiente",
                        tint = Color.White,
                        modifier = Modifier.size(40.dp)
                    )
                }
                IconButton(onClick = {
                    mediaController?.let {
                        it.repeatMode = when (it.repeatMode) {
                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
                            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
                            else -> Player.REPEAT_MODE_OFF
                        }
                    }
                }) {
                    Icon(
                        imageVector = when (playerState.repeatMode) {
                            Player.REPEAT_MODE_ONE -> Icons.Filled.RepeatOne
                            else -> Icons.Filled.Repeat
                        },
                        contentDescription = "Repetir",
                        tint = if (playerState.repeatMode != Player.REPEAT_MODE_OFF) HiResGold else Color.LightGray,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
            
            AudioOutputDeviceText()
        }
    }
}

    if (showDetailsDialog) {
        TrackDetailsDialog(song = song, onDismiss = { showDetailsDialog = false })
    }
}

@Composable
fun TrackDetailsDialog(song: Song, onDismiss: () -> Unit) {
    var bitrate by remember { mutableStateOf("Desconocido") }
    var sampleRate by remember { mutableStateOf("Desconocido") }
    var format by remember { mutableStateOf("Desconocido") }
    var bitDepth by remember { mutableStateOf("Desconocido") }
    var year by remember { mutableStateOf("Desconocido") }
    var trackNum by remember { mutableStateOf("Desconocido") }
    var discNum by remember { mutableStateOf("Desconocido") }
    
    val formatDuration = { ms: Long ->
        val totalSecs = ms / 1000
        val mins = totalSecs / 60
        val secs = totalSecs % 60
        String.format("%02d:%02d", mins, secs)
    }
    
    LaunchedEffect(song.dataPath) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val retriever = android.media.MediaMetadataRetriever()
                retriever.setDataSource(song.dataPath)
                val br = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_BITRATE)
                val sr = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                val mime = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                
                if (br != null) {
                    val kbps = br.toInt() / 1000
                    bitrate = "$kbps kbps"
                }
                if (sr != null) {
                    val khz = sr.toFloat() / 1000f
                    sampleRate = "$khz kHz"
                }
                if (mime != null) {
                    format = mime.split("/").last().uppercase()
                }
                
                val y = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_YEAR)
                val t = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                val d = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)
                
                if (y != null) year = y
                if (t != null) trackNum = t
                if (d != null) discNum = d
                
                // Extraer bit depth con jaudiotagger
                try {
                    val f = java.io.File(song.dataPath)
                    val audioFile = org.jaudiotagger.audio.AudioFileIO.read(f)
                    val bits = audioFile.audioHeader.bitsPerSample
                    if (bits > 0) {
                        bitDepth = "$bits bits"
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                
                retriever.release()
            } catch (e: Exception) {
                // Ignore
            }
        }
    }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text("Cerrar", color = HiResGold)
            }
        },
        title = { Text("Detalles de la Pista", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text("Ruta: ${song.dataPath}", color = Color.LightGray, fontSize = 12.sp)
                Spacer(modifier = Modifier.height(16.dp))
                
                // Metadata básica
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Título:", color = Color.White, fontWeight = FontWeight.Medium)
                    Text(song.title, color = HiResGold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).padding(start = 16.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Artista:", color = Color.White, fontWeight = FontWeight.Medium)
                    Text(song.artist, color = HiResGold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).padding(start = 16.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Álbum:", color = Color.White, fontWeight = FontWeight.Medium)
                    Text(song.album, color = HiResGold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).padding(start = 16.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Año:", color = Color.White, fontWeight = FontWeight.Medium)
                    Text(year, color = HiResGold)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Pista:", color = Color.White, fontWeight = FontWeight.Medium)
                    Text(trackNum, color = HiResGold)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Disco:", color = Color.White, fontWeight = FontWeight.Medium)
                    Text(discNum, color = HiResGold)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Duración:", color = Color.White, fontWeight = FontWeight.Medium)
                    Text(formatDuration(song.durationMs), color = HiResGold)
                }
                
                Spacer(modifier = Modifier.height(16.dp))
                androidx.compose.material3.HorizontalDivider(color = Color.DarkGray)
                Spacer(modifier = Modifier.height(16.dp))
                
                // Metadata técnica
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Formato:", color = Color.White, fontWeight = FontWeight.Medium)
                    Text(format, color = HiResGold)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Profundidad de Bits:", color = Color.White, fontWeight = FontWeight.Medium)
                    Text(bitDepth, color = HiResGold)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Velocidad (Bitrate):", color = Color.White, fontWeight = FontWeight.Medium)
                    Text(bitrate, color = HiResGold)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Frecuencia (Sample Rate):", color = Color.White, fontWeight = FontWeight.Medium)
                    Text(sampleRate, color = HiResGold)
                }
            }
        },
        containerColor = TrueBlack
    )
}

@Composable
fun AudioOutputDeviceText() {
    val context = LocalContext.current
    var deviceName by remember { mutableStateOf("Cargando...") }
    var isBluetooth by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val mediaRouter = context.getSystemService(android.content.Context.MEDIA_ROUTER_SERVICE) as? android.media.MediaRouter
        val callback = object : android.media.MediaRouter.SimpleCallback() {
            override fun onRouteSelected(router: android.media.MediaRouter?, type: Int, info: android.media.MediaRouter.RouteInfo?) {
                updateDevice(info)
            }
            override fun onRouteUnselected(router: android.media.MediaRouter?, type: Int, info: android.media.MediaRouter.RouteInfo?) {}
            override fun onRouteAdded(router: android.media.MediaRouter?, info: android.media.MediaRouter.RouteInfo?) {}
            override fun onRouteRemoved(router: android.media.MediaRouter?, info: android.media.MediaRouter.RouteInfo?) {}
            override fun onRouteChanged(router: android.media.MediaRouter?, info: android.media.MediaRouter.RouteInfo?) {
                updateDevice(mediaRouter?.getSelectedRoute(android.media.MediaRouter.ROUTE_TYPE_LIVE_AUDIO))
            }
            
            private fun updateDevice(route: android.media.MediaRouter.RouteInfo?) {
                if (route != null) {
                    deviceName = route.name?.toString() ?: "Dispositivo"
                    isBluetooth = route.deviceType == android.media.MediaRouter.RouteInfo.DEVICE_TYPE_BLUETOOTH
                }
            }
        }
        
        // Initial fetch
        val currentRoute = mediaRouter?.getSelectedRoute(android.media.MediaRouter.ROUTE_TYPE_LIVE_AUDIO)
        if (currentRoute != null) {
            deviceName = currentRoute.name?.toString() ?: "Dispositivo"
            isBluetooth = currentRoute.deviceType == android.media.MediaRouter.RouteInfo.DEVICE_TYPE_BLUETOOTH
        }

        mediaRouter?.addCallback(android.media.MediaRouter.ROUTE_TYPE_LIVE_AUDIO, callback)
        
        // Cleanup when composable leaves composition
        kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation {
                mediaRouter?.removeCallback(callback)
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (isBluetooth) Icons.Filled.Bluetooth else Icons.Filled.Speaker,
            contentDescription = null,
            tint = Color.LightGray,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Reproduciendo en $deviceName",
            color = Color.LightGray,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun LyricsView(
    lyrics: String,
    mediaController: MediaController?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    var currentPosition by remember { mutableLongStateOf(0L) }
    
    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            currentPosition = mediaController?.currentPosition ?: 0L
            delay(200)
        }
    }

    val listState = rememberLazyListState()
    val lyricLines = remember(lyrics) {
        val originalLines = com.jecfalo.music.lyrics.LyricsParser.parseLrc(lyrics)
        val withGaps = mutableListOf<com.jecfalo.music.lyrics.LyricLine>()
        
        if (originalLines.isNotEmpty()) {
            // Si hay un espacio grande antes de la primera letra (intro instrumental)
            if (originalLines.first().timeMs > 4000) {
                withGaps.add(com.jecfalo.music.lyrics.LyricLine(0L, "[INSTRUMENTAL]"))
            }
            
            for (i in 0 until originalLines.size - 1) {
                withGaps.add(originalLines[i])
                val currentLineTime = originalLines[i].timeMs
                val nextLineTime = originalLines[i+1].timeMs
                // Si la brecha entre frases es de más de 8 segundos, metemos puntos instrumentales
                if (nextLineTime - currentLineTime > 8000) {
                    withGaps.add(com.jecfalo.music.lyrics.LyricLine(currentLineTime + 3000, "[INSTRUMENTAL]"))
                }
            }
            withGaps.add(originalLines.last())
        }
        withGaps
    }
    
    // Find current line index
    var currentIndex by remember { mutableIntStateOf(0) }

    // Reset index when lyrics change (song transition)
    LaunchedEffect(lyricLines) {
        currentIndex = 0
    }
    
    LaunchedEffect(currentPosition, lyricLines) {
        if (lyricLines.isEmpty()) return@LaunchedEffect
        // Bounds safety: clamp currentIndex if lyricLines shrank
        if (currentIndex >= lyricLines.size) {
            currentIndex = 0
            return@LaunchedEffect
        }
        val nextIndex = currentIndex + 1
        if (nextIndex < lyricLines.size && currentPosition >= lyricLines[nextIndex].timeMs) {
            val index = lyricLines.indexOfLast { it.timeMs <= currentPosition }
            if (index != -1 && index != currentIndex) {
                currentIndex = index
            }
        } else if (currentIndex > 0 && currentPosition < lyricLines[currentIndex].timeMs) {
            val index = lyricLines.indexOfLast { it.timeMs <= currentPosition }
            if (index != -1 && index != currentIndex) {
                currentIndex = index
            }
        } else if (currentIndex == 0) {
             val index = lyricLines.indexOfLast { it.timeMs <= currentPosition }
             if (index != -1 && index != currentIndex) {
                currentIndex = index
            }
        }
    }

    // Auto-scroll logic
    var isAutoScrollPaused by remember { mutableStateOf(false) }
    
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            isAutoScrollPaused = true
        } else {
            // Resume after 3 seconds of no scrolling
            delay(3000)
            isAutoScrollPaused = false
        }
    }

    LaunchedEffect(currentIndex) {
        if (!isAutoScrollPaused && currentIndex >= 0 && currentIndex < lyricLines.size) {
            // Smoothly animate to the current line, trying to keep it near the center (offset slightly)
            listState.animateScrollToItem(currentIndex, scrollOffset = -200)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.Start, // Estilo Apple Music: Alineado a la izquierda
        contentPadding = PaddingValues(vertical = 120.dp) // Espacio para que la línea activa pueda quedar en medio
    ) {
        itemsIndexed(lyricLines) { index, line ->
            val isCurrentLine = index == currentIndex
            
            if (line.text == "[INSTRUMENTAL]") {
                InstrumentalDots(
                    isActive = isCurrentLine,
                    modifier = Modifier
                        .padding(vertical = 12.dp)
                        .padding(start = 8.dp, end = 24.dp)
                )
            } else {
                val color = if (isCurrentLine) HiResGold else Color.White.copy(alpha = 0.5f)
                // Estilo Apple Music: Texto mucho más grande para la línea activa
                val fontSize = if (isCurrentLine) 32.sp else 22.sp
                val fontWeight = if (isCurrentLine) FontWeight.Bold else FontWeight.Medium

                Text(
                    text = line.text,
                    color = color,
                    fontSize = fontSize,
                    fontWeight = fontWeight,
                    textAlign = TextAlign.Start, // Alineado a la izquierda
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                        .padding(start = 8.dp, end = 24.dp)
                )
            }
        }
    }
}

@Composable
fun PlayerSeekBar(
    song: com.jecfalo.music.library.model.Song,
    isPlaying: Boolean,
    mediaController: androidx.media3.session.MediaController?
) {
    var currentPosition by remember { mutableLongStateOf(0L) }
    var isDragging by remember { mutableStateOf(false) }
    var sliderPosition by remember { mutableStateOf(0f) }

    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            if (!isDragging) {
                currentPosition = mediaController?.currentPosition ?: 0L
                sliderPosition = currentPosition.toFloat()
            }
            kotlinx.coroutines.delay(1000)
        }
    }
    
    // In case user manually seeks via previous/next buttons while paused
    LaunchedEffect(mediaController?.currentPosition) {
        if (!isPlaying && !isDragging) {
            currentPosition = mediaController?.currentPosition ?: 0L
            sliderPosition = currentPosition.toFloat()
        }
    }

    val formatTime = { ms: Long ->
        val totalSeconds = ms / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)
    }

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        androidx.compose.material3.Slider(
            value = sliderPosition,
            onValueChange = { 
                isDragging = true
                sliderPosition = it 
            },
            onValueChangeFinished = {
                isDragging = false
                currentPosition = sliderPosition.toLong()
                mediaController?.seekTo(currentPosition)
            },
            valueRange = 0f..(song.durationMs.coerceAtLeast(1L).toFloat()),
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = HiResGold,
                activeTrackColor = HiResGold,
                inactiveTrackColor = Color.DarkGray
            )
        )
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = formatTime(sliderPosition.toLong()), color = Color.LightGray, fontSize = 12.sp)
            Text(text = formatTime(song.durationMs), color = Color.LightGray, fontSize = 12.sp)
        }
    }
}

/**
 * LoadingDots
 * 
 * Componente visual que muestra 3 puntos animados que rebotan su opacidad.
 * Se utiliza como indicador de carga para mostrar al usuario que la letra
 * está siendo obtenida de la red (estilo Apple Music).
 */
@Composable
fun LoadingDots() {
    val infiniteTransition = rememberInfiniteTransition(label = "dots_transition")
    
    val dot1Alpha by infiniteTransition.animateFloat(
        initialValue = 0.2f, targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(600), repeatMode = RepeatMode.Reverse),
        label = "dot1"
    )
    val dot2Alpha by infiniteTransition.animateFloat(
        initialValue = 0.2f, targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(600, delayMillis = 200), repeatMode = RepeatMode.Reverse),
        label = "dot2"
    )
    val dot3Alpha by infiniteTransition.animateFloat(
        initialValue = 0.2f, targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(600, delayMillis = 400), repeatMode = RepeatMode.Reverse),
        label = "dot3"
    )

    Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(16.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.White.copy(alpha = dot1Alpha)))
        Spacer(modifier = Modifier.width(12.dp))
        Box(modifier = Modifier.size(16.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.White.copy(alpha = dot2Alpha)))
        Spacer(modifier = Modifier.width(12.dp))
        Box(modifier = Modifier.size(16.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.White.copy(alpha = dot3Alpha)))
    }
}

/**
 * InstrumentalDots
 * 
 * Componente que muestra 3 puntos para los espacios instrumentales (gaps)
 * entre letras. Cuando se activa, los puntos brillan en color dorado (HiResGold)
 * animándose de forma secuencial. Cuando están inactivos, son grises.
 */
@Composable
fun InstrumentalDots(isActive: Boolean, modifier: Modifier = Modifier) {
    if (!isActive) {
        val color = Color.White.copy(alpha = 0.3f)
        Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(12.dp).clip(androidx.compose.foundation.shape.CircleShape).background(color))
            Spacer(modifier = Modifier.width(10.dp))
            Box(modifier = Modifier.size(12.dp).clip(androidx.compose.foundation.shape.CircleShape).background(color))
            Spacer(modifier = Modifier.width(10.dp))
            Box(modifier = Modifier.size(12.dp).clip(androidx.compose.foundation.shape.CircleShape).background(color))
        }
        return
    }

    val infiniteTransition = rememberInfiniteTransition(label = "instrumental_transition")
    val alpha1 by infiniteTransition.animateFloat(
        initialValue = 0.4f, targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(500), repeatMode = RepeatMode.Reverse),
        label = "a1"
    )
    val alpha2 by infiniteTransition.animateFloat(
        initialValue = 0.4f, targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(500, delayMillis = 200), repeatMode = RepeatMode.Reverse),
        label = "a2"
    )
    val alpha3 by infiniteTransition.animateFloat(
        initialValue = 0.4f, targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(500, delayMillis = 400), repeatMode = RepeatMode.Reverse),
        label = "a3"
    )

    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(14.dp).clip(androidx.compose.foundation.shape.CircleShape).background(HiResGold.copy(alpha = alpha1)))
        Spacer(modifier = Modifier.width(10.dp))
        Box(modifier = Modifier.size(14.dp).clip(androidx.compose.foundation.shape.CircleShape).background(HiResGold.copy(alpha = alpha2)))
        Spacer(modifier = Modifier.width(10.dp))
        Box(modifier = Modifier.size(14.dp).clip(androidx.compose.foundation.shape.CircleShape).background(HiResGold.copy(alpha = alpha3)))
    }
}


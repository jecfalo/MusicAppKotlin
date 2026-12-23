package com.jecfalo.music.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import kotlinx.coroutines.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.jecfalo.music.library.model.getArtModel
import com.jecfalo.music.lyrics.LoadingDots
import com.jecfalo.music.lyrics.LyricsScreen
import com.jecfalo.music.lyrics.LyricsView
import com.jecfalo.music.share.ShareCardPreviewDialog
import com.jecfalo.music.share.ShareTarget
import com.jecfalo.music.theme.AuraYellow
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
    isVisible: Boolean = true,
    onBack: () -> Unit = {},
    onToggleFavorite: () -> Unit = {}
) {
    val context = LocalContext.current
    val isFavorite = song.isFavorite
    var lyricsText by remember(song.id) { mutableStateOf<String?>(null) }
    var isFetchingLyrics by remember(song.id) { mutableStateOf(false) }
    var hasAttemptedFetch by remember(song.id) { mutableStateOf(false) }
    var fetchJob by remember(song.id) { mutableStateOf<Job?>(null) }

    val coroutineScope = rememberCoroutineScope()
    var showDetailsMenu by remember { mutableStateOf(false) }
    var showDetailsDialog by remember { mutableStateOf(false) }
    var showShareDialog by remember(song.id) { mutableStateOf(false) }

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

    BackHandler(enabled = isVisible && showLyrics) {
        showLyrics = false
    }

    val artModel = remember(song.id, song.albumId) { song.getArtModel(context) }
    val heroArtRequest = remember(artModel) {
        ImageRequest.Builder(context)
            .data(artModel)
            .size(720, 720)
            .crossfade(true)
            .build()
    }
    val palette = rememberAlbumArtPalette(artModel)
    val topLeftColor by animateColorAsState(
        palette.topEdgeStops.getOrElse(0) { palette.topEdgeColor },
        tween(700),
        label = "edgeTL"
    )
    val topCenterColor by animateColorAsState(
        palette.topEdgeStops.getOrElse(1) { palette.topEdgeColor },
        tween(700),
        label = "edgeTC"
    )
    val topRightColor by animateColorAsState(
        palette.topEdgeStops.getOrElse(2) { palette.topEdgeColor },
        tween(700),
        label = "edgeTR"
    )
    val bottomLeftColor by animateColorAsState(
        palette.bottomEdgeStops.getOrElse(0) { palette.controlsBaseColor },
        tween(700),
        label = "edgeBL"
    )
    val bottomCenterColor by animateColorAsState(
        palette.bottomEdgeStops.getOrElse(1) { palette.controlsBaseColor },
        tween(700),
        label = "edgeBC"
    )
    val bottomRightColor by animateColorAsState(
        palette.bottomEdgeStops.getOrElse(2) { palette.controlsBaseColor },
        tween(700),
        label = "edgeBR"
    )
    val topBarColor by animateColorAsState(if (palette.isTopLight) Color.Black else Color.White, tween(400), label = "topBarColor")
    val controlsColor by animateColorAsState(if (palette.isControlsLight) Color.Black else Color.White, tween(400), label = "controlsColor")
    val playButtonIconColor by animateColorAsState(if (palette.isControlsLight) Color.White else Color.Black, tween(400), label = "playIconColor")
    val hiResBadgeBg = AuraYellow.copy(alpha = 0.28f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (isVisible) {
                    Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Main).changes.forEach { it.consume() }
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        // Fondo animado multicolor compartido entre modo vertical y horizontal
        AppleMusicAnimatedBackground(
            palette = palette,
            isPlaying = playerState.isPlaying,
            modifier = Modifier.fillMaxSize()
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
                        model = heroArtRequest,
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
                            Icon(imageVector = Icons.Filled.KeyboardArrowDown, contentDescription = "Volver", tint = controlsColor, modifier = Modifier.size(32.dp))
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        Text("REPRODUCIENDO AHORA", color = controlsColor.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                        Spacer(modifier = Modifier.weight(1f))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.animation.AnimatedVisibility(
                                visible = lyricsText != null,
                                enter = fadeIn(animationSpec = tween(300)) + scaleIn(animationSpec = tween(300)),
                                exit = fadeOut(animationSpec = tween(200)) + scaleOut(animationSpec = tween(200))
                            ) {
                                IconButton(onClick = { showLyrics = !showLyrics }) {
                                    Icon(imageVector = Icons.Filled.FormatQuote, contentDescription = "Letras", tint = if (showLyrics) AuraYellow else controlsColor, modifier = Modifier.size(28.dp))
                                }
                            }
                            IconButton(onClick = { showShareDialog = true }) {
                                Icon(imageVector = Icons.Filled.Share, contentDescription = "Compartir", tint = controlsColor, modifier = Modifier.size(24.dp))
                            }
                            Box {
                                IconButton(onClick = { showDetailsMenu = true }) {
                                    Icon(imageVector = Icons.Filled.MoreVert, contentDescription = "Opciones", tint = controlsColor, modifier = Modifier.size(28.dp))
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
                                        text = { Text("Compartir en Instagram", color = Color.White) },
                                        onClick = { showDetailsMenu = false; showShareDialog = true }
                                    )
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
                                    contentColor = controlsColor,
                                    activeColor = AuraYellow,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("No hay letra disponible", color = controlsColor.copy(alpha = 0.6f), fontSize = 18.sp)
                                }
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = song.title,
                                        color = controlsColor,
                                        fontSize = 21.sp,
                                        fontFamily = FontFamily.SansSerif,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (isHiRes) {
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Box(modifier = Modifier.background(hiResBadgeBg, RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 2.dp)) {
                                            Text("Hi-Res", color = AuraYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "${song.artist} • ${song.album}",
                                    color = controlsColor.copy(alpha = 0.65f),
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    PlayerSeekBar(
                        song = song,
                        isPlaying = playerState.isPlaying,
                        mediaController = mediaController,
                        contentColor = controlsColor,
                        accentColor = AuraYellow
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    // Playback Controls
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { mediaController?.shuffleModeEnabled = !(mediaController?.shuffleModeEnabled ?: false) }) {
                            Icon(imageVector = Icons.Filled.Shuffle, contentDescription = "Shuffle", tint = if (playerState.shuffleModeEnabled) AuraYellow else controlsColor.copy(alpha = 0.7f), modifier = Modifier.size(26.dp))
                        }
                        IconButton(onClick = { mediaController?.seekToPreviousMediaItem() }) {
                            Icon(imageVector = Icons.Filled.SkipPrevious, contentDescription = "Anterior", tint = controlsColor, modifier = Modifier.size(36.dp))
                        }
                        Box(
                            modifier = Modifier.size(64.dp).clip(CircleShape).background(controlsColor).clickable {
                                mediaController?.let {
                                    if (computeEffectiveIsPlaying(it.isPlaying, it.playWhenReady, it.playbackState)) {
                                        it.pause()
                                    } else {
                                        it.play()
                                    }
                                }
                            },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(imageVector = if (playerState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = "Play/Pause", tint = playButtonIconColor, modifier = Modifier.size(36.dp))
                        }
                        IconButton(onClick = { mediaController?.seekToNextMediaItem() }) {
                            Icon(imageVector = Icons.Filled.SkipNext, contentDescription = "Siguiente", tint = controlsColor, modifier = Modifier.size(36.dp))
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
                                tint = if (playerState.repeatMode != Player.REPEAT_MODE_OFF) AuraYellow else controlsColor,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        AudioOutputDeviceText(contentColor = controlsColor.copy(alpha = 0.55f))
                    }
                }
            }
        } else {
            Crossfade(
                targetState = showLyrics,
                animationSpec = tween(260),
                label = "player_lyrics_crossfade"
            ) { isLyricsVisible ->
                if (isLyricsVisible) {
                    LyricsScreen(
                        song = song,
                        artModel = artModel,
                        isHiRes = isHiRes,
                        isFavorite = isFavorite,
                        isControlsLight = palette.isControlsLight,
                        palette = palette,
                        lyricsText = lyricsText,
                        isFetchingLyrics = isFetchingLyrics,
                        playerState = playerState,
                        mediaController = mediaController,
                        onClose = { showLyrics = false },
                        onToggleFavorite = onToggleFavorite
                    )
                } else {
                    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (isVisible) {
                    Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Main).changes.forEach { it.consume() }
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
                        // 0. Proyección pura de los colores de borde superior e inferior (sin repetir la carátula)
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            val topBandH = h * 0.44f
                            val topEdgeAvg = Color(
                                red = (topLeftColor.red + topCenterColor.red + topRightColor.red) / 3f,
                                green = (topLeftColor.green + topCenterColor.green + topRightColor.green) / 3f,
                                blue = (topLeftColor.blue + topCenterColor.blue + topRightColor.blue) / 3f
                            )

                            // Base vertical superior del borde hacia el fondo animado
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0.00f to topEdgeAvg,
                                    0.45f to topEdgeAvg.copy(alpha = 0.85f),
                                    0.78f to topEdgeAvg.copy(alpha = 0.30f),
                                    1.00f to Color.Transparent,
                                    startY = 0f,
                                    endY = topBandH
                                )
                            )

                            // Radiación horizontal desde el borde superior (izquierda / centro / derecha)
                            val topRadius = w * 0.85f
                            val topCenterY = h * 0.08f
                            drawCircle(
                                brush = Brush.radialGradient(
                                    0.00f to topLeftColor.copy(alpha = 0.90f),
                                    0.55f to topLeftColor.copy(alpha = 0.42f),
                                    1.00f to Color.Transparent,
                                    center = Offset(w * 0.14f, topCenterY),
                                    radius = topRadius
                                ),
                                radius = topRadius,
                                center = Offset(w * 0.14f, topCenterY)
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    0.00f to topCenterColor.copy(alpha = 0.88f),
                                    0.55f to topCenterColor.copy(alpha = 0.38f),
                                    1.00f to Color.Transparent,
                                    center = Offset(w * 0.50f, topCenterY * 0.7f),
                                    radius = topRadius
                                ),
                                radius = topRadius,
                                center = Offset(w * 0.50f, topCenterY * 0.7f)
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    0.00f to topRightColor.copy(alpha = 0.90f),
                                    0.55f to topRightColor.copy(alpha = 0.42f),
                                    1.00f to Color.Transparent,
                                    center = Offset(w * 0.86f, topCenterY),
                                    radius = topRadius
                                ),
                                radius = topRadius,
                                center = Offset(w * 0.86f, topCenterY)
                            )

                            // Radiación suave desde el borde inferior hacia la zona de controles
                            val bottomRadius = w * 0.90f
                            val bottomCenterY = h * 0.58f
                            drawCircle(
                                brush = Brush.radialGradient(
                                    0.00f to bottomLeftColor.copy(alpha = 0.65f),
                                    0.55f to bottomLeftColor.copy(alpha = 0.25f),
                                    1.00f to Color.Transparent,
                                    center = Offset(w * 0.18f, bottomCenterY),
                                    radius = bottomRadius
                                ),
                                radius = bottomRadius,
                                center = Offset(w * 0.18f, bottomCenterY)
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    0.00f to bottomCenterColor.copy(alpha = 0.62f),
                                    0.55f to bottomCenterColor.copy(alpha = 0.22f),
                                    1.00f to Color.Transparent,
                                    center = Offset(w * 0.50f, bottomCenterY + h * 0.04f),
                                    radius = bottomRadius
                                ),
                                radius = bottomRadius,
                                center = Offset(w * 0.50f, bottomCenterY + h * 0.04f)
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    0.00f to bottomRightColor.copy(alpha = 0.65f),
                                    0.55f to bottomRightColor.copy(alpha = 0.25f),
                                    1.00f to Color.Transparent,
                                    center = Offset(w * 0.82f, bottomCenterY),
                                    radius = bottomRadius
                                ),
                                radius = bottomRadius,
                                center = Offset(w * 0.82f, bottomCenterY)
                            )
                        }

                        // 1. Velo sutil para legibilidad de controles dejando fluir el color uniforme animado
                        val veilBrush = if (palette.isControlsLight) {
                            Brush.verticalGradient(
                                0.00f to Color.Transparent,
                                0.42f to Color.Transparent,
                                0.72f to palette.controlsBaseColor.copy(alpha = 0.18f),
                                1.00f to palette.controlsBottomColor.copy(alpha = 0.34f)
                            )
                        } else {
                            Brush.verticalGradient(
                                0.00f to Color.Transparent,
                                0.42f to Color.Transparent,
                                0.72f to TrueBlack.copy(alpha = 0.12f),
                                0.88f to TrueBlack.copy(alpha = 0.26f),
                                1.00f to TrueBlack.copy(alpha = 0.40f)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(veilBrush)
                        )

                        // Main Player Content: artwork anchored directly above info/controls
                        Column(modifier = Modifier.fillMaxSize()) {
                            Spacer(modifier = Modifier.statusBarsPadding().height(48.dp))

                            BoxWithConstraints(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = BiasAlignment(0f, 0.55f)
                            ) {
                                val artSize = minOf(maxWidth, maxHeight)
                                Box(
                                    modifier = Modifier
                                        .size(artSize)
                                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                        .drawWithContent {
                                            drawContent()
                                            drawRect(
                                                brush = Brush.verticalGradient(
                                                    0.00f to Color.Transparent,
                                                    0.05f to Color.Black.copy(alpha = 0.22f),
                                                    0.11f to Color.Black.copy(alpha = 0.62f),
                                                    0.17f to Color.Black.copy(alpha = 0.90f),
                                                    0.22f to Color.Black,
                                                    0.76f to Color.Black,
                                                    0.82f to Color.Black.copy(alpha = 0.88f),
                                                    0.88f to Color.Black.copy(alpha = 0.56f),
                                                    0.94f to Color.Black.copy(alpha = 0.22f),
                                                    1.00f to Color.Transparent
                                                ),
                                                blendMode = BlendMode.DstIn
                                            )
                                        }
                                ) {
                                    AsyncImage(
                                        model = heroArtRequest,
                                        contentDescription = "Album Art",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            // Song Info Row
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = song.title,
                                            color = controlsColor,
                                            fontSize = 22.sp,
                                            fontFamily = FontFamily.SansSerif,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )

                                        if (isHiRes) {
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Box(
                                                modifier = Modifier
                                                    .background(hiResBadgeBg, RoundedCornerShape(6.dp))
                                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = "Hi-Res",
                                                    color = AuraYellow,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "${song.artist} • ${song.album}",
                                        color = controlsColor.copy(alpha = 0.65f),
                                        fontSize = 15.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                IconButton(onClick = onToggleFavorite) {
                                    Icon(
                                        imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                        contentDescription = "Favorito",
                                        tint = if (isFavorite) Color(0xFFE60104) else controlsColor,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(20.dp))
                            PlayerSeekBar(
                                song = song,
                                isPlaying = playerState.isPlaying,
                                mediaController = mediaController,
                                contentColor = controlsColor,
                                accentColor = AuraYellow
                            )
                            Spacer(modifier = Modifier.height(24.dp))

                            // Playback Controls - all driven by playerState (reactive)
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = {
                                    mediaController?.shuffleModeEnabled = !(mediaController?.shuffleModeEnabled ?: false)
                                }) {
                                    Icon(
                                        imageVector = Icons.Filled.Shuffle,
                                        contentDescription = "Shuffle",
                                        tint = if (playerState.shuffleModeEnabled) AuraYellow else controlsColor.copy(alpha = 0.7f),
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                IconButton(onClick = { mediaController?.seekToPreviousMediaItem() }) {
                                    Icon(
                                        imageVector = Icons.Filled.SkipPrevious,
                                        contentDescription = "Anterior",
                                        tint = controlsColor,
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(CircleShape)
                                        .background(controlsColor)
                                        .clickable {
                                            mediaController?.let {
                                                if (computeEffectiveIsPlaying(it.isPlaying, it.playWhenReady, it.playbackState)) {
                                                    it.pause()
                                                } else {
                                                    it.play()
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (playerState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                        contentDescription = "Play/Pause",
                                        tint = playButtonIconColor,
                                        modifier = Modifier.size(38.dp)
                                    )
                                }
                                IconButton(onClick = { mediaController?.seekToNextMediaItem() }) {
                                    Icon(
                                        imageVector = Icons.Filled.SkipNext,
                                        contentDescription = "Siguiente",
                                        tint = controlsColor,
                                        modifier = Modifier.size(36.dp)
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
                                        tint = if (playerState.repeatMode != Player.REPEAT_MODE_OFF) AuraYellow else controlsColor,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(22.dp))

                            // Bottom Footer Bar
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = lyricsText != null,
                                    enter = fadeIn(animationSpec = tween(300)) + scaleIn(animationSpec = tween(300)),
                                    exit = fadeOut(animationSpec = tween(200)) + scaleOut(animationSpec = tween(200)),
                                    modifier = Modifier.align(Alignment.CenterStart)
                                ) {
                                    IconButton(onClick = { showLyrics = true }) {
                                        Icon(
                                            imageVector = Icons.Filled.FormatQuote,
                                            contentDescription = "Ver letras",
                                            tint = controlsColor,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                }
                                AudioOutputDeviceText(
                                    contentColor = controlsColor.copy(alpha = 0.55f),
                                    modifier = Modifier.align(Alignment.Center)
                                )
                                Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                                    IconButton(onClick = { showDetailsMenu = true }) {
                                        Icon(
                                            imageVector = Icons.Filled.MoreVert,
                                            contentDescription = "Opciones",
                                            tint = controlsColor,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                    androidx.compose.material3.DropdownMenu(
                                        expanded = showDetailsMenu,
                                        onDismissRequest = { showDetailsMenu = false },
                                        modifier = Modifier.background(Color.DarkGray)
                                    ) {
                                        if (lyricsText != null) {
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = { Text("Ver Letra", color = Color.White) },
                                                onClick = {
                                                    showDetailsMenu = false
                                                    showLyrics = true
                                                }
                                            )
                                        }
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
                                            text = { Text("Compartir en Instagram", color = Color.White) },
                                            onClick = {
                                                showDetailsMenu = false
                                                showShareDialog = true
                                            }
                                        )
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

                        // Top Bar Overlay
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                                .padding(top = 4.dp, start = 12.dp, end = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = onBack) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = "Volver",
                                    tint = topBarColor,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                            Text(
                                text = "REPRODUCIENDO AHORA",
                                color = topBarColor.copy(alpha = 0.85f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { showShareDialog = true }) {
                                Icon(
                                    imageVector = Icons.Filled.Share,
                                    contentDescription = "Compartir",
                                    tint = topBarColor,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDetailsDialog) {
        TrackDetailsDialog(song = song, onDismiss = { showDetailsDialog = false })
    }

    if (showShareDialog) {
        ShareCardPreviewDialog(
            target = ShareTarget.SongCard(
                title = song.title,
                artist = song.artist,
                album = song.album,
                isHiRes = isHiRes,
                artModel = artModel
            ),
            onDismiss = { showShareDialog = false }
        )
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
            val retriever = android.media.MediaMetadataRetriever()
            try {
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
                
                // Extraer bit depth con jaudiotagger (inicialización perezosa)
                try {
                    com.jecfalo.music.AuraApplication.ensureJaudiotaggerConfigured()
                    val f = java.io.File(song.dataPath)
                    val audioFile = org.jaudiotagger.audio.AudioFileIO.read(f)
                    val bits = audioFile.audioHeader.bitsPerSample
                    if (bits > 0) {
                        bitDepth = "$bits bits"
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            } catch (e: Exception) {
                // Ignore
            } finally {
                runCatching { retriever.release() }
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
fun AudioOutputDeviceText(
    contentColor: Color = Color.LightGray,
    modifier: Modifier = Modifier
) {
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
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (isBluetooth) Icons.Filled.Bluetooth else Icons.Filled.Speaker,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Reproduciendo en $deviceName",
            color = contentColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun PlayerSeekBar(
    song: Song,
    isPlaying: Boolean,
    mediaController: MediaController?,
    contentColor: Color = Color.White,
    accentColor: Color = AuraYellow,
    onUserInteract: () -> Unit = {}
) {
    var currentPosition by remember { mutableLongStateOf(0L) }
    var isDragging by remember { mutableStateOf(false) }
    var sliderPosition by remember { mutableFloatStateOf(0f) }
    val lifecycleOwner = LocalLifecycleOwner.current

    fun readTrackPosition(): Long =
        if (mediaController?.currentMediaItem?.mediaId == song.id.toString()) {
            mediaController.currentPosition
        } else {
            0L
        }

    LaunchedEffect(song.id) {
        if (!isDragging) {
            currentPosition = readTrackPosition()
            sliderPosition = currentPosition.toFloat()
        }
    }

    LaunchedEffect(isPlaying, song.id, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isPlaying) {
                if (!isDragging) {
                    currentPosition = readTrackPosition()
                    sliderPosition = currentPosition.toFloat()
                }
                delay(500)
            }
        }
    }

    // In case user manually seeks via previous/next buttons while paused
    LaunchedEffect(mediaController?.currentPosition) {
        if (!isPlaying && !isDragging) {
            currentPosition = readTrackPosition()
            sliderPosition = currentPosition.toFloat()
        }
    }

    val formatTime = { ms: Long ->
        val totalSeconds = ms / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)
    }

    val durationMs = song.durationMs.coerceAtLeast(1L)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(song.id, durationMs) {
                    detectTapGestures { offset ->
                        onUserInteract()
                        val width = size.width.coerceAtLeast(1)
                        val fraction = (offset.x / width).coerceIn(0f, 1f)
                        val newPosition = (fraction * durationMs).toLong().coerceIn(0L, durationMs)
                        currentPosition = newPosition
                        sliderPosition = newPosition.toFloat()
                        mediaController?.seekTo(newPosition)
                    }
                }
                .pointerInput(song.id, durationMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            onUserInteract()
                            isDragging = true
                            val width = size.width.coerceAtLeast(1)
                            val fraction = (offset.x / width).coerceIn(0f, 1f)
                            sliderPosition = (fraction * durationMs).coerceIn(0f, durationMs.toFloat())
                        },
                        onHorizontalDrag = { change, _ ->
                            onUserInteract()
                            change.consume()
                            val width = size.width.coerceAtLeast(1)
                            val fraction = (change.position.x / width).coerceIn(0f, 1f)
                            sliderPosition = (fraction * durationMs).coerceIn(0f, durationMs.toFloat())
                        },
                        onDragEnd = {
                            onUserInteract()
                            isDragging = false
                            currentPosition = sliderPosition.toLong()
                            mediaController?.seekTo(currentPosition)
                        },
                        onDragCancel = {
                            onUserInteract()
                            isDragging = false
                            currentPosition = sliderPosition.toLong()
                            mediaController?.seekTo(currentPosition)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val trackHeight = 12.dp.toPx()
                val cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                val centerY = size.height / 2f
                val trackTop = centerY - trackHeight / 2f
                val thumbRadius = (if (isDragging) 7.dp else 6.dp).toPx()
                val gap = 5.dp.toPx()
                val progress = (sliderPosition / durationMs.toFloat()).coerceIn(0f, 1f)
                val thumbX = (progress * size.width).coerceIn(
                    thumbRadius,
                    (size.width - thumbRadius).coerceAtLeast(thumbRadius)
                )

                val activeWidth = (thumbX - thumbRadius - gap).coerceAtLeast(0f)
                if (activeWidth > 0f) {
                    drawRoundRect(
                        color = accentColor,
                        topLeft = Offset(0f, trackTop),
                        size = Size(activeWidth, trackHeight),
                        cornerRadius = cornerRadius
                    )
                }

                val inactiveStart = thumbX + thumbRadius + gap
                val inactiveWidth = (size.width - inactiveStart).coerceAtLeast(0f)
                if (inactiveWidth > 0f) {
                    drawRoundRect(
                        color = contentColor.copy(alpha = 0.24f),
                        topLeft = Offset(inactiveStart, trackTop),
                        size = Size(inactiveWidth, trackHeight),
                        cornerRadius = cornerRadius
                    )
                }

                drawCircle(
                    color = accentColor,
                    radius = thumbRadius,
                    center = Offset(thumbX, centerY)
                )

                if (inactiveStart < size.width - trackHeight) {
                    drawCircle(
                        color = accentColor,
                        radius = 1.75.dp.toPx(),
                        center = Offset(size.width - trackHeight / 2f, centerY)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatTime(sliderPosition.toLong()),
                color = contentColor.copy(alpha = 0.55f),
                fontSize = 11.sp
            )
            Text(
                text = formatTime(song.durationMs),
                color = contentColor.copy(alpha = 0.55f),
                fontSize = 11.sp
            )
        }
    }
}


package com.jecfalo.music.lyrics

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.ui.input.pointer.pointerInput
import androidx.media3.common.Player
import com.jecfalo.music.player.AppleMusicAnimatedBackground
import com.jecfalo.music.player.AudioOutputDeviceText
import com.jecfalo.music.player.PlayerPalette
import com.jecfalo.music.player.PlayerSeekBar
import com.jecfalo.music.player.PlayerState

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.media3.session.MediaController
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jecfalo.music.library.model.Song
import com.jecfalo.music.theme.AuraYellow
import com.jecfalo.music.theme.TrueBlack
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

private val BACKING_VOCAL_REGEX = Regex("""\(([^)]+)\)""")
private val MULTIPLE_SPACES_REGEX = Regex("""\s{2,}""")

internal enum class LyricTapAction {
    SHOW_CONTROLS,
    SEEK_AND_KEEP_CONTROLS
}

internal fun resolveLyricLineTapAction(controlsVisible: Boolean): LyricTapAction =
    if (controlsVisible) LyricTapAction.SEEK_AND_KEEP_CONTROLS else LyricTapAction.SHOW_CONTROLS

internal fun findActiveDisplayIndex(items: List<TimedLyricItem>, positionMs: Long): Int {
    if (items.isEmpty()) return 0
    var low = 0
    var high = items.lastIndex
    var result = 0
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (items[mid].timeMs <= positionMs) {
            result = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return result
}

internal data class ParsedLyricVocals(
    val leadText: String,
    val backingVocals: List<String>
) {
    val isStandaloneBacking: Boolean get() = leadText.isBlank() && backingVocals.isNotEmpty()
}

internal fun parseLyricVocals(text: String): ParsedLyricVocals {
    val trimmed = text.trim()
    val backing = BACKING_VOCAL_REGEX.findAll(trimmed)
        .map { it.groupValues[1].trim() }
        .filter { it.isNotBlank() }
        .toList()
    val lead = BACKING_VOCAL_REGEX.replace(trimmed, "")
        .replace(MULTIPLE_SPACES_REGEX, " ")
        .trim()
    return ParsedLyricVocals(leadText = lead, backingVocals = backing)
}

@Composable
fun LyricsScreen(
    song: Song,
    artModel: Any,
    isHiRes: Boolean,
    isFavorite: Boolean,
    isControlsLight: Boolean,
    lyricsText: String?,
    isFetchingLyrics: Boolean,
    playerState: PlayerState,
    mediaController: MediaController?,
    onClose: () -> Unit,
    onToggleFavorite: () -> Unit,
    palette: PlayerPalette = PlayerPalette()
) {
    var showControls by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableStateOf(0) }
    val keepControlsAlive: () -> Unit = {
        showControls = true
        interactionTick++
    }

    LaunchedEffect(showControls, interactionTick) {
        if (showControls) {
            delay(3500L)
            showControls = false
        }
    }
    val context = LocalContext.current
    val hiResBadgeBg = AuraYellow.copy(alpha = 0.28f)
    val lyricsBottomFadeStart by animateFloatAsState(
        targetValue = if (showControls) 0.50f else 0.84f,
        animationSpec = tween(260),
        label = "lyricsBottomFadeStart"
    )
    val lyricsBottomFadeEnd by animateFloatAsState(
        targetValue = if (showControls) 0.70f else 0.98f,
        animationSpec = tween(260),
        label = "lyricsBottomFadeEnd"
    )
    val headerThumbRequest = remember(artModel) {
        ImageRequest.Builder(context)
            .data(artModel)
            .size(160, 160)
            .crossfade(true)
            .build()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures {
                    if (showControls) {
                        showControls = false
                    } else {
                        keepControlsAlive()
                    }
                }
            }
    ) {
        AppleMusicAnimatedBackground(
            palette = palette,
            isPlaying = playerState.isPlaying,
            lyricsMode = true,
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to TrueBlack.copy(alpha = 0.08f),
                        0.55f to TrueBlack.copy(alpha = 0.14f),
                        1.0f to TrueBlack.copy(alpha = 0.24f)
                    )
                )
        )

        Column(modifier = Modifier.fillMaxSize()) {
            Spacer(modifier = Modifier.height(84.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onClose)
                    .padding(horizontal = 24.dp, vertical = 12.dp)
            ) {
                AsyncImage(
                    model = headerThumbRequest,
                    contentDescription = "Album Art",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = song.title,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isHiRes) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .background(hiResBadgeBg, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "Hi-Res",
                                    color = AuraYellow,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${song.artist} • ${song.album}",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = "Favorito",
                        tint = if (isFavorite) Color(0xFFE60104) else Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.00f to Color.Transparent,
                                0.06f to Color.Black,
                                lyricsBottomFadeStart to Color.Black,
                                lyricsBottomFadeEnd to Color.Transparent,
                                1.00f to Color.Transparent
                            ),
                            blendMode = BlendMode.DstIn
                        )
                    }
            ) {
                if (isFetchingLyrics) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        LoadingDots()
                    }
                } else if (lyricsText != null) {
                    LyricsView(
                        lyrics = lyricsText,
                        mediaController = mediaController,
                        isPlaying = playerState.isPlaying,
                        contentColor = Color.White,
                        activeColor = AuraYellow,
                        canSeekOnTap = showControls,
                        onShowControls = { keepControlsAlive() },
                        onLineTap = { keepControlsAlive() },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "No hay letra disponible",
                            color = Color.White.copy(alpha = 0.6f),
                            fontSize = 18.sp
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(top = 36.dp, start = 12.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Volver",
                    tint = Color.White,
                    modifier = Modifier.size(30.dp)
                )
            }
            Text(
                text = "REPRODUCIENDO AHORA",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.size(48.dp))
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(tween(240)),
            exit = fadeOut(tween(280)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0.00f to Color.Transparent,
                            0.26f to palette.controlsBottomColor.copy(alpha = 0.24f),
                            0.62f to palette.controlsBottomColor.copy(alpha = 0.44f),
                            1.00f to TrueBlack.copy(alpha = 0.42f)
                        )
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        keepControlsAlive()
                    }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(top = 56.dp, bottom = 16.dp)
                ) {
                PlayerSeekBar(
                    song = song,
                    isPlaying = playerState.isPlaying,
                    mediaController = mediaController,
                    contentColor = Color.White,
                    accentColor = AuraYellow,
                    onUserInteract = keepControlsAlive
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = {
                        keepControlsAlive()
                        mediaController?.shuffleModeEnabled = !playerState.shuffleModeEnabled
                    }) {
                        Icon(
                            imageVector = Icons.Filled.Shuffle,
                            contentDescription = "Aleatorio",
                            tint = if (playerState.shuffleModeEnabled) AuraYellow else Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(onClick = {
                        keepControlsAlive()
                        mediaController?.seekToPrevious()
                    }) {
                        Icon(
                            imageVector = Icons.Filled.SkipPrevious,
                            contentDescription = "Anterior",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable {
                                keepControlsAlive()
                                if (playerState.isPlaying) {
                                    mediaController?.pause()
                                } else {
                                    mediaController?.play()
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (playerState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (playerState.isPlaying) "Pausar" else "Reproducir",
                            tint = Color.Black,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    IconButton(onClick = {
                        keepControlsAlive()
                        mediaController?.seekToNext()
                    }) {
                        Icon(
                            imageVector = Icons.Filled.SkipNext,
                            contentDescription = "Siguiente",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    IconButton(onClick = {
                        keepControlsAlive()
                        val nextMode = when (playerState.repeatMode) {
                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                            else -> Player.REPEAT_MODE_OFF
                        }
                        mediaController?.repeatMode = nextMode
                    }) {
                        Icon(
                            imageVector = if (playerState.repeatMode == Player.REPEAT_MODE_ONE) {
                                Icons.Filled.RepeatOne
                            } else {
                                Icons.Filled.Repeat
                            },
                            contentDescription = "Repetir",
                            tint = if (playerState.repeatMode != Player.REPEAT_MODE_OFF) {
                                AuraYellow
                            } else {
                                Color.White.copy(alpha = 0.85f)
                            },
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.Filled.FormatQuote,
                            contentDescription = "Ocultar letras",
                            tint = AuraYellow,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        AudioOutputDeviceText(contentColor = Color.White.copy(alpha = 0.8f))
                    }

                    Spacer(modifier = Modifier.size(48.dp))
                }
                }
            }
        }
    }
}

@Composable
fun LyricsView(
    lyrics: String,
    mediaController: MediaController?,
    isPlaying: Boolean,
    contentColor: Color = Color.White,
    activeColor: Color = AuraYellow,
    canSeekOnTap: Boolean = true,
    onShowControls: () -> Unit = {},
    onLineTap: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var currentPosition by remember { mutableLongStateOf(0L) }
    val lifecycleOwner = LocalLifecycleOwner.current

    val listState = rememberLazyListState()
    val displayItems = remember(lyrics) {
        LyricsParser.buildTimeline(lyrics)
    }

    var currentIndex by remember(displayItems) { mutableIntStateOf(0) }

    val handleLyricTap: (Long) -> Unit = { timeMs ->
        when (resolveLyricLineTapAction(canSeekOnTap)) {
            LyricTapAction.SHOW_CONTROLS -> onShowControls()
            LyricTapAction.SEEK_AND_KEEP_CONTROLS -> {
                mediaController?.seekTo(timeMs)
                currentPosition = timeMs
                currentIndex = findActiveDisplayIndex(displayItems, timeMs)
                onLineTap()
            }
        }
    }

    LaunchedEffect(displayItems, isPlaying, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val initialPos = mediaController?.currentPosition ?: 0L
            currentPosition = initialPos
            val initialIndex = findActiveDisplayIndex(displayItems, initialPos)
            if (initialIndex != currentIndex) {
                currentIndex = initialIndex
            }
            while (isPlaying) {
                delay(50)
                val pos = mediaController?.currentPosition ?: 0L
                currentPosition = pos
                val idx = findActiveDisplayIndex(displayItems, pos)
                if (idx != currentIndex) {
                    currentIndex = idx
                }
            }
        }
    }

    var isAutoScrollPaused by remember { mutableStateOf(false) }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            isAutoScrollPaused = true
        } else {
            delay(3000)
            isAutoScrollPaused = false
        }
    }

    LaunchedEffect(currentIndex) {
        if (!isAutoScrollPaused && currentIndex in displayItems.indices) {
            listState.animateScrollToItem(currentIndex, scrollOffset = -220)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.Start,
        contentPadding = PaddingValues(top = 120.dp, bottom = 180.dp)
    ) {
        itemsIndexed(
            items = displayItems,
            key = { index, item ->
                if (item.isInstrumental) "inst_${item.timeMs}_$index" else "lyric_${item.timeMs}_$index"
            },
            contentType = { _, item -> if (item.isInstrumental) "inst" else "lyric" }
        ) { index, item ->
            val isCurrentLine = index == currentIndex

            if (item.isInstrumental) {
                val isInstrumentalActive =
                    isCurrentLine && currentPosition >= item.timeMs && currentPosition < item.endTimeMs
                androidx.compose.animation.AnimatedVisibility(
                    visible = isInstrumentalActive,
                    enter = fadeIn(animationSpec = tween(300)) +
                        expandVertically(animationSpec = tween(300), expandFrom = Alignment.Top),
                    exit = fadeOut(animationSpec = tween(280)) +
                        shrinkVertically(animationSpec = tween(280), shrinkTowards = Alignment.Top)
                ) {
                    val totalDurationMs = (item.endTimeMs - item.timeMs).coerceAtLeast(1L)
                    val elapsedMs = (currentPosition - item.timeMs).coerceIn(0L, totalDurationMs)
                    InstrumentalDots(
                        isPlaying = isPlaying,
                        elapsedMs = elapsedMs,
                        totalDurationMs = totalDurationMs,
                        activeColor = activeColor,
                        modifier = Modifier.padding(vertical = 14.dp)
                    )
                }
            } else {
                val isActiveAtTimestamp =
                    isCurrentLine && currentPosition >= item.timeMs && currentPosition < item.endTimeMs
                val parsedVocals = remember(item.text) { parseLyricVocals(item.text) }

                val targetColor = if (isCurrentLine) contentColor else contentColor.copy(alpha = 0.48f)
                val animatedColor by animateColorAsState(
                    targetValue = targetColor,
                    animationSpec = tween(250),
                    label = "lyricColor"
                )

                if (parsedVocals.isStandaloneBacking) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isActiveAtTimestamp,
                        enter = fadeIn(animationSpec = tween(320)) +
                            expandVertically(animationSpec = tween(320), expandFrom = Alignment.Top),
                        exit = fadeOut(animationSpec = tween(300)) +
                            shrinkVertically(animationSpec = tween(300), shrinkTowards = Alignment.Top)
                    ) {
                        Text(
                            text = parsedVocals.backingVocals.joinToString("  "),
                            color = contentColor.copy(alpha = 0.62f),
                            fontSize = 20.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.Normal,
                            letterSpacing = 0.sp,
                            textAlign = TextAlign.Start,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = if (canSeekOnTap) LocalIndication.current else null
                                ) {
                                    handleLyricTap(item.timeMs)
                                }
                                .padding(top = 2.dp, bottom = 10.dp, end = 24.dp)
                                .blur(0.5.dp)
                        )
                    }
                } else {
                    val animatedScale by animateFloatAsState(
                        targetValue = if (isCurrentLine) 1.04f else 1.0f,
                        animationSpec = tween(250),
                        label = "lyricScale"
                    )
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = parsedVocals.leadText,
                            color = animatedColor,
                            fontSize = 31.sp,
                            lineHeight = 33.sp,
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.4).sp,
                            textAlign = TextAlign.Start,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = if (canSeekOnTap) LocalIndication.current else null
                                ) {
                                    handleLyricTap(item.timeMs)
                                }
                                .padding(
                                    top = 13.dp,
                                    bottom = if (isActiveAtTimestamp && parsedVocals.backingVocals.isNotEmpty()) 4.dp else 13.dp,
                                    end = 16.dp
                                )
                                .graphicsLayer {
                                    scaleX = animatedScale
                                    scaleY = animatedScale
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                }
                        )
                        if (parsedVocals.backingVocals.isNotEmpty()) {
                            androidx.compose.animation.AnimatedVisibility(
                                visible = isActiveAtTimestamp,
                                enter = fadeIn(animationSpec = tween(320)) +
                                    expandVertically(animationSpec = tween(320), expandFrom = Alignment.Top),
                                exit = fadeOut(animationSpec = tween(300)) +
                                    shrinkVertically(animationSpec = tween(300), shrinkTowards = Alignment.Top)
                            ) {
                                Text(
                                    text = parsedVocals.backingVocals.joinToString("  "),
                                    color = contentColor.copy(alpha = 0.62f),
                                    fontSize = 20.sp,
                                    lineHeight = 24.sp,
                                    fontWeight = FontWeight.Normal,
                                    letterSpacing = 0.sp,
                                    textAlign = TextAlign.Start,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = if (canSeekOnTap) LocalIndication.current else null
                                        ) {
                                            handleLyricTap(item.timeMs)
                                        }
                                        .padding(bottom = 12.dp, end = 24.dp)
                                        .blur(0.5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * InstrumentalDots
 *
 * Muestra 3 puntos estilo Apple Music para intros y pausas instrumentales:
 * cada punto se llena gradualmente de uno en uno y, justo antes de entrar la voz,
 * los tres dan un salto casi sincronizado.
 */
@Composable
fun InstrumentalDots(
    isPlaying: Boolean,
    elapsedMs: Long,
    totalDurationMs: Long,
    activeColor: Color = AuraYellow,
    modifier: Modifier = Modifier
) {
    val safeTotalMs = totalDurationMs.coerceAtLeast(1L)
    val safeElapsedMs = elapsedMs.coerceIn(0L, safeTotalMs)
    val finaleDurationMs = (safeTotalMs * 0.14f).toLong()
        .coerceIn(550L, 950L)
        .coerceAtMost((safeTotalMs * 0.35f).toLong().coerceAtLeast(1L))
    val fillTotalMs = (safeTotalMs - finaleDurationMs).coerceAtLeast(1L)
    val segmentMs = fillTotalMs / 3f
    val inFinale = safeElapsedMs >= fillTotalMs
    val finaleProgress = if (inFinale) {
        ((safeElapsedMs - fillTotalMs).toFloat() / finaleDurationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0..2) {
            val dotFill = ((safeElapsedMs - i * segmentMs) / segmentMs).coerceIn(0f, 1f)
            val easedFill = if (inFinale) 1f else dotFill * dotFill * (3f - 2f * dotFill)

            val offsetYDp: Float
            val dotScale: Float
            if (inFinale && isPlaying) {
                val waveDelay = i * 0.08f
                val localJump = ((finaleProgress - waveDelay) / 0.84f).coerceIn(0f, 1f)
                if (localJump < 0.20f) {
                    val t = localJump / 0.20f
                    val dip = sin(t * PI).toFloat()
                    offsetYDp = 1.8f * dip
                    dotScale = 1.0f - 0.08f * dip
                } else {
                    val t = (localJump - 0.20f) / 0.80f
                    val arc = sin(t * PI).toFloat()
                    offsetYDp = -8.5f * arc
                    dotScale = 1.0f + 0.24f * arc
                }
            } else {
                offsetYDp = 0f
                dotScale = 0.86f + 0.14f * easedFill
            }

            Box(
                modifier = Modifier
                    .size(12.dp)
                    .graphicsLayer {
                        translationY = offsetYDp * density
                        scaleX = dotScale
                        scaleY = dotScale
                    }
                    .clip(CircleShape)
                    .background(activeColor.copy(alpha = 0.22f))
            ) {
                if (easedFill > 0.005f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .fillMaxHeight(easedFill)
                            .background(activeColor.copy(alpha = 0.45f + 0.55f * easedFill))
                    )
                }
            }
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
        Box(modifier = Modifier.size(16.dp).clip(CircleShape).background(Color.White.copy(alpha = dot1Alpha)))
        Spacer(modifier = Modifier.width(12.dp))
        Box(modifier = Modifier.size(16.dp).clip(CircleShape).background(Color.White.copy(alpha = dot2Alpha)))
        Spacer(modifier = Modifier.width(12.dp))
        Box(modifier = Modifier.size(16.dp).clip(CircleShape).background(Color.White.copy(alpha = dot3Alpha)))
    }
}

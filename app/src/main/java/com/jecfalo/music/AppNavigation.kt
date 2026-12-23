package com.jecfalo.music

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import com.jecfalo.music.library.ArtistParser
import com.jecfalo.music.library.LibraryFilter
import com.jecfalo.music.library.LibraryScreen
import com.jecfalo.music.library.LibraryViewModel
import com.jecfalo.music.library.LocalArtworkIndex
import com.jecfalo.music.library.model.Song
import com.jecfalo.music.player.MiniPlayer
import com.jecfalo.music.player.PlayerOverlayState
import com.jecfalo.music.player.PlayerScreen
import com.jecfalo.music.player.PlayerState
import com.jecfalo.music.player.computeEffectiveIsPlaying
import com.jecfalo.music.player.rememberMediaController
import com.jecfalo.music.player.rememberPlayerState
import com.jecfalo.music.settings.SettingsScreen
import com.jecfalo.music.theme.TrueBlack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun AppNavigation(
    isHiRes: Boolean,
    libraryViewModel: LibraryViewModel = viewModel()
) {
    val context = LocalContext.current
    val mediaController = rememberMediaController(context)

    // playerStateState is a State<PlayerState>; read it only inside narrow leaf composables
    val playerStateState = rememberPlayerState(mediaController)

    var overlayState by remember { mutableStateOf(PlayerOverlayState()) }

    val currentFilter by libraryViewModel.currentFilter.collectAsState()
    val canNavigateBackInLibrary by libraryViewModel.canNavigateBack.collectAsState()
    var isSettingsSelected by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    var playbackLaunchJob by remember { mutableStateOf<Job?>(null) }

    val selectedTab = if (isSettingsSelected) {
        MainBottomTab.SETTINGS
    } else {
        when (currentFilter) {
            LibraryFilter.AllSongs,
            LibraryFilter.SongsList,
            LibraryFilter.TopSongs,
            LibraryFilter.RecentlyPlayedAll,
            LibraryFilter.RecentlyAdded -> MainBottomTab.HOME
            LibraryFilter.Albums, is LibraryFilter.ByAlbum -> MainBottomTab.ALBUMS
            LibraryFilter.Artists, is LibraryFilter.ByArtist -> MainBottomTab.ARTISTS
            LibraryFilter.Favorites -> MainBottomTab.FAVORITES
        }
    }

    BackHandler(
        enabled = !overlayState.isOpen && (isSettingsSelected || canNavigateBackInLibrary)
    ) {
        if (isSettingsSelected) {
            isSettingsSelected = false
        } else {
            libraryViewModel.navigateBack()
        }
    }

    val onNavigateToAlbum = remember(libraryViewModel) {
        { albumName: String ->
            isSettingsSelected = false
            libraryViewModel.pushFilter(LibraryFilter.ByAlbum(albumName))
        }
    }
    val onNavigateToArtist = remember(libraryViewModel) {
        { artistName: String ->
            isSettingsSelected = false
            libraryViewModel.pushFilter(LibraryFilter.ByArtist(artistName))
        }
    }

    val launchPlayback: (Song, List<Song>, Boolean?) -> Unit =
        remember(context, mediaController, coroutineScope) {
            { song: Song, playlist: List<Song>, shuffleOverride: Boolean? ->
                val (nextState, accepted) = overlayState.openForPlayback(
                    song = song,
                    currentMediaId = playerStateState.value.currentMediaId
                )
                if (accepted) {
                    overlayState = nextState
                    playbackLaunchJob?.cancel()
                    playbackLaunchJob = coroutineScope.launch {
                        try {
                            val mediaItems = withContext(Dispatchers.IO) {
                                val albumArtDir = File(context.filesDir, "album_art")
                                val localCovers = LocalArtworkIndex.albumArtSnapshot(context)
                                playlist.map { s -> s.toMediaItem(albumArtDir, localCovers) }
                            }
                            val startIndex = playlist.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
                            val controller = mediaController
                            if (controller != null) {
                                controller.setMediaItems(mediaItems, startIndex, 0)
                                if (shuffleOverride != null) {
                                    controller.shuffleModeEnabled = shuffleOverride
                                }
                                controller.prepare()
                                controller.play()
                            } else {
                                overlayState = overlayState.onPlaybackLaunchFailed(
                                    failedLaunchId = nextState.launchId,
                                    currentMediaId = playerStateState.value.currentMediaId
                                )
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            overlayState = overlayState.onPlaybackLaunchFailed(
                                failedLaunchId = nextState.launchId,
                                currentMediaId = playerStateState.value.currentMediaId
                            )
                        }
                    }
                }
            }
        }

    val onSongSelected = remember(launchPlayback) {
        { song: Song, playlist: List<Song>, shuffleOverride: Boolean? ->
            launchPlayback(song, playlist, shuffleOverride)
        }
    }
    val onShuffleClick = remember(launchPlayback) {
        { playlist: List<Song> ->
            if (playlist.isNotEmpty()) {
                launchPlayback(playlist.random(), playlist, true)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TrueBlack)
    ) {
        // Layer 1: Library (all pointer input blocked while the player overlay is open/opening)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(TrueBlack)
                .then(
                    if (overlayState.isOpen) {
                        Modifier.pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                                }
                            }
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            Box(modifier = Modifier.weight(1f)) {
                if (isSettingsSelected) {
                    SettingsScreen(
                        viewModel = libraryViewModel,
                        onBack = null
                    )
                } else {
                    LibraryScreen(
                        onSongSelected = onSongSelected,
                        onNavigateToAlbum = onNavigateToAlbum,
                        onNavigateToArtist = onNavigateToArtist,
                        onShuffleClick = onShuffleClick,
                        viewModel = libraryViewModel
                    )
                }
            }

            // Isolated scope: play/pause & track changes only recompose MiniPlayer
            LibraryMiniPlayerBar(
                playerStateState = playerStateState,
                libraryViewModel = libraryViewModel,
                mediaController = mediaController,
                onExpand = {
                    overlayState = overlayState.openExisting(playerStateState.value.currentMediaId)
                }
            )

            AuraBottomNavigationBar(
                selectedTab = selectedTab,
                onTabSelected = { tab ->
                    when (tab) {
                        MainBottomTab.HOME -> {
                            isSettingsSelected = false
                            libraryViewModel.selectRootFilter(LibraryFilter.AllSongs)
                        }
                        MainBottomTab.ALBUMS -> {
                            isSettingsSelected = false
                            libraryViewModel.selectRootFilter(LibraryFilter.Albums)
                        }
                        MainBottomTab.ARTISTS -> {
                            isSettingsSelected = false
                            libraryViewModel.selectRootFilter(LibraryFilter.Artists)
                        }
                        MainBottomTab.FAVORITES -> {
                            isSettingsSelected = false
                            libraryViewModel.selectRootFilter(LibraryFilter.Favorites)
                        }
                        MainBottomTab.SETTINGS -> {
                            isSettingsSelected = true
                        }
                    }
                }
            )
        }

        // Layer 2: Isolated state-driven player overlay (no duplicate back stack entries)
        PlayerOverlayHost(
            overlayState = overlayState,
            onOverlayStateChange = { overlayState = it },
            playerStateState = playerStateState,
            libraryViewModel = libraryViewModel,
            mediaController = mediaController,
            isHiRes = isHiRes
        )
    }
}

@Composable
private fun PlayerOverlayHost(
    overlayState: PlayerOverlayState,
    onOverlayStateChange: (PlayerOverlayState) -> Unit,
    playerStateState: State<PlayerState>,
    libraryViewModel: LibraryViewModel,
    mediaController: MediaController?,
    isHiRes: Boolean
) {
    val playerState = playerStateState.value
    var lastDisplayedSong by remember { mutableStateOf<Song?>(null) }

    LaunchedEffect(playerState.currentMediaId, overlayState.pendingSongId) {
        val updated = overlayState.onMediaIdUpdated(playerState.currentMediaId)
        if (updated != overlayState) {
            onOverlayStateChange(updated)
        }
    }

    // Registered after Layer 1 so it overrides Library/Settings/LyricsManager BackHandlers,
    // and before PlayerScreen so PlayerScreen's showLyrics BackHandler takes priority when open.
    BackHandler(enabled = overlayState.isOpen) {
        onOverlayStateChange(overlayState.dismiss())
    }

    AnimatedVisibility(
        visible = overlayState.isOpen,
        enter = slideInVertically(animationSpec = tween(240)) { it / 6 } + fadeIn(animationSpec = tween(200)),
        exit = slideOutVertically(animationSpec = tween(200)) { it / 6 } + fadeOut(animationSpec = tween(180))
    ) {
        val favoriteIds by libraryViewModel.favoriteIds.collectAsState()
        val songsById by libraryViewModel.songsById.collectAsState()
        val resolvedSong = remember(overlayState, playerState.currentMediaId, songsById, favoriteIds) {
            overlayState.resolveDisplayedSong(
                currentMediaId = playerState.currentMediaId,
                currentPlaylist = emptyList(),
                songsById = songsById,
                favoriteIds = favoriteIds
            )
        }
        val songToShow = resolvedSong ?: lastDisplayedSong
        if (resolvedSong != null) {
            SideEffect { lastDisplayedSong = resolvedSong }
        }

        if (songToShow != null) {
            val effectivePlayerState = if (overlayState.pendingSong != null && !playerState.isPlaying) {
                playerState.copy(isPlaying = true)
            } else {
                playerState
            }
            PlayerScreen(
                song = songToShow,
                isHiRes = isHiRes || songToShow.isHiRes,
                mediaController = mediaController,
                playerState = effectivePlayerState,
                isVisible = overlayState.isOpen,
                onBack = { onOverlayStateChange(overlayState.dismiss()) },
                onToggleFavorite = { libraryViewModel.toggleFavorite(songToShow.id) }
            )
        }
    }
}

@Composable
private fun LibraryMiniPlayerBar(
    playerStateState: State<PlayerState>,
    libraryViewModel: LibraryViewModel,
    mediaController: MediaController?,
    onExpand: () -> Unit
) {
    val playerState = playerStateState.value
    val mediaId = playerState.currentMediaId ?: return
    val favoriteIds by libraryViewModel.favoriteIds.collectAsState()
    val songsById by libraryViewModel.songsById.collectAsState()
    val currentSong = remember(mediaId, songsById, favoriteIds) {
        val songId = mediaId.toLongOrNull() ?: return@remember null
        val baseSong = songsById[songId] ?: return@remember null
        val isFav = favoriteIds.contains(songId)
        if (baseSong.isFavorite == isFav) baseSong else baseSong.copy(isFavorite = isFav)
    } ?: return

    MiniPlayer(
        currentSong = currentSong,
        isPlaying = playerState.isPlaying,
        onExpand = onExpand,
        onPlayPause = {
            mediaController?.let {
                if (computeEffectiveIsPlaying(it.isPlaying, it.playWhenReady, it.playbackState)) {
                    it.pause()
                } else {
                    it.play()
                }
            }
        }
    )
}

private fun Song.toMediaItem(albumArtDir: File, localCovers: Set<String>): MediaItem {
    val fileName = "$albumId.jpg"
    val artworkUri = if (fileName in localCovers) {
        Uri.fromFile(File(albumArtDir, fileName))
    } else {
        albumArtUri
    }
    val metadata = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(ArtistParser.formatArtistForDisplay(artist))
        .setAlbumTitle(album)
        .setArtworkUri(artworkUri)
        .build()

    return MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(contentUri)
        .setMediaMetadata(metadata)
        .build()
}

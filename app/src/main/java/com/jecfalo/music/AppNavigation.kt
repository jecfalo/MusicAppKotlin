package com.jecfalo.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.jecfalo.music.library.LibraryFilter
import com.jecfalo.music.library.LibraryScreen
import com.jecfalo.music.library.LibraryViewModel
import com.jecfalo.music.library.model.Song
import com.jecfalo.music.player.MiniPlayer
import com.jecfalo.music.player.PlayerScreen
import com.jecfalo.music.player.rememberMediaController
import com.jecfalo.music.player.rememberPlayerState

@Composable
fun AppNavigation(isHiRes: Boolean) {
    val navController = rememberNavController()
    val libraryViewModel: LibraryViewModel = viewModel()
    val context = LocalContext.current
    val mediaController = rememberMediaController(context)
    
    // playerStateState is a State<PlayerState>
    val playerStateState = rememberPlayerState(mediaController)

    // Keep the full playlist so we can resolve mediaId -> Song
    var currentPlaylist by remember { mutableStateOf<List<Song>>(emptyList()) }

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = "library",
            modifier = Modifier.fillMaxSize()
        ) {
            composable("library") {
                // Read state INSIDE the composable lambda so it recomposes when it changes
                val playerState = playerStateState.value
                val currentSong: Song? = remember(playerState.currentMediaId, currentPlaylist) {
                    playerState.currentMediaId?.let { mediaId ->
                        currentPlaylist.find { it.id.toString() == mediaId }
                    }
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.weight(1f)) {
                        LibraryScreen(
                            onSongSelected = { song, playlist ->
                                // Save the playlist for future song resolution
                                currentPlaylist = playlist

                                // Build playlist and play from selected index
                                mediaController?.let { controller ->
                                    val mediaItems = playlist.map { s ->
                                        MediaItem.Builder()
                                            .setMediaId(s.id.toString())
                                            .setUri(s.contentUri)
                                            .build()
                                    }
                                    val startIndex = playlist.indexOf(song).coerceAtLeast(0)
                                    controller.setMediaItems(mediaItems, startIndex, 0)
                                    controller.prepare()
                                    controller.play()
                                }

                                navController.navigate("player")
                            },
                            onNavigateToAlbum = { albumName ->
                                libraryViewModel.setFilter(LibraryFilter.ByAlbum(albumName))
                            },
                            onNavigateToArtist = { artistName ->
                                libraryViewModel.setFilter(LibraryFilter.ByArtist(artistName))
                            },
                            onShuffleClick = { playlist ->
                                if (playlist.isNotEmpty()) {
                                    currentPlaylist = playlist
                                    val randomSong = playlist.random()
                                    mediaController?.let { controller ->
                                        val mediaItems = playlist.map { s ->
                                            MediaItem.Builder()
                                                .setMediaId(s.id.toString())
                                                .setUri(s.contentUri)
                                                .build()
                                        }
                                        val startIndex = playlist.indexOf(randomSong).coerceAtLeast(0)
                                        controller.setMediaItems(mediaItems, startIndex, 0)
                                        controller.shuffleModeEnabled = true
                                        controller.prepare()
                                        controller.play()
                                    }
                                    navController.navigate("player")
                                }
                            },
                            onSettingsClick = {
                                navController.navigate("settings")
                            },
                            viewModel = libraryViewModel
                        )
                    }
                    // Show MiniPlayer at the bottom of the Library if a song is active
                    if (currentSong != null) {
                        MiniPlayer(
                            currentSong = currentSong,
                            isPlaying = playerState.isPlaying,
                            onExpand = {
                                navController.navigate("player")
                            },
                            onPlayPause = {
                                mediaController?.let {
                                    if (it.isPlaying) it.pause() else it.play()
                                }
                            }
                        )
                    }
                }
            }

            composable("player") {
                // Read state INSIDE the composable lambda
                val playerState = playerStateState.value
                val currentSong: Song? = remember(playerState.currentMediaId, currentPlaylist) {
                    playerState.currentMediaId?.let { mediaId ->
                        currentPlaylist.find { it.id.toString() == mediaId }
                    }
                }

                if (currentSong != null) {
                    PlayerScreen(
                        song = currentSong,
                        isHiRes = isHiRes || currentSong.isHiRes,
                        mediaController = mediaController,
                        playerState = playerState,
                        onBack = { navController.popBackStack() },
                        onToggleFavorite = { libraryViewModel.toggleFavorite(currentSong.id) }
                    )
                } else {
                    // Fallback: wait a moment for transition, then go back if still null
                    LaunchedEffect(Unit) {
                        kotlinx.coroutines.delay(500)
                        navController.popBackStack()
                    }
                    Box(
                        modifier = Modifier.fillMaxSize().background(com.jecfalo.music.theme.TrueBlack),
                        contentAlignment = Alignment.Center
                    ) {
                        // Empty placeholder while we wait for transition
                    }
                }
            }

            composable("settings") {
                com.jecfalo.music.settings.SettingsScreen(
                    viewModel = libraryViewModel,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}

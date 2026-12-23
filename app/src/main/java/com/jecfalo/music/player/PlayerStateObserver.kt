package com.jecfalo.music.player

import androidx.compose.runtime.*
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController

/**
 * Observes the MediaController state and exposes reactive Compose states.
 */
data class PlayerState(
    val isPlaying: Boolean = false,
    val currentMediaId: String? = null,
    val shuffleModeEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF
)

internal fun computeEffectiveIsPlaying(
    isPlaying: Boolean,
    playWhenReady: Boolean,
    playbackState: Int
): Boolean = isPlaying || (playWhenReady && playbackState == Player.STATE_BUFFERING)

@Composable
fun rememberPlayerState(mediaController: MediaController?): State<PlayerState> {
    val playerState = remember { mutableStateOf(PlayerState()) }

    DisposableEffect(mediaController) {
        if (mediaController == null) {
            return@DisposableEffect onDispose { }
        }

        // Sync initial state
        playerState.value = PlayerState(
            isPlaying = computeEffectiveIsPlaying(
                isPlaying = mediaController.isPlaying,
                playWhenReady = mediaController.playWhenReady,
                playbackState = mediaController.playbackState
            ),
            currentMediaId = mediaController.currentMediaItem?.mediaId,
            shuffleModeEnabled = mediaController.shuffleModeEnabled,
            repeatMode = mediaController.repeatMode
        )

        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                val newState = PlayerState(
                    isPlaying = computeEffectiveIsPlaying(
                        isPlaying = player.isPlaying,
                        playWhenReady = player.playWhenReady,
                        playbackState = player.playbackState
                    ),
                    currentMediaId = player.currentMediaItem?.mediaId,
                    shuffleModeEnabled = player.shuffleModeEnabled,
                    repeatMode = player.repeatMode
                )

                if (newState != playerState.value) {
                    playerState.value = newState
                }
            }
        }

        mediaController.addListener(listener)

        onDispose {
            mediaController.removeListener(listener)
        }
    }

    return playerState
}

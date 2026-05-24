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

@Composable
fun rememberPlayerState(mediaController: MediaController?): State<PlayerState> {
    val playerState = remember { mutableStateOf(PlayerState()) }

    DisposableEffect(mediaController) {
        if (mediaController == null) {
            return@DisposableEffect onDispose { }
        }

        // Sync initial state
        playerState.value = PlayerState(
            isPlaying = mediaController.isPlaying,
            currentMediaId = mediaController.currentMediaItem?.mediaId,
            shuffleModeEnabled = mediaController.shuffleModeEnabled,
            repeatMode = mediaController.repeatMode
        )

        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                var newState = playerState.value

                if (events.containsAny(
                        Player.EVENT_PLAY_WHEN_READY_CHANGED,
                        Player.EVENT_PLAYBACK_STATE_CHANGED,
                        Player.EVENT_IS_PLAYING_CHANGED
                    )) {
                    newState = newState.copy(isPlaying = player.isPlaying)
                }

                if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                    newState = newState.copy(currentMediaId = player.currentMediaItem?.mediaId)
                }

                if (events.contains(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)) {
                    newState = newState.copy(shuffleModeEnabled = player.shuffleModeEnabled)
                }

                if (events.contains(Player.EVENT_REPEAT_MODE_CHANGED)) {
                    newState = newState.copy(repeatMode = player.repeatMode)
                }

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

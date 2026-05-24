package com.jecfalo.music.player

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.jecfalo.music.R
import com.jecfalo.music.settings.SettingsManager
import kotlinx.coroutines.*

/**
 * PlaybackService
 * 
 * Servicio en segundo plano (Foreground Service) que gestiona la reproducción de audio
 * utilizando ExoPlayer y Media3. 
 * - Mantiene el `MediaSession` activo para que los controles del sistema (notificaciones, 
 *   pantalla de bloqueo, botones de auriculares) funcionen.
 * - Gestiona comandos personalizados como Favoritos, Modo Aleatorio y Repetición.
 * - Implementa un monitor de crossfade para transiciones suaves entre canciones.
 */
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var settingsManager: SettingsManager
    private lateinit var favoritePrefs: SharedPreferences
    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private var crossfadeJob: Job? = null
    private var fadeInJob: Job? = null

    companion object {
        const val ACTION_TOGGLE_FAVORITE = "com.jecfalo.music.TOGGLE_FAVORITE"
        const val ACTION_TOGGLE_SHUFFLE = "com.jecfalo.music.TOGGLE_SHUFFLE"
        const val ACTION_CYCLE_REPEAT = "com.jecfalo.music.CYCLE_REPEAT"

        private val CMD_FAVORITE = SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY)
        private val CMD_SHUFFLE = SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY)
        private val CMD_REPEAT = SessionCommand(ACTION_CYCLE_REPEAT, Bundle.EMPTY)
    }

    override fun onCreate() {
        super.onCreate()
        settingsManager = SettingsManager(this)
        favoritePrefs = getSharedPreferences("music_favorites", Context.MODE_PRIVATE)

        val audioAttributes = androidx.media3.common.AudioAttributes.Builder()
            .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(androidx.media3.common.C.USAGE_MEDIA)
            .setSpatializationBehavior(androidx.media3.common.C.SPATIALIZATION_BEHAVIOR_AUTO)
            .build()

        val extractorsFactory = androidx.media3.extractor.DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)

        val renderersFactory = androidx.media3.exoplayer.DefaultRenderersFactory(this)

        player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(this, extractorsFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(androidx.media3.common.C.WAKE_MODE_LOCAL)
            .build()

        // Player listener for crossfade, errors, and notification updates
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    startCrossfadeMonitor()
                } else {
                    crossfadeJob?.cancel()
                }
            }
            
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (settingsManager.isCrossfadeEnabled) {
                    val durationMs = settingsManager.crossfadeDurationSeconds * 1000L
                    fadeIn(durationMs)
                } else {
                    player.volume = 1f
                }
                // Update notification to reflect favorite state of new song
                updateNotificationLayout()
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                updateNotificationLayout()
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                updateNotificationLayout()
            }

            override fun onPlayerError(error: PlaybackException) {
                // If a song fails to play, skip to the next one automatically
                if (player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
                    player.play()
                } else {
                    // No more songs, just stop
                    player.stop()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                // Stop service when playback ends with no more items
                if (playbackState == Player.STATE_ENDED && !player.hasNextMediaItem()) {
                    serviceScope.launch {
                        delay(30000) // Wait 30s before stopping in case user restarts
                        if (!player.isPlaying && player.playbackState == Player.STATE_ENDED) {
                            stopSelf()
                        }
                    }
                }
            }
        })

        // Build session with callback to handle custom commands and media buttons
        val sessionCallback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                    .add(CMD_FAVORITE)
                    .add(CMD_SHUFFLE)
                    .add(CMD_REPEAT)
                    .build()

                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailablePlayerCommands(
                        MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS
                    )
                    .setAvailableSessionCommands(sessionCommands)
                    .setCustomLayout(buildCustomLayout())
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                when (customCommand.customAction) {
                    ACTION_TOGGLE_FAVORITE -> {
                        toggleFavoriteForCurrentSong()
                    }
                    ACTION_TOGGLE_SHUFFLE -> {
                        player.shuffleModeEnabled = !player.shuffleModeEnabled
                    }
                    ACTION_CYCLE_REPEAT -> {
                        player.repeatMode = when (player.repeatMode) {
                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
                            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
                            else -> Player.REPEAT_MODE_OFF
                        }
                    }
                }
                updateNotificationLayout()
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
        }

        mediaSession = MediaSession.Builder(this, player)
            .setCallback(sessionCallback)
            .setCustomLayout(buildCustomLayout())
            .build()
    }

    private fun isCurrentSongFavorite(): Boolean {
        val mediaId = player.currentMediaItem?.mediaId ?: return false
        val favIds = favoritePrefs.getStringSet("fav_ids", emptySet()) ?: emptySet()
        return favIds.contains(mediaId)
    }

    private fun toggleFavoriteForCurrentSong() {
        val mediaId = player.currentMediaItem?.mediaId ?: return
        val favIds = (favoritePrefs.getStringSet("fav_ids", emptySet()) ?: emptySet()).toMutableSet()
        if (favIds.contains(mediaId)) {
            favIds.remove(mediaId)
        } else {
            favIds.add(mediaId)
        }
        favoritePrefs.edit().putStringSet("fav_ids", favIds).apply()
    }

    private fun buildCustomLayout(): ImmutableList<CommandButton> {
        val isFavorite = isCurrentSongFavorite()
        val isShuffleOn = player.shuffleModeEnabled
        val repeatMode = player.repeatMode

        val favoriteButton = CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setDisplayName(if (isFavorite) "Quitar favorito" else "Añadir favorito")
            .setIconResId(if (isFavorite) R.drawable.ic_notif_favorite else R.drawable.ic_notif_favorite_border)
            .setSessionCommand(CMD_FAVORITE)
            .build()

        val shuffleButton = CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setDisplayName(if (isShuffleOn) "Aleatorio activado" else "Aleatorio desactivado")
            .setIconResId(if (isShuffleOn) R.drawable.ic_notif_shuffle else R.drawable.ic_notif_shuffle_off)
            .setSessionCommand(CMD_SHUFFLE)
            .build()

        val repeatIcon = when (repeatMode) {
            Player.REPEAT_MODE_ONE -> R.drawable.ic_notif_repeat_one
            Player.REPEAT_MODE_ALL -> R.drawable.ic_notif_repeat
            else -> R.drawable.ic_notif_repeat_off
        }
        val repeatLabel = when (repeatMode) {
            Player.REPEAT_MODE_ONE -> "Repetir una"
            Player.REPEAT_MODE_ALL -> "Repetir todas"
            else -> "No repetir"
        }
        val repeatButton = CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setDisplayName(repeatLabel)
            .setIconResId(repeatIcon)
            .setSessionCommand(CMD_REPEAT)
            .build()

        return ImmutableList.of(favoriteButton, shuffleButton, repeatButton)
    }

    private fun updateNotificationLayout() {
        mediaSession?.setCustomLayout(buildCustomLayout())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        return START_STICKY
    }

    private fun startCrossfadeMonitor() {
        crossfadeJob?.cancel()
        if (!settingsManager.isCrossfadeEnabled) {
            player.volume = 1f
            return
        }

        crossfadeJob = serviceScope.launch {
            while (isActive) {
                if (player.isPlaying) {
                    val duration = player.duration
                    val position = player.currentPosition
                    val crossfadeMs = settingsManager.crossfadeDurationSeconds * 1000L

                    if (duration > 0 && position > 0) {
                        val remainingMs = duration - position
                        if (remainingMs <= crossfadeMs) {
                            val newVolume = (remainingMs.toFloat() / crossfadeMs).coerceIn(0f, 1f)
                            if (fadeInJob?.isActive != true) {
                                player.volume = newVolume
                            }
                            delay(100)
                        } else {
                            val timeUntilCrossfade = remainingMs - crossfadeMs
                            if (timeUntilCrossfade > 1000) {
                                delay(timeUntilCrossfade.coerceAtMost(5000))
                            } else {
                                delay(200)
                            }
                        }
                    } else {
                        delay(1000)
                    }
                } else {
                    delay(1000)
                }
            }
        }
    }

    private fun fadeIn(durationMs: Long) {
        fadeInJob?.cancel()
        fadeInJob = serviceScope.launch {
            player.volume = 0f
            val steps = 20
            val delayMs = durationMs / steps
            for (i in 1..steps) {
                if (!isActive) break
                player.volume = (i.toFloat() / steps).coerceIn(0f, 1f)
                delay(delayMs)
            }
            player.volume = 1f
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        serviceScope.cancel()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}

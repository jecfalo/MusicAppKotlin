package com.jecfalo.music.player

import android.app.PendingIntent
import android.content.ComponentCallbacks2
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioAttributes as PlatformAudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.exoplayer.upstream.DefaultAllocator
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.jecfalo.music.MainActivity
import com.jecfalo.music.R
import com.jecfalo.music.library.FavoritesRepository
import com.jecfalo.music.library.PlaybackHistoryRepository
import com.jecfalo.music.settings.SettingsManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.drop

/**
 * PlaybackService
 *
 * Servicio en segundo plano (Foreground Service) que gestiona la reproducción de audio
 * utilizando un motor Dual-Deck de ExoPlayer y Media3:
 * - Mantiene `MediaSession` activo para controles del sistema y auriculares.
 * - Gestiona AudioFocus compartido para que ambos decks puedan sonar simultáneamente.
 * - Analiza la energía RMS del final de la pista saliente y el inicio de la entrante
 *   para realizar encadenamientos fluidos (estilo Apple Music AutoMix).
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var artworkBitmapLoader: ScaledArtworkBitmapLoader? = null
    private lateinit var activePlayer: ExoPlayer
    private var standbyPlayer: ExoPlayer? = null
    private lateinit var activeSessionPlayer: ForwardingPlayer
    private lateinit var energyAnalyzer: TrackEnergyAnalyzer
    private lateinit var audioManager: AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private var resumeOnFocusGain = false
    private var duckMultiplier = 1f

    private var consecutiveErrorCount = 0
    private lateinit var settingsManager: SettingsManager
    private lateinit var favoritesRepository: FavoritesRepository
    private lateinit var historyRepository: PlaybackHistoryRepository
    private var historyTrackerJob: Job? = null
    private var trackedSongId: Long? = null
    private var trackedDurationMs: Long = 0L
    private var trackedLastPosMs: Long = 0L
    private var trackedAccumulatedMs: Long = 0L
    private var trackedRecentLogged: Boolean = false
    private var trackedQualifiedLogged: Boolean = false
    private var lastCustomLayout: ImmutableList<CommandButton>? = null
    private val audioEffectsManager = AudioEffectsManager()
    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())

    private var mixMonitorJob: Job? = null
    private var analysisJob: Job? = null
    private var blendJob: Job? = null
    private var isBlending = false
    private var currentOutgoingGain = 0f
    private var currentIncomingGain = 1f
    private var analyzingPairKey: String? = null
    private var plannedPairKey: String? = null
    private var plannedTransition: TransitionPlan? = null
    private var preloadedForPairKey: String? = null

    private lateinit var sharedAudioAttributes: AudioAttributes

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        if (!::activePlayer.isInitialized) return@OnAudioFocusChangeListener
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                resumeOnFocusGain = false
                cancelMixAndResetStandby()
                activePlayer.pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasAudioFocus = false
                resumeOnFocusGain = activePlayer.isPlaying || activePlayer.playWhenReady
                cancelMixAndResetStandby()
                activePlayer.pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                duckMultiplier = 0.25f
                applyDeckVolumes()
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                duckMultiplier = 1f
                applyDeckVolumes()
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    activePlayer.play()
                }
            }
        }
    }

    private val activePlayerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                consecutiveErrorCount = 0
                if (!hasAudioFocus) {
                    requestAudioFocus()
                }
                if (settingsManager.isCrossfadeEnabled && !isBlending) {
                    startMixMonitor()
                }
                startHistoryTracker()
            } else if (!isBlending) {
                mixMonitorJob?.cancel()
                flushHistoryProgress()
                historyTrackerJob?.cancel()
                energyAnalyzer.clearCache()
                cancelPreloadOnly()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            flushHistoryProgress()
            resetHistoryTrackerForCurrentItem()
            if (!isBlending) {
                invalidateMixPlan()
                if (settingsManager.isCrossfadeEnabled && activePlayer.isPlaying) {
                    startMixMonitor()
                }
            }
            if (activePlayer.isPlaying) {
                startHistoryTracker()
            }
            updateNotificationLayout()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (!isBlending) {
                invalidateMixPlan()
                cancelPreloadOnly()
            }
            updateNotificationLayout()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            if (!isBlending) {
                invalidateMixPlan()
                cancelPreloadOnly()
                if (repeatMode == Player.REPEAT_MODE_ONE) {
                    cancelMixAndResetStandby()
                } else if (settingsManager.isCrossfadeEnabled && activePlayer.isPlaying) {
                    startMixMonitor()
                }
            }
            updateNotificationLayout()
        }

        override fun onPlayerError(error: PlaybackException) {
            cancelMixAndResetStandby()
            consecutiveErrorCount++
            val maxErrors = activePlayer.mediaItemCount.coerceAtMost(5)
            if (activePlayer.mediaItemCount > 1 && consecutiveErrorCount < maxErrors) {
                skipToNext(forcePlay = true)
            } else {
                activePlayer.stop()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                consecutiveErrorCount = 0
            }
            if (playbackState == Player.STATE_ENDED && !activePlayer.hasNextMediaItem() && !isBlending) {
                flushHistoryProgress()
                historyTrackerJob?.cancel()
                serviceScope.launch {
                    delay(30000)
                    if (!activePlayer.isPlaying && activePlayer.playbackState == Player.STATE_ENDED && !isBlending) {
                        stopSelf()
                    }
                }
            }
        }
    }

    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (!::activePlayer.isInitialized) return@OnSharedPreferenceChangeListener
        when (key) {
            SettingsManager.KEY_LOSSLESS_AUDIO_ENABLED -> {
                applyAudioSettings()
            }
            SettingsManager.KEY_EQ_ENABLED,
            SettingsManager.KEY_EQ_PRESET,
            SettingsManager.KEY_EQ_BANDS,
            SettingsManager.KEY_BASS_BOOST,
            SettingsManager.KEY_VIRTUALIZER -> {
                applyAudioSettings()
                audioEffectsManager.attachToSession(activePlayer.audioSessionId, settingsManager)
            }
            SettingsManager.KEY_CROSSFADE_ENABLED,
            SettingsManager.KEY_CROSSFADE_DURATION,
            SettingsManager.KEY_CROSSFADE_AUTO -> {
                applyAudioSettings()
                invalidateMixPlan()
                if (settingsManager.isCrossfadeEnabled) {
                    if (activePlayer.isPlaying && !isBlending) {
                        startMixMonitor()
                    }
                } else {
                    cancelMixAndResetStandby()
                    currentIncomingGain = 1f
                    currentOutgoingGain = 0f
                    activePlayer.volume = duckMultiplier
                }
            }
        }
    }

    companion object {
        const val ACTION_TOGGLE_FAVORITE = "com.jecfalo.music.TOGGLE_FAVORITE"
        const val ACTION_TOGGLE_SHUFFLE = "com.jecfalo.music.TOGGLE_SHUFFLE"
        const val ACTION_CYCLE_REPEAT = "com.jecfalo.music.CYCLE_REPEAT"

        private val CMD_FAVORITE = SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY)
        private val CMD_SHUFFLE = SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY)
        private val CMD_REPEAT = SessionCommand(ACTION_CYCLE_REPEAT, Bundle.EMPTY)

        private const val ANALYZE_LEAD_MS = 26_000L
        private const val PRELOAD_LEAD_MS = 4_500L
        private const val MIN_TRACK_DURATION_FOR_MIX_MS = 12_000L
        private const val BLEND_TICK_MS = 25L
    }

    override fun onCreate() {
        super.onCreate()
        settingsManager = SettingsManager(this)
        settingsManager.registerListener(settingsListener)
        favoritesRepository = FavoritesRepository.getInstance(this)
        historyRepository = PlaybackHistoryRepository.getInstance(this)
        energyAnalyzer = TrackEnergyAnalyzer(this)
        audioManager = getSystemService(AudioManager::class.java)

        sharedAudioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .setSpatializationBehavior(C.SPATIALIZATION_BEHAVIOR_AUTO)
            .build()

        activePlayer = buildExoPlayer()
        // standbyPlayer se crea bajo demanda solo al preparar una transición

        applyAudioSettings()
        audioEffectsManager.attachToSession(activePlayer.audioSessionId, settingsManager)

        activePlayer.addListener(activePlayerListener)
        activeSessionPlayer = createSessionPlayer(activePlayer)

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
                        activeSessionPlayer.shuffleModeEnabled = !activeSessionPlayer.shuffleModeEnabled
                    }
                    ACTION_CYCLE_REPEAT -> {
                        val nextRepeat = when (activePlayer.repeatMode) {
                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
                            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
                            else -> Player.REPEAT_MODE_OFF
                        }
                        activePlayer.repeatMode = nextRepeat
                    }
                }
                updateNotificationLayout()
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
        }

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId("aura_playback_channel")
                .setChannelName(R.string.notification_channel_name)
                .build()
                .apply {
                    setSmallIcon(R.drawable.ic_notif_music)
                }
        )

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val initialLayout = buildCustomLayout()
        lastCustomLayout = initialLayout
        val loader = ScaledArtworkBitmapLoader(this, maxSizePx = 384).also {
            artworkBitmapLoader = it
        }
        mediaSession = MediaSession.Builder(this, activeSessionPlayer)
            .setSessionActivity(sessionActivityPendingIntent)
            .setCallback(sessionCallback)
            .setBitmapLoader(CacheBitmapLoader(loader))
            .setCustomLayout(initialLayout)
            .build()

        serviceScope.launch {
            favoritesRepository.favoriteIds
                .drop(1)
                .collect {
                    updateNotificationLayout()
                }
        }
    }

    private fun buildExoPlayer(): ExoPlayer {
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
        // Solo instanciamos el renderizador de audio (evita Video/Text/Metadata/CameraMotion/Image)
        val renderersFactory = RenderersFactory { eventHandler, _, audioRendererEventListener, _, _ ->
            arrayOf(
                MediaCodecAudioRenderer(
                    this,
                    MediaCodecSelector.DEFAULT,
                    eventHandler,
                    audioRendererEventListener
                )
            )
        }

        val loadControl = DefaultLoadControl.Builder()
            .setAllocator(DefaultAllocator(true, 32 * 1024))
            .setBufferDurationsMs(2_000, 6_000, 250, 500)
            .setTargetBufferBytes(2 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()

        var deckRef: ExoPlayer? = null
        val deck = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this, extractorsFactory))
            .setLoadControl(loadControl)
            // handleAudioFocus = false: gestionado de forma compartida en PlaybackService
            .setAudioAttributes(sharedAudioAttributes, false)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        deckRef = deck

        deck.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioSessionIdChanged(
                eventTime: AnalyticsListener.EventTime,
                audioSessionId: Int
            ) {
                if (deckRef === activePlayer) {
                    audioEffectsManager.attachToSession(audioSessionId, settingsManager)
                }
            }
        })
        return deck
    }

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true
        val platformAttrs = PlatformAudioAttributes.Builder()
            .setUsage(PlatformAudioAttributes.USAGE_MEDIA)
            .setContentType(PlatformAudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val request = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(platformAttrs)
            .setAcceptsDelayedFocusGain(true)
            .setOnAudioFocusChangeListener(audioFocusChangeListener)
            .build()
            .also { audioFocusRequest = it }

        val granted = audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        hasAudioFocus = granted
        return granted
    }

    private fun abandonAudioFocus() {
        audioFocusRequest?.let {
            audioManager.abandonAudioFocusRequest(it)
        }
        hasAudioFocus = false
        resumeOnFocusGain = false
    }

    private fun applyDeckVolumes() {
        if (!::activePlayer.isInitialized) return
        if (isBlending) {
            activePlayer.volume = (currentIncomingGain * duckMultiplier).coerceIn(0f, 1f)
            standbyPlayer?.volume = (currentOutgoingGain * duckMultiplier).coerceIn(0f, 1f)
        } else {
            activePlayer.volume = duckMultiplier.coerceIn(0f, 1f)
            standbyPlayer?.volume = 0f
        }
    }

    private fun isCurrentSongFavorite(): Boolean {
        return favoritesRepository.isFavorite(activePlayer.currentMediaItem?.mediaId)
    }

    private fun toggleFavoriteForCurrentSong() {
        favoritesRepository.toggleFavorite(activePlayer.currentMediaItem?.mediaId)
    }

    private fun buildCustomLayout(): ImmutableList<CommandButton> {
        val isFavorite = isCurrentSongFavorite()
        val isShuffleOn = activePlayer.shuffleModeEnabled
        val repeatMode = activePlayer.repeatMode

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
        val newLayout = buildCustomLayout()
        if (newLayout != lastCustomLayout) {
            lastCustomLayout = newLayout
            mediaSession?.setCustomLayout(newLayout)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!::activePlayer.isInitialized || !activePlayer.playWhenReady || activePlayer.mediaItemCount == 0) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun buildOffloadPreferences(): TrackSelectionParameters.AudioOffloadPreferences {
        // Audio offload por hardware impide mezclar dos pistas simultáneas con ganancia controlada
        val offloadMode = if (
            settingsManager.isLosslessAudioEnabled &&
            !settingsManager.isEqEnabled &&
            !settingsManager.isCrossfadeEnabled
        ) {
            TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
        } else {
            TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
        }

        return TrackSelectionParameters.AudioOffloadPreferences.Builder()
            .setAudioOffloadMode(offloadMode)
            .setIsGaplessSupportRequired(true)
            .setIsSpeedChangeSupportRequired(false)
            .build()
    }

    private fun applyAudioSettingsTo(deck: ExoPlayer, offloadPrefs: TrackSelectionParameters.AudioOffloadPreferences = buildOffloadPreferences()) {
        val paramsBuilder = deck.trackSelectionParameters.buildUpon()
            .setAudioOffloadPreferences(offloadPrefs)
        if (settingsManager.isLosslessAudioEnabled) {
            paramsBuilder.setMaxAudioBitrate(Int.MAX_VALUE)
        }
        deck.trackSelectionParameters = paramsBuilder.build()
    }

    private fun applyAudioSettings() {
        val offloadPrefs = buildOffloadPreferences()
        if (::activePlayer.isInitialized) applyAudioSettingsTo(activePlayer, offloadPrefs)
        standbyPlayer?.let { applyAudioSettingsTo(it, offloadPrefs) }
    }

    private fun ensureStandbyPlayer(): ExoPlayer {
        standbyPlayer?.let { return it }
        return buildExoPlayer().also { deck ->
            applyAudioSettingsTo(deck)
            deck.volume = 0f
            standbyPlayer = deck
        }
    }

    private fun releaseStandbyPlayer() {
        val deck = standbyPlayer ?: return
        standbyPlayer = null
        deck.volume = 0f
        deck.stop()
        deck.clearMediaItems()
        deck.release()
    }

    private fun invalidateMixPlan() {
        analysisJob?.cancel()
        analysisJob = null
        analyzingPairKey = null
        plannedPairKey = null
        plannedTransition = null
    }

    private fun cancelPreloadOnly() {
        if (!isBlending && preloadedForPairKey != null) {
            preloadedForPairKey = null
            releaseStandbyPlayer()
        }
    }

    private fun cancelMixAndResetStandby() {
        mixMonitorJob?.cancel()
        mixMonitorJob = null
        blendJob?.cancel()
        blendJob = null
        invalidateMixPlan()
        preloadedForPairKey = null
        isBlending = false
        currentOutgoingGain = 0f
        currentIncomingGain = 1f
        releaseStandbyPlayer()
        if (::activePlayer.isInitialized) {
            activePlayer.volume = duckMultiplier
        }
    }

    private fun startMixMonitor() {
        mixMonitorJob?.cancel()
        if (!settingsManager.isCrossfadeEnabled) {
            currentIncomingGain = 1f
            currentOutgoingGain = 0f
            activePlayer.volume = duckMultiplier
            return
        }

        mixMonitorJob = serviceScope.launch {
            while (isActive && settingsManager.isCrossfadeEnabled) {
                if (isBlending || !activePlayer.isPlaying || activePlayer.repeatMode == Player.REPEAT_MODE_ONE) {
                    delay(250)
                    continue
                }

                val currIdx = activePlayer.currentMediaItemIndex
                val nextIdx = activePlayer.nextMediaItemIndex
                val duration = activePlayer.duration
                val position = activePlayer.currentPosition

                if (
                    currIdx == C.INDEX_UNSET ||
                    nextIdx == C.INDEX_UNSET ||
                    nextIdx == currIdx ||
                    duration <= MIN_TRACK_DURATION_FOR_MIX_MS ||
                    position < 0L
                ) {
                    delay(500)
                    continue
                }

                val currItem = activePlayer.getMediaItemAt(currIdx)
                val nextItem = activePlayer.getMediaItemAt(nextIdx)
                val pairKey = "${currItem.mediaId}->${nextItem.mediaId}|${settingsManager.isCrossfadeAuto}|${settingsManager.crossfadeDurationSeconds}"
                val remainingMs = duration - position

                // 1. Analizar energía real del outro e intro cuando falta poco para el final
                if (remainingMs <= ANALYZE_LEAD_MS && plannedPairKey != pairKey && analyzingPairKey != pairKey) {
                    analyzingPairKey = pairKey
                    analysisJob?.cancel()
                    val isAuto = settingsManager.isCrossfadeAuto
                    val manualSec = settingsManager.crossfadeDurationSeconds
                    val currUri = currItem.localConfiguration?.uri
                    val nextUri = nextItem.localConfiguration?.uri

                    analysisJob = serviceScope.launch {
                        val (outro, intro) = coroutineScope {
                            val outroDeferred = async {
                                if (currUri != null) {
                                    energyAnalyzer.analyzeOutro(currItem.mediaId, currUri, duration)
                                } else {
                                    null
                                }
                            }
                            val introDeferred = async {
                                if (nextUri != null) {
                                    energyAnalyzer.analyzeIntro(nextItem.mediaId, nextUri)
                                } else {
                                    null
                                }
                            }
                            Pair(outroDeferred.await(), introDeferred.await())
                        }

                        if (isActive && analyzingPairKey == pairKey) {
                            plannedTransition = AutoMixTransitionPlanner.planTransition(
                                trackDurationMs = duration,
                                outro = outro,
                                intro = intro,
                                isAutoMode = isAuto,
                                manualDurationSeconds = manualSec
                            )
                            plannedPairKey = pairKey
                            analyzingPairKey = null
                        }
                    }
                }

                val plan = if (plannedPairKey == pairKey) plannedTransition else null

                // 2. Precargar standbyPlayer antes del punto de entrada preservando la cola y shuffle
                if (plan != null && position >= (plan.triggerPositionMs - PRELOAD_LEAD_MS) && preloadedForPairKey != pairKey) {
                    preloadStandbyDeck(nextIdx, plan.incomingStartPositionMs)
                    preloadedForPairKey = pairKey
                }

                // 3. Disparar el cambio dual-deck exactamente en el punto óptimo
                if (plan != null && preloadedForPairKey == pairKey && position >= plan.triggerPositionMs) {
                    if (standbyPlayer?.playbackState == Player.STATE_READY || position >= plan.triggerPositionMs + 250L) {
                        executeDualDeckTransition(plan)
                        break
                    }
                    delay(40)
                    continue
                }

                val delayMs = when {
                    plan != null && position >= (plan.triggerPositionMs - 1500L) -> 35L
                    remainingMs > ANALYZE_LEAD_MS + 1000L -> (remainingMs - ANALYZE_LEAD_MS).coerceAtMost(5_000L)
                    remainingMs <= ANALYZE_LEAD_MS -> 150L
                    else -> 400L
                }
                delay(delayMs)
            }
        }
    }

    private fun extractShuffleIndicesFromTimeline(timeline: Timeline, itemCount: Int): IntArray? {
        if (timeline.isEmpty || timeline.windowCount != itemCount) return null
        val indices = IntArray(itemCount)
        var cursor = timeline.getFirstWindowIndex(true)
        var count = 0
        while (cursor != C.INDEX_UNSET && count < itemCount) {
            indices[count++] = cursor
            cursor = timeline.getNextWindowIndex(cursor, Player.REPEAT_MODE_OFF, true)
        }
        return if (count == itemCount) indices else null
    }

    private fun preloadStandbyDeck(nextIndex: Int, incomingStartMs: Long) {
        val count = activePlayer.mediaItemCount
        if (count == 0 || nextIndex !in 0 until count) return

        val items = ArrayList<MediaItem>(count)
        for (i in 0 until count) {
            items.add(activePlayer.getMediaItemAt(i))
        }
        val repeatMode = activePlayer.repeatMode
        val shuffleOn = activePlayer.shuffleModeEnabled
        val shuffleIndices = if (shuffleOn) {
            extractShuffleIndicesFromTimeline(activePlayer.currentTimeline, count)
        } else {
            null
        }

        val deck = ensureStandbyPlayer()
        deck.stop()
        deck.setMediaItems(items, nextIndex, incomingStartMs.coerceAtLeast(0L))
        deck.repeatMode = repeatMode
        if (shuffleIndices != null) {
            deck.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(shuffleIndices, 0L))
        }
        deck.shuffleModeEnabled = shuffleOn
        deck.volume = 0f
        deck.playWhenReady = false
        deck.prepare()
    }

    private fun resetHistoryTrackerForCurrentItem() {
        val mediaId = activePlayer.currentMediaItem?.mediaId?.toLongOrNull()
        trackedSongId = mediaId
        trackedDurationMs = activePlayer.duration.coerceAtLeast(0L)
        trackedLastPosMs = activePlayer.currentPosition.coerceAtLeast(0L)
        trackedAccumulatedMs = 0L
        trackedRecentLogged = false
        trackedQualifiedLogged = false
    }

    private fun sampleHistoryProgress() {
        if (!::activePlayer.isInitialized || !::historyRepository.isInitialized) return
        val songId = activePlayer.currentMediaItem?.mediaId?.toLongOrNull() ?: return
        if (songId != trackedSongId) {
            resetHistoryTrackerForCurrentItem()
            return
        }

        val duration = activePlayer.duration
        if (duration > 0L) {
            trackedDurationMs = duration
        }

        val pos = activePlayer.currentPosition.coerceAtLeast(0L)
        // Si el usuario reinicia la misma canción desde el principio tras haberla escuchado
        if (pos < 2_000L && trackedLastPosMs > 10_000L) {
            trackedAccumulatedMs = 0L
            trackedRecentLogged = false
            trackedQualifiedLogged = false
        } else {
            val delta = pos - trackedLastPosMs
            if (delta in 1L..4_500L) {
                trackedAccumulatedMs += delta
            }
        }
        trackedLastPosMs = pos

        if (!trackedRecentLogged && trackedAccumulatedMs >= 3_000L) {
            trackedRecentLogged = true
            historyRepository.recordRecentlyPlayed(songId)
        }
        if (!trackedQualifiedLogged && PlaybackHistoryRepository.hasReachedQualifiedThreshold(trackedAccumulatedMs, trackedDurationMs)) {
            trackedQualifiedLogged = true
            historyRepository.recordQualifiedPlay(songId)
        }
    }

    private fun flushHistoryProgress() {
        sampleHistoryProgress()
    }

    private fun startHistoryTracker() {
        historyTrackerJob?.cancel()
        if (activePlayer.currentMediaItem?.mediaId?.toLongOrNull() != trackedSongId) {
            resetHistoryTrackerForCurrentItem()
        }
        historyTrackerJob = serviceScope.launch {
            while (isActive && activePlayer.isPlaying) {
                sampleHistoryProgress()
                delay(2_000L)
            }
        }
    }

    private fun executeDualDeckTransition(plan: TransitionPlan) {
        val incoming = standbyPlayer ?: return
        // Registrar el avance (>= 80%) antes de intercambiar decks
        flushHistoryProgress()
        blendJob?.cancel()
        mixMonitorJob?.cancel()
        isBlending = true

        val outgoing = activePlayer

        // Evitar que el deck saliente avance a la siguiente pista mientras se apaga
        outgoing.repeatMode = Player.REPEAT_MODE_OFF
        outgoing.shuffleModeEnabled = false
        val outgoingIdx = outgoing.currentMediaItemIndex
        if (outgoingIdx >= 0 && outgoingIdx + 1 < outgoing.mediaItemCount) {
            outgoing.removeMediaItems(outgoingIdx + 1, outgoing.mediaItemCount)
        }

        val initialGains = AutoMixTransitionPlanner.computeDeckGains(0f, plan.curveType)
        currentOutgoingGain = initialGains.outgoingGain
        currentIncomingGain = initialGains.incomingGain
        outgoing.volume = (currentOutgoingGain * duckMultiplier).coerceIn(0f, 1f)
        incoming.volume = (currentIncomingGain * duckMultiplier).coerceIn(0f, 1f)

        // Arrancar la nueva canción mientras la saliente sigue sonando
        incoming.play()

        // Intercambiar decks y actualizar MediaSession sin interrumpir el audio
        outgoing.removeListener(activePlayerListener)
        incoming.addListener(activePlayerListener)
        activePlayer = incoming
        standbyPlayer = outgoing
        activeSessionPlayer = createSessionPlayer(activePlayer)
        mediaSession?.setPlayer(activeSessionPlayer)
        audioEffectsManager.attachToSession(activePlayer.audioSessionId, settingsManager)
        resetHistoryTrackerForCurrentItem()
        if (activePlayer.isPlaying) {
            startHistoryTracker()
        }
        updateNotificationLayout()

        invalidateMixPlan()
        preloadedForPairKey = null

        val overlapMs = plan.overlapDurationMs.coerceAtLeast(250L)
        val startClockMs = SystemClock.elapsedRealtime()

        blendJob = serviceScope.launch {
            try {
                while (isActive) {
                    val elapsedMs = SystemClock.elapsedRealtime() - startClockMs
                    val progress = (elapsedMs.toFloat() / overlapMs.toFloat()).coerceIn(0f, 1f)

                    if (outgoing.playbackState == Player.STATE_ENDED) {
                        val rampSteps = 6
                        val startInGain = currentIncomingGain
                        for (s in 1..rampSteps) {
                            if (!isActive) break
                            currentOutgoingGain = 0f
                            currentIncomingGain = startInGain + (1f - startInGain) * (s.toFloat() / rampSteps)
                            outgoing.volume = 0f
                            activePlayer.volume = (currentIncomingGain * duckMultiplier).coerceIn(0f, 1f)
                            delay(25)
                        }
                        break
                    }

                    val gains = AutoMixTransitionPlanner.computeDeckGains(progress, plan.curveType)
                    currentOutgoingGain = gains.outgoingGain
                    currentIncomingGain = gains.incomingGain
                    outgoing.volume = (currentOutgoingGain * duckMultiplier).coerceIn(0f, 1f)
                    activePlayer.volume = (currentIncomingGain * duckMultiplier).coerceIn(0f, 1f)

                    if (progress >= 1f) break
                    delay(BLEND_TICK_MS)
                }
            } finally {
                currentOutgoingGain = 0f
                currentIncomingGain = 1f
                if (::activePlayer.isInitialized) {
                    activePlayer.volume = duckMultiplier.coerceIn(0f, 1f)
                }
                outgoing.volume = 0f
                outgoing.stop()
                outgoing.clearMediaItems()
                outgoing.release()
                if (standbyPlayer === outgoing) {
                    standbyPlayer = null
                }
                isBlending = false
                if (settingsManager.isCrossfadeEnabled && activePlayer.isPlaying) {
                    startMixMonitor()
                }
            }
        }
    }

    private fun createSessionPlayer(exoPlayer: ExoPlayer): ForwardingPlayer {
        return object : ForwardingPlayer(exoPlayer) {
            override fun play() {
                requestAudioFocus()
                super.play()
            }

            override fun pause() {
                if (exoPlayer === activePlayer) {
                    cancelMixAndResetStandby()
                }
                super.pause()
            }

            override fun stop() {
                if (exoPlayer === activePlayer) {
                    cancelMixAndResetStandby()
                    abandonAudioFocus()
                }
                super.stop()
            }

            override fun seekTo(positionMs: Long) {
                if (exoPlayer === activePlayer) {
                    cancelMixAndResetStandby()
                }
                super.seekTo(positionMs)
                if (exoPlayer === activePlayer && settingsManager.isCrossfadeEnabled && exoPlayer.isPlaying) {
                    startMixMonitor()
                }
            }

            override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
                if (exoPlayer === activePlayer) {
                    cancelMixAndResetStandby()
                }
                super.seekTo(mediaItemIndex, positionMs)
                if (exoPlayer === activePlayer && settingsManager.isCrossfadeEnabled && exoPlayer.isPlaying) {
                    startMixMonitor()
                }
            }

            override fun seekToDefaultPosition() {
                if (exoPlayer === activePlayer) {
                    cancelMixAndResetStandby()
                }
                super.seekToDefaultPosition()
            }

            override fun seekToDefaultPosition(mediaItemIndex: Int) {
                if (exoPlayer === activePlayer) {
                    cancelMixAndResetStandby()
                }
                super.seekToDefaultPosition(mediaItemIndex)
            }

            override fun getAvailableCommands(): Player.Commands {
                val base = super.getAvailableCommands()
                return if (exoPlayer.mediaItemCount > 0) {
                    base.buildUpon()
                        .add(COMMAND_SEEK_TO_NEXT)
                        .add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                        .add(COMMAND_SEEK_TO_PREVIOUS)
                        .add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                        .build()
                } else {
                    base
                }
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return if (exoPlayer.mediaItemCount > 0 && (
                        command == COMMAND_SEEK_TO_NEXT ||
                            command == COMMAND_SEEK_TO_NEXT_MEDIA_ITEM ||
                            command == COMMAND_SEEK_TO_PREVIOUS ||
                            command == COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
                        )
                ) {
                    true
                } else {
                    super.isCommandAvailable(command)
                }
            }

            override fun hasNextMediaItem(): Boolean {
                return exoPlayer.mediaItemCount > 1 || super.hasNextMediaItem()
            }

            override fun hasPreviousMediaItem(): Boolean {
                return exoPlayer.mediaItemCount > 1 || super.hasPreviousMediaItem()
            }

            override fun setMediaItems(
                mediaItems: MutableList<MediaItem>,
                startIndex: Int,
                startPositionMs: Long
            ) {
                if (exoPlayer === activePlayer) {
                    cancelMixAndResetStandby()
                }
                super.setMediaItems(mediaItems, startIndex, startPositionMs)
                if (exoPlayer.shuffleModeEnabled && mediaItems.size > 1) {
                    exoPlayer.setShuffleOrder(
                        QueueNavigationHelper.createShuffleOrderStartingWith(
                            mediaItems.size,
                            startIndex.coerceIn(0, mediaItems.lastIndex)
                        )
                    )
                }
            }

            override fun setMediaItems(mediaItems: MutableList<MediaItem>, resetPosition: Boolean) {
                if (exoPlayer === activePlayer) {
                    cancelMixAndResetStandby()
                }
                super.setMediaItems(mediaItems, resetPosition)
                if (exoPlayer.shuffleModeEnabled && mediaItems.size > 1) {
                    exoPlayer.setShuffleOrder(
                        QueueNavigationHelper.createShuffleOrderStartingWith(
                            mediaItems.size,
                            exoPlayer.currentMediaItemIndex.coerceIn(0, mediaItems.lastIndex)
                        )
                    )
                }
            }

            override fun setMediaItems(mediaItems: MutableList<MediaItem>) {
                if (exoPlayer === activePlayer) {
                    cancelMixAndResetStandby()
                }
                super.setMediaItems(mediaItems)
                if (exoPlayer.shuffleModeEnabled && mediaItems.size > 1) {
                    exoPlayer.setShuffleOrder(
                        QueueNavigationHelper.createShuffleOrderStartingWith(
                            mediaItems.size,
                            exoPlayer.currentMediaItemIndex.coerceIn(0, mediaItems.lastIndex)
                        )
                    )
                }
            }

            override fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) {
                if (exoPlayer === activePlayer) {
                    cancelMixAndResetStandby()
                }
                if (shuffleModeEnabled && !exoPlayer.shuffleModeEnabled && exoPlayer.mediaItemCount > 1) {
                    exoPlayer.setShuffleOrder(
                        QueueNavigationHelper.createShuffleOrderStartingWith(
                            exoPlayer.mediaItemCount,
                            exoPlayer.currentMediaItemIndex.coerceIn(0, exoPlayer.mediaItemCount - 1)
                        )
                    )
                }
                super.setShuffleModeEnabled(shuffleModeEnabled)
            }

            override fun seekToNext() {
                if (exoPlayer === activePlayer) {
                    skipToNext()
                } else {
                    super.seekToNext()
                }
            }

            override fun seekToNextMediaItem() {
                if (exoPlayer === activePlayer) {
                    skipToNext()
                } else {
                    super.seekToNextMediaItem()
                }
            }

            override fun seekToPrevious() {
                if (exoPlayer === activePlayer) {
                    skipToPrevious(restartIfPastThreshold = true)
                } else {
                    super.seekToPrevious()
                }
            }

            override fun seekToPreviousMediaItem() {
                if (exoPlayer === activePlayer) {
                    skipToPrevious(restartIfPastThreshold = false)
                } else {
                    super.seekToPreviousMediaItem()
                }
            }
        }
    }

    private fun skipToNext(forcePlay: Boolean = false) {
        cancelMixAndResetStandby()
        val count = activePlayer.mediaItemCount
        if (count == 0) return

        val shouldPlay = forcePlay || activePlayer.playWhenReady || activePlayer.playbackState == Player.STATE_ENDED
        val nextIndex = activePlayer.nextMediaItemIndex
        if (nextIndex != C.INDEX_UNSET) {
            activePlayer.seekToDefaultPosition(nextIndex)
        } else if (activePlayer.shuffleModeEnabled && count > 1) {
            val currentIdx = activePlayer.currentMediaItemIndex.coerceIn(0, count - 1)
            val newOrder = QueueNavigationHelper.createShuffleOrderAvoidingFirst(count, currentIdx)
            activePlayer.setShuffleOrder(newOrder)
            val firstShuffled = newOrder.firstIndex.takeIf { it != C.INDEX_UNSET } ?: 0
            activePlayer.seekToDefaultPosition(firstShuffled)
        } else {
            activePlayer.seekToDefaultPosition(0)
        }

        if (activePlayer.playbackState == Player.STATE_IDLE || activePlayer.playbackState == Player.STATE_ENDED) {
            activePlayer.prepare()
        }
        if (shouldPlay) {
            requestAudioFocus()
            activePlayer.play()
        }
    }

    private fun skipToPrevious(restartIfPastThreshold: Boolean) {
        cancelMixAndResetStandby()
        val count = activePlayer.mediaItemCount
        if (count == 0) return

        if (restartIfPastThreshold && activePlayer.currentPosition > 3000L) {
            activePlayer.seekTo(0L)
            return
        }

        val shouldPlay = activePlayer.playWhenReady || activePlayer.playbackState == Player.STATE_ENDED
        val prevIndex = activePlayer.previousMediaItemIndex
        if (prevIndex != C.INDEX_UNSET) {
            activePlayer.seekToDefaultPosition(prevIndex)
        } else {
            val timeline = activePlayer.currentTimeline
            val lastIndex = if (!timeline.isEmpty) {
                timeline.getLastWindowIndex(activePlayer.shuffleModeEnabled)
                    .takeIf { it != C.INDEX_UNSET } ?: (count - 1)
            } else {
                count - 1
            }
            activePlayer.seekToDefaultPosition(lastIndex)
        }

        if (activePlayer.playbackState == Player.STATE_IDLE || activePlayer.playbackState == Player.STATE_ENDED) {
            activePlayer.prepare()
        }
        if (shouldPlay) {
            requestAudioFocus()
            activePlayer.play()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            energyAnalyzer.clearCache()
            if (!isBlending) {
                releaseStandbyPlayer()
            }
        }
    }

    override fun onDestroy() {
        settingsManager.unregisterListener(settingsListener)
        mixMonitorJob?.cancel()
        analysisJob?.cancel()
        blendJob?.cancel()
        flushHistoryProgress()
        historyTrackerJob?.cancel()
        abandonAudioFocus()
        audioEffectsManager.release()
        serviceScope.cancel()
        artworkBitmapLoader?.release()
        artworkBitmapLoader = null
        mediaSession?.release()
        mediaSession = null
        releaseStandbyPlayer()
        if (::activePlayer.isInitialized) {
            activePlayer.removeListener(activePlayerListener)
            activePlayer.release()
        }
        super.onDestroy()
    }
}

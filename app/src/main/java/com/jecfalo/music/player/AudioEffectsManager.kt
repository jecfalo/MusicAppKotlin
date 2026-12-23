package com.jecfalo.music.player

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import androidx.media3.common.C
import com.jecfalo.music.settings.SettingsManager

class AudioEffectsManager {
    private var attachedSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null

    @Suppress("DEPRECATION")
    private var virtualizer: Virtualizer? = null

    fun attachToSession(audioSessionId: Int, settings: SettingsManager) {
        if (!settings.isEqEnabled) {
            release()
            return
        }
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId == 0) return

        if (attachedSessionId == audioSessionId) {
            applySettings(settings)
            return
        }

        release()
        attachedSessionId = audioSessionId

        try {
            equalizer = Equalizer(0, audioSessionId)
        } catch (_: Exception) {
            equalizer = null
        }

        try {
            bassBoost = BassBoost(0, audioSessionId)
        } catch (_: Exception) {
            bassBoost = null
        }

        try {
            @Suppress("DEPRECATION")
            virtualizer = Virtualizer(0, audioSessionId)
        } catch (_: Exception) {
            virtualizer = null
        }

        applySettings(settings)
    }

    fun applySettings(settings: SettingsManager) {
        if (!settings.isEqEnabled) {
            release()
            return
        }
        val enabled = true

        try {
            equalizer?.let { eq ->
                eq.enabled = enabled
                if (enabled) {
                    val numBands = eq.numberOfBands.toInt()
                    val levelRange = eq.bandLevelRange
                    val minLevel = levelRange[0].toInt()
                    val maxLevel = levelRange[1].toInt()
                    val bandLevelsDb = settings.eqBandLevelsDb

                    for (band in 0 until numBands) {
                        val mappedIndex = if (numBands <= 1) {
                            0
                        } else {
                            (band * (bandLevelsDb.size - 1)) / (numBands - 1)
                        }.coerceIn(0, bandLevelsDb.lastIndex)

                        val targetMb = (bandLevelsDb[mappedIndex] * 100).coerceIn(minLevel, maxLevel)
                        eq.setBandLevel(band.toShort(), targetMb.toShort())
                    }
                }
            }
        } catch (_: Exception) {
            // Ignore unsupported EQ adjustments on specific hardware
        }

        try {
            bassBoost?.let { bb ->
                bb.enabled = enabled
                if (enabled && bb.strengthSupported) {
                    bb.setStrength(settings.bassBoostStrength.coerceIn(0, 1000).toShort())
                }
            }
        } catch (_: Exception) {
            // Ignore unsupported BassBoost adjustments
        }

        try {
            @Suppress("DEPRECATION")
            virtualizer?.let { virt ->
                virt.enabled = enabled
                if (enabled && virt.strengthSupported) {
                    virt.setStrength(settings.virtualizerStrength.coerceIn(0, 1000).toShort())
                }
            }
        } catch (_: Exception) {
            // Ignore unsupported Virtualizer adjustments
        }
    }

    fun release() {
        try {
            equalizer?.release()
        } catch (_: Exception) {
        }
        equalizer = null

        try {
            bassBoost?.release()
        } catch (_: Exception) {
        }
        bassBoost = null

        try {
            @Suppress("DEPRECATION")
            virtualizer?.release()
        } catch (_: Exception) {
        }
        virtualizer = null

        attachedSessionId = C.AUDIO_SESSION_ID_UNSET
    }
}

package com.jecfalo.music.player

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class MixCurveType {
    NATURAL_ACOUSTIC_BLEND,
    CONSTANT_POWER_BLEND
}

data class OutroEnergyProfile(
    val trackDurationMs: Long,
    val windowStartMs: Long,
    val frameMs: Long,
    val rmsFrames: FloatArray
)

data class IntroEnergyProfile(
    val frameMs: Long,
    val rmsFrames: FloatArray
)

data class TransitionPlan(
    val triggerPositionMs: Long,
    val incomingStartPositionMs: Long,
    val overlapDurationMs: Long,
    val curveType: MixCurveType
)

data class DeckGains(
    val outgoingGain: Float,
    val incomingGain: Float
)

/**
 * Planifica transiciones entre dos decks según la envolvente energética (RMS) del final de la
 * canción saliente y el inicio de la entrante, evitando bajadas y subidas artificiales de volumen.
 */
object AutoMixTransitionPlanner {

    fun planTransition(
        trackDurationMs: Long,
        outro: OutroEnergyProfile?,
        intro: IntroEnergyProfile?,
        isAutoMode: Boolean,
        manualDurationSeconds: Int
    ): TransitionPlan {
        val safeDurationMs = trackDurationMs.coerceAtLeast(1000L)
        val maxOverlapMs = (safeDurationMs * 0.40).toLong().coerceIn(1000L, 12000L)

        if (outro == null || outro.rmsFrames.isEmpty()) {
            val fallbackOverlap = if (isAutoMode) {
                3500L.coerceAtMost(maxOverlapMs)
            } else {
                (manualDurationSeconds.coerceIn(1, 12) * 1000L).coerceAtMost(maxOverlapMs)
            }
            return TransitionPlan(
                triggerPositionMs = (safeDurationMs - fallbackOverlap).coerceAtLeast(0L),
                incomingStartPositionMs = 0L,
                overlapDurationMs = fallbackOverlap,
                curveType = MixCurveType.CONSTANT_POWER_BLEND
            )
        }

        // Análisis del outro
        val firstHalfEnd = (outro.rmsFrames.size / 2).coerceAtLeast(1)
        val firstHalf = outro.rmsFrames.sliceArray(0 until firstHalfEnd)
        val bodyRms = percentile75(firstHalf).coerceAtLeast(0.02f)
        val silenceThreshold = maxOf(0.012f, bodyRms * 0.08f)

        val audibleEndIndex = outro.rmsFrames.indexOfLast { it >= silenceThreshold }
            .takeIf { it >= 0 } ?: (outro.rmsFrames.size - 1)
        val audibleEndMs = (outro.windowStartMs + (audibleEndIndex + 1) * outro.frameMs)
            .coerceAtMost(safeDurationMs)

        val dropThreshold = bodyRms * 0.55f
        var outroDropIndex = audibleEndIndex
        while (outroDropIndex > 0 && outro.rmsFrames[outroDropIndex - 1] < dropThreshold) {
            outroDropIndex--
        }
        val outroDropStartMs = outro.windowStartMs + outroDropIndex * outro.frameMs
        val tailDecayMs = (audibleEndMs - outroDropStartMs).coerceAtLeast(0L)

        val endWindowStart = (audibleEndIndex - 4).coerceAtLeast(0)
        val endAvgRms = outro.rmsFrames
            .sliceArray(endWindowStart..audibleEndIndex)
            .average()
            .toFloat()

        val isNaturalFadeOut = tailDecayMs >= 2000L && endAvgRms < bodyRms * 0.40f
        val isHighEnergyEnding = tailDecayMs < 1400L && endAvgRms >= bodyRms * 0.55f

        // Análisis del intro (si está disponible)
        var firstAudibleMs = 0L
        var introBuildMs = 0L
        var isGradualIntro = false

        if (intro != null && intro.rmsFrames.isNotEmpty()) {
            val introBodyRms = percentile75(intro.rmsFrames).coerceAtLeast(0.02f)
            val introSilenceThreshold = maxOf(0.012f, introBodyRms * 0.08f)

            val firstAudibleIdx = intro.rmsFrames.indexOfFirst { it >= introSilenceThreshold }
                .takeIf { it >= 0 } ?: 0
            firstAudibleMs = (firstAudibleIdx * intro.frameMs).coerceAtMost(8000L)

            val fullEnergyThreshold = introBodyRms * 0.55f
            var fullEnergyIdx = firstAudibleIdx
            while (fullEnergyIdx < intro.rmsFrames.size && intro.rmsFrames[fullEnergyIdx] < fullEnergyThreshold) {
                fullEnergyIdx++
            }
            introBuildMs = ((fullEnergyIdx - firstAudibleIdx) * intro.frameMs).coerceAtLeast(0L)
            isGradualIntro = introBuildMs >= 1800L
        }

        val overlapMs: Long
        val curveType: MixCurveType

        if (!isAutoMode) {
            overlapMs = (manualDurationSeconds.coerceIn(1, 12) * 1000L).coerceAtMost(maxOverlapMs)
            curveType = MixCurveType.CONSTANT_POWER_BLEND
        } else if (isNaturalFadeOut || isGradualIntro) {
            overlapMs = maxOf(tailDecayMs, introBuildMs, 3200L)
                .coerceIn(3000L, 7500L)
                .coerceAtMost(maxOverlapMs)
            curveType = MixCurveType.NATURAL_ACOUSTIC_BLEND
        } else {
            overlapMs = (if (isHighEnergyEnding) 2200L else 3000L).coerceAtMost(maxOverlapMs)
            curveType = MixCurveType.CONSTANT_POWER_BLEND
        }

        val triggerMs = (audibleEndMs - overlapMs).coerceAtLeast(0L)
        return TransitionPlan(
            triggerPositionMs = triggerMs,
            incomingStartPositionMs = firstAudibleMs,
            overlapDurationMs = overlapMs,
            curveType = curveType
        )
    }

    fun computeDeckGains(progress: Float, curveType: MixCurveType): DeckGains {
        val t = progress.coerceIn(0f, 1f)
        return when (curveType) {
            MixCurveType.NATURAL_ACOUSTIC_BLEND -> {
                val outGain = if (t <= 0.65f) {
                    1f
                } else {
                    0.5f * (1f + cos(((t - 0.65f) / 0.35f) * PI).toFloat())
                }.coerceIn(0f, 1f)

                val inGain = if (t < 0.18f) {
                    0.5f * (1f - cos((t / 0.18f) * PI).toFloat())
                } else {
                    1f
                }.coerceIn(0f, 1f)

                DeckGains(outgoingGain = outGain, incomingGain = inGain)
            }
            MixCurveType.CONSTANT_POWER_BLEND -> {
                val angle = t * (PI / 2.0)
                DeckGains(
                    outgoingGain = cos(angle).toFloat().coerceIn(0f, 1f),
                    incomingGain = sin(angle).toFloat().coerceIn(0f, 1f)
                )
            }
        }
    }

    private fun percentile75(values: FloatArray): Float {
        if (values.isEmpty()) return 0f
        val sorted = values.sortedArray()
        val index = ((sorted.size - 1) * 0.75).toInt().coerceIn(0, sorted.lastIndex)
        return sorted[index]
    }
}

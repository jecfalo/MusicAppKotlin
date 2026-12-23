package com.jecfalo.music.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AutoMixTransitionPlannerTest {

    @Test
    fun `natural fade out and gradual intro selects natural acoustic blend and trims silence`() {
        // 20s outro starting at 160s: 10s steady energy, 6s gradual fade out, 4s dead silence
        val outroFrames = FloatArray(200) { idx ->
            when {
                idx < 100 -> 0.55f
                idx < 160 -> 0.55f * (1f - (idx - 100) / 60f)
                else -> 0.0f
            }
        }
        val outro = OutroEnergyProfile(
            trackDurationMs = 180_000L,
            windowStartMs = 160_000L,
            frameMs = 100L,
            rmsFrames = outroFrames
        )

        // 20s intro: 1.5s dead silence, 3.0s gradual build-up, rest steady energy
        val introFrames = FloatArray(200) { idx ->
            when {
                idx < 15 -> 0.0f
                idx < 45 -> 0.55f * ((idx - 15) / 30f)
                else -> 0.55f
            }
        }
        val intro = IntroEnergyProfile(frameMs = 100L, rmsFrames = introFrames)

        val plan = AutoMixTransitionPlanner.planTransition(
            trackDurationMs = 180_000L,
            outro = outro,
            intro = intro,
            isAutoMode = true,
            manualDurationSeconds = 5
        )

        assertEquals(MixCurveType.NATURAL_ACOUSTIC_BLEND, plan.curveType)
        // Trims 1500ms of dead silence plus 300ms of sub-threshold ramp (< 8% of body RMS)
        assertEquals(1800L, plan.incomingStartPositionMs)
        assertTrue(plan.overlapDurationMs in 3000L..7500L)
        assertTrue(plan.triggerPositionMs < 176_000L)

        // During the core acoustic overlap (e.g., t = 0.45), both decks play at full 1.0f
        val midGains = AutoMixTransitionPlanner.computeDeckGains(0.45f, plan.curveType)
        assertEquals(1.0f, midGains.outgoingGain, 0.001f)
        assertEquals(1.0f, midGains.incomingGain, 0.001f)
    }

    @Test
    fun `high energy ending into punchy intro selects tight constant power blend`() {
        val outro = OutroEnergyProfile(
            trackDurationMs = 200_000L,
            windowStartMs = 180_000L,
            frameMs = 100L,
            rmsFrames = FloatArray(200) { 0.70f }
        )
        val intro = IntroEnergyProfile(
            frameMs = 100L,
            rmsFrames = FloatArray(200) { 0.72f }
        )

        val plan = AutoMixTransitionPlanner.planTransition(
            trackDurationMs = 200_000L,
            outro = outro,
            intro = intro,
            isAutoMode = true,
            manualDurationSeconds = 6
        )

        assertEquals(MixCurveType.CONSTANT_POWER_BLEND, plan.curveType)
        assertEquals(0L, plan.incomingStartPositionMs)
        assertTrue(plan.overlapDurationMs <= 3000L)

        for (step in 0..10) {
            val t = step / 10f
            val g = AutoMixTransitionPlanner.computeDeckGains(t, MixCurveType.CONSTANT_POWER_BLEND)
            val totalPower = g.outgoingGain * g.outgoingGain + g.incomingGain * g.incomingGain
            assertTrue("Expected constant power ~1.0 at t=$t, got $totalPower", abs(totalPower - 1.0f) < 0.002f)
        }
    }

    @Test
    fun `manual mode respects configured duration trims silence and uses constant power`() {
        val outroFrames = FloatArray(200) { idx -> if (idx < 180) 0.50f else 0.0f }
        val outro = OutroEnergyProfile(
            trackDurationMs = 100_000L,
            windowStartMs = 80_000L,
            frameMs = 100L,
            rmsFrames = outroFrames
        )
        val introFrames = FloatArray(200) { idx -> if (idx < 20) 0.0f else 0.50f }
        val intro = IntroEnergyProfile(frameMs = 100L, rmsFrames = introFrames)

        val plan = AutoMixTransitionPlanner.planTransition(
            trackDurationMs = 100_000L,
            outro = outro,
            intro = intro,
            isAutoMode = false,
            manualDurationSeconds = 8
        )

        assertEquals(MixCurveType.CONSTANT_POWER_BLEND, plan.curveType)
        assertEquals(8000L, plan.overlapDurationMs)
        assertEquals(2000L, plan.incomingStartPositionMs)
        assertEquals(98_000L - 8000L, plan.triggerPositionMs)
    }

    @Test
    fun `null energy profiles produce safe bounded fallback even for short tracks`() {
        val shortPlan = AutoMixTransitionPlanner.planTransition(
            trackDurationMs = 5_000L,
            outro = null,
            intro = null,
            isAutoMode = true,
            manualDurationSeconds = 10
        )

        assertEquals(MixCurveType.CONSTANT_POWER_BLEND, shortPlan.curveType)
        assertEquals(0L, shortPlan.incomingStartPositionMs)
        assertEquals(2000L, shortPlan.overlapDurationMs)
        assertEquals(3000L, shortPlan.triggerPositionMs)
    }
}

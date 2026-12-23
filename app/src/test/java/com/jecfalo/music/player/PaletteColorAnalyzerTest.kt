package com.jecfalo.music.player

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PaletteColorAnalyzerTest {

    private fun rgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private fun red(c: Int) = (c shr 16) and 0xFF
    private fun green(c: Int) = (c shr 8) and 0xFF
    private fun blue(c: Int) = c and 0xFF

    @Test
    fun predominantlyBlackCoverWithRedTextStaysUniformDeepBlack() {
        val w = 32
        val h = 32
        val pixels = IntArray(w * h) { rgb(0, 0, 0) }
        // 10% bright red text band in the middle (like Caballo Negro / ARENBI)
        for (y in 14..16) {
            for (x in 4 until 28) {
                pixels[y * w + x] = rgb(184, 15, 10)
            }
        }

        val palette = PaletteColorAnalyzer.analyzePixels(pixels, w, h)
        val allColors = listOf(palette.topEdgeArgb, palette.controlsBaseArgb, palette.controlsBottomArgb) + palette.meshArgbs
        for (c in allColors) {
            assertTrue("Expected deep black R<36 but got R=${red(c)}", red(c) < 36)
            assertTrue("Expected deep black G<36 but got G=${green(c)}", green(c) < 36)
            assertTrue("Expected deep black B<36 but got B=${blue(c)}", blue(c) < 36)
        }
    }

    @Test
    fun monochromeGrayscaleCoverWithGreenNoiseStaysNeutralGray() {
        val w = 32
        val h = 32
        val pixels = IntArray(w * h) { idx ->
            val y = idx / w
            val base = 42 + (y * 2).coerceAtMost(46)
            // Subtle greenish JPEG noise like Hideaway
            rgb(base - 1, base + 5, base - 2)
        }

        val palette = PaletteColorAnalyzer.analyzePixels(pixels, w, h)
        val allColors = listOf(palette.topEdgeArgb, palette.controlsBaseArgb, palette.controlsBottomArgb) + palette.meshArgbs
        for (c in allColors) {
            assertTrue("Expected neutral gray (R~G) but got (${red(c)},${green(c)},${blue(c)})", abs(red(c) - green(c)) <= 2)
            assertTrue("Expected neutral gray (G~B) but got (${red(c)},${green(c)},${blue(c)})", abs(green(c) - blue(c)) <= 2)
        }
    }

    @Test
    fun colorfulCrimsonCoverProducesUniformCrimsonPalette() {
        val w = 32
        val h = 32
        val pixels = IntArray(w * h) { rgb(150, 20, 35) }
        // 10% black silhouette in center (like Mercury)
        for (y in 8 until 24) {
            for (x in 13 until 19) {
                pixels[y * w + x] = rgb(10, 10, 10)
            }
        }

        val palette = PaletteColorAnalyzer.analyzePixels(pixels, w, h)
        assertTrue("Base should stay crimson", red(palette.controlsBaseArgb) > green(palette.controlsBaseArgb) + 35)
        assertTrue("Base should stay crimson", red(palette.controlsBaseArgb) > blue(palette.controlsBaseArgb) + 25)
        for (c in palette.meshArgbs) {
            assertTrue("Mesh orb should stay crimson", red(c) > green(c) + 35)
            assertTrue("Mesh orb should stay crimson", red(c) > blue(c) + 25)
        }
    }

    @Test
    fun extractsDistinctTopAndBottomBorderStopsForTwoToneCover() {
        val w = 36
        val h = 36
        val pixels = IntArray(w * h) { idx ->
            val y = idx / w
            if (y < h / 2) rgb(25, 95, 200) else rgb(210, 110, 30)
        }

        val palette = PaletteColorAnalyzer.analyzePixels(pixels, w, h)
        assertTrue("Expected 3 top stops", palette.topEdgeStops.size == 3)
        assertTrue("Expected 3 bottom stops", palette.bottomEdgeStops.size == 3)
        for (c in palette.topEdgeStops) {
            assertTrue("Top edge stop should be blue", blue(c) > red(c) + 80)
        }
        for (c in palette.bottomEdgeStops) {
            assertTrue("Bottom edge stop should be warm orange", red(c) > blue(c) + 80)
        }
    }

    @Test
    fun multicolorCoverProducesFourDistinctLyricsMeshColors() {
        val w = 32
        val h = 32
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            when {
                y < h / 2 && x < w / 2 -> rgb(25, 100, 220)   // blue
                y < h / 2 && x >= w / 2 -> rgb(225, 120, 25)  // orange
                y >= h / 2 && x < w / 2 -> rgb(140, 45, 200)  // purple
                else -> rgb(25, 175, 105)                     // emerald
            }
        }

        val palette = PaletteColorAnalyzer.analyzePixels(pixels, w, h)
        val mesh = palette.lyricsMeshArgbs
        assertTrue("Expected 4 lyrics mesh colors", mesh.size == 4)
        for (i in mesh.indices) {
            for (j in i + 1 until mesh.size) {
                val dr = red(mesh[i]) - red(mesh[j])
                val dg = green(mesh[i]) - green(mesh[j])
                val db = blue(mesh[i]) - blue(mesh[j])
                val dist = kotlin.math.sqrt((dr * dr + dg * dg + db * db).toDouble())
                assertTrue("Expected distinct colors ($i,$j) but dist=$dist", dist >= 45.0)
            }
        }
    }

    @Test
    fun singleHueCrimsonCoverProducesContrastingLyricsMeshShades() {
        val w = 32
        val h = 32
        val pixels = IntArray(w * h) { rgb(155, 20, 35) }
        val palette = PaletteColorAnalyzer.analyzePixels(pixels, w, h)
        val mesh = palette.lyricsMeshArgbs
        assertTrue("Expected 4 lyrics mesh colors", mesh.size == 4)
        val hsl = FloatArray(3)
        val lums = mesh.map {
            PaletteColorAnalyzer.rgbToHsl(it, hsl)
            hsl[2]
        }
        val spread = (lums.maxOrNull() ?: 0f) - (lums.minOrNull() ?: 0f)
        assertTrue("Expected luminance contrast >= 0.18 but got $spread", spread >= 0.18f)
    }

    @Test
    fun blackCoverWithRedAccentPreservesBlackPlayerButAddsCrimsonLyricsSwirl() {
        val w = 32
        val h = 32
        val pixels = IntArray(w * h) { rgb(0, 0, 0) }
        for (y in 14..16) {
            for (x in 4 until 28) {
                pixels[y * w + x] = rgb(190, 15, 12)
            }
        }

        val palette = PaletteColorAnalyzer.analyzePixels(pixels, w, h)
        assertTrue("Main player base stays deep black", red(palette.controlsBaseArgb) < 36)
        assertTrue("Lyrics mesh should include a rich crimson pole", palette.lyricsMeshArgbs.any { red(it) > green(it) + 40 })
    }

    @Test
    fun monochromeCoverProducesNeutralGrayLyricsMeshWithContrast() {
        val w = 32
        val h = 32
        val pixels = IntArray(w * h) { idx ->
            val y = idx / w
            val base = 42 + (y * 2).coerceAtMost(46)
            rgb(base - 1, base + 5, base - 2)
        }

        val palette = PaletteColorAnalyzer.analyzePixels(pixels, w, h)
        val mesh = palette.lyricsMeshArgbs
        assertTrue("Expected 4 lyrics mesh colors", mesh.size == 4)
        val hsl = FloatArray(3)
        val lums = mesh.map { c ->
            assertTrue("Expected neutral gray (R~G) but got (${red(c)},${green(c)},${blue(c)})", abs(red(c) - green(c)) <= 2)
            assertTrue("Expected neutral gray (G~B) but got (${red(c)},${green(c)},${blue(c)})", abs(green(c) - blue(c)) <= 2)
            PaletteColorAnalyzer.rgbToHsl(c, hsl)
            hsl[2]
        }
        val spread = (lums.maxOrNull() ?: 0f) - (lums.minOrNull() ?: 0f)
        assertTrue("Expected monochrome luminance contrast >= 0.20 but got $spread", spread >= 0.20f)
    }
}

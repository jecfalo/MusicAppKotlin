package com.jecfalo.music.player

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

data class ExtractedPaletteArgb(
    val topEdgeArgb: Int,
    val controlsBaseArgb: Int,
    val controlsBottomArgb: Int,
    val isTopLight: Boolean,
    val isControlsLight: Boolean,
    val meshArgbs: List<Int>,
    val topEdgeStops: List<Int> = listOf(topEdgeArgb, topEdgeArgb, topEdgeArgb),
    val bottomEdgeStops: List<Int> = listOf(controlsBaseArgb, controlsBaseArgb, controlsBaseArgb),
    val lyricsMeshArgbs: List<Int> = meshArgbs
)

/**
 * Pure Kotlin area-weighted dominant color analyzer with exact border-strip sampling.
 * - Predominantly black covers (e.g. Caballo Negro) stay uniform deep black instead of picking small accent text.
 * - Monochrome/grayscale covers (e.g. Hideaway) strip spurious noise tints and stay pure neutral gray.
 * - Colorful covers (e.g. Mercury) derive uniform tonal variations around the dominant hue.
 * - Also extracts [topEdgeStops] and [bottomEdgeStops] (left, center, right) so the player can
 *   radiate the exact edge colors upward/downward without repeating the album artwork.
 */
object PaletteColorAnalyzer {

    private const val BLACK_ARGB = 0xFF000000.toInt()
    private const val DEFAULT_DARK_ARGB = 0xFF141416.toInt()

    fun analyzePixels(pixels: IntArray, width: Int, height: Int): ExtractedPaletteArgb {
        if (pixels.isEmpty() || width <= 0 || height <= 0) {
            return defaultPalette()
        }

        val overallAvg = averageRegion(pixels, width, height, 0, width, 0, height)
        val topEndY = (height * 0.18f).toInt().coerceIn(1, height)
        val bottomStartY = (height * 0.82f).toInt().coerceIn(0, (height - 1).coerceAtLeast(0))
        val topAvg = averageRegion(pixels, width, height, 0, width, 0, topEndY)
        val bottomAvg = averageRegion(pixels, width, height, 0, width, bottomStartY, height)

        // Exact border strips (top 8% and bottom 8%) split into left/center/right thirds
        val topStripEndY = (height * 0.08f).toInt().coerceIn(2.coerceAtMost(height), height)
        val bottomStripStartY = (height * 0.92f).toInt().coerceIn(0, (height - 2).coerceAtLeast(0))
        val rawTopStops = sampleHorizontalThirds(pixels, width, height, 0, topStripEndY)
        val rawBottomStops = sampleHorizontalThirds(pixels, width, height, bottomStripStartY, height)

        val midX = (width / 2).coerceAtLeast(1)
        val midY = (height / 2).coerceAtLeast(1)
        val tl = averageRegion(pixels, width, height, 0, midX, 0, midY)
        val tr = averageRegion(pixels, width, height, midX, width, 0, midY)
        val bl = averageRegion(pixels, width, height, 0, midX, midY, height)
        val br = averageRegion(pixels, width, height, midX, width, midY, height)

        // Sample pixel lightness & saturation distribution by area
        val stepX = (width / 32).coerceAtLeast(1)
        val stepY = (height / 32).coerceAtLeast(1)
        val hsl = FloatArray(3)
        var totalSamples = 0
        var darkSamples = 0
        var colorfulSamples = 0

        var y = 0
        while (y < height) {
            val rowOffset = y * width
            var x = 0
            while (x < width) {
                rgbToHsl(pixels[rowOffset + x], hsl)
                totalSamples++
                if (hsl[2] < 0.12f) {
                    darkSamples++
                }
                if (hsl[1] >= 0.22f && hsl[2] in 0.12f..0.88f) {
                    colorfulSamples++
                }
                x += stepX
            }
            y += stepY
        }

        val denom = totalSamples.coerceAtLeast(1).toFloat()
        val darkRatio = darkSamples / denom
        val colorfulRatio = colorfulSamples / denom

        val topEdgeArgb: Int
        val controlsBaseArgb: Int
        val controlsBottomArgb: Int
        val meshArgbs: List<Int>
        val topEdgeStops: List<Int>
        val bottomEdgeStops: List<Int>

        when {
            // Case 1: Predominantly black / ultra-dark cover (keep deep uniform black; #000000 borders stay #000000)
            darkRatio >= 0.58f -> {
                val baseDark = dampDarkColor(overallAvg, maxSat = 0.08f, minLum = 0.01f, maxLum = 0.06f)
                topEdgeArgb = dampDarkColor(blendArgb(topAvg, overallAvg, 0.55f), maxSat = 0.08f, minLum = 0.00f, maxLum = 0.06f)
                controlsBaseArgb = dampDarkColor(blendArgb(bottomAvg, overallAvg, 0.50f), maxSat = 0.08f, minLum = 0.01f, maxLum = 0.07f)
                controlsBottomArgb = dampDarkColor(baseDark, maxSat = 0.05f, minLum = 0.00f, maxLum = 0.04f)
                topEdgeStops = rawTopStops.map { dampDarkColor(it, maxSat = 0.08f, minLum = 0.00f, maxLum = 0.08f) }
                bottomEdgeStops = rawBottomStops.map { dampDarkColor(it, maxSat = 0.08f, minLum = 0.00f, maxLum = 0.08f) }
                meshArgbs = listOf(
                    dampDarkColor(blendArgb(tl, overallAvg, 0.65f), maxSat = 0.10f, minLum = 0.01f, maxLum = 0.08f),
                    dampDarkColor(blendArgb(tr, overallAvg, 0.65f), maxSat = 0.10f, minLum = 0.01f, maxLum = 0.08f),
                    dampDarkColor(blendArgb(bl, overallAvg, 0.65f), maxSat = 0.08f, minLum = 0.01f, maxLum = 0.07f),
                    dampDarkColor(blendArgb(br, overallAvg, 0.65f), maxSat = 0.08f, minLum = 0.01f, maxLum = 0.06f)
                )
            }

            // Case 2: Monochrome / grayscale cover (strip spurious chroma/green noise, preserve exact border lightness)
            colorfulRatio < 0.12f -> {
                val overallGray = toNeutralGray(overallAvg, minLum = 0.06f, maxLum = 0.65f)
                topEdgeArgb = toNeutralGray(blendArgb(topAvg, overallGray, 0.35f), minLum = 0.04f, maxLum = 0.72f)
                val baseGray = toNeutralGray(blendArgb(bottomAvg, overallGray, 0.45f), minLum = 0.06f, maxLum = 0.48f)
                controlsBaseArgb = blendArgb(baseGray, BLACK_ARGB, 0.18f).let { toNeutralGray(it, 0.04f, 0.45f) }
                controlsBottomArgb = blendArgb(controlsBaseArgb, BLACK_ARGB, 0.30f).let { toNeutralGray(it, 0.03f, 0.36f) }
                topEdgeStops = rawTopStops.map { toNeutralGray(it, minLum = 0.00f, maxLum = 0.90f) }
                bottomEdgeStops = rawBottomStops.map { toNeutralGray(it, minLum = 0.00f, maxLum = 0.90f) }
                meshArgbs = listOf(
                    toNeutralGray(blendArgb(tl, overallGray, 0.60f), 0.06f, 0.52f),
                    toNeutralGray(blendArgb(tr, overallGray, 0.60f), 0.06f, 0.52f),
                    toNeutralGray(blendArgb(bl, overallGray, 0.60f), 0.05f, 0.44f),
                    toNeutralGray(blendArgb(br, overallGray, 0.60f), 0.05f, 0.44f)
                )
            }

            // Case 3: Truly colorful cover (faithful edge stops + uniform tonal harmony)
            else -> {
                val topBlended = blendArgb(topAvg, overallAvg, 0.15f)
                val bottomBlended = blendArgb(bottomAvg, overallAvg, 0.20f)
                val bottomLum = relativeLuminance(bottomBlended)
                topEdgeArgb = topBlended
                controlsBaseArgb = if (bottomLum > 0.35) {
                    blendArgb(bottomBlended, BLACK_ARGB, 0.28f)
                } else {
                    blendArgb(bottomBlended, BLACK_ARGB, 0.14f)
                }
                controlsBottomArgb = blendArgb(controlsBaseArgb, BLACK_ARGB, 0.42f)
                topEdgeStops = rawTopStops.map { blendArgb(it, topAvg, 0.15f) }
                bottomEdgeStops = rawBottomStops.map { blendArgb(it, bottomAvg, 0.15f) }
                meshArgbs = listOf(
                    harmonizeColor(blendArgb(tl, overallAvg, 0.55f)),
                    harmonizeColor(blendArgb(tr, overallAvg, 0.55f)),
                    harmonizeColor(blendArgb(bl, overallAvg, 0.55f)),
                    harmonizeColor(blendArgb(br, overallAvg, 0.55f))
                )
            }
        }

        val lyricsMeshArgbs = extractLyricsMeshArgbs(
            pixels = pixels,
            width = width,
            height = height,
            darkRatio = darkRatio,
            colorfulRatio = colorfulRatio,
            overallAvg = overallAvg
        )

        val isTopLight = relativeLuminance(topEdgeArgb) > 0.38
        val isControlsLight = relativeLuminance(controlsBaseArgb) > 0.28

        return ExtractedPaletteArgb(
            topEdgeArgb = topEdgeArgb,
            controlsBaseArgb = controlsBaseArgb,
            controlsBottomArgb = controlsBottomArgb,
            isTopLight = isTopLight,
            isControlsLight = isControlsLight,
            meshArgbs = meshArgbs,
            topEdgeStops = topEdgeStops,
            bottomEdgeStops = bottomEdgeStops,
            lyricsMeshArgbs = lyricsMeshArgbs
        )
    }

    private data class ColorBucket(
        val argb: Int,
        val count: Long,
        val h: Float,
        val s: Float,
        val l: Float
    )

    private fun extractLyricsMeshArgbs(
        pixels: IntArray,
        width: Int,
        height: Int,
        darkRatio: Float,
        colorfulRatio: Float,
        overallAvg: Int
    ): List<Int> {
        val stepX = (width / 32).coerceAtLeast(1)
        val stepY = (height / 32).coerceAtLeast(1)
        val bucketsMap = HashMap<Int, LongArray>()
        var totalSamples = 0L

        var y = 0
        while (y < height) {
            val rowOffset = y * width
            var x = 0
            while (x < width) {
                val px = pixels[rowOffset + x]
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
                val acc = bucketsMap.getOrPut(key) { LongArray(4) }
                acc[0] += r.toLong()
                acc[1] += g.toLong()
                acc[2] += b.toLong()
                acc[3]++
                totalSamples++
                x += stepX
            }
            y += stepY
        }

        val hsl = FloatArray(3)
        val buckets = bucketsMap.values
            .filter { it[3] > 0L }
            .map { acc ->
                val count = acc[3]
                val argb = packRgb(
                    (acc[0] / count).toInt(),
                    (acc[1] / count).toInt(),
                    (acc[2] / count).toInt()
                )
                rgbToHsl(argb, hsl)
                ColorBucket(argb = argb, count = count, h = hsl[0], s = hsl[1], l = hsl[2])
            }
            .sortedByDescending { it.count }

        val sampleDenom = totalSamples.coerceAtLeast(1L).toFloat()

        return when {
            // Case 1: Predominantly dark cover (e.g. black with red lettering)
            darkRatio >= 0.58f -> {
                val accent = buckets.firstOrNull {
                    it.s >= 0.25f && it.l in 0.12f..0.85f && (it.count / sampleDenom) >= 0.015f
                }
                if (accent != null) {
                    listOf(
                        dampDarkColor(overallAvg, maxSat = 0.10f, minLum = 0.04f, maxLum = 0.08f),
                        shiftHsl(accent.argb, hueDelta = 0f, satScale = 1.05f, minSat = 0.55f, maxSat = 0.82f, targetLum = 0.30f),
                        shiftHsl(accent.argb, hueDelta = 18f, satScale = 1.10f, minSat = 0.60f, maxSat = 0.88f, targetLum = 0.44f),
                        shiftHsl(accent.argb, hueDelta = -16f, satScale = 0.85f, minSat = 0.35f, maxSat = 0.65f, targetLum = 0.14f)
                    )
                } else {
                    listOf(0.05f, 0.18f, 0.30f, 0.11f).map { lum ->
                        val g = (lum * 255f).roundToInt().coerceIn(0, 255)
                        packRgb(g, g, g)
                    }
                }
            }

            // Case 2: Monochrome / grayscale cover (zero chroma tint, clear luminance flow)
            colorfulRatio < 0.12f -> {
                listOf(0.12f, 0.34f, 0.50f, 0.21f).map { lum ->
                    val g = (lum * 255f).roundToInt().coerceIn(0, 255)
                    packRgb(g, g, g)
                }
            }

            // Case 3: Colorful cover — farthest-point sampling + analogous contrast companions
            else -> {
                val chromaticCandidates = buckets.filter {
                    it.s >= 0.18f && it.l in 0.08f..0.90f && (it.count / sampleDenom) >= 0.012f
                }
                val candidates = when {
                    chromaticCandidates.isNotEmpty() -> chromaticCandidates
                    else -> buckets.filter { it.l in 0.06f..0.94f }.ifEmpty {
                        listOf(ColorBucket(overallAvg, 1L, 0f, 0f, 0.3f))
                    }
                }

                val rawPicked = mutableListOf(candidates.first().argb)
                while (rawPicked.size < 4) {
                    var bestCandidate: Int? = null
                    var bestMinDistSq = -1
                    for (cand in candidates) {
                        var minDistSq = Int.MAX_VALUE
                        for (sel in rawPicked) {
                            val d = colorDistanceSq(cand.argb, sel)
                            if (d < minDistSq) minDistSq = d
                        }
                        if (minDistSq > bestMinDistSq) {
                            bestMinDistSq = minDistSq
                            bestCandidate = cand.argb
                        }
                    }
                    if (bestCandidate != null && bestMinDistSq >= 4200) {
                        rawPicked.add(bestCandidate)
                    } else {
                        break
                    }
                }

                val primary = rawPicked.first()
                val tuned = rawPicked.map {
                    tuneLyricsColor(it, minSat = 0.42f, maxSat = 0.90f, minLum = 0.14f, maxLum = 0.56f)
                }.toMutableList()

                if (tuned.size < 4) {
                    tuned.add(shiftHsl(primary, hueDelta = 24f, satScale = 1.05f, minSat = 0.62f, maxSat = 0.92f, targetLum = 0.52f))
                }
                if (tuned.size < 4) {
                    tuned.add(shiftHsl(primary, hueDelta = -26f, satScale = 1.00f, minSat = 0.55f, maxSat = 0.86f, targetLum = 0.28f))
                }
                if (tuned.size < 4) {
                    tuned.add(shiftHsl(primary, hueDelta = -10f, satScale = 0.90f, minSat = 0.45f, maxSat = 0.78f, targetLum = 0.12f))
                }

                ensureLyricsLuminanceContrast(tuned)
            }
        }
    }

    private fun ensureLyricsLuminanceContrast(colors: MutableList<Int>): List<Int> {
        if (colors.size < 2) return colors
        val hsl = FloatArray(3)
        var minIdx = 0
        var maxIdx = 0
        var minLum = Float.MAX_VALUE
        var maxLum = -Float.MAX_VALUE

        for (i in colors.indices) {
            rgbToHsl(colors[i], hsl)
            if (hsl[2] < minLum) {
                minLum = hsl[2]
                minIdx = i
            }
            if (hsl[2] > maxLum) {
                maxLum = hsl[2]
                maxIdx = i
            }
        }

        if (maxLum - minLum < 0.22f) {
            rgbToHsl(colors[maxIdx], hsl)
            hsl[2] = 0.52f
            colors[maxIdx] = hslToArgb(hsl)

            if (minIdx != maxIdx) {
                rgbToHsl(colors[minIdx], hsl)
                hsl[2] = 0.14f
                colors[minIdx] = hslToArgb(hsl)
            }
        }
        return colors
    }

    private fun colorDistanceSq(c1: Int, c2: Int): Int {
        val dr = ((c1 shr 16) and 0xFF) - ((c2 shr 16) and 0xFF)
        val dg = ((c1 shr 8) and 0xFF) - ((c2 shr 8) and 0xFF)
        val db = (c1 and 0xFF) - (c2 and 0xFF)
        return dr * dr + dg * dg + db * db
    }

    private fun tuneLyricsColor(
        argb: Int,
        minSat: Float,
        maxSat: Float,
        minLum: Float,
        maxLum: Float
    ): Int {
        val hsl = FloatArray(3)
        rgbToHsl(argb, hsl)
        hsl[1] = hsl[1].coerceIn(minSat, maxSat)
        hsl[2] = hsl[2].coerceIn(minLum, maxLum)
        return hslToArgb(hsl)
    }

    private fun shiftHsl(
        argb: Int,
        hueDelta: Float,
        satScale: Float,
        minSat: Float,
        maxSat: Float,
        targetLum: Float
    ): Int {
        val hsl = FloatArray(3)
        rgbToHsl(argb, hsl)
        hsl[0] = ((hsl[0] + hueDelta) % 360f + 360f) % 360f
        hsl[1] = (hsl[1] * satScale).coerceIn(minSat, maxSat)
        hsl[2] = targetLum.coerceIn(0f, 1f)
        return hslToArgb(hsl)
    }

    private fun sampleHorizontalThirds(
        pixels: IntArray,
        width: Int,
        height: Int,
        startY: Int,
        endY: Int
    ): List<Int> {
        val x1 = (width / 3).coerceIn(1, width)
        val x2 = ((width * 2) / 3).coerceIn(x1, width)
        val left = averageRegion(pixels, width, height, 0, x1, startY, endY)
        val center = averageRegion(pixels, width, height, x1, x2.coerceAtLeast(x1 + 1).coerceAtMost(width), startY, endY)
        val right = averageRegion(pixels, width, height, x2.coerceAtMost((width - 1).coerceAtLeast(0)), width, startY, endY)
        return listOf(left, center, right)
    }

    fun averageRegion(
        pixels: IntArray,
        width: Int,
        height: Int,
        startX: Int,
        endX: Int,
        startY: Int,
        endY: Int
    ): Int {
        val sx = startX.coerceIn(0, (width - 1).coerceAtLeast(0))
        val ex = endX.coerceIn(sx + 1, width)
        val sy = startY.coerceIn(0, (height - 1).coerceAtLeast(0))
        val ey = endY.coerceIn(sy + 1, height)

        var totalR = 0L
        var totalG = 0L
        var totalB = 0L
        var count = 0L

        for (y in sy until ey) {
            val rowOffset = y * width
            for (x in sx until ex) {
                val px = pixels[rowOffset + x]
                totalR += (px shr 16) and 0xFF
                totalG += (px shr 8) and 0xFF
                totalB += px and 0xFF
                count++
            }
        }

        if (count == 0L) return DEFAULT_DARK_ARGB
        return packRgb(
            (totalR / count).toInt(),
            (totalG / count).toInt(),
            (totalB / count).toInt()
        )
    }

    private fun dampDarkColor(argb: Int, maxSat: Float, minLum: Float, maxLum: Float): Int {
        val hsl = FloatArray(3)
        rgbToHsl(argb, hsl)
        hsl[1] = (hsl[1] * 0.25f).coerceAtMost(maxSat)
        hsl[2] = hsl[2].coerceIn(minLum, maxLum)
        return hslToArgb(hsl)
    }

    private fun toNeutralGray(argb: Int, minLum: Float, maxLum: Float): Int {
        val hsl = FloatArray(3)
        rgbToHsl(argb, hsl)
        val g = (hsl[2].coerceIn(minLum, maxLum) * 255f).roundToInt().coerceIn(0, 255)
        return packRgb(g, g, g)
    }

    private fun harmonizeColor(argb: Int): Int {
        val hsl = FloatArray(3)
        rgbToHsl(argb, hsl)
        hsl[1] = (hsl[1] * 1.05f).coerceIn(0f, 0.85f)
        hsl[2] = hsl[2].coerceIn(0.08f, 0.62f)
        return hslToArgb(hsl)
    }

    fun blendArgb(color1: Int, color2: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val inv = 1f - t
        val r = (((color1 shr 16) and 0xFF) * inv + ((color2 shr 16) and 0xFF) * t).roundToInt()
        val g = (((color1 shr 8) and 0xFF) * inv + ((color2 shr 8) and 0xFF) * t).roundToInt()
        val b = ((color1 and 0xFF) * inv + (color2 and 0xFF) * t).roundToInt()
        return packRgb(r, g, b)
    }

    fun relativeLuminance(argb: Int): Double {
        val r = channelToLinear((argb shr 16) and 0xFF)
        val g = channelToLinear((argb shr 8) and 0xFF)
        val b = channelToLinear(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun channelToLinear(channel: Int): Double {
        val c = channel / 255.0
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    fun rgbToHsl(argb: Int, outHsl: FloatArray) {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f

        val maxVal = max(r, max(g, b))
        val minVal = min(r, min(g, b))
        val delta = maxVal - minVal
        val l = (maxVal + minVal) / 2f

        val h: Float
        val s: Float
        if (delta == 0f) {
            h = 0f
            s = 0f
        } else {
            s = if (l > 0.5f) delta / (2f - maxVal - minVal) else delta / (maxVal + minVal)
            h = when (maxVal) {
                r -> ((g - b) / delta + if (g < b) 6f else 0f) * 60f
                g -> ((b - r) / delta + 2f) * 60f
                else -> ((r - g) / delta + 4f) * 60f
            }
        }
        outHsl[0] = h
        outHsl[1] = s.coerceIn(0f, 1f)
        outHsl[2] = l.coerceIn(0f, 1f)
    }

    fun hslToArgb(hsl: FloatArray): Int {
        val h = ((hsl[0] % 360f) + 360f) % 360f
        val s = hsl[1].coerceIn(0f, 1f)
        val l = hsl[2].coerceIn(0f, 1f)

        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f

        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }

        return packRgb(
            ((r1 + m) * 255f).roundToInt(),
            ((g1 + m) * 255f).roundToInt(),
            ((b1 + m) * 255f).roundToInt()
        )
    }

    private fun packRgb(r: Int, g: Int, b: Int): Int {
        return (0xFF shl 24) or
            (r.coerceIn(0, 255) shl 16) or
            (g.coerceIn(0, 255) shl 8) or
            b.coerceIn(0, 255)
    }

    private fun defaultPalette(): ExtractedPaletteArgb {
        return ExtractedPaletteArgb(
            topEdgeArgb = DEFAULT_DARK_ARGB,
            controlsBaseArgb = 0xFF1A1A1C.toInt(),
            controlsBottomArgb = BLACK_ARGB,
            isTopLight = false,
            isControlsLight = false,
            meshArgbs = listOf(
                0xFF1E1E22.toInt(),
                0xFF1A1A1E.toInt(),
                0xFF141418.toInt(),
                0xFF0E0E12.toInt()
            ),
            topEdgeStops = listOf(DEFAULT_DARK_ARGB, DEFAULT_DARK_ARGB, DEFAULT_DARK_ARGB),
            bottomEdgeStops = listOf(0xFF1A1A1C.toInt(), 0xFF1A1A1C.toInt(), 0xFF1A1A1C.toInt()),
            lyricsMeshArgbs = listOf(
                0xFF282A36.toInt(),
                0xFF1F222C.toInt(),
                0xFF3A3E4F.toInt(),
                0xFF12141A.toInt()
            )
        )
    }
}

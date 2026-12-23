package com.jecfalo.music.lyrics

data class LyricLine(
    val timeMs: Long,
    val text: String
)

data class TimedLyricItem(
    val timeMs: Long,
    val endTimeMs: Long,
    val text: String,
    val isInstrumental: Boolean
)

object LyricsParser {
    private val TIME_REGEX = Regex("""\[(\d{2,}):(\d{2})\.(\d{2,3})]""")
    private val INSTRUMENTAL_MARKER_REGEX =
        Regex("""^(\[?instrumental]?|[♪♫🎵•.\-–—\s]*)$""", RegexOption.IGNORE_CASE)
    private val WHITESPACE_REGEX = Regex("\\s+")

    private const val MIN_INTRO_INSTRUMENTAL_MS = 3000L
    private const val MIN_EXPLICIT_INSTRUMENTAL_MS = 3000L
    private const val MIN_INFERRED_INSTRUMENTAL_MS = 4000L
    private const val MIN_VOCAL_DURATION_MS = 3200L
    private const val MAX_VOCAL_DURATION_MS = 14000L
    private const val VOCAL_SUSTAIN_BUFFER_MS = 1300L
    private const val MIN_INFERRED_GAP_MS = 7500L

    private data class SungSegment(
        val timeMs: Long,
        val text: String,
        val explicitBreakStartMs: Long?
    )

    fun parseLrcEntries(lrcText: String): List<LyricLine> {
        val entries = mutableListOf<LyricLine>()

        lrcText.lines().forEach { line ->
            val matches = TIME_REGEX.findAll(line).toList()
            if (matches.isNotEmpty()) {
                val rawText = line.replace(TIME_REGEX, "").trim()
                val normalizedText = if (INSTRUMENTAL_MARKER_REGEX.matches(rawText)) "" else rawText

                for (match in matches) {
                    val minutes = match.groupValues[1].toLong()
                    val seconds = match.groupValues[2].toLong()
                    var millis = match.groupValues[3].toLong()
                    if (match.groupValues[3].length == 2) {
                        millis *= 10
                    }
                    val timeMs = (minutes * 60 * 1000) + (seconds * 1000) + millis
                    entries.add(LyricLine(timeMs, normalizedText))
                }
            }
        }

        return entries.sortedBy { it.timeMs }
    }

    fun parseLrc(lrcText: String): List<LyricLine> {
        return parseLrcEntries(lrcText).filter { it.text.isNotEmpty() }
    }

    internal fun effectiveUnits(text: String): Double {
        val nonSpaceChars = text.count { !it.isWhitespace() }
        val words = text.trim().split(WHITESPACE_REGEX).count { it.isNotEmpty() }
        val punctuation = text.count { it in ",.;:!?—–-" }
        return maxOf(nonSpaceChars.toDouble(), words * 4.8) + punctuation * 2.5
    }

    internal fun estimateLineVocalDurationMs(text: String, vocalRateMsPerUnit: Double): Long {
        val units = effectiveUnits(text).coerceAtLeast(10.0)
        return (units * vocalRateMsPerUnit + VOCAL_SUSTAIN_BUFFER_MS)
            .toLong()
            .coerceIn(MIN_VOCAL_DURATION_MS, MAX_VOCAL_DURATION_MS)
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            (sorted[mid - 1] + sorted[mid]) / 2.0
        }
    }

    fun buildTimeline(lrcText: String): List<TimedLyricItem> {
        val entries = parseLrcEntries(lrcText)
        val firstSungIndex = entries.indexOfFirst { it.text.isNotEmpty() }
        if (firstSungIndex == -1) return emptyList()

        val segments = mutableListOf<SungSegment>()
        var i = firstSungIndex
        while (i < entries.size) {
            val entry = entries[i]
            if (entry.text.isNotEmpty()) {
                var explicitBreakStart: Long? = null
                var j = i + 1
                while (j < entries.size && entries[j].text.isEmpty()) {
                    if (explicitBreakStart == null && entries[j].timeMs > entry.timeMs) {
                        explicitBreakStart = entries[j].timeMs
                    }
                    j++
                }
                segments.add(
                    SungSegment(
                        timeMs = entry.timeMs,
                        text = entry.text,
                        explicitBreakStartMs = if (j < entries.size) explicitBreakStart else null
                    )
                )
                i = j
            } else {
                i++
            }
        }

        if (segments.isEmpty()) return emptyList()

        val timeline = mutableListOf<TimedLyricItem>()

        // Intro instrumental
        if (segments.first().timeMs >= MIN_INTRO_INSTRUMENTAL_MS) {
            timeline.add(
                TimedLyricItem(
                    timeMs = 0L,
                    endTimeMs = segments.first().timeMs,
                    text = "",
                    isInstrumental = true
                )
            )
        }

        // Estimación del ritmo propio de la canción
        val validGaps = mutableListOf<Double>()
        val validRates = mutableListOf<Double>()
        for (idx in 0 until segments.size - 1) {
            val curr = segments[idx]
            val next = segments[idx + 1]
            if (curr.explicitBreakStartMs == null) {
                val gap = next.timeMs - curr.timeMs
                if (gap in 500L..16000L) {
                    validGaps.add(gap.toDouble())
                    validRates.add(gap.toDouble() / effectiveUnits(curr.text).coerceAtLeast(8.0))
                }
            }
        }

        val medianGap = if (validGaps.isNotEmpty()) median(validGaps) else 4000.0
        val medianMsPerUnit = (if (validRates.isNotEmpty()) median(validRates) else 125.0)
            .coerceIn(75.0, 260.0)
        val vocalRateMsPerUnit = (medianMsPerUnit * 1.22).coerceIn(90.0, 290.0)
        val anomalyGapThreshold = (medianGap * 1.55).toLong().coerceAtLeast(MIN_INFERRED_GAP_MS)

        for (idx in 0 until segments.size - 1) {
            val curr = segments[idx]
            val next = segments[idx + 1]

            if (curr.explicitBreakStartMs != null) {
                val breakStart = curr.explicitBreakStartMs
                if (breakStart > curr.timeMs && (next.timeMs - breakStart) >= MIN_EXPLICIT_INSTRUMENTAL_MS) {
                    timeline.add(
                        TimedLyricItem(
                            timeMs = curr.timeMs,
                            endTimeMs = breakStart,
                            text = curr.text,
                            isInstrumental = false
                        )
                    )
                    timeline.add(
                        TimedLyricItem(
                            timeMs = breakStart,
                            endTimeMs = next.timeMs,
                            text = "",
                            isInstrumental = true
                        )
                    )
                } else {
                    timeline.add(
                        TimedLyricItem(
                            timeMs = curr.timeMs,
                            endTimeMs = next.timeMs,
                            text = curr.text,
                            isInstrumental = false
                        )
                    )
                }
            } else {
                val gap = next.timeMs - curr.timeMs
                val estimatedVocalMs = estimateLineVocalDurationMs(curr.text, vocalRateMsPerUnit)
                val remainingInstrumentalMs = gap - estimatedVocalMs

                if (gap >= anomalyGapThreshold && remainingInstrumentalMs >= MIN_INFERRED_INSTRUMENTAL_MS) {
                    val breakStart = curr.timeMs + estimatedVocalMs
                    timeline.add(
                        TimedLyricItem(
                            timeMs = curr.timeMs,
                            endTimeMs = breakStart,
                            text = curr.text,
                            isInstrumental = false
                        )
                    )
                    timeline.add(
                        TimedLyricItem(
                            timeMs = breakStart,
                            endTimeMs = next.timeMs,
                            text = "",
                            isInstrumental = true
                        )
                    )
                } else {
                    timeline.add(
                        TimedLyricItem(
                            timeMs = curr.timeMs,
                            endTimeMs = next.timeMs,
                            text = curr.text,
                            isInstrumental = false
                        )
                    )
                }
            }
        }

        val last = segments.last()
        timeline.add(
            TimedLyricItem(
                timeMs = last.timeMs,
                endTimeMs = Long.MAX_VALUE,
                text = last.text,
                isInstrumental = false
            )
        )

        return timeline
    }
}

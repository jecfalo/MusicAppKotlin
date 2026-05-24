package com.jecfalo.music.lyrics

data class LyricLine(
    val timeMs: Long,
    val text: String
)

object LyricsParser {
    fun parseLrc(lrcText: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()
        // Match expressions like [01:12.34] or [01:12.345]
        val timeRegex = Regex("\\[(\\d{2,}):(\\d{2})\\.(\\d{2,3})\\]")

        lrcText.lines().forEach { line ->
            val matchResult = timeRegex.find(line)
            if (matchResult != null) {
                val minutes = matchResult.groupValues[1].toLong()
                val seconds = matchResult.groupValues[2].toLong()
                var millis = matchResult.groupValues[3].toLong()
                
                // If it's a 2-digit fraction (hundredths of a second), multiply by 10 to get millis
                if (matchResult.groupValues[3].length == 2) {
                    millis *= 10
                }

                val timeMs = (minutes * 60 * 1000) + (seconds * 1000) + millis
                val text = line.replace(timeRegex, "").trim()
                
                // Only add if there's actual text (or if we want to keep instrumental breaks)
                if (text.isNotEmpty()) {
                    lines.add(LyricLine(timeMs, text))
                }
            }
        }
        return lines.sortedBy { it.timeMs }
    }
}

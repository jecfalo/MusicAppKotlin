package com.jecfalo.music.lyrics

import java.text.Normalizer

/**
 * Utilidad pura para limpiar archivos LRC y permitir búsqueda rápida por letra
 * ignorando marcas de tiempo, etiquetas de metadatos, mayúsculas y acentos.
 */
object LyricsSearchHelper {
    private val TIMESTAMP_REGEX = Regex("""\[\d{2,}:\d{2}\.\d{2,3}]""")
    private val META_TAG_REGEX = Regex("""^\[[a-zA-Z]+:.*]$""")
    private val DIACRITICS_REGEX = Regex("""\p{Mn}+""")

    fun stripLrcForSearch(lrcText: String): String {
        val cleanedLines = mutableListOf<String>()
        for (rawLine in lrcText.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || META_TAG_REGEX.matches(trimmed)) continue
            val textOnly = trimmed.replace(TIMESTAMP_REGEX, "").trim()
            if (textOnly.isNotEmpty()) {
                cleanedLines.add(textOnly)
            }
        }
        return cleanedLines.joinToString("\n")
    }

    fun normalizeForSearch(text: String): String {
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(decomposed, "").lowercase().trim()
    }

    fun matchesLyrics(strippedLyrics: String?, query: String): Boolean {
        val trimmedQuery = query.trim()
        if (trimmedQuery.length < 2 || strippedLyrics.isNullOrBlank()) return false
        return normalizeForSearch(strippedLyrics).contains(normalizeForSearch(trimmedQuery))
    }

    fun findMatchingLyricLine(strippedLyrics: String?, query: String): String? {
        val trimmedQuery = query.trim()
        if (trimmedQuery.length < 2 || strippedLyrics.isNullOrBlank()) return null
        val normalizedQuery = normalizeForSearch(trimmedQuery)
        if (normalizedQuery.isEmpty()) return null
        return strippedLyrics.lineSequence().firstOrNull { line ->
            normalizeForSearch(line).contains(normalizedQuery)
        }
    }
}

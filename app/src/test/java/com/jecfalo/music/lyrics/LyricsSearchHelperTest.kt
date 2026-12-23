package com.jecfalo.music.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsSearchHelperTest {

    private val sampleLrc = """
        [ti:Canción de prueba]
        [ar:Artista]
        [00:12.34] Cuando la noche se vuelve larga
        [01:12.50] Sigo esperando en mi corazón
        [01:18.00]
    """.trimIndent()

    @Test
    fun `stripLrcForSearch removes metadata tags and timestamps`() {
        val stripped = LyricsSearchHelper.stripLrcForSearch(sampleLrc)

        assertFalse(stripped.contains("Canción de prueba"))
        assertFalse(stripped.contains("00:12"))
        assertFalse(stripped.contains("01:12"))
        assertTrue(stripped.contains("Cuando la noche se vuelve larga"))
        assertTrue(stripped.contains("Sigo esperando en mi corazón"))
    }

    @Test
    fun `matchesLyrics ignores case and diacritics`() {
        val stripped = LyricsSearchHelper.stripLrcForSearch(sampleLrc)

        assertTrue(LyricsSearchHelper.matchesLyrics(stripped, "corazon"))
        assertTrue(LyricsSearchHelper.matchesLyrics(stripped, "NOCHE"))
        assertTrue(LyricsSearchHelper.matchesLyrics(stripped, "sigo esperando"))
        assertFalse(LyricsSearchHelper.matchesLyrics(stripped, "01:12"))
        assertFalse(LyricsSearchHelper.matchesLyrics(stripped, "a"))
    }

    @Test
    fun `findMatchingLyricLine returns exact matching line or null`() {
        val stripped = LyricsSearchHelper.stripLrcForSearch(sampleLrc)

        assertEquals(
            "Sigo esperando en mi corazón",
            LyricsSearchHelper.findMatchingLyricLine(stripped, "CORAZON")
        )
        assertNull(LyricsSearchHelper.findMatchingLyricLine(stripped, "inexistente"))
        assertNull(LyricsSearchHelper.findMatchingLyricLine(stripped, "x"))
    }
}

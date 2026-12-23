package com.jecfalo.music.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsInteractionTest {

    @Test
    fun tappingLyricWhileControlsHiddenShowsControlsWithoutSeeking() {
        assertEquals(
            LyricTapAction.SHOW_CONTROLS,
            resolveLyricLineTapAction(controlsVisible = false)
        )
    }

    @Test
    fun tappingLyricWhileControlsVisibleSeeksAndKeepsControlsVisible() {
        assertEquals(
            LyricTapAction.SEEK_AND_KEEP_CONTROLS,
            resolveLyricLineTapAction(controlsVisible = true)
        )
    }

    @Test
    fun parseLyricVocalsStripsParenthesesFromStandaloneBackingVocal() {
        val parsed = parseLyricVocals("(oh yeah)")
        assertEquals("", parsed.leadText)
        assertEquals(listOf("oh yeah"), parsed.backingVocals)
        assertTrue(parsed.isStandaloneBacking)
    }

    @Test
    fun parseLyricVocalsStripsParenthesesFromInlineBackingVocals() {
        val parsed = parseLyricVocals("Sigo aquí (sigo aquí) hoy (hoy)")
        assertEquals("Sigo aquí hoy", parsed.leadText)
        assertEquals(listOf("sigo aquí", "hoy"), parsed.backingVocals)
        assertFalse(parsed.isStandaloneBacking)
    }

    @Test
    fun parseLyricVocalsIgnoresWhitespaceOnlyParentheses() {
        val parsed = parseLyricVocals("Hola (   )")
        assertEquals("Hola", parsed.leadText)
        assertTrue(parsed.backingVocals.isEmpty())
    }
}

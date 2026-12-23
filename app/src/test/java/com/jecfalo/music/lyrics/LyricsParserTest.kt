package com.jecfalo.music.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsParserTest {

    @Test
    fun `slow ballad does not cut lines or insert false instrumental dots`() {
        val lrc = """
            [00:01.00] Cuando la noche se vuelve larga
            [00:09.00] Y tus recuerdos me hablan despacio
            [00:17.50] Sigo esperando junto a la ventana
            [00:26.00] Que vuelva la calma a mi corazón
            [00:34.00] Mientras la lluvia cae sin prisa
        """.trimIndent()

        val timeline = LyricsParser.buildTimeline(lrc)

        assertTrue(timeline.none { it.isInstrumental })
        assertEquals(5, timeline.size)
        assertEquals(9000L, timeline[0].endTimeMs)
        assertEquals(17500L, timeline[1].endTimeMs)
    }

    @Test
    fun `very long verse in medium tempo song stays active without premature dots`() {
        val lrc = """
            [00:00.50] Primera línea normal
            [00:04.50] Segunda línea normal
            [00:08.50] Tercera línea normal
            [00:12.50] Esta es una frase muchísimo más larga que se canta con pausas, respiración y emoción
            [00:22.00] Siguiente verso corto
            [00:26.00] Final del coro
        """.trimIndent()

        val timeline = LyricsParser.buildTimeline(lrc)

        val longVerse = timeline.first { it.text.startsWith("Esta es una frase") }
        assertFalse(longVerse.isInstrumental)
        assertEquals(22000L, longVerse.endTimeMs)
        assertTrue(timeline.none { it.isInstrumental })
    }

    @Test
    fun `real instrumental break keeps lyric active for estimated vocal duration then inserts dots`() {
        val lrc = """
            [00:01.00] Primera línea corta
            [00:05.00] Segunda línea corta
            [00:09.00] Tercera línea corta
            [00:13.00] Cuarta línea corta
            [00:31.00] Vuelve a cantar después del solo
        """.trimIndent()

        val timeline = LyricsParser.buildTimeline(lrc)

        val beforeSolo = timeline.first { it.text == "Cuarta línea corta" }
        val instrumental = timeline.first { it.isInstrumental }
        val afterSolo = timeline.first { it.text == "Vuelve a cantar después del solo" }

        assertTrue(beforeSolo.endTimeMs - beforeSolo.timeMs > 3200L)
        assertEquals(beforeSolo.endTimeMs, instrumental.timeMs)
        assertEquals(31000L, instrumental.endTimeMs)
        assertEquals(31000L, afterSolo.timeMs)
    }

    @Test
    fun `explicit empty LRC timestamp sets exact instrumental start and skips short breaks`() {
        val lrc = """
            [01:10.00] Línea lenta con cierre explícito
            [01:17.50]
            [01:25.00] Siguiente tras instrumental
            [01:30.00] Otra línea
            [01:32.00] ...
            [01:34.00] Pausa corta ignorada
        """.trimIndent()

        val timeline = LyricsParser.buildTimeline(lrc)
        val instrumentals = timeline.filter { it.isInstrumental }

        // Solo el intro (0..70000) y la pausa explícita (77500..85000); la pausa de 2s (92000..94000) se ignora
        assertEquals(2, instrumentals.size)
        assertEquals(0L, instrumentals[0].timeMs)
        assertEquals(70000L, instrumentals[0].endTimeMs)

        assertEquals(77500L, instrumentals[1].timeMs)
        assertEquals(85000L, instrumentals[1].endTimeMs)

        val lineBeforeBreak = timeline.first { it.text == "Línea lenta con cierre explícito" }
        assertEquals(77500L, lineBeforeBreak.endTimeMs)

        val lineBeforeShortBreak = timeline.first { it.text == "Otra línea" }
        assertEquals(94000L, lineBeforeShortBreak.endTimeMs)
    }

    @Test
    fun `intro instrumental is inserted only when first line starts at or after 3000ms`() {
        val withIntro = "[00:03.00] Comienza la voz"
        val timelineWithIntro = LyricsParser.buildTimeline(withIntro)
        assertTrue(timelineWithIntro.first().isInstrumental)
        assertEquals(0L, timelineWithIntro.first().timeMs)
        assertEquals(3000L, timelineWithIntro.first().endTimeMs)

        val withoutIntro = "[00:02.90] Comienza rápido"
        val timelineWithoutIntro = LyricsParser.buildTimeline(withoutIntro)
        assertFalse(timelineWithoutIntro.first().isInstrumental)
        assertEquals(2900L, timelineWithoutIntro.first().timeMs)
    }

    @Test
    fun `multiple timestamps on same line are parsed and sorted`() {
        val lrc = """
            [ti:Canción de prueba]
            [00:10.00][01:10.00] Coro repetido
            [00:20.50] Verso intermedio
        """.trimIndent()

        val lines = LyricsParser.parseLrc(lrc)
        assertEquals(3, lines.size)
        assertEquals(10000L, lines[0].timeMs)
        assertEquals("Coro repetido", lines[0].text)
        assertEquals(20500L, lines[1].timeMs)
        assertEquals("Verso intermedio", lines[1].text)
        assertEquals(70000L, lines[2].timeMs)
        assertEquals("Coro repetido", lines[2].text)
    }

    @Test
    fun `findActiveDisplayIndex performs accurate binary search`() {
        val items = listOf(
            TimedLyricItem(0L, 4000L, "", isInstrumental = true),
            TimedLyricItem(4000L, 8000L, "Line 1", isInstrumental = false),
            TimedLyricItem(8000L, 12000L, "Line 2", isInstrumental = false),
            TimedLyricItem(12000L, 16000L, "Line 3", isInstrumental = false)
        )
        assertEquals(0, findActiveDisplayIndex(items, 0L))
        assertEquals(0, findActiveDisplayIndex(items, 3999L))
        assertEquals(1, findActiveDisplayIndex(items, 4000L))
        assertEquals(2, findActiveDisplayIndex(items, 11999L))
        assertEquals(3, findActiveDisplayIndex(items, 99999L))
        assertEquals(0, findActiveDisplayIndex(emptyList(), 5000L))
    }
}

package com.jecfalo.music.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShareCardFormatterTest {

    @Test
    fun `song card includes title formatted artist album and hi-res badge`() {
        val hiResCard = ShareCardFormatter.format(
            ShareTarget.SongCard(
                title = "Teoremas, etc.",
                artist = "José Madero; Colaborador",
                album = "Psalmos",
                isHiRes = true,
                artModel = ""
            )
        )

        assertEquals("Hi-Res", hiResCard.badge)
        assertEquals("Teoremas, etc.", hiResCard.primaryLine)
        assertEquals("José Madero, Colaborador", hiResCard.secondaryLine)
        assertEquals("Psalmos", hiResCard.tertiaryLine)

        val standardCard = ShareCardFormatter.format(
            ShareTarget.SongCard(
                title = "Canción normal",
                artist = "Artista",
                album = "Álbum",
                isHiRes = false,
                artModel = ""
            )
        )
        assertEquals("CANCIÓN", standardCard.badge)
    }

    @Test
    fun `album card shows main metadata and song count below in singular and plural`() {
        val singleSongAlbum = ShareCardFormatter.format(
            ShareTarget.AlbumCard(
                title = "Single",
                artist = "Siddhartha",
                year = 2022,
                songCount = 1,
                artModel = ""
            )
        )

        assertEquals("ÁLBUM", singleSongAlbum.badge)
        assertEquals("Single", singleSongAlbum.primaryLine)
        assertEquals("Siddhartha • 2022", singleSongAlbum.secondaryLine)
        assertEquals("1 canción", singleSongAlbum.tertiaryLine)

        val multiSongAlbum = ShareCardFormatter.format(
            ShareTarget.AlbumCard(
                title = "00:00",
                artist = "Siddhartha",
                year = 0,
                songCount = 10,
                artModel = ""
            )
        )
        assertEquals("Siddhartha", multiSongAlbum.secondaryLine)
        assertEquals("10 canciones", multiSongAlbum.tertiaryLine)
    }

    @Test
    fun `artist card shows artist name and album count below in singular and plural`() {
        val oneAlbumArtist = ShareCardFormatter.format(
            ShareTarget.ArtistCard(
                name = "Aitana",
                albumCount = 1,
                artModel = ""
            )
        )

        assertEquals("ARTISTA", oneAlbumArtist.badge)
        assertEquals("Aitana", oneAlbumArtist.primaryLine)
        assertEquals("1 álbum", oneAlbumArtist.secondaryLine)
        assertNull(oneAlbumArtist.tertiaryLine)

        val manyAlbumsArtist = ShareCardFormatter.format(
            ShareTarget.ArtistCard(
                name = "Ricardo Arjona",
                albumCount = 13,
                artModel = ""
            )
        )
        assertEquals("13 álbumes", manyAlbumsArtist.secondaryLine)
    }
}

package com.jecfalo.music.library

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LocalArtworkIndexTest {

    @After
    fun tearDown() {
        LocalArtworkIndex.resetForTests()
    }

    @Test
    fun warmUpRegisterAndClearStayConsistent() {
        val tempRoot = Files.createTempDirectory("artwork_index_test").toFile()
        try {
            val albumDir = File(tempRoot, "album_art").apply { mkdirs() }
            val artistDir = File(tempRoot, "artist_art").apply { mkdirs() }
            File(albumDir, "42.jpg").writeBytes(byteArrayOf(1, 2, 3))
            File(artistDir, "pablo_alboran_1234.jpg").writeBytes(byteArrayOf(4, 5, 6))

            LocalArtworkIndex.resetForTests()
            LocalArtworkIndex.warmUpDirs(albumDir, artistDir)

            assertTrue("42.jpg" in LocalArtworkIndex.albumArtSnapshot(albumDir))
            assertFalse("99.jpg" in LocalArtworkIndex.albumArtSnapshot(albumDir))
            assertTrue("pablo_alboran_1234.jpg" in LocalArtworkIndex.artistArtSnapshot(artistDir))

            LocalArtworkIndex.registerAlbumArt("99.jpg")
            assertTrue("99.jpg" in LocalArtworkIndex.albumArtSnapshot(albumDir))

            LocalArtworkIndex.registerArtistArt("aitana_5678.jpg")
            assertTrue("aitana_5678.jpg" in LocalArtworkIndex.artistArtSnapshot(artistDir))

            LocalArtworkIndex.clearArtistArt()
            assertEquals(emptySet<String>(), LocalArtworkIndex.artistArtSnapshot(artistDir))
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}

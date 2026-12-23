package com.jecfalo.music.library

import com.jecfalo.music.library.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistImageMatcherTest {

    @Test
    fun homonymArtistResolvedOnlyByMatchingSong() {
        val sample = TrackSample(title = "Te Amo", album = "Real Album")
        val candidates = listOf(
            DeezerTrackCandidate(
                trackTitle = "Te Amo",
                albumTitle = "Other Album",
                artistId = 100L,
                artistName = "Alex Ponce",
                pictureUrls = listOf("https://e-cdns-images.dzcdn.net/images/artist/abc/1000x1000.jpg")
            ),
            DeezerTrackCandidate(
                trackTitle = "Different Song",
                albumTitle = "Unrelated",
                artistId = 200L,
                artistName = "Alex",
                pictureUrls = listOf("https://e-cdns-images.dzcdn.net/images/artist/wrong/1000x1000.jpg")
            ),
            DeezerTrackCandidate(
                trackTitle = "Te Amo",
                albumTitle = "Real Album",
                artistId = 300L,
                artistName = "Alex",
                pictureUrls = listOf("https://e-cdns-images.dzcdn.net/images/artist/right/1000x1000.jpg")
            )
        )

        val match = ArtistImageMatcher.selectBestTrackMatch("Alex", sample, candidates)
        assertNotNull(match)
        assertEquals(300L, match!!.artistId)
        assertEquals("https://e-cdns-images.dzcdn.net/images/artist/right/1000x1000.jpg", match.imageUrl)
    }

    @Test
    fun singleWordArtistDoesNotPartiallyMatchMultiWordArtist() {
        assertEquals(0, ArtistImageMatcher.scoreArtistMatch("Alex", "Alex Ponce"))
        assertEquals(0, ArtistImageMatcher.scoreArtistMatch("Alex Ponce", "Alex"))
        assertEquals(100, ArtistImageMatcher.scoreArtistMatch("Alex", "Alex"))
    }

    @Test
    fun accentAndPunctuationNormalizationMatches() {
        assertEquals("jose madero", ArtistImageMatcher.normalize("José Madero"))
        assertEquals("mago de oz", ArtistImageMatcher.normalize("Mägo de Oz"))
        assertEquals(100, ArtistImageMatcher.scoreArtistMatch("José Madero", "Jose Madero"))
        assertEquals(100, ArtistImageMatcher.scoreArtistMatch("Mägo de Oz", "Mago de Oz"))
    }

    @Test
    fun cleanTitleForSearchStripsCommonSuffixes() {
        assertEquals("Brújula", ArtistImageMatcher.cleanTitleForSearch("Brújula (feat. Someone) [Official Video]"))
        assertEquals("00:00", ArtistImageMatcher.cleanTitleForSearch("00:00 (En Vivo) - Remastered 2024"))
        assertEquals("My Song", ArtistImageMatcher.cleanTitleForSearch("My Song [Lyrics]"))
    }

    @Test
    fun rejectsTributeAndKaraokeArtists() {
        assertTrue(ArtistImageMatcher.isTributeOrCoverArtist("Imagine Dragons Tribute Band", "Imagine Dragons"))
        assertEquals(0, ArtistImageMatcher.scoreArtistMatch("Imagine Dragons", "Imagine Dragons Tribute Band"))
        assertEquals(0, ArtistImageMatcher.scoreArtistMatch("Adele", "Karaoke Hits Adele"))
        assertEquals(100, ArtistImageMatcher.scoreArtistMatch("Imagine Dragons", "Imagine Dragons"))
    }

    @Test
    fun albumBonusPrefersExactAlbumTrackMatch() {
        val sample = TrackSample(title = "00:00", album = "00:00")
        val candidates = listOf(
            DeezerTrackCandidate(
                trackTitle = "00:00",
                albumTitle = "Compilation Hits",
                artistId = 10L,
                artistName = "Siddhartha",
                pictureUrls = listOf("https://e-cdns-images.dzcdn.net/images/artist/comp/1000x1000.jpg")
            ),
            DeezerTrackCandidate(
                trackTitle = "00:00",
                albumTitle = "00:00",
                artistId = 11L,
                artistName = "Siddhartha",
                pictureUrls = listOf("https://e-cdns-images.dzcdn.net/images/artist/exact/1000x1000.jpg")
            )
        )

        val match = ArtistImageMatcher.selectBestTrackMatch("Siddhartha", sample, candidates)
        assertNotNull(match)
        assertEquals(11L, match!!.artistId)
    }

    @Test
    fun albumMatchRejectsWrongArtistAndSelectsVerifiedArtist() {
        val candidates = listOf(
            DeezerAlbumCandidate(
                albumTitle = "Negro",
                artistId = 1L,
                artistName = "Other Singer",
                pictureUrls = listOf("https://e-cdns-images.dzcdn.net/images/artist/other/1000x1000.jpg")
            ),
            DeezerAlbumCandidate(
                albumTitle = "Negro",
                artistId = 2L,
                artistName = "Ricardo Arjona",
                pictureUrls = listOf("https://e-cdns-images.dzcdn.net/images/artist/arjona/1000x1000.jpg")
            )
        )

        val match = ArtistImageMatcher.selectBestAlbumMatch("Ricardo Arjona", "Negro", candidates)
        assertNotNull(match)
        assertEquals(2L, match!!.artistId)

        assertNull(
            ArtistImageMatcher.selectBestAlbumMatch(
                "Ricardo Arjona",
                "Negro",
                listOf(candidates.first())
            )
        )
    }

    @Test
    fun rejectsDeezerPlaceholderAndEmptyUrls() {
        assertFalse(ArtistImageMatcher.isValidArtistImageUrl("https://e-cdns-images.dzcdn.net/images/artist//1000x1000-000000-80-0-0.jpg"))
        assertFalse(ArtistImageMatcher.isValidArtistImageUrl("https://e-cdns-images.dzcdn.net/images/artist/d41d8cd98f00b204e9800998ecf8427e/1000x1000.jpg"))
        assertFalse(ArtistImageMatcher.isValidArtistImageUrl("null"))
        assertFalse(ArtistImageMatcher.isValidArtistImageUrl(""))
        assertTrue(ArtistImageMatcher.isValidArtistImageUrl("https://e-cdns-images.dzcdn.net/images/artist/12345abcdef/1000x1000-000000-80-0-0.jpg"))
    }

    @Test
    fun buildDownloadRequestsPrioritizesSoloTracksAndRealAlbums() {
        val songs = listOf(
            Song(id = 1, title = "Collab Track", artist = "Siddhartha feat. Other", album = "Downloads", durationMs = 180000, dataPath = "/a.flac"),
            Song(id = 2, title = "Solo Track", artist = "Siddhartha", album = "00:00", durationMs = 200000, dataPath = "/b.flac"),
            Song(id = 3, title = "Another Solo", artist = "Siddhartha", album = "00:00", durationMs = 210000, dataPath = "/c.flac"),
            Song(id = 4, title = "Mystery", artist = "Unknown Artist", album = "Music", durationMs = 120000, dataPath = "/d.mp3")
        )

        val requests = ArtistImageMatcher.buildDownloadRequests(songs)
        assertEquals(1, requests.size)
        val req = requests.first()
        assertEquals("Siddhartha", req.artistName)
        assertEquals("Another Solo", req.sampleTracks.first().title)
        assertEquals("00:00", req.sampleAlbums.first())
        assertFalse(req.sampleAlbums.contains("Downloads"))
    }
}

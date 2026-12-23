package com.jecfalo.music.library

import com.jecfalo.music.library.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistParserTest {

    private fun song(
        id: Long,
        artist: String,
        album: String = "Album",
        albumArtist: String = ""
    ) = Song(
        id = id,
        title = "Song $id",
        artist = artist,
        album = album,
        durationMs = 180_000L,
        dataPath = "/music/$id.flac",
        albumId = 1L,
        albumArtist = albumArtist
    )

    @Test
    fun splitsCommonSeparatorsAndExtractsPrincipal() {
        assertEquals("Morat", ArtistParser.extractPrincipalArtist("Morat, Juanes"))
        assertEquals("Morat", ArtistParser.extractPrincipalArtist("Morat; Juanes"))
        assertEquals("Morat", ArtistParser.extractPrincipalArtist("Morat/Juanes"))
        assertEquals("Morat", ArtistParser.extractPrincipalArtist("Morat | Juanes"))
        assertEquals("Tu Otra Bonita", ArtistParser.extractPrincipalArtist("Tu Otra Bonita, Juanito Makandé"))
        assertEquals("Aitana", ArtistParser.extractPrincipalArtist("Aitana feat. Nicki Nicole"))
        assertEquals("Aitana", ArtistParser.extractPrincipalArtist("Aitana (ft. Cali y El Dandee)"))
        assertEquals("Aitana", ArtistParser.extractPrincipalArtist("Aitana featuring Evaluna"))
        assertEquals("Rauw Alejandro", ArtistParser.extractPrincipalArtist("Rauw Alejandro x Bizarrap"))
        assertEquals("Rauw Alejandro", ArtistParser.extractPrincipalArtist("Rauw Alejandro × Rosalía"))
        assertEquals("Tiësto", ArtistParser.extractPrincipalArtist("Tiësto vs. Armin van Buuren"))
    }

    @Test
    fun preservesKnownEntityNamesAndBandNames() {
        assertEquals("AC/DC", ArtistParser.extractPrincipalArtist("AC/DC"))
        assertEquals("Tyler, The Creator", ArtistParser.extractPrincipalArtist("Tyler, The Creator"))
        assertEquals(
            listOf("Tyler, The Creator", "Kali Uchis"),
            ArtistParser.splitArtists("Tyler, The Creator feat. Kali Uchis")
        )
        assertEquals("Jesse & Joy", ArtistParser.extractPrincipalArtist("Jesse & Joy"))
        assertEquals("Alex Wall", ArtistParser.extractPrincipalArtist("Alex Wall"))
        assertEquals("Alex Ponce", ArtistParser.extractPrincipalArtist("Alex Ponce"))
    }

    @Test
    fun formatsDelimitersCleanlyForDisplay() {
        assertEquals("Morat, Juanes", ArtistParser.formatArtistForDisplay("Morat;Juanes"))
        assertEquals("Morat, Juanes", ArtistParser.formatArtistForDisplay("Morat/Juanes"))
        assertEquals("AC/DC", ArtistParser.formatArtistForDisplay("AC/DC"))
    }

    @Test
    fun resolvesAlbumOwnerUsingAlbumArtistTagFirst() {
        val songs = listOf(
            song(1, artist = "Guest Artist, Ricardo Arjona", albumArtist = "Ricardo Arjona"),
            song(2, artist = "Ricardo Arjona", albumArtist = "Ricardo Arjona"),
            song(3, artist = "Guest Artist", albumArtist = "Ricardo Arjona")
        )
        assertEquals("Ricardo Arjona", ArtistParser.resolveAlbumPrincipalArtist(songs))
    }

    @Test
    fun resolvesAlbumOwnerByMostRepeatedPrincipalWhenAlbumArtistMissingOrVarious() {
        val songs = listOf(
            song(1, artist = "Otro Artista; Melendi", albumArtist = "Various Artists"),
            song(2, artist = "Melendi", albumArtist = ""),
            song(3, artist = "Melendi, Alejandro Sanz", albumArtist = "")
        )
        assertEquals("Melendi", ArtistParser.resolveAlbumPrincipalArtist(songs))
    }

    @Test
    fun detectsCollaborationsWithinAlbum() {
        assertFalse(ArtistParser.isCollaboration("Melendi", "Melendi"))
        assertTrue(ArtistParser.isCollaboration("Melendi, Alejandro Sanz", "Melendi"))
        assertTrue(ArtistParser.isCollaboration("Alejandro Sanz; Melendi", "Melendi"))
        assertTrue(ArtistParser.isCollaboration("Guest Artist", "Melendi"))
    }

    @Test
    fun buildArtistCatalogExcludesCoauthorsGuestsAndSingleSongArtists() {
        val songs = listOf(
            // Melendi owns Album A even when coauthor/interpreter is listed first
            song(1, artist = "Coautor, Melendi", album = "Album A", albumArtist = "Melendi"),
            song(2, artist = "Melendi", album = "Album A", albumArtist = "Melendi"),
            song(3, artist = "Invitado", album = "Album A", albumArtist = "Melendi"),
            // Album B has blank albumArtist, but Melendi appears on >50% of tracks -> Melendi owns it
            song(4, artist = "Otro Interprete, Melendi", album = "Album B", albumArtist = ""),
            song(5, artist = "Melendi", album = "Album B", albumArtist = ""),
            song(6, artist = "Melendi, Invitado", album = "Album B", albumArtist = ""),
            // Soloist with only 1 owned song -> MUST NOT appear in Artists
            song(7, artist = "One Hit Artist", album = "One Single", albumArtist = "One Hit Artist"),
            // Qualifying artist with 2 owned songs + 1 guest feature -> appears with songCount = 3
            song(8, artist = "Aitana", album = "11 RAZONES", albumArtist = "Aitana"),
            song(9, artist = "Aitana", album = "11 RAZONES", albumArtist = "Aitana"),
            song(10, artist = "Melendi, Aitana", album = "Album A", albumArtist = "Melendi")
        )

        val catalog = ArtistParser.buildArtistCatalog(songs)
        val names = catalog.map { it.name }
        assertEquals(listOf("Aitana", "Melendi"), names)
        assertEquals(3, catalog.first { it.name == "Aitana" }.songCount)
        assertEquals(7, catalog.first { it.name == "Melendi" }.songCount)
    }

    @Test
    fun artistProfileShowsOnlyOwnedAlbumsAndKeepsSharedSongsWithoutSharedAlbums() {
        val songs = listOf(
            // Melendi's owned album
            song(1, artist = "Melendi", album = "10:20:40", albumArtist = "Melendi"),
            song(2, artist = "Melendi, Aitana", album = "10:20:40", albumArtist = "Melendi"),
            // Joint album explicitly shared by both artists -> neither solely owns it
            song(3, artist = "Melendi, Aitana", album = "Disco Compartido", albumArtist = "Melendi, Aitana"),
            song(4, artist = "Aitana, Melendi", album = "Disco Compartido", albumArtist = "Melendi, Aitana"),
            // Compilation album -> no sole owner
            song(5, artist = "Aitana", album = "Exitos Varios", albumArtist = "Various Artists"),
            song(6, artist = "Melendi", album = "Exitos Varios", albumArtist = "Various Artists")
        )

        val melendiProfile = ArtistParser.resolveArtistProfile("Melendi", songs)
        assertEquals(listOf("10:20:40"), melendiProfile.ownedAlbums.map { it.title })
        assertEquals(5, melendiProfile.songs.size)

        // Aitana only shares tracks here -> ownedAlbums MUST be empty (no fallback!)
        val aitanaProfile = ArtistParser.resolveArtistProfile("Aitana", songs)
        assertTrue(aitanaProfile.ownedAlbums.isEmpty())
        assertEquals(4, aitanaProfile.songs.size)
    }

    @Test
    fun splitAlbumWithoutAlbumArtistHasNoSoleOwner() {
        val songs = listOf(
            song(1, artist = "Artista A, Artista B", album = "Album Duo", albumArtist = ""),
            song(2, artist = "Artista B, Artista A", album = "Album Duo", albumArtist = "")
        )

        val owners = ArtistParser.computeAlbumOwners(songs)
        assertEquals(null, owners["Album Duo"])
        assertTrue(ArtistParser.resolveArtistProfile("Artista A", songs).ownedAlbums.isEmpty())
        assertTrue(ArtistParser.resolveArtistProfile("Artista B", songs).ownedAlbums.isEmpty())
    }

    @Test
    fun mergesArtistsWithAndWithoutAccentsIntoOneCatalogEntryPreferringAccentedName() {
        val songs = listOf(
            song(1, artist = "Pablo Alboran", album = "Terral", albumArtist = "Pablo Alboran"),
            song(2, artist = "Pablo Alborán", album = "Terral", albumArtist = "Pablo Alborán"),
            song(3, artist = "Pablo Alboran", album = "Prometo", albumArtist = "Pablo Alboran"),
            song(4, artist = "Pablo Alborán", album = "Prometo", albumArtist = "Pablo Alborán"),
            song(5, artist = "Álvaro Soler", album = "Mar de Colores", albumArtist = "Álvaro Soler"),
            song(6, artist = "Alvaro Soler", album = "Mar de Colores", albumArtist = "Alvaro Soler"),
            song(7, artist = "Banda", album = "Uno", albumArtist = "Banda"),
            song(8, artist = "Banda", album = "Uno", albumArtist = "Banda")
        )

        val catalog = ArtistParser.buildArtistCatalog(songs)
        assertEquals(listOf("Álvaro Soler", "Banda", "Pablo Alborán"), catalog.map { it.name })
        assertEquals(4, catalog.first { it.name == "Pablo Alborán" }.songCount)

        val owners = ArtistParser.computeAlbumOwners(songs)
        assertEquals("Pablo Alborán", owners["Terral"])
        assertEquals("Pablo Alborán", owners["Prometo"])

        val profileFromUnaccented = ArtistParser.resolveArtistProfile("Pablo Alboran", songs)
        assertEquals("Pablo Alborán", profileFromUnaccented.artistName)
        assertEquals(4, profileFromUnaccented.songs.size)
        assertEquals(setOf("Prometo", "Terral"), profileFromUnaccented.ownedAlbums.map { it.title }.toSet())

        assertFalse(ArtistParser.isCollaboration("Pablo Alboran", "Pablo Alborán"))
        assertTrue(ArtistParser.sameArtist("Pablo Alboran", "Pablo Alborán"))
    }

    @Test
    fun largeLibraryCatalogAndProfileComputationIsFast() {
        val songs = ArrayList<Song>(5000)
        for (i in 0 until 5000) {
            val artistIndex = i % 250
            val albumIndex = i % 400
            val baseName = if (artistIndex % 5 == 0) "Álvaro Artista $artistIndex" else "Artist $artistIndex"
            val variantName = if (i % 2 == 0 && artistIndex % 5 == 0) "Alvaro Artista $artistIndex" else baseName
            val artistField = if (i % 4 == 0) "$variantName, Guest ${(i + 1) % 250}" else variantName
            songs.add(
                song(
                    id = i.toLong(),
                    artist = artistField,
                    album = "Album $albumIndex",
                    albumArtist = if (i % 3 == 0) "" else variantName
                )
            )
        }

        val startMs = System.currentTimeMillis()
        val owners = ArtistParser.computeAlbumOwners(songs)
        val catalog = ArtistParser.buildArtistCatalog(songs, precomputedAlbumOwners = owners)
        val sampleArtist = catalog.first().name
        val profile = ArtistParser.resolveArtistProfile(sampleArtist, songs, precomputedAlbumOwners = owners)
        val elapsedMs = System.currentTimeMillis() - startMs

        assertTrue("Expected non-empty catalog", catalog.isNotEmpty())
        assertTrue("Expected non-empty profile songs", profile.songs.isNotEmpty())
        assertTrue("Artist parsing took ${elapsedMs}ms (limit 1500ms)", elapsedMs < 1500L)
    }
}

package com.jecfalo.music.library

import com.jecfalo.music.library.model.Song
import java.text.Normalizer

data class TrackSample(
    val title: String,
    val album: String
)

data class ArtistDownloadRequest(
    val artistName: String,
    val sampleTracks: List<TrackSample>,
    val sampleAlbums: List<String>
)

data class DeezerTrackCandidate(
    val trackTitle: String,
    val albumTitle: String,
    val artistId: Long,
    val artistName: String,
    val pictureUrls: List<String>
)

data class DeezerAlbumCandidate(
    val albumTitle: String,
    val artistId: Long,
    val artistName: String,
    val pictureUrls: List<String>
)

data class VerifiedArtistMatch(
    val artistId: Long,
    val artistName: String,
    val imageUrl: String?,
    val score: Int
)

object ArtistImageMatcher {

    private val GENERIC_ARTISTS = setOf(
        "unknown",
        "<unknown>",
        "unknown artist",
        "various artists",
        "varios artistas",
        "va",
        "desconocido",
        "artista desconocido"
    )

    private val GENERIC_ALBUMS = setOf(
        "unknown",
        "<unknown>",
        "unknown album",
        "album desconocido",
        "desconocido",
        "music",
        "musica",
        "downloads",
        "download",
        "descargas",
        "whatsapp audio",
        "telegram",
        "audio",
        "mp3",
        "singles",
        "single",
        "ep",
        "misc",
        "various"
    )

    private val TRIBUTE_OR_COVER_MARKERS = listOf(
        "karaoke",
        "tribute",
        "tributo",
        "made famous",
        "lullaby",
        "8 bit",
        "piano cover",
        "acoustic cover",
        "soundalike",
        "cover band"
    )

    private val LEADING_ARTICLES = setOf("the", "los", "las", "el", "la")

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val APOSTROPHE_REGEX = Regex("['’`]")
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")
    private val MULTI_SPACE_REGEX = Regex("\\s+")

    private val PAREN_SUFFIX_REGEX = Regex(
        """[\(\[]\s*(?:(?:feat\.?|ft\.?|featuring|con|with)\b[^\)\]]*|(?:official\s*(?:music\s*)?(?:video|audio|lyric(?:s)?)|video\s*oficial|audio\s*oficial|lyric(?:s)?(?:\s*video)?|letra|remaster(?:ed|izado)?(?:\s*\d{4})?|deluxe(?:\s*edition)?|expanded(?:\s*edition)?|bonus\s*track|live(?:\s+[^\)\]]*)?|en\s+vivo(?:\s+[^\)\]]*)?|acoustic|acustico|acústico|radio\s*edit|single\s*version|album\s*version|explicit|clean|hd|4k|hq|visualizer|mv|version|versión)\s*[^\)\]]*)[\)\]]""",
        RegexOption.IGNORE_CASE
    )

    private val TRAILING_DASH_SUFFIX_REGEX = Regex(
        """\s*[-–—]\s*(?:remaster(?:ed|izado)?(?:\s*\d{4})?|deluxe(?:\s*edition)?|expanded(?:\s*edition)?|single|ep|radio\s*edit|live(?:\s+.*)?|en\s+vivo(?:\s+.*)?|acoustic|acustico|acústico|bonus\s*track|official\s*(?:video|audio)|video\s*oficial|audio\s*oficial|lyric(?:s)?(?:\s*video)?|version|versión)\s*$""",
        RegexOption.IGNORE_CASE
    )

    private const val EMPTY_MD5_HASH = "d41d8cd98f00b204e9800998ecf8427e"

    fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text.trim(), Normalizer.Form.NFD)
        val withoutDiacritics = DIACRITICS_REGEX.replace(decomposed, "")
        val lower = withoutDiacritics.lowercase()
        val withoutApostrophes = APOSTROPHE_REGEX.replace(lower, "")
        val alnum = NON_ALNUM_REGEX.replace(withoutApostrophes, " ")
        return MULTI_SPACE_REGEX.replace(alnum, " ").trim()
    }

    fun cleanTitleForSearch(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        var cleaned = trimmed
        var previous: String
        do {
            previous = cleaned
            cleaned = PAREN_SUFFIX_REGEX.replace(cleaned, " ").trim()
            cleaned = TRAILING_DASH_SUFFIX_REGEX.replace(cleaned, "").trim()
        } while (cleaned != previous && cleaned.isNotBlank())
        cleaned = MULTI_SPACE_REGEX.replace(cleaned, " ").trim()
        return cleaned.ifBlank { trimmed }
    }

    fun isGenericArtist(name: String): Boolean {
        val rawLower = name.trim().lowercase()
        val norm = normalize(name)
        return norm.isBlank() || rawLower in GENERIC_ARTISTS || norm in GENERIC_ARTISTS
    }

    fun isGenericAlbum(album: String): Boolean {
        val rawLower = album.trim().lowercase()
        val norm = normalize(album)
        return norm.isBlank() || rawLower in GENERIC_ALBUMS || norm in GENERIC_ALBUMS
    }

    fun isTributeOrCoverArtist(candidateArtist: String, targetArtist: String): Boolean {
        val candNorm = normalize(candidateArtist)
        val targetNorm = normalize(targetArtist)
        return TRIBUTE_OR_COVER_MARKERS.any { marker ->
            marker in candNorm && marker !in targetNorm
        }
    }

    fun scoreArtistMatch(targetArtist: String, candidateArtist: String): Int {
        if (isGenericArtist(targetArtist) || isGenericArtist(candidateArtist)) return 0
        if (isTributeOrCoverArtist(candidateArtist, targetArtist)) return 0

        val t = normalize(targetArtist)
        val c = normalize(candidateArtist)
        if (t.isBlank() || c.isBlank()) return 0

        if (t == c) return 100

        val tTokens = t.split(' ').filter { it.isNotBlank() }
        val cTokens = c.split(' ').filter { it.isNotBlank() }

        if (tTokens.toSet() == cTokens.toSet()) return 95

        val tNoArticle = stripLeadingArticle(tTokens)
        val cNoArticle = stripLeadingArticle(cTokens)
        if (tNoArticle.length >= 3 && tNoArticle == cNoArticle) return 92

        val minTokens = minOf(tTokens.size, cTokens.size)
        val maxTokens = maxOf(tTokens.size, cTokens.size)
        if (minTokens >= 2) {
            val tSet = tTokens.toSet()
            val cSet = cTokens.toSet()
            val isSubset = tSet.all { it in cSet } || cSet.all { it in tSet }
            if (isSubset && minTokens.toDouble() / maxTokens.toDouble() >= 0.65) {
                return 80
            }
        }

        return 0
    }

    private fun stripLeadingArticle(tokens: List<String>): String {
        val stripped = if (tokens.size > 1 && tokens.first() in LEADING_ARTICLES) {
            tokens.drop(1)
        } else {
            tokens
        }
        return stripped.joinToString(" ")
    }

    fun scoreTitleMatch(targetTitle: String, candidateTitle: String): Int {
        val targetForms = listOf(
            normalize(targetTitle),
            normalize(cleanTitleForSearch(targetTitle))
        ).filter { it.isNotBlank() }.distinct()

        val candidateForms = listOf(
            normalize(candidateTitle),
            normalize(cleanTitleForSearch(candidateTitle))
        ).filter { it.isNotBlank() }.distinct()

        var best = 0
        for (t in targetForms) {
            for (c in candidateForms) {
                best = maxOf(best, scoreNormalizedTitles(t, c))
                if (best == 100) return 100
            }
        }
        return best
    }

    private fun scoreNormalizedTitles(t: String, c: String): Int {
        if (t == c) return 100

        val minLen = minOf(t.length, c.length)
        val maxLen = maxOf(t.length, c.length)
        if (minLen >= 4 && minLen.toDouble() / maxLen.toDouble() >= 0.5) {
            if (t.contains(c) || c.contains(t)) return 85
        }

        val tTokens = t.split(' ').filter { it.isNotBlank() }.toSet()
        val cTokens = c.split(' ').filter { it.isNotBlank() }.toSet()
        if (tTokens.isEmpty() || cTokens.isEmpty()) return 0

        val shared = tTokens.intersect(cTokens).size
        val minT = minOf(tTokens.size, cTokens.size)
        val maxT = maxOf(tTokens.size, cTokens.size)
        if (shared.toDouble() / minT.toDouble() >= 0.70 && shared.toDouble() / maxT.toDouble() >= 0.50) {
            return 75
        }

        return 0
    }

    fun isValidArtistImageUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val trimmed = url.trim()
        if (trimmed.equals("null", ignoreCase = true)) return false
        if (!trimmed.startsWith("http://", ignoreCase = true) && !trimmed.startsWith("https://", ignoreCase = true)) {
            return false
        }
        if (trimmed.contains("/artist//")) return false
        if (trimmed.contains(EMPTY_MD5_HASH, ignoreCase = true)) return false
        return true
    }

    fun selectBestImageUrl(urls: List<String>): String? {
        return urls.firstOrNull { isValidArtistImageUrl(it) }?.trim()
    }

    fun selectBestTrackMatch(
        artistName: String,
        sample: TrackSample,
        candidates: List<DeezerTrackCandidate>
    ): VerifiedArtistMatch? {
        var best: VerifiedArtistMatch? = null
        val checkAlbum = !isGenericAlbum(sample.album)

        for (candidate in candidates) {
            val artistScore = scoreArtistMatch(artistName, candidate.artistName)
            if (artistScore < 80) continue

            val titleScore = scoreTitleMatch(sample.title, candidate.trackTitle)
            if (titleScore < 75) continue

            val imageUrl = selectBestImageUrl(candidate.pictureUrls)
            if (candidate.artistId <= 0L && imageUrl == null) continue

            var totalScore = artistScore + titleScore
            if (checkAlbum && scoreTitleMatch(sample.album, candidate.albumTitle) >= 75) {
                totalScore += 40
            }
            if (imageUrl != null) {
                totalScore += 15
            }

            if (best == null || totalScore > best.score) {
                best = VerifiedArtistMatch(
                    artistId = candidate.artistId,
                    artistName = candidate.artistName,
                    imageUrl = imageUrl,
                    score = totalScore
                )
            }
        }
        return best
    }

    fun selectBestAlbumMatch(
        artistName: String,
        albumTitle: String,
        candidates: List<DeezerAlbumCandidate>
    ): VerifiedArtistMatch? {
        if (isGenericAlbum(albumTitle)) return null
        var best: VerifiedArtistMatch? = null

        for (candidate in candidates) {
            val artistScore = scoreArtistMatch(artistName, candidate.artistName)
            if (artistScore < 80) continue

            val albumScore = scoreTitleMatch(albumTitle, candidate.albumTitle)
            if (albumScore < 75) continue

            val imageUrl = selectBestImageUrl(candidate.pictureUrls)
            if (candidate.artistId <= 0L && imageUrl == null) continue

            var totalScore = artistScore + albumScore
            if (imageUrl != null) {
                totalScore += 15
            }

            if (best == null || totalScore > best.score) {
                best = VerifiedArtistMatch(
                    artistId = candidate.artistId,
                    artistName = candidate.artistName,
                    imageUrl = imageUrl,
                    score = totalScore
                )
            }
        }
        return best
    }

    fun buildDownloadRequests(songs: List<Song>): List<ArtistDownloadRequest> {
        val catalog = ArtistParser.buildArtistCatalog(songs)
        val albumOwners = ArtistParser.computeAlbumOwners(songs)
        val requests = mutableListOf<ArtistDownloadRequest>()

        for (artist in catalog) {
            val displayName = artist.name
            if (isGenericArtist(displayName)) continue

            val profile = ArtistParser.resolveArtistProfile(displayName, songs)
            // Prioritize solo owned tracks with real album names so collaborations don't pollute queries
            val prioritizedSongs = profile.songs
                .filter { it.title.isNotBlank() }
                .sortedWith(
                    compareByDescending<Song> {
                        ArtistParser.sameArtist(ArtistParser.resolveSongOwner(it, albumOwners[it.album]), displayName)
                    }
                        .thenByDescending { ArtistParser.splitArtists(it.artist).size == 1 }
                        .thenByDescending { !isGenericAlbum(it.album) }
                        .thenBy { it.title.lowercase() }
                )

            val seenTitles = LinkedHashSet<String>()
            val sampleTracks = mutableListOf<TrackSample>()
            for (song in prioritizedSongs) {
                val key = normalize(cleanTitleForSearch(song.title))
                if (key.isNotBlank() && seenTitles.add(key)) {
                    sampleTracks.add(TrackSample(title = song.title.trim(), album = song.album.trim()))
                    if (sampleTracks.size >= 4) break
                }
            }

            // Use only albums owned solely by the artist (never shared/collaborative albums)
            val sampleAlbums = profile.ownedAlbums
                .map { it.title.trim() }
                .filter { !isGenericAlbum(it) }
                .distinctBy { normalize(cleanTitleForSearch(it)) }
                .take(3)

            if (sampleTracks.isNotEmpty() || sampleAlbums.isNotEmpty()) {
                requests.add(
                    ArtistDownloadRequest(
                        artistName = displayName,
                        sampleTracks = sampleTracks,
                        sampleAlbums = sampleAlbums
                    )
                )
            }
        }

        return requests.sortedBy { ArtistParser.canonicalArtistKey(it.artistName) }
    }
}

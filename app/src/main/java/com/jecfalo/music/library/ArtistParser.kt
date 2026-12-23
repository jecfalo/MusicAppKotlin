package com.jecfalo.music.library

import com.jecfalo.music.library.model.Album
import com.jecfalo.music.library.model.Artist
import com.jecfalo.music.library.model.Song
import java.text.Normalizer

data class ArtistProfile(
    val artistName: String,
    val songs: List<Song>,
    val ownedAlbums: List<Album>,
    val fallbackAlbumId: Long
)

object ArtistParser {

    private val SINGLE_ENTITY_EXCEPTIONS = listOf(
        "crosby, stills, nash & young",
        "crosby, stills & nash",
        "emerson, lake & palmer",
        "peter, paul and mary",
        "earth, wind & fire",
        "tyler, the creator",
        "ac/dc"
    )

    private val GENERIC_ARTIST_NAMES = setOf(
        "unknown",
        "<unknown>",
        "unknown artist",
        "various artists",
        "varios artistas",
        "va",
        "desconocido",
        "artista desconocido"
    )

    private val COMPILATION_TAG_NAMES = setOf("various artists", "varios artistas", "va")

    private val FEATURED_PARENS_REGEX = Regex(
        """[\(\[]\s*(?:feat\.?|ft\.?|featuring|con|with)\s+([^\)\]]+)[\)\]]""",
        RegexOption.IGNORE_CASE
    )

    private val SEPARATOR_REGEX = Regex(
        """\s*(?:;|,|/|\||•|\u0000)\s*|\s+(?:feat\.?|ft\.?|featuring|vs\.?|versus|con|with|x|×)\s+""",
        RegexOption.IGNORE_CASE
    )

    private val LEADING_DELIMS_REGEX = Regex("""^\s*(?:;|,|/|\||•|\u0000)+\s*""")
    private val LEADING_CONNECTOR_REGEX = Regex(
        """^(?:feat\.?|ft\.?|featuring|vs\.?|versus|con|with|x|×)\s+""",
        RegexOption.IGNORE_CASE
    )
    private val ACDC_REGEX = Regex("""\bac/dc\b""", RegexOption.IGNORE_CASE)
    private val DISPLAY_DELIMS_REGEX = Regex("""\s*(?:;|\u0000|\||/)\s*""")
    private val MULTI_SPACE_REGEX = Regex("""\s{2,}""")
    private val PRESERVED_TOKEN_REGEX = Regex("""__PRESERVED_(\d+)__""")

    /**
     * Canonical accent- and case-insensitive key for matching artist names
     * (e.g. "Pablo Alborán" and "Pablo Alboran" -> "pablo alboran").
     * Uses a zero-Regex ASCII fast path to avoid UI stalls on large libraries.
     */
    fun canonicalArtistKey(name: String): String {
        val len = name.length
        if (len == 0) return ""

        var start = 0
        while (start < len && name[start].isWhitespace()) start++
        var end = len
        while (end > start && name[end - 1].isWhitespace()) end--
        if (start >= end) return ""

        var hasNonAscii = false
        for (i in start until end) {
            if (name[i].code >= 128) {
                hasNonAscii = true
                break
            }
        }

        val source = if (hasNonAscii) {
            Normalizer.normalize(name.substring(start, end), Normalizer.Form.NFD)
        } else {
            name.substring(start, end)
        }

        val sb = StringBuilder(source.length)
        var lastWasSpace = false
        for (i in 0 until source.length) {
            val ch = source[i]
            if (hasNonAscii && ch.code >= 128 && Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) {
                continue
            }
            if (ch.isWhitespace()) {
                if (!lastWasSpace && sb.isNotEmpty()) {
                    sb.append(' ')
                    lastWasSpace = true
                }
            } else {
                sb.append(ch.lowercaseChar())
                lastWasSpace = false
            }
        }
        val outLen = sb.length
        if (outLen > 0 && sb[outLen - 1] == ' ') {
            sb.setLength(outLen - 1)
        }
        return sb.toString()
    }

    /**
     * Fast single-character index letter for alphabetical fast-scroll rails
     * (e.g. "Álvaro" -> "A").
     */
    fun firstIndexLetter(name: String): String? {
        for (i in 0 until name.length) {
            val ch = name[i]
            if (ch.isWhitespace()) continue
            if (ch.code < 128) {
                return ch.uppercaseChar().toString()
            }
            val decomposed = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)
            for (j in 0 until decomposed.length) {
                val dc = decomposed[j]
                if (dc.code < 128 || Character.getType(dc) != Character.NON_SPACING_MARK.toInt()) {
                    return dc.uppercaseChar().toString()
                }
            }
            return ch.uppercaseChar().toString()
        }
        return null
    }

    fun sameArtist(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        return canonicalArtistKey(a) == canonicalArtistKey(b)
    }

    private fun countDiacritics(text: String): Int {
        var hasNonAscii = false
        for (i in 0 until text.length) {
            if (text[i].code >= 128) {
                hasNonAscii = true
                break
            }
        }
        if (!hasNonAscii) return 0
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        var count = 0
        for (i in 0 until decomposed.length) {
            val ch = decomposed[i]
            if (ch.code >= 128 && Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) {
                count++
            }
        }
        return count
    }

    fun isGenericArtistName(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return true
        val lower = trimmed.lowercase()
        if (lower in GENERIC_ARTIST_NAMES) return true
        val key = canonicalArtistKey(trimmed)
        return key.isEmpty() || key in GENERIC_ARTIST_NAMES
    }

    fun splitArtists(rawArtist: String): List<String> {
        val trimmed = rawArtist.trim()
        if (trimmed.isEmpty()) return emptyList()

        val normalized = if (trimmed.indexOf('(') >= 0 || trimmed.indexOf('[') >= 0) {
            FEATURED_PARENS_REGEX.replace(trimmed) { match ->
                " feat. ${match.groupValues[1]} "
            }.trim()
        } else {
            trimmed
        }

        val lower = normalized.lowercase()
        val matchedException = SINGLE_ENTITY_EXCEPTIONS.firstOrNull { exc ->
            lower == exc || (
                lower.startsWith(exc) &&
                    normalized.length > exc.length &&
                    isBoundaryAfterException(normalized[exc.length])
                )
        }

        val parts = if (matchedException != null) {
            val head = normalized.substring(0, matchedException.length).trim()
            val tail = normalized.substring(matchedException.length)
                .replace(LEADING_DELIMS_REGEX, "")
                .trimStart()
                .replace(LEADING_CONNECTOR_REGEX, "")
                .trim()
            if (tail.isBlank()) listOf(head) else listOf(head) + splitPlain(tail)
        } else {
            splitPlain(normalized)
        }

        if (parts.size == 1) {
            val single = parts[0].trim()
            return if (single.isNotEmpty()) listOf(single) else emptyList()
        }

        val seen = HashSet<String>(parts.size * 2)
        val result = ArrayList<String>(parts.size)
        for (part in parts) {
            val cleaned = part.trim()
            if (cleaned.isNotEmpty() && seen.add(canonicalArtistKey(cleaned))) {
                result.add(cleaned)
            }
        }
        return result
    }

    private fun isBoundaryAfterException(ch: Char): Boolean {
        return ch.isWhitespace() || ch == ',' || ch == ';' || ch == '/' || ch == '|' || ch == '•' || ch == '(' || ch == '['
    }

    private fun splitPlain(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        return SEPARATOR_REGEX.split(text)
            .mapNotNull { it.trim().takeIf(String::isNotEmpty) }
    }

    fun extractPrincipalArtist(rawArtist: String): String {
        return splitArtists(rawArtist).firstOrNull()
            ?: rawArtist.trim().ifBlank { "Desconocido" }
    }

    fun formatArtistForDisplay(rawArtist: String): String {
        val trimmed = rawArtist.trim()
        if (trimmed.isEmpty()) return "Desconocido"

        // Fast path: most solo artists don't contain replacement delimiters or double spaces
        var needsRewrite = false
        var prevSpace = false
        for (i in 0 until trimmed.length) {
            val ch = trimmed[i]
            if (ch == ';' || ch == '\u0000' || ch == '|' || ch == '/') {
                needsRewrite = true
                break
            }
            if (ch == ' ') {
                if (prevSpace) {
                    needsRewrite = true
                    break
                }
                prevSpace = true
            } else {
                prevSpace = false
            }
        }
        if (!needsRewrite && !trimmed.endsWith(',')) {
            return trimmed
        }

        val preservedTokens = mutableListOf<String>()
        val protected = if (trimmed.contains('/')) {
            ACDC_REGEX.replace(trimmed) { match ->
                val tokenIndex = preservedTokens.size
                preservedTokens.add(match.value)
                "__PRESERVED_${tokenIndex}__"
            }
        } else {
            trimmed
        }

        val replaced = MULTI_SPACE_REGEX.replace(
            DISPLAY_DELIMS_REGEX.replace(protected, ", "),
            " "
        ).trim().trimEnd(',').trim()

        if (preservedTokens.isEmpty()) return replaced
        return PRESERVED_TOKEN_REGEX.replace(replaced) { match ->
            val idx = match.groupValues[1].toIntOrNull()
            if (idx != null && idx in preservedTokens.indices) preservedTokens[idx] else match.value
        }
    }

    private class ArtistTrackStats(
        val displayForms: MutableList<String> = mutableListOf(),
        var trackPresence: Int = 0,
        var primaryCount: Int = 0,
        var soloCount: Int = 0
    )

    /**
     * Resolves the sole owner of an album, or null if the album is a compilation
     * or a shared/collaborative album with no single owner.
     */
    fun resolveAlbumOwner(albumSongs: List<Song>): String? {
        if (albumSongs.isEmpty()) return null

        val tagged = albumSongs.mapNotNull { it.albumArtist.trim().takeIf { raw -> raw.isNotBlank() } }
        if (tagged.isNotEmpty()) {
            val nonGenericTagged = tagged.filter { !isGenericArtistName(it) }
            if (nonGenericTagged.isNotEmpty()) {
                val dominantRaw = mostFrequentPreservingCase(nonGenericTagged)
                val dominantKey = canonicalArtistKey(dominantRaw)
                val dominantCount = nonGenericTagged.count { canonicalArtistKey(it) == dominantKey }
                if (dominantCount * 2 < tagged.size) return null

                val parts = splitArtists(dominantRaw)
                if (parts.size != 1) return null
                val owner = parts.first()
                return owner.takeIf { !isGenericArtistName(it) }
            }
            if (tagged.size * 2 >= albumSongs.size) return null
        }

        if (albumSongs.size == 1) {
            val parts = splitArtists(albumSongs.first().artist).filter { !isGenericArtistName(it) }
            return if (parts.size == 1) parts.first() else null
        }

        val statsByArtist = linkedMapOf<String, ArtistTrackStats>()
        for (song in albumSongs) {
            val parts = splitArtists(song.artist).filter { !isGenericArtistName(it) }
            if (parts.isEmpty()) continue
            val isSolo = parts.size == 1
            parts.forEachIndexed { index, part ->
                val stats = statsByArtist.getOrPut(canonicalArtistKey(part)) { ArtistTrackStats() }
                stats.displayForms.add(part)
                stats.trackPresence++
                if (index == 0) stats.primaryCount++
                if (isSolo) stats.soloCount++
            }
        }

        val ranked = statsByArtist.values.sortedWith(
            compareByDescending<ArtistTrackStats> { it.trackPresence }
                .thenByDescending { it.soloCount }
                .thenByDescending { it.primaryCount }
        )
        val top = ranked.firstOrNull() ?: return null
        if (top.trackPresence * 2 <= albumSongs.size) return null
        if (ranked.size >= 2 && ranked[1].trackPresence * 2 > albumSongs.size && top.soloCount == 0) {
            return null
        }
        return mostFrequentPreservingCase(top.displayForms)
    }

    fun computeAlbumOwners(allSongs: List<Song>): Map<String, String?> {
        if (allSongs.isEmpty()) return emptyMap()
        val byAlbum = LinkedHashMap<String, MutableList<Song>>()
        for (song in allSongs) {
            byAlbum.getOrPut(song.album) { mutableListOf() }.add(song)
        }
        val owners = HashMap<String, String?>(byAlbum.size * 2)
        for ((albumTitle, albumSongs) in byAlbum) {
            owners[albumTitle] = resolveAlbumOwner(albumSongs)
        }
        return owners
    }

    fun resolveAlbumPrincipalArtist(albumSongs: List<Song>): String {
        if (albumSongs.isEmpty()) return ""

        val soleOwner = resolveAlbumOwner(albumSongs)
        if (soleOwner != null) return soleOwner

        val tagged = albumSongs.mapNotNull { it.albumArtist.trim().takeIf { raw -> raw.isNotBlank() } }
        val nonGenericTagged = tagged.filter { !isGenericArtistName(it) }
        if (nonGenericTagged.isNotEmpty()) {
            return formatArtistForDisplay(mostFrequentPreservingCase(nonGenericTagged))
        }
        val compilationTagCount = tagged.count { it.lowercase() in COMPILATION_TAG_NAMES }
        if (compilationTagCount * 2 >= albumSongs.size) {
            return "Varios artistas"
        }

        val trackPrincipals = albumSongs.map { extractPrincipalArtist(it.artist) }
        val nonGeneric = trackPrincipals.filter { !isGenericArtistName(it) }
        val pool = nonGeneric.ifEmpty { trackPrincipals }
        return mostFrequentPreservingCase(pool)
    }

    fun resolveSongOwner(song: Song, albumOwner: String? = null): String {
        if (albumOwner != null && !isGenericArtistName(albumOwner)) {
            return albumOwner
        }
        val rawAlbumArtist = song.albumArtist.trim()
        if (rawAlbumArtist.isNotBlank() && !isGenericArtistName(rawAlbumArtist)) {
            val parts = splitArtists(rawAlbumArtist)
            if (parts.size == 1 && !isGenericArtistName(parts.first())) {
                return parts.first()
            }
        }
        return extractPrincipalArtist(song.artist)
    }

    fun buildArtistCatalog(
        allSongs: List<Song>,
        minOwnedSongs: Int = 2,
        precomputedAlbumOwners: Map<String, String?>? = null
    ): List<Artist> {
        if (allSongs.isEmpty()) return emptyList()
        val albumOwners = precomputedAlbumOwners ?: computeAlbumOwners(allSongs)
        val ownedByArtist = linkedMapOf<String, MutableList<Song>>()
        val ownedDisplayForms = linkedMapOf<String, MutableList<String>>()
        val allSongsByParticipant = linkedMapOf<String, MutableSet<Long>>()
        val firstAlbumIdByTitle = HashMap<String, Long>()

        for (song in allSongs) {
            if (!firstAlbumIdByTitle.containsKey(song.album)) {
                firstAlbumIdByTitle[song.album] = song.albumId
            }
            val owner = resolveSongOwner(song, albumOwners[song.album])
            val ownerKey = canonicalArtistKey(owner)
            if (!isGenericArtistName(owner)) {
                ownedByArtist.getOrPut(ownerKey) { mutableListOf() }.add(song)
                ownedDisplayForms.getOrPut(ownerKey) { mutableListOf() }.add(owner)
                allSongsByParticipant.getOrPut(ownerKey) { HashSet() }.add(song.id)
            }
            val parts = splitArtists(song.artist)
            for (part in parts) {
                if (!isGenericArtistName(part)) {
                    allSongsByParticipant.getOrPut(canonicalArtistKey(part)) { HashSet() }.add(song.id)
                }
            }
        }

        // O(Albums) lookup map instead of O(Artists * Albums) nested scan
        val firstOwnedAlbumIdByArtistKey = HashMap<String, Long>(albumOwners.size * 2)
        for ((albumTitle, owner) in albumOwners) {
            if (owner != null && !isGenericArtistName(owner)) {
                val ownerKey = canonicalArtistKey(owner)
                if (!firstOwnedAlbumIdByArtistKey.containsKey(ownerKey)) {
                    firstAlbumIdByTitle[albumTitle]?.let { albumId ->
                        firstOwnedAlbumIdByArtistKey[ownerKey] = albumId
                    }
                }
            }
        }

        val catalogWithSortKeys = ArrayList<Pair<String, Artist>>(ownedByArtist.size)
        for ((ownerKey, ownedSongs) in ownedByArtist) {
            if (ownedSongs.size < minOwnedSongs) continue
            val displayName = mostFrequentPreservingCase(ownedDisplayForms[ownerKey].orEmpty())
            val fallbackAlbumId = firstOwnedAlbumIdByArtistKey[ownerKey] ?: ownedSongs.first().albumId
            val totalCount = allSongsByParticipant[ownerKey]?.size ?: ownedSongs.size
            catalogWithSortKeys.add(
                ownerKey to Artist(
                    name = displayName,
                    songCount = totalCount,
                    albumId = fallbackAlbumId
                )
            )
        }
        return catalogWithSortKeys
            .sortedBy { it.first }
            .map { it.second }
    }

    fun resolveArtistProfile(
        artistName: String,
        allSongs: List<Song>,
        precomputedAlbumOwners: Map<String, String?>? = null
    ): ArtistProfile {
        val targetKey = canonicalArtistKey(artistName)
        if (targetKey.isEmpty() || allSongs.isEmpty()) {
            return ArtistProfile(
                artistName = artistName,
                songs = emptyList(),
                ownedAlbums = emptyList(),
                fallbackAlbumId = 0L
            )
        }

        val albumOwners = precomputedAlbumOwners ?: computeAlbumOwners(allSongs)
        val matchedDisplayForms = mutableListOf<String>()
        val profileSongsWithKeys = mutableListOf<Pair<String, Song>>()
        var firstOwnedSongAlbumId: Long? = null

        for (song in allSongs) {
            val owner = resolveSongOwner(song, albumOwners[song.album])
            val isOwner = canonicalArtistKey(owner) == targetKey
            if (isOwner) {
                matchedDisplayForms.add(owner)
                if (firstOwnedSongAlbumId == null) {
                    firstOwnedSongAlbumId = song.albumId
                }
            }
            var participates = false
            for (part in splitArtists(song.artist)) {
                if (canonicalArtistKey(part) == targetKey) {
                    matchedDisplayForms.add(part)
                    participates = true
                }
            }
            if (isOwner || participates) {
                profileSongsWithKeys.add(canonicalArtistKey(song.title) to song)
            }
        }

        profileSongsWithKeys.sortBy { it.first }
        val profileSongs = profileSongsWithKeys.map { it.second }

        val canonicalDisplayName = if (matchedDisplayForms.isNotEmpty()) {
            mostFrequentPreservingCase(matchedDisplayForms)
        } else {
            artistName
        }

        val ownedAlbumSongs = LinkedHashMap<String, MutableList<Song>>()
        for (song in allSongs) {
            val owner = albumOwners[song.album] ?: continue
            if (canonicalArtistKey(owner) == targetKey) {
                ownedAlbumSongs.getOrPut(song.album) { mutableListOf() }.add(song)
            }
        }

        val ownedAlbums = ownedAlbumSongs.entries
            .map { (albumTitle, albumSongs) ->
                val album = Album(
                    title = albumTitle,
                    artist = canonicalDisplayName,
                    albumId = albumSongs.first().albumId,
                    year = albumSongs.firstOrNull { it.year > 0 }?.year ?: 0
                )
                canonicalArtistKey(albumTitle) to album
            }
            .sortedWith(
                compareByDescending<Pair<String, Album>> { it.second.year }
                    .thenBy { it.first }
            )
            .map { it.second }

        val fallbackAlbumId = ownedAlbums.firstOrNull()?.albumId
            ?: firstOwnedSongAlbumId
            ?: profileSongs.firstOrNull()?.albumId
            ?: 0L

        return ArtistProfile(
            artistName = canonicalDisplayName,
            songs = profileSongs,
            ownedAlbums = ownedAlbums,
            fallbackAlbumId = fallbackAlbumId
        )
    }

    fun isCollaboration(rawArtist: String, albumPrincipalArtist: String): Boolean {
        if (splitArtists(rawArtist).size > 1) return true
        if (albumPrincipalArtist.isBlank()) return false
        return !sameArtist(extractPrincipalArtist(rawArtist), albumPrincipalArtist)
    }

    private fun mostFrequentPreservingCase(candidates: List<String>): String {
        if (candidates.isEmpty()) return ""
        if (candidates.size == 1) return candidates[0]
        val grouped = linkedMapOf<String, MutableList<String>>()
        for (candidate in candidates) {
            grouped.getOrPut(canonicalArtistKey(candidate)) { mutableListOf() }.add(candidate)
        }
        val winningGroup = grouped.values.maxByOrNull { it.size } ?: return candidates.first()
        if (winningGroup.size == 1) return winningGroup[0]
        val counts = winningGroup.groupingBy { it }.eachCount()
        if (counts.size == 1) return counts.keys.first()
        return counts.entries.maxWithOrNull(
            compareBy<Map.Entry<String, Int>> { countDiacritics(it.key) > 0 }
                .thenBy { it.value }
                .thenBy { countDiacritics(it.key) }
        )?.key ?: winningGroup.first()
    }
}

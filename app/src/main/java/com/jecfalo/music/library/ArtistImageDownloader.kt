package com.jecfalo.music.library

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object ArtistImageDownloader {

    private const val VERIFIED_CACHE_MARKER = ".verified_v2"
    private const val MIN_VALID_IMAGE_BYTES = 1024
    private const val MAX_TRACK_PROBES = 3
    private const val MAX_ALBUM_PROBES = 2
    private const val API_PACE_DELAY_MS = 200L
    private const val QUOTA_BACKOFF_MS = 1200L
    private const val CONNECT_TIMEOUT_MS = 6000
    private const val READ_TIMEOUT_MS = 8000
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")
    private val MULTI_SPACE_REGEX = Regex("\\s+")

    fun artistImageFile(context: Context, artistName: String): File {
        val canonicalKey = ArtistParser.canonicalArtistKey(artistName).ifEmpty { artistName.lowercase() }
        val sanitized = canonicalKey
            .replace(NON_ALNUM_REGEX, "_")
            .trim('_')
            .take(40)
            .ifEmpty { "artist" }
        val hash = canonicalKey.hashCode().toUInt().toString(16)
        return File(File(context.filesDir, "artist_art"), "${sanitized}_$hash.jpg")
    }

    /**
     * Checks the canonical accent-insensitive artist image file first,
     * falling back to legacy hash filenames so previously downloaded photos survive updates.
     */
    fun findExistingArtistImageFile(context: Context, artistName: String): File? {
        val artistDir = File(context.filesDir, "artist_art")
        val canonicalName = artistImageFileName(artistName, useCanonical = true)
        if (LocalArtworkIndex.hasArtistArtFile(context, canonicalName)) {
            return File(artistDir, canonicalName)
        }

        val legacyName = artistImageFileName(artistName, useCanonical = false)
        if (legacyName != canonicalName && LocalArtworkIndex.hasArtistArtFile(context, legacyName)) {
            return File(artistDir, legacyName)
        }
        return null
    }

    private fun artistImageFileName(artistName: String, useCanonical: Boolean): String {
        val key = if (useCanonical) {
            ArtistParser.canonicalArtistKey(artistName).ifEmpty { artistName.lowercase() }
        } else {
            artistName.lowercase()
        }
        val sanitized = key
            .replace(NON_ALNUM_REGEX, "_")
            .trim('_')
            .take(40)
            .ifEmpty { "artist" }
        val hash = key.hashCode().toUInt().toString(16)
        return "${sanitized}_$hash.jpg"
    }

    suspend fun downloadMissingArtistImages(
        context: Context,
        requests: List<ArtistDownloadRequest>,
        onProgress: (Int, Int) -> Unit
    ) = withContext(Dispatchers.IO) {
        val artDir = File(context.filesDir, "artist_art")
        if (!artDir.exists()) artDir.mkdirs()

        // One-time migration: wipe legacy unverified images downloaded by name-only search
        val marker = File(artDir, VERIFIED_CACHE_MARKER)
        if (!marker.exists()) {
            artDir.listFiles()?.forEach { file ->
                if (file.isFile && (file.name.endsWith(".jpg") || file.name.endsWith(".tmp"))) {
                    file.delete()
                }
            }
            LocalArtworkIndex.clearArtistArt()
            marker.writeText("v2")
        }

        var processed = 0
        val total = requests.size

        for (request in requests) {
            val targetFile = artistImageFile(context, request.artistName)
            if (targetFile.exists() && targetFile.length() > MIN_VALID_IMAGE_BYTES) {
                processed++
                withContext(Dispatchers.Main) {
                    onProgress(processed, total)
                }
                continue
            }

            try {
                val imageUrl = resolveVerifiedArtistImageUrl(request)
                if (imageUrl != null && downloadImageAtomically(imageUrl, targetFile)) {
                    LocalArtworkIndex.registerArtistArt(targetFile.name)
                }
            } catch (_: Exception) {
                // Keep skipping on network/parse error so wrong images are never saved
            }

            processed++
            withContext(Dispatchers.Main) {
                onProgress(processed, total)
            }
            delay(API_PACE_DELAY_MS)
        }
    }

    private suspend fun resolveVerifiedArtistImageUrl(request: ArtistDownloadRequest): String? {
        // 1. Primary: verify artist via their actual songs in the user's library
        for (sample in request.sampleTracks.take(MAX_TRACK_PROBES)) {
            val cleanTitle = ArtistImageMatcher.cleanTitleForSearch(sample.title)
            if (cleanTitle.isBlank()) continue

            val safeArtist = sanitizeQueryToken(request.artistName)
            val safeTitle = sanitizeQueryToken(cleanTitle)
            val queries = listOf(
                "artist:\"$safeArtist\" track:\"$safeTitle\"",
                "$safeArtist $safeTitle"
            )

            for (rawQuery in queries) {
                val match = searchTrackAndMatch(request.artistName, sample, rawQuery)
                if (match != null) {
                    val resolvedUrl = match.imageUrl ?: fetchArtistPictureUrl(match.artistId)
                    if (ArtistImageMatcher.isValidArtistImageUrl(resolvedUrl)) {
                        return resolvedUrl
                    }
                }
                delay(API_PACE_DELAY_MS)
            }
        }

        // 2. Secondary: verify artist via their actual albums in the user's library
        for (albumTitle in request.sampleAlbums.take(MAX_ALBUM_PROBES)) {
            if (ArtistImageMatcher.isGenericAlbum(albumTitle)) continue
            val cleanAlbum = ArtistImageMatcher.cleanTitleForSearch(albumTitle)
            if (cleanAlbum.isBlank()) continue

            val safeArtist = sanitizeQueryToken(request.artistName)
            val safeAlbum = sanitizeQueryToken(cleanAlbum)
            val queries = listOf(
                "artist:\"$safeArtist\" album:\"$safeAlbum\"",
                "$safeArtist $safeAlbum"
            )

            for (rawQuery in queries) {
                val match = searchAlbumAndMatch(request.artistName, albumTitle, rawQuery)
                if (match != null) {
                    val resolvedUrl = match.imageUrl ?: fetchArtistPictureUrl(match.artistId)
                    if (ArtistImageMatcher.isValidArtistImageUrl(resolvedUrl)) {
                        return resolvedUrl
                    }
                }
                delay(API_PACE_DELAY_MS)
            }
        }

        // Never fall back to blind artist-name-only search
        return null
    }

    private suspend fun searchTrackAndMatch(
        artistName: String,
        sample: TrackSample,
        rawQuery: String
    ): VerifiedArtistMatch? {
        val encoded = URLEncoder.encode(rawQuery, "UTF-8")
        val json = fetchJson("https://api.deezer.com/search/track?q=$encoded&limit=10") ?: return null
        val data = json.optJSONArray("data") ?: return null
        val candidates = ArrayList<DeezerTrackCandidate>(data.length())

        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val artistObj = item.optJSONObject("artist") ?: continue
            val albumObj = item.optJSONObject("album")
            val pictureUrls = extractPictureUrls(artistObj)
            candidates.add(
                DeezerTrackCandidate(
                    trackTitle = item.optString("title"),
                    albumTitle = albumObj?.optString("title").orEmpty(),
                    artistId = artistObj.optLong("id", 0L),
                    artistName = artistObj.optString("name"),
                    pictureUrls = pictureUrls
                )
            )
        }

        return ArtistImageMatcher.selectBestTrackMatch(artistName, sample, candidates)
    }

    private suspend fun searchAlbumAndMatch(
        artistName: String,
        albumTitle: String,
        rawQuery: String
    ): VerifiedArtistMatch? {
        val encoded = URLEncoder.encode(rawQuery, "UTF-8")
        val json = fetchJson("https://api.deezer.com/search/album?q=$encoded&limit=10") ?: return null
        val data = json.optJSONArray("data") ?: return null
        val candidates = ArrayList<DeezerAlbumCandidate>(data.length())

        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val artistObj = item.optJSONObject("artist") ?: continue
            val pictureUrls = extractPictureUrls(artistObj)
            candidates.add(
                DeezerAlbumCandidate(
                    albumTitle = item.optString("title"),
                    artistId = artistObj.optLong("id", 0L),
                    artistName = artistObj.optString("name"),
                    pictureUrls = pictureUrls
                )
            )
        }

        return ArtistImageMatcher.selectBestAlbumMatch(artistName, albumTitle, candidates)
    }

    private suspend fun fetchArtistPictureUrl(artistId: Long): String? {
        if (artistId <= 0L) return null
        delay(API_PACE_DELAY_MS)
        val json = fetchJson("https://api.deezer.com/artist/$artistId") ?: return null
        return ArtistImageMatcher.selectBestImageUrl(extractPictureUrls(json))
    }

    private fun extractPictureUrls(artistObj: JSONObject): List<String> {
        return listOf(
            artistObj.optString("picture_xl"),
            artistObj.optString("picture_big"),
            artistObj.optString("picture_medium"),
            artistObj.optString("picture")
        )
    }

    private fun sanitizeQueryToken(value: String): String {
        return value.replace("\"", " ").replace(MULTI_SPACE_REGEX, " ").trim()
    }

    private suspend fun fetchJson(urlString: String): JSONObject? {
        for (attempt in 0..1) {
            val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
            }
            try {
                val code = connection.responseCode
                if (code == 429) {
                    if (attempt == 0) {
                        delay(QUOTA_BACKOFF_MS)
                        continue
                    }
                    return null
                }
                if (code != 200) return null
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val errorObj = json.optJSONObject("error")
                if (errorObj != null) {
                    if (errorObj.optInt("code") == 4 && attempt == 0) {
                        delay(QUOTA_BACKOFF_MS)
                        continue
                    }
                    return null
                }
                return json
            } catch (_: Exception) {
                return null
            } finally {
                connection.disconnect()
            }
        }
        return null
    }

    private fun downloadImageAtomically(imageUrl: String, targetFile: File): Boolean {
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
        val connection = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
        }
        try {
            if (connection.responseCode != 200) return false
            val bytes = connection.inputStream.use { it.readBytes() }
            if (bytes.size <= MIN_VALID_IMAGE_BYTES || !hasValidImageHeader(bytes)) {
                return false
            }
            FileOutputStream(tempFile).use { it.write(bytes) }
            if (targetFile.exists()) targetFile.delete()
            val renamed = tempFile.renameTo(targetFile)
            if (!renamed) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            return targetFile.exists() && targetFile.length() > MIN_VALID_IMAGE_BYTES
        } catch (_: Exception) {
            tempFile.delete()
            return false
        } finally {
            connection.disconnect()
        }
    }

    private fun hasValidImageHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        // JPEG: FF D8 FF
        if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()) {
            return true
        }
        // PNG: 89 50 4E 47
        if (bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()) {
            return true
        }
        // WebP: RIFF....WEBP
        if (bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        ) {
            return true
        }
        return false
    }
}

package com.jecfalo.music.lyrics

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

sealed class LyricsFetchResult {
    data class Found(val lyrics: String) : LyricsFetchResult()
    object NotFound : LyricsFetchResult()
    data class RateLimited(val retryAfterSeconds: Long? = null) : LyricsFetchResult()
    object NetworkError : LyricsFetchResult()
}

private data class HttpResponse(
    val code: Int,
    val body: String? = null,
    val retryAfterSeconds: Long? = null
)

object LrcApiClient {

    private const val USER_AGENT = "AuraMusicPlayer/8.0 (com.jecfalo.music)"
    private const val FALLBACK_SEARCH_DELAY_MS = 300L

    /**
     * Busca la letra sincronizada en lrclib.net reportando explícitamente límites de tasa (429/503)
     * para permitir pausas automáticas y evitar bloqueos de IP.
     */
    suspend fun fetchSyncedLyricsWithStatus(
        title: String,
        artist: String?,
        album: String?
    ): LyricsFetchResult = withContext(Dispatchers.IO) {
        try {
            // Primer intento: búsqueda exacta usando /api/get
            val getUrlBuilder = Uri.parse("https://lrclib.net/api/get").buildUpon()
                .appendQueryParameter("track_name", title)
            artist?.takeIf { it.isNotBlank() }?.let { getUrlBuilder.appendQueryParameter("artist_name", it) }
            album?.takeIf { it.isNotBlank() }?.let { getUrlBuilder.appendQueryParameter("album_name", it) }

            val getResp = makeHttpRequest(getUrlBuilder.build().toString())
            when (getResp.code) {
                429, 503 -> return@withContext LyricsFetchResult.RateLimited(getResp.retryAfterSeconds)
                200 -> {
                    val body = getResp.body
                    if (!body.isNullOrBlank()) {
                        val json = JSONObject(body)
                        if (json.has("syncedLyrics") && !json.isNull("syncedLyrics")) {
                            val lyrics = json.getString("syncedLyrics")
                            if (lyrics.isNotBlank()) return@withContext LyricsFetchResult.Found(lyrics)
                        }
                    }
                }
                0 -> return@withContext LyricsFetchResult.NetworkError
            }

            // Breve pausa antes del fallback para no duplicar tráfico instantáneamente
            delay(FALLBACK_SEARCH_DELAY_MS)

            // Segundo intento: búsqueda difusa usando /api/search
            val searchUrlBuilder = Uri.parse("https://lrclib.net/api/search").buildUpon()
            val query = listOfNotNull(
                title.takeIf { it.isNotBlank() },
                artist?.takeIf { it.isNotBlank() }
            ).joinToString(" ")
            searchUrlBuilder.appendQueryParameter("q", query)

            val searchResp = makeHttpRequest(searchUrlBuilder.build().toString())
            when (searchResp.code) {
                429, 503 -> return@withContext LyricsFetchResult.RateLimited(searchResp.retryAfterSeconds)
                200 -> {
                    val body = searchResp.body
                    if (!body.isNullOrBlank()) {
                        val jsonArray = JSONArray(body)
                        for (i in 0 until jsonArray.length()) {
                            val track = jsonArray.getJSONObject(i)
                            if (track.has("syncedLyrics") && !track.isNull("syncedLyrics")) {
                                val lyrics = track.getString("syncedLyrics")
                                if (lyrics.isNotBlank()) return@withContext LyricsFetchResult.Found(lyrics)
                            }
                        }
                    }
                    return@withContext LyricsFetchResult.NotFound
                }
                0 -> return@withContext LyricsFetchResult.NetworkError
                else -> return@withContext LyricsFetchResult.NotFound
            }
        } catch (_: Exception) {
            LyricsFetchResult.NetworkError
        }
    }

    /**
     * Busca la letra de una canción en lrclib.net y devuelve la letra sincronizada si existe.
     * No expone información personal del usuario, solo el nombre de la pista, artista y álbum.
     */
    suspend fun fetchSyncedLyrics(title: String, artist: String?, album: String?): String? {
        return when (val result = fetchSyncedLyricsWithStatus(title, artist, album)) {
            is LyricsFetchResult.Found -> result.lyrics
            else -> null
        }
    }

    suspend fun fetchBestLyrics(title: String, artist: String?, album: String?): String? = withContext(Dispatchers.IO) {
        try {
            val getUrlBuilder = Uri.parse("https://lrclib.net/api/get").buildUpon()
                .appendQueryParameter("track_name", title)

            artist?.takeIf { it.isNotBlank() }?.let { getUrlBuilder.appendQueryParameter("artist_name", it) }
            album?.takeIf { it.isNotBlank() }?.let { getUrlBuilder.appendQueryParameter("album_name", it) }

            val getResp = makeHttpRequest(getUrlBuilder.build().toString())
            if (getResp.code == 429 || getResp.code == 503) return@withContext null
            if (getResp.code == 200 && !getResp.body.isNullOrBlank()) {
                val json = JSONObject(getResp.body)
                extractLyrics(json)?.let { return@withContext it }
            }

            delay(FALLBACK_SEARCH_DELAY_MS)

            val searchUrlBuilder = Uri.parse("https://lrclib.net/api/search").buildUpon()
            val query = listOfNotNull(
                title.takeIf { it.isNotBlank() },
                artist?.takeIf { it.isNotBlank() }
            ).joinToString(" ")
            searchUrlBuilder.appendQueryParameter("q", query)

            val searchResp = makeHttpRequest(searchUrlBuilder.build().toString())
            if (searchResp.code == 200 && !searchResp.body.isNullOrBlank()) {
                val jsonArray = JSONArray(searchResp.body)
                var plainFallback: String? = null
                for (i in 0 until jsonArray.length()) {
                    val track = jsonArray.getJSONObject(i)
                    if (track.has("syncedLyrics") && !track.isNull("syncedLyrics")) {
                        val synced = track.getString("syncedLyrics")
                        if (synced.isNotBlank()) return@withContext synced
                    }
                    if (plainFallback == null && track.has("plainLyrics") && !track.isNull("plainLyrics")) {
                        val plain = track.getString("plainLyrics")
                        if (plain.isNotBlank()) plainFallback = plain
                    }
                }
                if (plainFallback != null) return@withContext plainFallback
            }

            null
        } catch (_: Exception) {
            null
        }
    }

    private fun extractLyrics(json: JSONObject): String? {
        if (json.has("syncedLyrics") && !json.isNull("syncedLyrics")) {
            val synced = json.getString("syncedLyrics")
            if (synced.isNotBlank()) return synced
        }
        if (json.has("plainLyrics") && !json.isNull("plainLyrics")) {
            val plain = json.getString("plainLyrics")
            if (plain.isNotBlank()) return plain
        }
        return null
    }

    private fun makeHttpRequest(urlString: String): HttpResponse {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(urlString)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", USER_AGENT)
                connectTimeout = 6000
                readTimeout = 6000
            }

            val code = connection.responseCode
            val retryAfter = connection.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
            if (code == 200) {
                val body = BufferedReader(InputStreamReader(connection.inputStream)).use { it.readText() }
                HttpResponse(code = code, body = body, retryAfterSeconds = retryAfter)
            } else {
                HttpResponse(code = code, body = null, retryAfterSeconds = retryAfter)
            }
        } catch (_: Exception) {
            HttpResponse(code = 0)
        } finally {
            connection?.disconnect()
        }
    }
}

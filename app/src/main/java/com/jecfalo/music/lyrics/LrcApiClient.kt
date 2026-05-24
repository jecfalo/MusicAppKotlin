package com.jecfalo.music.lyrics

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

object LrcApiClient {

    /**
     * Busca la letra de una canción en lrclib.net y devuelve la letra sincronizada si existe.
     * No expone información personal del usuario, solo el nombre de la pista, artista y álbum.
     */
    suspend fun fetchSyncedLyrics(title: String, artist: String?, album: String?): String? = withContext(Dispatchers.IO) {
        try {
            // Primer intento: búsqueda exacta usando /api/get
            val getUrlBuilder = Uri.parse("https://lrclib.net/api/get").buildUpon()
                .appendQueryParameter("track_name", title)
            
            artist?.let { getUrlBuilder.appendQueryParameter("artist_name", it) }
            album?.let { getUrlBuilder.appendQueryParameter("album_name", it) }

            val getResult = makeHttpRequest(getUrlBuilder.build().toString())
            if (getResult != null) {
                val json = JSONObject(getResult)
                if (json.has("syncedLyrics") && !json.isNull("syncedLyrics")) {
                    val lyrics = json.getString("syncedLyrics")
                    if (lyrics.isNotBlank()) return@withContext lyrics
                }
            }

            // Segundo intento: búsqueda difusa usando /api/search
            val searchUrlBuilder = Uri.parse("https://lrclib.net/api/search").buildUpon()
            val query = listOfNotNull(title, artist).joinToString(" ")
            searchUrlBuilder.appendQueryParameter("q", query)

            val searchResult = makeHttpRequest(searchUrlBuilder.build().toString())
            if (searchResult != null) {
                val jsonArray = JSONArray(searchResult)
                for (i in 0 until jsonArray.length()) {
                    val track = jsonArray.getJSONObject(i)
                    if (track.has("syncedLyrics") && !track.isNull("syncedLyrics")) {
                        val lyrics = track.getString("syncedLyrics")
                        if (lyrics.isNotBlank()) return@withContext lyrics
                    }
                }
            }

            return@withContext null
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun makeHttpRequest(urlString: String): String? {
        var connection: HttpURLConnection? = null
        try {
            val url = URL(urlString)
            connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            // Es buena práctica usar un User-Agent en APIs públicas
            connection.setRequestProperty("User-Agent", "JecfaloMusicPlayer/1.0 (jecfalo@music.app)")
            connection.connectTimeout = 5000
            connection.readTimeout = 5000

            if (connection.responseCode == 200) {
                val inputStream = connection.inputStream
                val reader = BufferedReader(InputStreamReader(inputStream))
                val response = StringBuilder()
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    response.append(line)
                }
                return response.toString()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            connection?.disconnect()
        }
        return null
    }
}

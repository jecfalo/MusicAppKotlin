package com.jecfalo.music.library

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object AlbumArtDownloader {

    suspend fun downloadMissingCovers(
        context: Context,
        albums: List<com.jecfalo.music.library.model.Album>,
        songs: List<com.jecfalo.music.library.model.Song>,
        onProgress: (Int, Int) -> Unit
    ) = withContext(Dispatchers.IO) {
        val artDir = File(context.filesDir, "album_art")
        if (!artDir.exists()) artDir.mkdirs()

        var downloadedCount = 0
        var totalProcessed = 0

        for (album in albums) {
            val localFile = File(artDir, "${album.albumId}.jpg")
            if (localFile.exists()) {
                totalProcessed++
                onProgress(totalProcessed, albums.size)
                continue
            }

            try {
                // Search iTunes API
                val term = URLEncoder.encode("${album.artist} ${album.title}", "UTF-8")
                val url = URL("https://itunes.apple.com/search?term=$term&entity=album&limit=1")
                val connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = 5000
                connection.readTimeout = 5000

                if (connection.responseCode == 200) {
                    val response = connection.inputStream.bufferedReader().readText()
                    val json = JSONObject(response)
                    val results = json.getJSONArray("results")
                    
                    if (results.length() > 0) {
                        val albumObj = results.getJSONObject(0)
                        val artworkUrl100 = albumObj.getString("artworkUrl100")
                        val highResUrl = artworkUrl100.replace("100x100bb", "1000x1000bb")
                        
                        // Download the image
                        val imgUrl = URL(highResUrl)
                        val imgConn = imgUrl.openConnection() as HttpURLConnection
                        imgConn.connectTimeout = 10000
                        imgConn.readTimeout = 10000
                        
                        if (imgConn.responseCode == 200) {
                            val inStream = imgConn.inputStream
                            val outStream = FileOutputStream(localFile)
                            inStream.copyTo(outStream)
                            inStream.close()
                            outStream.close()
                            
                            // Embed into FLACs
                            try {
                                val artworkData = localFile.readBytes()
                                val artwork = org.jaudiotagger.tag.images.AndroidArtwork()
                                artwork.binaryData = artworkData
                                artwork.mimeType = "image/jpeg"
                                artwork.pictureType = org.jaudiotagger.tag.reference.PictureTypes.DEFAULT_ID
                                artwork.description = ""
                                
                                val albumSongs = songs.filter { it.albumId == album.albumId }
                                for (song in albumSongs) {
                                    val f = File(song.dataPath)
                                    if (f.exists() && f.canWrite()) {
                                        val audioFile = org.jaudiotagger.audio.AudioFileIO.read(f)
                                        val tag = audioFile.tagOrCreateAndSetDefault
                                        tag.deleteArtworkField()
                                        tag.setField(artwork)
                                        audioFile.commit()
                                    }
                                }
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                            downloadedCount++
                        }
                        imgConn.disconnect()
                    }
                }
                connection.disconnect()
            } catch (e: Exception) {
                e.printStackTrace()
            }

            totalProcessed++
            withContext(Dispatchers.Main) {
                onProgress(totalProcessed, albums.size)
            }
            
            kotlinx.coroutines.delay(500)
        }
    }
}

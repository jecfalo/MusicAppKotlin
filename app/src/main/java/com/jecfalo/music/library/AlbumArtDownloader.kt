package com.jecfalo.music.library

import android.content.ContentUris
import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Size
import com.jecfalo.music.library.model.Album
import com.jecfalo.music.library.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object AlbumArtDownloader {

    suspend fun downloadMissingCovers(
        context: Context,
        albums: List<Album>,
        songs: List<Song>,
        onProgress: (Int, Int) -> Unit
    ) = withContext(Dispatchers.IO) {
        val artDir = File(context.filesDir, "album_art")
        if (!artDir.exists()) artDir.mkdirs()

        val songsByAlbumId = songs.groupBy { it.albumId }
        var totalProcessed = 0

        for (album in albums) {
            val localFile = File(artDir, "${album.albumId}.jpg")
            val albumSongs = songsByAlbumId[album.albumId].orEmpty()

            if (hasExistingArtwork(context, album, albumSongs, localFile)) {
                totalProcessed++
                withContext(Dispatchers.Main) {
                    onProgress(totalProcessed, albums.size)
                }
                continue
            }

            val tempFile = File(artDir, "${album.albumId}.jpg.tmp")
            var connection: HttpURLConnection? = null
            var imgConn: HttpURLConnection? = null

            try {
                val term = URLEncoder.encode("${album.artist} ${album.title}", "UTF-8")
                val url = URL("https://itunes.apple.com/search?term=$term&entity=album&limit=1")
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 5000
                    readTimeout = 5000
                }

                if (connection.responseCode == 200) {
                    val response = connection.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(response)
                    val results = json.getJSONArray("results")

                    if (results.length() > 0) {
                        val albumObj = results.getJSONObject(0)
                        val artworkUrl100 = albumObj.getString("artworkUrl100")
                        val highResUrl = artworkUrl100.replace("100x100bb", "1000x1000bb")

                        val imgUrl = URL(highResUrl)
                        imgConn = (imgUrl.openConnection() as HttpURLConnection).apply {
                            connectTimeout = 10000
                            readTimeout = 10000
                        }

                        if (imgConn.responseCode == 200) {
                            val artworkData = imgConn.inputStream.use { it.readBytes() }
                            if (isValidImageBytes(artworkData)) {
                                tempFile.writeBytes(artworkData)
                                if (!tempFile.renameTo(localFile)) {
                                    tempFile.copyTo(localFile, overwrite = true)
                                    tempFile.delete()
                                }
                                LocalArtworkIndex.registerAlbumArt(localFile.name)

                                // Solo embeber en pistas del álbum que aún no tengan carátula
                                embedArtworkIntoMissingTracks(albumSongs, artworkData)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                if (tempFile.exists()) {
                    tempFile.delete()
                }
                imgConn?.disconnect()
                connection?.disconnect()
            }

            totalProcessed++
            withContext(Dispatchers.Main) {
                onProgress(totalProcessed, albums.size)
            }

            kotlinx.coroutines.delay(500)
        }
    }

    private fun hasExistingArtwork(
        context: Context,
        album: Album,
        albumSongs: List<Song>,
        localFile: File
    ): Boolean {
        if (hasValidLocalImage(localFile)) return true
        if (hasValidMediaStoreAlbumArt(context, album.albumId)) return true
        return hasEmbeddedOrFolderArtwork(context, albumSongs)
    }

    private fun hasValidLocalImage(file: File): Boolean {
        if (!file.exists() || file.length() <= 0L) return false
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            opts.outWidth > 0 && opts.outHeight > 0
        } catch (_: Exception) {
            false
        }
    }

    private fun hasValidMediaStoreAlbumArt(context: Context, albumId: Long): Boolean {
        if (albumId <= 0L) return false
        val uri = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeStream(input, null, opts)
                opts.outWidth > 0 && opts.outHeight > 0
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    private fun hasEmbeddedOrFolderArtwork(context: Context, albumSongs: List<Song>): Boolean {
        for (song in albumSongs) {
            val retriever = MediaMetadataRetriever()
            try {
                val configured = try {
                    retriever.setDataSource(context, song.contentUri)
                    true
                } catch (_: Exception) {
                    if (song.dataPath.isNotBlank() && File(song.dataPath).exists()) {
                        retriever.setDataSource(song.dataPath)
                        true
                    } else {
                        false
                    }
                }
                if (configured && retriever.embeddedPicture?.isNotEmpty() == true) {
                    return true
                }
            } catch (_: Exception) {
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }

            try {
                val thumb = context.contentResolver.loadThumbnail(song.contentUri, Size(128, 128), null)
                val valid = thumb.width > 0 && thumb.height > 0
                thumb.recycle()
                if (valid) return true
            } catch (_: Exception) {
            }

            if (song.dataPath.isNotBlank()) {
                val file = File(song.dataPath)
                if (file.exists() && file.canRead()) {
                    try {
                        com.jecfalo.music.AuraApplication.ensureJaudiotaggerConfigured()
                        val audioFile = org.jaudiotagger.audio.AudioFileIO.read(file)
                        val existing = audioFile?.tag?.artworkList
                        if (!existing.isNullOrEmpty() && existing.any { it.binaryData != null && it.binaryData.isNotEmpty() }) {
                            return true
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }
        return false
    }

    private fun isValidImageBytes(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return false
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            opts.outWidth > 0 && opts.outHeight > 0
        } catch (_: Exception) {
            false
        }
    }

    private fun embedArtworkIntoMissingTracks(albumSongs: List<Song>, artworkData: ByteArray) {
        try {
            com.jecfalo.music.AuraApplication.ensureJaudiotaggerConfigured()
            val artwork = org.jaudiotagger.tag.images.AndroidArtwork().apply {
                binaryData = artworkData
                mimeType = "image/jpeg"
                pictureType = org.jaudiotagger.tag.reference.PictureTypes.DEFAULT_ID
                description = ""
            }

            for (song in albumSongs) {
                val file = File(song.dataPath)
                if (file.exists() && file.canWrite()) {
                    try {
                        com.jecfalo.music.AuraApplication.ensureJaudiotaggerConfigured()
                        val audioFile = org.jaudiotagger.audio.AudioFileIO.read(file)
                        val tag = audioFile.tagOrCreateAndSetDefault
                        val existingArt = tag.artworkList
                        val hasTrackArtwork = !existingArt.isNullOrEmpty() &&
                            existingArt.any { it.binaryData != null && it.binaryData.isNotEmpty() }
                        if (!hasTrackArtwork) {
                            tag.setField(artwork)
                            audioFile.commit()
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}

package com.jecfalo.music.library

import android.content.Context
import android.provider.MediaStore
import com.jecfalo.music.library.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MediaStoreScanner(private val context: Context) {

    suspend fun scanLocalAudioFiles(): List<Song> = withContext(Dispatchers.IO) {
        val songs = mutableListOf<Song>()
        val contentResolver = context.contentResolver

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.ALBUM_ARTIST,
            MediaStore.Audio.Media.DATE_ADDED
        )

        // Filter for FLAC and MP3 explicitly
        val selection = "${MediaStore.Audio.Media.MIME_TYPE} IN (?, ?, ?, ?)"
        val selectionArgs = arrayOf("audio/flac", "audio/mpeg", "audio/mp3", "audio/x-mpeg")
        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

        val cursor = contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            sortOrder
        )

        cursor?.use {
            val idColumn = it.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleColumn = it.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistColumn = it.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumColumn = it.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdColumn = it.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durationColumn = it.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val dataColumn = it.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            val mimeTypeColumn = it.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val yearColumn = it.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
            val trackColumn = it.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val albumArtistColumn = it.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST)
            val dateAddedColumn = it.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)

            while (it.moveToNext()) {
                val id = it.getLong(idColumn)
                val title = it.getString(titleColumn) ?: "Unknown"
                val artist = it.getString(artistColumn) ?: "Unknown"
                val album = it.getString(albumColumn) ?: "Unknown"
                val albumId = it.getLong(albumIdColumn)
                val duration = it.getLong(durationColumn)
                val dataPath = it.getString(dataColumn)
                val mimeType = it.getString(mimeTypeColumn) ?: ""
                val year = it.getInt(yearColumn)
                val trackNumber = it.getInt(trackColumn)
                val albumArtist = if (albumArtistColumn >= 0) it.getString(albumArtistColumn) ?: "" else ""
                val dateAddedSec = if (dateAddedColumn >= 0) it.getLong(dateAddedColumn) else 0L
                
                val isFlac = mimeType.contains("flac", ignoreCase = true) || (dataPath?.endsWith(".flac", ignoreCase = true) == true)

                songs.add(
                    Song(
                        id = id,
                        title = title,
                        artist = artist,
                        album = album,
                        albumId = albumId,
                        durationMs = duration,
                        dataPath = dataPath ?: "",
                        isHiRes = isFlac,
                        isFavorite = false,
                        year = year,
                        trackNumber = trackNumber,
                        albumArtist = albumArtist,
                        dateAddedSec = dateAddedSec
                    )
                )
            }
        }
        
        songs
    }
}

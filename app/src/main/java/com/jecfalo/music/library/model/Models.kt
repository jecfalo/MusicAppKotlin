package com.jecfalo.music.library.model

import android.content.ContentUris
import android.net.Uri

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val dataPath: String,
    val albumId: Long = 0,
    val isHiRes: Boolean = false,
    val isFavorite: Boolean = false,
    val year: Int = 0,
    val trackNumber: Int = 0,
    val albumArtist: String = "",
    val dateAddedSec: Long = 0L
) {
    val albumArtUri: Uri
        get() = ContentUris.withAppendedId(
            Uri.parse("content://media/external/audio/albumart"),
            albumId
        )
    
    val contentUri: Uri
        get() = ContentUris.withAppendedId(
            android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            id
        )
}

data class Artist(
    val name: String,
    val songCount: Int,
    val albumId: Long = 0
)

data class Album(
    val title: String,
    val artist: String,
    val albumId: Long = 0,
    val coverUri: String? = null,
    val year: Int = 0
)

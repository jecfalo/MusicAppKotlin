package com.jecfalo.music.library.model

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import com.jecfalo.music.library.ArtistImageDownloader
import com.jecfalo.music.library.LocalArtworkIndex
import java.io.File

fun Song.getArtModel(context: Context): Any {
    return if (LocalArtworkIndex.hasAlbumArt(context, albumId)) {
        File(context.filesDir, "album_art/$albumId.jpg")
    } else {
        albumArtUri
    }
}

fun Album.getArtModel(context: Context): Any {
    return when {
        LocalArtworkIndex.hasAlbumArt(context, albumId) -> File(context.filesDir, "album_art/$albumId.jpg")
        !coverUri.isNullOrBlank() -> coverUri
        else -> ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)
    }
}

fun Artist.getArtModel(context: Context): Any {
    val artistFile = ArtistImageDownloader.findExistingArtistImageFile(context, name)
    if (artistFile != null) return artistFile

    val albumFile = File(context.filesDir, "album_art/$albumId.jpg")
    return if (albumFile.exists()) {
        albumFile
    } else {
        ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)
    }
}

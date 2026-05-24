package com.jecfalo.music.library.model

import android.content.Context
import java.io.File

fun Song.getArtModel(context: Context): Any {
    val localFile = File(context.filesDir, "album_art/$albumId.jpg")
    return if (localFile.exists()) localFile else albumArtUri
}

fun Album.getArtModel(context: Context): Any {
    val localFile = File(context.filesDir, "album_art/$albumId.jpg")
    return if (localFile.exists()) localFile else (coverUri ?: "")
}

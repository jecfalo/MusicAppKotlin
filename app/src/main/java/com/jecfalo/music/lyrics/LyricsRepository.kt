package com.jecfalo.music.lyrics

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class LyricsRepository(context: Context) {
    private val lyricsDir = File(context.filesDir, "lyrics")

    init {
        if (!lyricsDir.exists()) {
            lyricsDir.mkdirs()
        }
    }

    suspend fun saveLyrics(songId: Long, lyricsText: String) = withContext(Dispatchers.IO) {
        try {
            val file = File(lyricsDir, "$songId.lrc")
            file.writeText(lyricsText)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun getLyrics(songId: Long): String? = withContext(Dispatchers.IO) {
        try {
            val file = File(lyricsDir, "$songId.lrc")
            if (file.exists()) {
                file.readText()
            } else {
                null
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
    
    fun hasLyrics(songId: Long): Boolean {
        return File(lyricsDir, "$songId.lrc").exists()
    }
}

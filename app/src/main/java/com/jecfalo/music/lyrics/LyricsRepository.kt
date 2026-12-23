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
        val file = File(lyricsDir, "$songId.lrc")
        return file.exists() && file.length() > 0L
    }

    suspend fun getDownloadedLyricSongIds(): Set<Long> = withContext(Dispatchers.IO) {
        val result = HashSet<Long>()
        try {
            val files = lyricsDir.listFiles { file ->
                file.isFile && file.extension.equals("lrc", ignoreCase = true) && file.length() > 0L
            } ?: return@withContext emptySet()
            for (file in files) {
                val songId = file.nameWithoutExtension.toLongOrNull() ?: continue
                result.add(songId)
            }
        } catch (_: Exception) {
        }
        result
    }

    suspend fun loadSearchableLyricsIndex(): Map<Long, String> = withContext(Dispatchers.IO) {
        val index = HashMap<Long, String>()
        try {
            val files = lyricsDir.listFiles { file -> file.isFile && file.extension.equals("lrc", ignoreCase = true) }
                ?: return@withContext emptyMap()
            for (file in files) {
                val songId = file.nameWithoutExtension.toLongOrNull() ?: continue
                try {
                    val stripped = LyricsSearchHelper.stripLrcForSearch(file.readText())
                    if (stripped.isNotEmpty()) {
                        index[songId] = stripped
                    }
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        }
        index
    }

    suspend fun deleteLyrics(songId: Long) = withContext(Dispatchers.IO) {
        try {
            val file = File(lyricsDir, "$songId.lrc")
            if (file.exists()) {
                file.delete()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}

package com.jecfalo.music.library

import android.content.Context
import java.io.File

/**
 * Thread-safe in-memory filename index for `filesDir/album_art` and `filesDir/artist_art`.
 * Eliminates synchronous `File.exists()` disk stat calls on the main thread during list scrolling.
 */
object LocalArtworkIndex {
    private val lock = Any()

    @Volatile
    private var albumArtFiles: Set<String>? = null

    @Volatile
    private var artistArtFiles: Set<String>? = null

    fun warmUp(context: Context) {
        warmUpDirs(
            albumArtDir = File(context.filesDir, "album_art"),
            artistArtDir = File(context.filesDir, "artist_art")
        )
    }

    internal fun warmUpDirs(albumArtDir: File, artistArtDir: File) {
        val albumNames = listFileNames(albumArtDir)
        val artistNames = listFileNames(artistArtDir)
        synchronized(lock) {
            albumArtFiles = albumNames
            artistArtFiles = artistNames
        }
    }

    fun albumArtSnapshot(context: Context): Set<String> {
        return albumArtSnapshot(File(context.filesDir, "album_art"))
    }

    internal fun albumArtSnapshot(albumArtDir: File): Set<String> {
        albumArtFiles?.let { return it }
        val loaded = listFileNames(albumArtDir)
        synchronized(lock) {
            albumArtFiles?.let { return it }
            albumArtFiles = loaded
            return loaded
        }
    }

    fun artistArtSnapshot(context: Context): Set<String> {
        return artistArtSnapshot(File(context.filesDir, "artist_art"))
    }

    internal fun artistArtSnapshot(artistArtDir: File): Set<String> {
        artistArtFiles?.let { return it }
        val loaded = listFileNames(artistArtDir)
        synchronized(lock) {
            artistArtFiles?.let { return it }
            artistArtFiles = loaded
            return loaded
        }
    }

    fun hasAlbumArt(context: Context, albumId: Long): Boolean {
        return albumArtSnapshot(context).contains("$albumId.jpg")
    }

    fun hasArtistArtFile(context: Context, fileName: String): Boolean {
        return artistArtSnapshot(context).contains(fileName)
    }

    fun registerAlbumArt(fileName: String) {
        synchronized(lock) {
            val current = albumArtFiles ?: return
            if (fileName !in current) {
                albumArtFiles = current + fileName
            }
        }
    }

    fun registerArtistArt(fileName: String) {
        synchronized(lock) {
            val current = artistArtFiles ?: return
            if (fileName !in current) {
                artistArtFiles = current + fileName
            }
        }
    }

    fun clearArtistArt() {
        synchronized(lock) {
            artistArtFiles = emptySet()
        }
    }

    internal fun resetForTests() {
        synchronized(lock) {
            albumArtFiles = null
            artistArtFiles = null
        }
    }

    private fun listFileNames(dir: File): Set<String> {
        if (!dir.isDirectory) return emptySet()
        val names = dir.list() ?: return emptySet()
        if (names.isEmpty()) return emptySet()
        val set = HashSet<String>(names.size * 2)
        for (name in names) {
            set.add(name)
        }
        return set
    }
}

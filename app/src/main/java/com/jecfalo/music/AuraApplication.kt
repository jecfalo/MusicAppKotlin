package com.jecfalo.music

import android.app.Application
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.jecfalo.music.library.LocalArtworkIndex
import com.jecfalo.music.player.clearAlbumPaletteCaches
import org.jaudiotagger.tag.TagOptionSingleton
import java.io.File

class AuraApplication : Application(), ImageLoaderFactory {

    @Volatile
    private var appImageLoader: ImageLoader? = null

    override fun onCreate() {
        super.onCreate()
        // Pre-indexar portadas locales en segundo plano para evitar stat() en el hilo principal
        Thread({ LocalArtworkIndex.warmUp(this) }, "artwork-index-warmup").apply {
            isDaemon = true
            start()
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizeBytes(12 * 1024 * 1024)
                    .weakReferencesEnabled(false)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache"))
                    .maxSizeBytes(24L * 1024L * 1024L)
                    .build()
            }
            .allowRgb565(true)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .respectCacheHeaders(false)
            .build()
            .also { appImageLoader = it }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            trimUiCaches()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        trimUiCaches()
    }

    fun trimUiCaches() {
        appImageLoader?.memoryCache?.clear()
        clearAlbumPaletteCaches()
    }

    companion object {
        @Volatile
        private var isJaudiotaggerConfigured = false

        fun ensureJaudiotaggerConfigured() {
            if (!isJaudiotaggerConfigured) {
                synchronized(this) {
                    if (!isJaudiotaggerConfigured) {
                        TagOptionSingleton.getInstance().isAndroid = true
                        isJaudiotaggerConfigured = true
                    }
                }
            }
        }
    }
}

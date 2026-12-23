package com.jecfalo.music.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.jecfalo.music.theme.TrueBlack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PlayerPalette(
    val topEdgeColor: Color = Color(0xFF141416),
    val controlsBaseColor: Color = Color(0xFF1A1A1C),
    val controlsBottomColor: Color = TrueBlack,
    val isTopLight: Boolean = false,
    val isControlsLight: Boolean = false,
    val meshColors: List<Color> = listOf(
        Color(0xFF1E1E22),
        Color(0xFF1A1A1E),
        Color(0xFF141418),
        Color(0xFF0E0E12)
    ),
    val topEdgeStops: List<Color> = listOf(
        Color(0xFF141416),
        Color(0xFF141416),
        Color(0xFF141416)
    ),
    val bottomEdgeStops: List<Color> = listOf(
        Color(0xFF1A1A1C),
        Color(0xFF1A1A1C),
        Color(0xFF1A1A1C)
    ),
    val lyricsMeshColors: List<Color> = meshColors
)

private val paletteCache = LruCache<Any, PlayerPalette>(32)
private val tintCache = LruCache<Any, Color>(32)

fun clearAlbumPaletteCaches() {
    synchronized(paletteCache) {
        paletteCache.evictAll()
    }
    synchronized(tintCache) {
        tintCache.evictAll()
    }
}

@Composable
fun rememberAlbumArtPalette(artModel: Any): PlayerPalette {
    val context = LocalContext.current
    val cached = remember(artModel) {
        synchronized(paletteCache) { paletteCache.get(artModel) }
    }
    var palette by remember(artModel) { mutableStateOf(cached ?: PlayerPalette()) }

    LaunchedEffect(artModel, cached) {
        if (cached != null) return@LaunchedEffect
        val extracted = withContext(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(artModel)
                    .allowHardware(false)
                    .bitmapConfig(Bitmap.Config.RGB_565)
                    .size(96, 96)
                    .build()
                val result = context.imageLoader.execute(request)
                val bitmap = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
                if (bitmap != null && bitmap.width > 0 && bitmap.height > 0) {
                    val width = bitmap.width
                    val height = bitmap.height
                    val pixels = IntArray(width * height)
                    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

                    val analyzed = PaletteColorAnalyzer.analyzePixels(pixels, width, height)
                    PlayerPalette(
                        topEdgeColor = Color(analyzed.topEdgeArgb),
                        controlsBaseColor = Color(analyzed.controlsBaseArgb),
                        controlsBottomColor = Color(analyzed.controlsBottomArgb),
                        isTopLight = analyzed.isTopLight,
                        isControlsLight = analyzed.isControlsLight,
                        meshColors = analyzed.meshArgbs.map { Color(it) },
                        topEdgeStops = analyzed.topEdgeStops.map { Color(it) },
                        bottomEdgeStops = analyzed.bottomEdgeStops.map { Color(it) },
                        lyricsMeshColors = analyzed.lyricsMeshArgbs.map { Color(it) }
                    ).also { computed ->
                        synchronized(paletteCache) {
                            paletteCache.put(artModel, computed)
                        }
                    }
                } else {
                    PlayerPalette()
                }
            } catch (_: Exception) {
                PlayerPalette()
            }
        }
        palette = extracted
    }

    return palette
}

@Composable
fun rememberAlbumTintColor(artModel: Any): Color {
    val context = LocalContext.current
    val cached = remember(artModel) {
        synchronized(tintCache) { tintCache.get(artModel) }
    }
    var tintColor by remember(artModel) { mutableStateOf(cached ?: TrueBlack) }

    LaunchedEffect(artModel, cached) {
        if (cached != null) return@LaunchedEffect
        val extracted = withContext(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(artModel)
                    .allowHardware(false)
                    .bitmapConfig(Bitmap.Config.RGB_565)
                    .size(64, 64)
                    .build()
                val result = context.imageLoader.execute(request)
                val bitmap = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
                if (bitmap != null && bitmap.width > 0 && bitmap.height > 0) {
                    val width = bitmap.width
                    val height = bitmap.height
                    val pixels = IntArray(width * height)
                    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
                    val avgColor = PaletteColorAnalyzer.averageRegion(pixels, width, height, 0, width, 0, height)
                    Color(PaletteColorAnalyzer.blendArgb(avgColor, 0xFF000000.toInt(), 0.85f)).also { computed ->
                        synchronized(tintCache) {
                            tintCache.put(artModel, computed)
                        }
                    }
                } else {
                    TrueBlack
                }
            } catch (_: Exception) {
                TrueBlack
            }
        }
        tintColor = extracted
    }

    return tintColor
}

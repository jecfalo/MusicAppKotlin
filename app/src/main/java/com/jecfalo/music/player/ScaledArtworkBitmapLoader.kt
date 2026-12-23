package com.jecfalo.music.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Calcula un `inSampleSize` potencia de 2 para decodificar portadas acotadas a [maxSizePx]
 * sin cargar bitmaps gigantes en RAM dentro de PlaybackService.
 */
internal fun computeArtworkInSampleSize(srcWidth: Int, srcHeight: Int, maxSizePx: Int): Int {
    if (srcWidth <= 0 || srcHeight <= 0 || maxSizePx <= 0) return 1
    var sample = 1
    while ((srcWidth / sample) > maxSizePx || (srcHeight / sample) > maxSizePx) {
        sample *= 2
    }
    return sample
}

/**
 * BitmapLoader acotado para Media3/MediaSession:
 * decodifica las carátulas de la notificación en `RGB_565` y con un tamaño máximo (384px ≈ 288 KB)
 * en vez de ARGB_8888 a resolución completa (4–36 MB por carátula).
 */
@OptIn(UnstableApi::class)
class ScaledArtworkBitmapLoader(
    context: Context,
    private val maxSizePx: Int = 384
) : BitmapLoader {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun release() {
        scope.cancel()
    }

    override fun supportsMimeType(mimeType: String): Boolean {
        return mimeType.startsWith("image/", ignoreCase = true)
    }

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
        val future = SettableFuture.create<Bitmap>()
        scope.launch {
            try {
                val bitmap = decodeSampledByteArray(data)
                    ?: throw IOException("Could not decode artwork byte array")
                future.set(bitmap)
            } catch (t: Throwable) {
                future.setException(t)
            }
        }
        return future
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val future = SettableFuture.create<Bitmap>()
        scope.launch {
            try {
                val bitmap = when (uri.scheme?.lowercase()) {
                    "file" -> {
                        val path = uri.path ?: throw IOException("Missing file path for artwork URI")
                        decodeSampledFile(path)
                    }
                    "content", "android.resource" -> {
                        decodeSampledContentUri(uri)
                    }
                    "http", "https" -> {
                        val bytes = downloadBoundedBytes(uri.toString())
                        decodeSampledByteArray(bytes)
                    }
                    else -> {
                        val path = uri.path
                        if (!path.isNullOrBlank()) decodeSampledFile(path) else null
                    }
                } ?: throw IOException("Could not load artwork from $uri")
                future.set(bitmap)
            } catch (t: Throwable) {
                future.setException(t)
            }
        }
        return future
    }

    private fun decodeSampledByteArray(data: ByteArray): Bitmap? {
        if (data.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = computeArtworkInSampleSize(bounds.outWidth, bounds.outHeight, maxSizePx)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = BitmapFactory.decodeByteArray(data, 0, data.size, decodeOpts) ?: return null
        return scaleDownIfNeeded(decoded)
    }

    private fun decodeSampledFile(path: String): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = computeArtworkInSampleSize(bounds.outWidth, bounds.outHeight, maxSizePx)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = BitmapFactory.decodeFile(path, decodeOpts) ?: return null
        return scaleDownIfNeeded(decoded)
    }

    private fun decodeSampledContentUri(uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        appContext.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = computeArtworkInSampleSize(bounds.outWidth, bounds.outHeight, maxSizePx)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = appContext.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null
        return scaleDownIfNeeded(decoded)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap): Bitmap {
        val maxSide = max(bitmap.width, bitmap.height)
        if (maxSide <= maxSizePx) return bitmap

        val ratio = maxSizePx.toFloat() / maxSide.toFloat()
        val targetW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val targetH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        if (scaled !== bitmap) {
            bitmap.recycle()
        }
        return scaled
    }

    private fun downloadBoundedBytes(urlString: String): ByteArray {
        val maxBytes = 4 * 1024 * 1024
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 5_000
            instanceFollowRedirects = true
        }
        return try {
            connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) throw IOException("Artwork exceeds max size")
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
    }
}

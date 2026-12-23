package com.jecfalo.music.share

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.jecfalo.music.library.ArtistParser
import com.jecfalo.music.theme.AuraYellow
import com.jecfalo.music.theme.TrueBlack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

sealed class ShareTarget {
    abstract val artModel: Any

    data class SongCard(
        val title: String,
        val artist: String,
        val album: String,
        val isHiRes: Boolean,
        override val artModel: Any
    ) : ShareTarget()

    data class AlbumCard(
        val title: String,
        val artist: String,
        val year: Int,
        val songCount: Int,
        override val artModel: Any
    ) : ShareTarget()

    data class ArtistCard(
        val name: String,
        val albumCount: Int,
        override val artModel: Any
    ) : ShareTarget()
}

data class ShareCardMetadata(
    val badge: String,
    val primaryLine: String,
    val secondaryLine: String,
    val tertiaryLine: String?
)

object ShareCardFormatter {
    fun format(target: ShareTarget): ShareCardMetadata {
        return when (target) {
            is ShareTarget.SongCard -> ShareCardMetadata(
                badge = if (target.isHiRes) "Hi-Res" else "CANCIÓN",
                primaryLine = target.title,
                secondaryLine = ArtistParser.formatArtistForDisplay(target.artist),
                tertiaryLine = target.album.takeIf { it.isNotBlank() }
            )
            is ShareTarget.AlbumCard -> {
                val secondary = if (target.year > 0 && target.artist.isNotBlank()) {
                    "${target.artist} • ${target.year}"
                } else {
                    target.artist.ifBlank { if (target.year > 0) target.year.toString() else "" }
                }
                val countLabel = if (target.songCount == 1) "1 canción" else "${target.songCount} canciones"
                ShareCardMetadata(
                    badge = "ÁLBUM",
                    primaryLine = target.title,
                    secondaryLine = secondary,
                    tertiaryLine = countLabel
                )
            }
            is ShareTarget.ArtistCard -> {
                val albumsLabel = if (target.albumCount == 1) "1 álbum" else "${target.albumCount} álbumes"
                ShareCardMetadata(
                    badge = "ARTISTA",
                    primaryLine = target.name,
                    secondaryLine = albumsLabel,
                    tertiaryLine = null
                )
            }
        }
    }
}

object InstagramStorySharer {
    private const val STORY_WIDTH = 1080
    private const val STORY_HEIGHT = 1920
    private const val INSTAGRAM_PACKAGE = "com.instagram.android"
    private const val ACTION_ADD_TO_STORY = "com.instagram.share.ADD_TO_STORY"

    suspend fun renderStoryCardFile(context: Context, target: ShareTarget): File? =
        withContext(Dispatchers.IO) {
            val metadata = ShareCardFormatter.format(target)
            var sourceBitmap: Bitmap? = null
            var blurredSmall: Bitmap? = null
            var outputBitmap: Bitmap? = null

            try {
                // Cargar portada usando el ImageLoader global de Coil (NO reciclar el bitmap devuelto)
                val request = ImageRequest.Builder(context)
                    .data(target.artModel)
                    .allowHardware(false)
                    .size(700, 700)
                    .build()
                val result = context.imageLoader.execute(request)
                sourceBitmap = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap

                val (topTone, bottomTone) = if (sourceBitmap != null && !sourceBitmap.isRecycled) {
                    Pair(
                        extractAverageColor(sourceBitmap, 0f, 0.35f),
                        extractAverageColor(sourceBitmap, 0.65f, 1f)
                    )
                } else {
                    Pair(Color.rgb(38, 38, 44), Color.rgb(16, 16, 20))
                }

                val deepTop = ColorUtils.blendARGB(topTone, Color.BLACK, 0.38f)
                val deepBottom = ColorUtils.blendARGB(bottomTone, Color.BLACK, 0.62f)

                outputBitmap = Bitmap.createBitmap(STORY_WIDTH, STORY_HEIGHT, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(outputBitmap)

                // 1. Fondo difuminado estilo Apple Music
                if (sourceBitmap != null && !sourceBitmap.isRecycled) {
                    val small = Bitmap.createScaledBitmap(sourceBitmap, 72, 128, true)
                    blurredSmall = fastBoxBlur(small, radius = 8, passes = 3)
                    if (small !== blurredSmall) {
                        small.recycle()
                    }
                    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    canvas.drawBitmap(
                        blurredSmall,
                        null,
                        Rect(0, 0, STORY_WIDTH, STORY_HEIGHT),
                        bgPaint
                    )
                } else {
                    canvas.drawColor(deepBottom)
                }

                val bgOverlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, 0f, STORY_HEIGHT.toFloat(),
                        intArrayOf(
                            ColorUtils.setAlphaComponent(deepTop, 175),
                            ColorUtils.setAlphaComponent(deepBottom, 215)
                        ),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, STORY_WIDTH.toFloat(), STORY_HEIGHT.toFloat(), bgOverlayPaint)

                // 2. Medidas dinámicas de la tarjeta flotante
                val cardWidth = 760f
                val cardLeft = (STORY_WIDTH - cardWidth) / 2f
                val cardRight = cardLeft + cardWidth
                val cardPadding = 48f
                val artSize = cardWidth - cardPadding * 2f // 664f
                val contentWidthInt = artSize.toInt()

                val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = 42f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val secondaryPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorUtils.setAlphaComponent(Color.WHITE, 204)
                    textSize = 31f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                }
                val tertiaryPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorUtils.setAlphaComponent(Color.WHITE, 160)
                    textSize = 27f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                }

                val titleLayout = buildEllipsizedLayout(metadata.primaryLine, titlePaint, contentWidthInt, maxLines = 2)
                val secondaryLayout = if (metadata.secondaryLine.isNotBlank()) {
                    buildEllipsizedLayout(metadata.secondaryLine, secondaryPaint, contentWidthInt, maxLines = 1)
                } else {
                    null
                }
                val tertiaryLayout = metadata.tertiaryLine?.takeIf { it.isNotBlank() }?.let {
                    buildEllipsizedLayout(it, tertiaryPaint, contentWidthInt, maxLines = 1)
                }

                val metaGapTop = 36f
                val lineSpacingSmall = 10f
                var metaHeight = titleLayout.height.toFloat()
                if (secondaryLayout != null) metaHeight += lineSpacingSmall + secondaryLayout.height
                if (tertiaryLayout != null) metaHeight += 8f + tertiaryLayout.height

                val footerSpaceTop = 30f
                val footerHeight = 52f
                val cardHeight = cardPadding + artSize + metaGapTop + metaHeight + footerSpaceTop + footerHeight + 36f
                val cardTop = (STORY_HEIGHT - cardHeight) / 2f
                val cardBottom = cardTop + cardHeight
                val cardRect = RectF(cardLeft, cardTop, cardRight, cardBottom)
                val cardRadius = 52f

                // Sombra ambiental suave de la tarjeta
                val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorUtils.setAlphaComponent(Color.BLACK, 120)
                    setShadowLayer(68f, 0f, 30f, ColorUtils.setAlphaComponent(Color.BLACK, 155))
                }
                canvas.drawRoundRect(cardRect, cardRadius, cardRadius, shadowPaint)

                // Fondo vidrio esmerilado tintado
                val cardTopColor = ColorUtils.setAlphaComponent(
                    ColorUtils.blendARGB(topTone, Color.rgb(34, 34, 40), 0.52f),
                    218
                )
                val cardBottomColor = ColorUtils.setAlphaComponent(
                    ColorUtils.blendARGB(bottomTone, Color.rgb(18, 18, 22), 0.65f),
                    236
                )
                val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, cardTop, 0f, cardBottom,
                        cardTopColor, cardBottomColor,
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRoundRect(cardRect, cardRadius, cardRadius, cardBgPaint)

                // Borde interior sutil
                val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.5f
                    color = ColorUtils.setAlphaComponent(Color.WHITE, 46)
                }
                canvas.drawRoundRect(cardRect, cardRadius, cardRadius, borderPaint)

                // 3. Portada redondeada nítida
                val artLeft = cardLeft + cardPadding
                val artTop = cardTop + cardPadding
                val artRect = RectF(artLeft, artTop, artLeft + artSize, artTop + artSize)
                val artRadius = 34f

                val artShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorUtils.setAlphaComponent(Color.BLACK, 90)
                    setShadowLayer(34f, 0f, 16f, ColorUtils.setAlphaComponent(Color.BLACK, 125))
                }
                canvas.drawRoundRect(artRect, artRadius, artRadius, artShadowPaint)

                val clipPath = Path().apply {
                    addRoundRect(artRect, artRadius, artRadius, Path.Direction.CW)
                }
                canvas.save()
                canvas.clipPath(clipPath)
                if (sourceBitmap != null && !sourceBitmap.isRecycled) {
                    val srcRect = centerCropRect(sourceBitmap.width, sourceBitmap.height)
                    val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    canvas.drawBitmap(sourceBitmap, srcRect, artRect, artPaint)
                } else {
                    val placeholderBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.rgb(42, 42, 48)
                    }
                    canvas.drawRect(artRect, placeholderBg)
                    val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = ColorUtils.setAlphaComponent(Color.WHITE, 140)
                        textSize = 180f
                        textAlign = Paint.Align.CENTER
                    }
                    val baseline = artRect.centerY() - (notePaint.descent() + notePaint.ascent()) / 2f
                    canvas.drawText("♪", artRect.centerX(), baseline, notePaint)
                }
                canvas.restore()

                // 4. Metadatos con StaticLayout
                var cursorY = artRect.bottom + metaGapTop
                canvas.save()
                canvas.translate(artLeft, cursorY)
                titleLayout.draw(canvas)
                canvas.restore()
                cursorY += titleLayout.height

                if (secondaryLayout != null) {
                    cursorY += lineSpacingSmall
                    canvas.save()
                    canvas.translate(artLeft, cursorY)
                    secondaryLayout.draw(canvas)
                    canvas.restore()
                    cursorY += secondaryLayout.height
                }

                if (tertiaryLayout != null) {
                    cursorY += 8f
                    canvas.save()
                    canvas.translate(artLeft, cursorY)
                    tertiaryLayout.draw(canvas)
                    canvas.restore()
                    cursorY += tertiaryLayout.height
                }

                // 5. Pie de tarjeta: divisor + marca "♪ Aura" + píldora badge
                val dividerY = cursorY + footerSpaceTop
                val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorUtils.setAlphaComponent(Color.WHITE, 32)
                    strokeWidth = 1.5f
                }
                canvas.drawLine(artLeft, dividerY, artRect.right, dividerY, dividerPaint)

                val footerCenterY = dividerY + 20f + footerHeight / 2f
                val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorUtils.setAlphaComponent(Color.WHITE, 210)
                    textSize = 26f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val brandBaseline = footerCenterY - (brandPaint.descent() + brandPaint.ascent()) / 2f
                canvas.drawText("♪ Aura", artLeft, brandBaseline, brandPaint)

                val isHiResBadge = metadata.badge.equals("Hi-Res", ignoreCase = true)
                val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (isHiResBadge) Color.rgb(255, 214, 0) else Color.WHITE
                    textSize = 22f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    letterSpacing = 0.06f
                }
                val badgeTextWidth = badgePaint.measureText(metadata.badge)
                val pillPadH = 22f
                val pillHeight = 42f
                val pillRight = artRect.right
                val pillLeft = pillRight - badgeTextWidth - pillPadH * 2f
                val pillRect = RectF(
                    pillLeft,
                    footerCenterY - pillHeight / 2f,
                    pillRight,
                    footerCenterY + pillHeight / 2f
                )
                val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (isHiResBadge) {
                        Color.argb(68, 255, 214, 0)
                    } else {
                        ColorUtils.setAlphaComponent(Color.WHITE, 38)
                    }
                }
                canvas.drawRoundRect(pillRect, pillHeight / 2f, pillHeight / 2f, pillBgPaint)
                val badgeBaseline = pillRect.centerY() - (badgePaint.descent() + badgePaint.ascent()) / 2f
                canvas.drawText(metadata.badge, pillLeft + pillPadH, badgeBaseline, badgePaint)

                // Guardar PNG limpio en cache/shared_cards/
                val shareDir = File(context.cacheDir, "shared_cards").apply {
                    if (!exists()) mkdirs()
                }
                shareDir.listFiles()?.forEach { oldFile ->
                    if (oldFile.isFile) oldFile.delete()
                }
                val outFile = File(shareDir, "aura_story_${System.currentTimeMillis()}.png")
                FileOutputStream(outFile).use { stream ->
                    outputBitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                }
                outFile
            } catch (_: Exception) {
                null
            } finally {
                blurredSmall?.recycle()
                outputBitmap?.recycle()
            }
        }

    fun shareToInstagramStory(context: Context, imageFile: File): Boolean {
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                imageFile
            )
            val intent = Intent(ACTION_ADD_TO_STORY).apply {
                setPackage(INSTAGRAM_PACKAGE)
                setDataAndType(uri, "image/png")
                putExtra("source_application", context.packageName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.grantUriPermission(
                INSTAGRAM_PACKAGE,
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun shareGeneric(context: Context, imageFile: File, title: String) {
        try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                imageFile
            )
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, title).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(chooser)
        } catch (_: Exception) {
            Toast.makeText(context, "No se pudo abrir el menú de compartir", Toast.LENGTH_SHORT).show()
        }
    }

    private fun buildEllipsizedLayout(
        text: String,
        paint: TextPaint,
        width: Int,
        maxLines: Int
    ): StaticLayout {
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(4f, 1.0f)
            .setIncludePad(false)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
    }

    private fun centerCropRect(srcWidth: Int, srcHeight: Int): Rect {
        return if (srcWidth > srcHeight) {
            val offset = (srcWidth - srcHeight) / 2
            Rect(offset, 0, offset + srcHeight, srcHeight)
        } else {
            val offset = (srcHeight - srcWidth) / 2
            Rect(0, offset, srcWidth, offset + srcWidth)
        }
    }

    private fun extractAverageColor(bitmap: Bitmap, startYRatio: Float, endYRatio: Float): Int {
        val w = bitmap.width
        val h = bitmap.height
        val startY = (h * startYRatio).toInt().coerceIn(0, (h - 1).coerceAtLeast(0))
        val endY = (h * endYRatio).toInt().coerceIn(startY + 1, h)
        val regionH = endY - startY
        val count = w * regionH
        if (count <= 0) return Color.rgb(24, 24, 28)

        val pixels = IntArray(count)
        bitmap.getPixels(pixels, 0, w, 0, startY, w, regionH)
        var r = 0L
        var g = 0L
        var b = 0L
        for (px in pixels) {
            r += (px shr 16) and 0xFF
            g += (px shr 8) and 0xFF
            b += px and 0xFF
        }
        return Color.rgb(
            (r / count).toInt().coerceIn(0, 255),
            (g / count).toInt().coerceIn(0, 255),
            (b / count).toInt().coerceIn(0, 255)
        )
    }

    private fun fastBoxBlur(src: Bitmap, radius: Int, passes: Int): Bitmap {
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(w * h)
        val temp = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val safeRadius = radius.coerceAtLeast(1)

        repeat(passes) {
            // Pasada horizontal
            for (y in 0 until h) {
                val rowOffset = y * w
                for (x in 0 until w) {
                    var r = 0
                    var g = 0
                    var b = 0
                    var count = 0
                    val xStart = (x - safeRadius).coerceAtLeast(0)
                    val xEnd = (x + safeRadius).coerceAtMost(w - 1)
                    for (kx in xStart..xEnd) {
                        val px = pixels[rowOffset + kx]
                        r += (px shr 16) and 0xFF
                        g += (px shr 8) and 0xFF
                        b += px and 0xFF
                        count++
                    }
                    temp[rowOffset + x] = Color.rgb(r / count, g / count, b / count)
                }
            }
            // Pasada vertical
            for (x in 0 until w) {
                for (y in 0 until h) {
                    var r = 0
                    var g = 0
                    var b = 0
                    var count = 0
                    val yStart = (y - safeRadius).coerceAtLeast(0)
                    val yEnd = (y + safeRadius).coerceAtMost(h - 1)
                    for (ky in yStart..yEnd) {
                        val px = temp[ky * w + x]
                        r += (px shr 16) and 0xFF
                        g += (px shr 8) and 0xFF
                        b += px and 0xFF
                        count++
                    }
                    pixels[y * w + x] = Color.rgb(r / count, g / count, b / count)
                }
            }
        }

        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }
}

@Composable
fun ShareCardPreviewDialog(
    target: ShareTarget,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var cardFile by remember(target) { mutableStateOf<File?>(null) }
    var isGenerating by remember(target) { mutableStateOf(true) }

    LaunchedEffect(target) {
        isGenerating = true
        cardFile = InstagramStorySharer.renderStoryCardFile(context, target)
        isGenerating = false
    }

    val previewRequest = remember(cardFile) {
        cardFile?.let { file ->
            ImageRequest.Builder(context)
                .data(file)
                .size(540, 960)
                .crossfade(true)
                .build()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(androidx.compose.ui.graphics.Color(0xFF1A1A1E))
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Compartir tarjeta",
                    color = androidx.compose.ui.graphics.Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Cerrar",
                        tint = androidx.compose.ui.graphics.Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .aspectRatio(9f / 16f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(TrueBlack),
                contentAlignment = Alignment.Center
            ) {
                if (isGenerating) {
                    CircularProgressIndicator(color = AuraYellow)
                } else if (previewRequest != null) {
                    AsyncImage(
                        model = previewRequest,
                        contentDescription = "Vista previa para compartir",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = "No se pudo generar la tarjeta",
                        color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f),
                        fontSize = 13.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        val file = cardFile ?: return@Button
                        val launched = InstagramStorySharer.shareToInstagramStory(context, file)
                        if (!launched) {
                            Toast.makeText(
                                context,
                                "Instagram no está instalado; abriendo otras opciones",
                                Toast.LENGTH_SHORT
                            ).show()
                            InstagramStorySharer.shareGeneric(context, file, "Compartir en Instagram")
                        }
                        onDismiss()
                    },
                    enabled = cardFile != null && !isGenerating,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AuraYellow,
                        contentColor = TrueBlack
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Instagram Stories",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = {
                        val file = cardFile ?: return@OutlinedButton
                        InstagramStorySharer.shareGeneric(context, file, "Compartir tarjeta")
                        onDismiss()
                    },
                    enabled = cardFile != null && !isGenerating,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(
                        text = "Más",
                        color = androidx.compose.ui.graphics.Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

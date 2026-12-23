package com.jecfalo.music.player

import android.graphics.RuntimeShader
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private const val APPLE_MUSIC_LYRICS_MESH_AGSL = """
    uniform float2 uResolution;
    uniform float uTime;
    uniform float3 uColor0;
    uniform float3 uColor1;
    uniform float3 uColor2;
    uniform float3 uColor3;

    half4 main(float2 fragCoord) {
        float2 res = max(uResolution, float2(1.0, 1.0));
        float2 uv = fragCoord / res;
        float aspect = res.x / res.y;
        float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);

        float t = uTime;

        // Two-octave organic domain warping for continuous Apple Music fluid mixing
        float2 q = float2(
            sin(p.y * 2.5 + t * 0.65) + cos(p.x * 2.1 - t * 0.48),
            cos(p.x * 2.4 - t * 0.55) + sin(p.y * 2.2 + t * 0.62)
        ) * 0.22;

        float2 r = float2(
            sin((p.y + q.y) * 3.1 - t * 0.42) + cos((p.x + q.x) * 2.8 + t * 0.51),
            cos((p.x + q.x) * 2.9 + t * 0.47) + sin((p.y + q.y) * 3.2 - t * 0.39)
        ) * 0.14;

        float2 wp = p + q + r;

        // Four orbiting liquid color poles
        float2 c0Pos = float2(sin(t * 0.52) * 0.44 * aspect, cos(t * 0.41) * 0.42 - 0.12);
        float2 c1Pos = float2(cos(t * 0.46 + 1.4) * 0.46 * aspect, sin(t * 0.58 + 0.7) * 0.40);
        float2 c2Pos = float2(sin(t * 0.37 + 2.8) * 0.42 * aspect, cos(t * 0.49 + 2.1) * 0.44 + 0.14);
        float2 c3Pos = float2(cos(t * 0.61 + 4.2) * 0.45 * aspect, sin(t * 0.34 + 3.5) * 0.42 + 0.06);

        float2 d0 = wp - c0Pos;
        float2 d1 = wp - c1Pos;
        float2 d2 = wp - c2Pos;
        float2 d3 = wp - c3Pos;

        float w0 = exp(-2.2 * dot(d0, d0));
        float w1 = exp(-2.1 * dot(d1, d1));
        float w2 = exp(-2.3 * dot(d2, d2));
        float w3 = exp(-2.4 * dot(d3, d3));

        // Slow diagonal fluid wave to keep colors swirling across the center
        float wave = 0.5 + 0.5 * sin(wp.x * 2.2 - wp.y * 2.6 + t * 0.58);
        w0 += 0.16 * wave;
        w2 += 0.16 * (1.0 - wave);

        float wSum = w0 + w1 + w2 + w3 + 0.0001;
        float3 col = (uColor0 * w0 + uColor1 * w1 + uColor2 * w2 + uColor3 * w3) / wSum;

        // Subtle luminous breathing sheen
        float sheen = 0.06 * sin(wp.x * 3.0 + wp.y * 2.4 - t * 0.75);
        col = col * (1.0 + sheen);

        // Soft radial vignette to frame lyrics cleanly
        float vig = 1.0 - smoothstep(0.35, 1.05, length((uv - 0.5) * float2(1.15, 1.05)));
        col = col * mix(0.76, 1.04, vig);

        col = clamp(col, float3(0.0), float3(1.0));
        return half4(half3(col), 1.0);
    }
"""

/**
 * Fondo difuminado animado estilo Apple Music:
 * - En modo portada ([lyricsMode] = false): mantiene órbitas suaves uniformes ([PlayerPalette.meshColors]).
 * - En modo letras ([lyricsMode] = true): usa un shader AGSL de mezcla fluida con 4 polos contrastados
 *   ([PlayerPalette.lyricsMeshColors]) que se mezclan continuamente como en Apple Music.
 * - Se suspende por completo en segundo plano ([Lifecycle.State.STARTED]) para 0% consumo.
 */
@Composable
fun AppleMusicAnimatedBackground(
    palette: PlayerPalette,
    isPlaying: Boolean,
    lyricsMode: Boolean = false,
    modifier: Modifier = Modifier
) {
    val mesh = if (lyricsMode) palette.lyricsMeshColors else palette.meshColors
    val targetC0 = mesh.getOrElse(0) { palette.controlsBaseColor }
    val targetC1 = mesh.getOrElse(1) { palette.controlsBaseColor }
    val targetC2 = mesh.getOrElse(2) { palette.controlsBottomColor }
    val targetC3 = mesh.getOrElse(3) { palette.controlsBottomColor }

    val topColor by animateColorAsState(palette.topEdgeColor, tween(900), label = "meshTop")
    val baseColor by animateColorAsState(palette.controlsBaseColor, tween(900), label = "meshBase")
    val bottomColor by animateColorAsState(palette.controlsBottomColor, tween(900), label = "meshBottom")
    val c0 by animateColorAsState(targetC0, tween(900), label = "meshC0")
    val c1 by animateColorAsState(targetC1, tween(900), label = "meshC1")
    val c2 by animateColorAsState(targetC2, tween(900), label = "meshC2")
    val c3 by animateColorAsState(targetC3, tween(900), label = "meshC3")

    val lifecycleOwner = LocalLifecycleOwner.current
    var phase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(lifecycleOwner, isPlaying, lyricsMode) {
        if (!lyricsMode && !isPlaying) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val speedRadPerSec = when {
                lyricsMode && isPlaying -> 0.95f
                lyricsMode -> 0.22f
                else -> 0.42f
            }
            val minFrameIntervalNanos = if (lyricsMode && !isPlaying) {
                66_666_666L // ~15 FPS gentle breathing while paused in lyrics view
            } else {
                33_333_333L // ~30 FPS cap for smooth fluid animation & lower GPU/battery use
            }
            var lastNanos = 0L
            while (true) {
                withFrameNanos { frameNanos ->
                    if (lastNanos == 0L) {
                        lastNanos = frameNanos
                    } else {
                        val elapsed = frameNanos - lastNanos
                        if (elapsed >= minFrameIntervalNanos) {
                            val dtSec = (elapsed / 1_000_000_000f).coerceIn(0f, 0.1f)
                            phase = (phase + dtSec * speedRadPerSec) % 628.3185f
                            lastNanos = frameNanos
                        }
                    }
                }
            }
        }
    }

    val runtimeShader = remember(lyricsMode) {
        if (lyricsMode) {
            runCatching { RuntimeShader(APPLE_MUSIC_LYRICS_MESH_AGSL) }.getOrNull()
        } else {
            null
        }
    }
    val shaderBrush = remember(runtimeShader) {
        runtimeShader?.let { ShaderBrush(it) }
    }

    Canvas(modifier = modifier) {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val maxDim = max(w, h)
        val t = phase

        if (lyricsMode) {
            if (runtimeShader != null && shaderBrush != null) {
                runtimeShader.setFloatUniform("uResolution", w, h)
                runtimeShader.setFloatUniform("uTime", t)
                runtimeShader.setFloatUniform("uColor0", c0.red, c0.green, c0.blue)
                runtimeShader.setFloatUniform("uColor1", c1.red, c1.green, c1.blue)
                runtimeShader.setFloatUniform("uColor2", c2.red, c2.green, c2.blue)
                runtimeShader.setFloatUniform("uColor3", c3.red, c3.green, c3.blue)
                drawRect(brush = shaderBrush)
            } else {
                drawRect(
                    brush = Brush.verticalGradient(
                        0.00f to c0,
                        0.50f to c1,
                        1.00f to c3
                    )
                )
                drawOrb(
                    color = c0,
                    center = Offset(
                        x = w * (0.28f + 0.30f * sin(t * 0.65f)),
                        y = h * (0.24f + 0.24f * cos(t * 0.48f))
                    ),
                    radius = maxDim * (0.86f + 0.12f * sin(t * 0.31f)),
                    peakAlpha = 0.78f
                )
                drawOrb(
                    color = c1,
                    center = Offset(
                        x = w * (0.76f + 0.26f * cos(t * 0.52f)),
                        y = h * (0.44f + 0.26f * sin(t * 0.71f))
                    ),
                    radius = maxDim * (0.82f + 0.12f * cos(t * 0.29f)),
                    peakAlpha = 0.78f
                )
                drawOrb(
                    color = c2,
                    center = Offset(
                        x = w * (0.32f + 0.28f * cos(t * 0.43f)),
                        y = h * (0.76f + 0.20f * sin(t * 0.59f))
                    ),
                    radius = maxDim * (0.88f + 0.10f * sin(t * 0.35f)),
                    peakAlpha = 0.78f
                )
                drawOrb(
                    color = c3,
                    center = Offset(
                        x = w * (0.74f + 0.26f * sin(t * 0.37f)),
                        y = h * (0.82f + 0.18f * cos(t * 0.55f))
                    ),
                    radius = maxDim * (0.78f + 0.10f * cos(t * 0.41f)),
                    peakAlpha = 0.78f
                )
            }
            return@Canvas
        }

        // 1. Fondo vertical base uniforme desde el borde superior al inferior
        drawRect(
            brush = Brush.verticalGradient(
                0.00f to topColor,
                0.55f to baseColor,
                1.00f to bottomColor
            )
        )

        // 2. Cuatro orbes difuminados en órbitas Lissajous independientes
        drawOrb(
            color = c0,
            center = Offset(
                x = w * (0.26f + 0.24f * sin(t * 0.65f)),
                y = h * (0.28f + 0.20f * cos(t * 0.48f))
            ),
            radius = maxDim * (0.82f + 0.10f * sin(t * 0.31f))
        )
        drawOrb(
            color = c1,
            center = Offset(
                x = w * (0.76f + 0.22f * cos(t * 0.52f)),
                y = h * (0.42f + 0.24f * sin(t * 0.71f))
            ),
            radius = maxDim * (0.78f + 0.12f * cos(t * 0.29f))
        )
        drawOrb(
            color = c2,
            center = Offset(
                x = w * (0.34f + 0.26f * cos(t * 0.43f)),
                y = h * (0.76f + 0.18f * sin(t * 0.59f))
            ),
            radius = maxDim * (0.86f + 0.09f * sin(t * 0.35f))
        )
        drawOrb(
            color = c3,
            center = Offset(
                x = w * (0.74f + 0.24f * sin(t * 0.37f)),
                y = h * (0.82f + 0.16f * cos(t * 0.55f))
            ),
            radius = maxDim * (0.74f + 0.10f * cos(t * 0.41f))
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawOrb(
    color: Color,
    center: Offset,
    radius: Float,
    peakAlpha: Float = 0.46f
) {
    drawCircle(
        brush = Brush.radialGradient(
            0.00f to color.copy(alpha = peakAlpha),
            0.48f to color.copy(alpha = peakAlpha * 0.48f),
            0.78f to color.copy(alpha = peakAlpha * 0.14f),
            1.00f to Color.Transparent,
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center
    )
}

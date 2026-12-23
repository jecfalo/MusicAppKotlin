package com.jecfalo.music.player

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Decodifica ventanas de audio reales (final e inicio de cada pista) con MediaExtractor/MediaCodec
 * en segundo plano para construir perfiles RMS compatibles con FLAC Hi-Res y MP3.
 */
class TrackEnergyAnalyzer(private val context: Context) {

    private val outroCache = LruCache<String, OutroEnergyProfile>(12)
    private val introCache = LruCache<String, IntroEnergyProfile>(12)

    fun clearCache() {
        synchronized(outroCache) {
            outroCache.evictAll()
        }
        synchronized(introCache) {
            introCache.evictAll()
        }
    }

    companion object {
        private const val WINDOW_DURATION_US = 20_000_000L
        private const val FRAME_MS = 100L
        private const val DECODE_TIMEOUT_MS = 2500L
    }

    suspend fun analyzeOutro(
        mediaId: String,
        uri: Uri,
        knownDurationMs: Long
    ): OutroEnergyProfile? = withContext(Dispatchers.IO) {
        synchronized(outroCache) {
            outroCache.get(mediaId)?.let { return@withContext it }
        }

        val estimatedDurationUs = if (knownDurationMs > 0L) knownDurationMs * 1000L else 0L
        val requestedStartUs = (estimatedDurationUs - WINDOW_DURATION_US).coerceAtLeast(0L)
        val decoded = decodeRmsWindow(uri, requestedStartUs, WINDOW_DURATION_US, fromEnd = true)
            ?: return@withContext null

        val profile = OutroEnergyProfile(
            trackDurationMs = if (knownDurationMs > 0L) knownDurationMs else decoded.trackDurationMs,
            windowStartMs = decoded.actualStartMs,
            frameMs = FRAME_MS,
            rmsFrames = decoded.rmsFrames
        )
        synchronized(outroCache) {
            outroCache.put(mediaId, profile)
        }
        profile
    }

    suspend fun analyzeIntro(
        mediaId: String,
        uri: Uri
    ): IntroEnergyProfile? = withContext(Dispatchers.IO) {
        synchronized(introCache) {
            introCache.get(mediaId)?.let { return@withContext it }
        }

        val decoded = decodeRmsWindow(uri, 0L, WINDOW_DURATION_US, fromEnd = false)
            ?: return@withContext null

        val profile = IntroEnergyProfile(
            frameMs = FRAME_MS,
            rmsFrames = decoded.rmsFrames
        )
        synchronized(introCache) {
            introCache.put(mediaId, profile)
        }
        profile
    }

    private data class DecodedWindow(
        val trackDurationMs: Long,
        val actualStartMs: Long,
        val rmsFrames: FloatArray
    )

    private fun decodeRmsWindow(
        uri: Uri,
        requestedStartUs: Long,
        maxDurationUs: Long,
        fromEnd: Boolean
    ): DecodedWindow? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null

        return try {
            extractor.setDataSource(context, uri, null)

            var audioTrackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    trackFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || trackFormat == null) return null

            val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: return null
            val trackDurationUs = if (trackFormat.containsKey(MediaFormat.KEY_DURATION)) {
                trackFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }
            var sampleRate = if (trackFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else {
                44100
            }
            var channelCount = if (trackFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else {
                2
            }
            var pcmEncoding = if (trackFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                trackFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }

            extractor.selectTrack(audioTrackIndex)

            val actualStartUs = if (fromEnd && trackDurationUs > 0L) {
                (trackDurationUs - maxDurationUs).coerceAtLeast(0L)
            } else {
                requestedStartUs.coerceAtLeast(0L)
            }
            val endLimitUs = if (fromEnd && trackDurationUs > 0L) {
                trackDurationUs
            } else {
                actualStartUs + maxDurationUs
            }

            if (actualStartUs > 0L) {
                extractor.seekTo(actualStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(trackFormat, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            val frameList = ArrayList<Float>(220)
            var samplesPerFrame = (sampleRate.toLong() * channelCount * FRAME_MS / 1000L).coerceAtLeast(1L)
            var sumSquares = 0.0
            var sampleCountInFrame = 0L
            var firstDecodedFrameUs = -1L

            var inputDone = false
            var outputDone = false
            val deadlineMs = SystemClock.elapsedRealtime() + DECODE_TIMEOUT_MS

            while (!outputDone && SystemClock.elapsedRealtime() < deadlineMs) {
                if (!inputDone) {
                    val inputIndex = codec.dequeueInputBuffer(10_000L)
                    if (inputIndex >= 0) {
                        val inputBuffer = codec.getInputBuffer(inputIndex)
                        if (inputBuffer != null) {
                            val sampleSize = extractor.readSampleData(inputBuffer, 0)
                            val sampleTimeUs = extractor.sampleTime
                            if (sampleSize < 0 || (!fromEnd && sampleTimeUs > endLimitUs + 500_000L)) {
                                codec.queueInputBuffer(
                                    inputIndex,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inputIndex, 0, sampleSize, sampleTimeUs, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outputIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                        samplesPerFrame = (sampleRate.toLong() * channelCount * FRAME_MS / 1000L).coerceAtLeast(1L)
                    }
                    outputIndex >= 0 -> {
                        val outputBuffer = codec.getOutputBuffer(outputIndex)
                        if (outputBuffer != null && bufferInfo.size > 0 && bufferInfo.presentationTimeUs >= actualStartUs) {
                            if (firstDecodedFrameUs < 0L) {
                                firstDecodedFrameUs = bufferInfo.presentationTimeUs
                            }
                            if (!fromEnd && bufferInfo.presentationTimeUs > endLimitUs) {
                                outputDone = true
                            } else {
                                outputBuffer.position(bufferInfo.offset)
                                outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                                outputBuffer.order(ByteOrder.LITTLE_ENDIAN)

                                val stats = accumulatePcm(
                                    buffer = outputBuffer,
                                    pcmEncoding = pcmEncoding,
                                    samplesPerFrame = samplesPerFrame,
                                    initialSumSquares = sumSquares,
                                    initialSampleCount = sampleCountInFrame,
                                    frameList = frameList
                                )
                                sumSquares = stats.first
                                sampleCountInFrame = stats.second
                            }
                        }
                        codec.releaseOutputBuffer(outputIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            if (sampleCountInFrame > 0L) {
                frameList.add(sqrt(sumSquares / sampleCountInFrame).toFloat())
            }
            if (frameList.isEmpty()) return null

            val resolvedStartMs = if (firstDecodedFrameUs >= 0L) firstDecodedFrameUs / 1000L else actualStartUs / 1000L
            DecodedWindow(
                trackDurationMs = trackDurationUs / 1000L,
                actualStartMs = resolvedStartMs,
                rmsFrames = frameList.toFloatArray()
            )
        } catch (_: Exception) {
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun accumulatePcm(
        buffer: ByteBuffer,
        pcmEncoding: Int,
        samplesPerFrame: Long,
        initialSumSquares: Double,
        initialSampleCount: Long,
        frameList: MutableList<Float>
    ): Pair<Double, Long> {
        var sumSquares = initialSumSquares
        var sampleCount = initialSampleCount

        fun pushSample(sample: Float) {
            val s = sample.coerceIn(-1f, 1f).toDouble()
            sumSquares += s * s
            sampleCount++
            if (sampleCount >= samplesPerFrame) {
                frameList.add(sqrt(sumSquares / sampleCount).toFloat())
                sumSquares = 0.0
                sampleCount = 0L
            }
        }

        when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> {
                while (buffer.remaining() >= 4) {
                    pushSample(buffer.float)
                }
            }
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                while (buffer.remaining() >= 3) {
                    val b0 = buffer.get().toInt() and 0xFF
                    val b1 = buffer.get().toInt() and 0xFF
                    val b2 = buffer.get().toInt()
                    val value = (b2 shl 16) or (b1 shl 8) or b0
                    pushSample(value / 8388608f)
                }
            }
            AudioFormat.ENCODING_PCM_32BIT -> {
                while (buffer.remaining() >= 4) {
                    pushSample(buffer.int / 2147483648f)
                }
            }
            else -> {
                while (buffer.remaining() >= 2) {
                    pushSample(buffer.short / 32768f)
                }
            }
        }

        return Pair(sumSquares, sampleCount)
    }
}

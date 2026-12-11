package com.malayalamvoicefixer.app.audio

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * Adjusts output audio speed on-device without extra ElevenLabs API credits.
 *
 * - At 1.00x: returns the original ElevenLabs MP3 file directly.
 * - At 0.70x..1.50x: decodes MP3 -> pitch-preserving WSOLA time-stretch -> encodes M4A (AAC-LC),
 *   which WhatsApp plays natively.
 */
object AudioSpeedProcessor {

    data class DecodedPcm(
        val samples: ShortArray,
        val sampleRate: Int,
        val channels: Int,
    )

    suspend fun adjustSpeed(
        inputMp3: File,
        outputM4a: File,
        speed: Float,
    ): File = withContext(Dispatchers.Default) {
        if (abs(speed - 1.0f) < 0.01f) {
            return@withContext inputMp3
        }

        val clampedSpeed = speed.coerceIn(0.70f, 1.50f)
        val decoded = decodeAudioToPcm(inputMp3)
        val stretched = timeStretchPcm(
            samples = decoded.samples,
            sampleRate = decoded.sampleRate,
            channels = decoded.channels,
            speed = clampedSpeed,
        )
        outputM4a.parentFile?.mkdirs()
        if (outputM4a.exists()) outputM4a.delete()
        encodePcmToM4a(
            samples = stretched,
            sampleRate = decoded.sampleRate,
            channels = decoded.channels,
            outputFile = outputM4a,
        )
        outputM4a
    }

    /**
     * Pure-Kotlin WSOLA (Waveform Similarity Overlap-Add) time-scale modification.
     * Preserves vocal pitch while speeding up (>1.0) or slowing down (<1.0).
     */
    fun timeStretchPcm(
        samples: ShortArray,
        sampleRate: Int,
        channels: Int,
        speed: Float,
    ): ShortArray {
        val ch = channels.coerceAtLeast(1)
        val totalFrames = samples.size / ch
        if (totalFrames == 0 || abs(speed - 1.0f) < 0.01f) {
            return samples.copyOf()
        }

        val frameSize = ((sampleRate * 0.025).roundToInt()).coerceIn(256, 2048)
        val synthesisHop = frameSize / 2
        val searchRadius = (synthesisHop / 2).coerceAtLeast(32)

        if (totalFrames <= frameSize + searchRadius) {
            return samples.copyOf()
        }

        val window = FloatArray(frameSize) { i ->
            (0.5 * (1.0 - cos(2.0 * PI * i / frameSize))).toFloat()
        }

        val estimatedOutFrames = (totalFrames / speed).roundToInt() + frameSize * 2
        val outAccum = FloatArray(estimatedOutFrames * ch)
        val weightAccum = FloatArray(estimatedOutFrames)

        // Place first frame verbatim (windowed)
        for (i in 0 until frameSize) {
            val w = window[i]
            weightAccum[i] += w
            for (c in 0 until ch) {
                outAccum[i * ch + c] += samples[i * ch + c] * w
            }
        }

        var outputPos = synthesisHop
        var idealInputPos = synthesisHop * speed
        var lastAnalysisPos = 0

        while (true) {
            val targetPos = idealInputPos.roundToInt()
            if (targetPos + frameSize >= totalFrames) break

            val naturalContinuation = (lastAnalysisPos + synthesisHop).coerceAtMost(totalFrames - frameSize)
            val minSearch = (targetPos - searchRadius).coerceAtLeast(0)
            val maxSearch = (targetPos + searchRadius).coerceAtMost(totalFrames - frameSize)

            var bestPos = targetPos.coerceIn(minSearch, maxSearch)
            var bestScore = Double.NEGATIVE_INFINITY

            // Search for best waveform overlap alignment (every 2 samples for speed)
            val step = if (sampleRate >= 32_000) 2 else 1
            var candidate = minSearch
            while (candidate <= maxSearch) {
                var corr = 0.0
                var normA = 1e-9
                var normB = 1e-9
                var k = 0
                while (k < synthesisHop) {
                    val a = samples[(naturalContinuation + k) * ch].toDouble()
                    val b = samples[(candidate + k) * ch].toDouble()
                    corr += a * b
                    normA += a * a
                    normB += b * b
                    k += step
                }
                val score = corr / kotlin.math.sqrt(normA * normB)
                if (score > bestScore) {
                    bestScore = score
                    bestPos = candidate
                }
                candidate += step
            }

            if (outputPos + frameSize >= estimatedOutFrames) break

            for (i in 0 until frameSize) {
                val w = window[i]
                val outFrame = outputPos + i
                weightAccum[outFrame] += w
                for (c in 0 until ch) {
                    outAccum[outFrame * ch + c] += samples[(bestPos + i) * ch + c] * w
                }
            }

            lastAnalysisPos = bestPos
            outputPos += synthesisHop
            idealInputPos += synthesisHop * speed
        }

        val finalFrames = (outputPos + synthesisHop).coerceAtMost(estimatedOutFrames)
        val result = ShortArray(finalFrames * ch)
        for (f in 0 until finalFrames) {
            val w = weightAccum[f]
            val invW = if (w > 1e-4f) 1f / w else 1f
            for (c in 0 until ch) {
                val sample = (outAccum[f * ch + c] * invW)
                    .roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                result[f * ch + c] = sample.toShort()
            }
        }
        return result
    }

    private fun decodeAudioToPcm(inputFile: File): DecodedPcm {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(inputFile.absolutePath)
            var trackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    trackFormat = fmt
                    break
                }
            }
            require(trackIndex >= 0 && trackFormat != null) { "No audio track found in generated MP3." }

            extractor.selectTrack(trackIndex)
            val mime = trackFormat.getString(MediaFormat.KEY_MIME)!!
            var sampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(trackFormat, null, null, 0)
                start()
            }

            val pcmOut = ByteArrayOutputStream(256 * 1024)
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val inBuffer = codec.getInputBuffer(inIndex)!!
                        val sampleSize = extractor.readSampleData(inBuffer, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val newFormat = codec.outputFormat
                        if (newFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = newFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (newFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = newFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIndex >= 0 -> {
                        if (bufferInfo.size > 0) {
                            val outBuffer = codec.getOutputBuffer(outIndex)!!
                            outBuffer.position(bufferInfo.offset)
                            outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                            val chunk = ByteArray(bufferInfo.size)
                            outBuffer.get(chunk)
                            pcmOut.write(chunk)
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            val rawBytes = pcmOut.toByteArray()
            val shortCount = rawBytes.size / 2
            val shorts = ShortArray(shortCount)
            ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
            return DecodedPcm(shorts, sampleRate, channels)
        } finally {
            try {
                codec?.stop()
            } catch (_: Exception) {
            }
            codec?.release()
            extractor.release()
        }
    }

    private fun encodePcmToM4a(
        samples: ShortArray,
        sampleRate: Int,
        channels: Int,
        outputFile: File,
    ) {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }

        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false
        var audioTrackIndex = -1

        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            val pcmBytes = ByteArray(samples.size * 2)
            ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(samples)

            val bytesPerFrame = channels * 2
            var inputOffset = 0
            var totalFramesFed = 0L
            var inputDone = false
            var outputDone = false
            val bufferInfo = MediaCodec.BufferInfo()

            while (!outputDone) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val inBuffer = codec.getInputBuffer(inIndex)!!
                        inBuffer.clear()
                        val remaining = pcmBytes.size - inputOffset
                        if (remaining <= 0) {
                            val ptsUs = totalFramesFed * 1_000_000L / sampleRate
                            codec.queueInputBuffer(inIndex, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val toWrite = minOf(remaining, inBuffer.capacity())
                            // Keep writes aligned to whole frames
                            val alignedWrite = (toWrite / bytesPerFrame) * bytesPerFrame
                            inBuffer.put(pcmBytes, inputOffset, alignedWrite)
                            val ptsUs = totalFramesFed * 1_000_000L / sampleRate
                            codec.queueInputBuffer(inIndex, 0, alignedWrite, ptsUs, 0)
                            inputOffset += alignedWrite
                            totalFramesFed += alignedWrite / bytesPerFrame
                        }
                    }
                }

                val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            audioTrackIndex = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    outIndex >= 0 -> {
                        val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        if (!isConfig && bufferInfo.size > 0 && muxerStarted) {
                            val outBuffer = codec.getOutputBuffer(outIndex)!!
                            outBuffer.position(bufferInfo.offset)
                            outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(audioTrackIndex, outBuffer, bufferInfo)
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            try {
                codec.stop()
            } catch (_: Exception) {
            }
            codec.release()
            try {
                if (muxerStarted) muxer.stop()
            } catch (_: Exception) {
            }
            muxer.release()
        }
    }
}

package com.malayalamvoicefixer.app.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * Records 16 kHz mono 16-bit PCM WAV audio directly via AudioRecord,
 * emitting live microphone amplitude and duration for UI animations.
 */
class AudioRecorder {
    private val isRecordingFlag = AtomicBoolean(false)
    private var recordingThread: Thread? = null
    private var currentOutputFile: File? = null
    @Volatile
    private var totalPcmBytes: Long = 0L

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    @SuppressLint("MissingPermission")
    fun start(outputFile: File) {
        if (isRecordingFlag.get()) return

        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        require(minBuffer > 0) { "Microphone audio buffer could not be initialized on this device." }

        val bufferSize = (minBuffer * 2).coerceAtLeast(4096)
        val recorder = createAudioRecord(bufferSize)
            ?: throw IllegalStateException("Could not open the device microphone. Check microphone permission.")

        currentOutputFile = outputFile
        totalPcmBytes = 0L
        _amplitude.value = 0f
        _durationMs.value = 0L
        isRecordingFlag.set(true)
        _isRecording.value = true

        val startTimeMs = System.currentTimeMillis()

        recordingThread = Thread {
            val readBuffer = ByteArray(bufferSize)
            try {
                FileOutputStream(outputFile).use { fos ->
                    // Write placeholder 44-byte RIFF/WAV header
                    fos.write(ByteArray(WAV_HEADER_SIZE))
                    recorder.startRecording()

                    while (isRecordingFlag.get()) {
                        val read = recorder.read(readBuffer, 0, readBuffer.size)
                        if (read > 0) {
                            fos.write(readBuffer, 0, read)
                            totalPcmBytes += read
                            _amplitude.value = computeNormalizedRms(readBuffer, read)
                            _durationMs.value = System.currentTimeMillis() - startTimeMs
                        }
                    }

                    try {
                        recorder.stop()
                    } catch (_: IllegalStateException) {
                        // Already stopped
                    }
                }
                writeWavHeader(outputFile, totalPcmBytes)
            } finally {
                recorder.release()
                _amplitude.value = 0f
                _isRecording.value = false
            }
        }.apply {
            name = "MalayalamVoiceRecorder"
            start()
        }
    }

    fun stop(): File {
        isRecordingFlag.set(false)
        recordingThread?.join(3000)
        recordingThread = null
        _isRecording.value = false
        _amplitude.value = 0f

        val file = currentOutputFile
            ?: throw IllegalStateException("No active recording found.")

        if (!file.exists() || totalPcmBytes < MIN_VALID_PCM_BYTES) {
            throw IllegalArgumentException("Recording was too short or empty. Please speak for at least a moment.")
        }
        return file
    }

    fun cancel() {
        isRecordingFlag.set(false)
        recordingThread?.join(1500)
        recordingThread = null
        _isRecording.value = false
        _amplitude.value = 0f
        _durationMs.value = 0L
        currentOutputFile?.delete()
        currentOutputFile = null
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(bufferSize: Int): AudioRecord? {
        val sources = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
        )
        for (source in sources) {
            val candidate = AudioRecord(
                source,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
            if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                return candidate
            }
            candidate.release()
        }
        return null
    }

    private fun computeNormalizedRms(pcmBytes: ByteArray, length: Int): Float {
        val sampleCount = length / 2
        if (sampleCount == 0) return 0f
        var sumSquares = 0.0
        var i = 0
        while (i + 1 < length) {
            val low = pcmBytes[i].toInt() and 0xFF
            val high = pcmBytes[i + 1].toInt()
            val sample = (high shl 8) or low
            sumSquares += sample.toDouble() * sample.toDouble()
            i += 2
        }
        val rms = sqrt(sumSquares / sampleCount)
        return (rms / 8000.0).toFloat().coerceIn(0f, 1f)
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val CHANNELS = 1
        const val BITS_PER_SAMPLE = 16
        const val WAV_HEADER_SIZE = 44
        // At least ~0.2 seconds of 16kHz 16-bit mono audio (6400 bytes)
        private const val MIN_VALID_PCM_BYTES = 6_400L

        fun writeWavHeader(file: File, pcmDataLength: Long) {
            val totalDataLen = pcmDataLength + 36
            val byteRate = SAMPLE_RATE * CHANNELS * (BITS_PER_SAMPLE / 8)
            val blockAlign = CHANNELS * (BITS_PER_SAMPLE / 8)

            val header = ByteBuffer.allocate(WAV_HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt(totalDataLen.toInt())
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16) // PCM subchunk size
                putShort(1) // PCM format
                putShort(CHANNELS.toShort())
                putInt(SAMPLE_RATE)
                putInt(byteRate)
                putShort(blockAlign.toShort())
                putShort(BITS_PER_SAMPLE.toShort())
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(pcmDataLength.toInt())
            }.array()

            RandomAccessFile(file, "rw").use { raf ->
                raf.seek(0)
                raf.write(header)
            }
        }
    }
}

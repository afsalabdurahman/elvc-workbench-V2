package com.malayalamvoicefixer.app

import com.malayalamvoicefixer.app.audio.AudioRecorder
import com.malayalamvoicefixer.app.audio.AudioSpeedProcessor
import com.malayalamvoicefixer.app.data.AppConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

class VoiceFixerUnitTest {

    @Test
    fun clampSpeed_enforcesBoundsAndFivePercentSteps() {
        assertEquals(0.70f, AppConfig.clampSpeed(0.20f), 0.001f)
        assertEquals(1.50f, AppConfig.clampSpeed(2.40f), 0.001f)
        assertEquals(1.15f, AppConfig.clampSpeed(1.14f), 0.001f)
        assertEquals(1.00f, AppConfig.clampSpeed(1.00f), 0.001f)
    }

    @Test
    fun timeStretchPcm_scalesDurationWhileKeepingSignalValid() {
        val sampleRate = 16_000
        val seconds = 2
        val input = ShortArray(sampleRate * seconds) { i ->
            (sin(2.0 * PI * 440.0 * i / sampleRate) * 12_000.0).toInt().toShort()
        }

        val unchanged = AudioSpeedProcessor.timeStretchPcm(input, sampleRate, 1, 1.0f)
        assertEquals(input.size, unchanged.size)

        val faster = AudioSpeedProcessor.timeStretchPcm(input, sampleRate, 1, 1.25f)
        assertTrue("Expected 1.25x faster audio to be shorter than input", faster.size < (input.size * 0.88))
        assertTrue("Expected 1.25x faster audio to retain meaningful length", faster.size > (input.size * 0.70))

        val slower = AudioSpeedProcessor.timeStretchPcm(input, sampleRate, 1, 0.80f)
        assertTrue("Expected 0.80x slower audio to be longer than input", slower.size > (input.size * 1.12))
    }

    @Test
    fun writeWavHeader_writesValidRiffWaveSignature() {
        val tempFile = File.createTempFile("wav_header_test", ".wav")
        try {
            val pcmSize = 3200L
            tempFile.writeBytes(ByteArray((AudioRecorder.WAV_HEADER_SIZE + pcmSize).toInt()))
            AudioRecorder.writeWavHeader(tempFile, pcmSize)
            val bytes = tempFile.readBytes()
            assertEquals("RIFF", String(bytes.copyOfRange(0, 4), Charsets.US_ASCII))
            assertEquals("WAVE", String(bytes.copyOfRange(8, 12), Charsets.US_ASCII))
            assertEquals("fmt ", String(bytes.copyOfRange(12, 16), Charsets.US_ASCII))
            assertEquals("data", String(bytes.copyOfRange(36, 40), Charsets.US_ASCII))
        } finally {
            tempFile.delete()
        }
    }
}

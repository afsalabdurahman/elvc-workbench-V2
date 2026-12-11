package com.malayalamvoicefixer.app.ui.popup

import android.app.Application
import android.media.MediaPlayer
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.malayalamvoicefixer.app.VoiceFixerApp
import com.malayalamvoicefixer.app.audio.AudioRecorder
import com.malayalamvoicefixer.app.audio.AudioSpeedProcessor
import com.malayalamvoicefixer.app.data.AppConfig
import com.malayalamvoicefixer.app.whatsapp.ShareTarget
import com.malayalamvoicefixer.app.whatsapp.WhatsAppSender
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.abs

enum class PopupStage {
    MISSING_KEYS,
    NEED_MIC_PERMISSION,
    READY,
    RECORDING,
    TRANSCRIBING,
    PROOFREADING,
    EDITING,
    GENERATING_VOICE,
    SENT,
}

data class VoicePopupUiState(
    val stage: PopupStage = PopupStage.READY,
    val statusMessage: String = "",
    val errorMessage: String? = null,
    val originalTranscript: String = "",
    val editedMalayalam: String = "",
    val voiceName: String = AppConfig.DEFAULT_VOICE_NAME,
    val outputSpeed: Float = AppConfig.DEFAULT_SPEED,
    val amplitude: Float = 0f,
    val recordingDurationMs: Long = 0L,
    val isPlayingPreview: Boolean = false,
    val hasGeneratedAudio: Boolean = false,
    val lastShareTarget: ShareTarget? = null,
)

class VoicePopupViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VoiceFixerApp
    private val recorder = AudioRecorder()
    private val cacheDir = File(application.cacheDir, "voice_fixer").apply { mkdirs() }

    private var cachedRawMp3: File? = null
    private var cachedTextForMp3: String? = null
    private var cachedFinalAudio: File? = null
    private var cachedFinalSpeed: Float = 1.0f
    private var mediaPlayer: MediaPlayer? = null

    private val _uiState = MutableStateFlow(VoicePopupUiState())
    val uiState: StateFlow<VoicePopupUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            recorder.amplitude.collect { level ->
                _uiState.update { it.copy(amplitude = level) }
            }
        }
        viewModelScope.launch {
            recorder.durationMs.collect { ms ->
                _uiState.update { it.copy(recordingDurationMs = ms) }
            }
        }
    }

    fun initialize(hasMicPermission: Boolean, autoStartRecording: Boolean) {
        val config = app.configStore.refresh()
        _uiState.update {
            it.copy(
                voiceName = config.voiceName,
                outputSpeed = config.outputSpeed,
                errorMessage = null,
            )
        }

        if (!config.hasRequiredKeys) {
            _uiState.update { it.copy(stage = PopupStage.MISSING_KEYS) }
            return
        }

        if (!hasMicPermission) {
            _uiState.update { it.copy(stage = PopupStage.NEED_MIC_PERMISSION) }
            return
        }

        if (autoStartRecording && _uiState.value.stage != PopupStage.RECORDING) {
            startRecording()
        } else if (_uiState.value.stage == PopupStage.MISSING_KEYS || _uiState.value.stage == PopupStage.NEED_MIC_PERMISSION) {
            _uiState.update { it.copy(stage = PopupStage.READY) }
        }
    }

    fun onMicPermissionGranted(autoStartRecording: Boolean) {
        val config = app.configStore.refresh()
        if (!config.hasRequiredKeys) {
            _uiState.update { it.copy(stage = PopupStage.MISSING_KEYS) }
            return
        }
        if (autoStartRecording) {
            startRecording()
        } else {
            _uiState.update { it.copy(stage = PopupStage.READY, errorMessage = null) }
        }
    }

    fun startRecording() {
        stopPlayback()
        clearGeneratedCache()
        val wavFile = File(cacheDir, "recorded_input.wav")
        try {
            recorder.start(wavFile)
            _uiState.update {
                it.copy(
                    stage = PopupStage.RECORDING,
                    errorMessage = null,
                    originalTranscript = "",
                    editedMalayalam = "",
                    hasGeneratedAudio = false,
                    lastShareTarget = null,
                    statusMessage = "Listening in Malayalam...",
                )
            }
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    stage = PopupStage.READY,
                    errorMessage = e.message ?: "Could not start microphone recording.",
                )
            }
        }
    }

    fun stopRecordingAndProcess() {
        if (_uiState.value.stage != PopupStage.RECORDING) return
        val wavFile = try {
            recorder.stop()
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    stage = PopupStage.READY,
                    errorMessage = e.message ?: "Recording was empty. Please try again.",
                )
            }
            return
        }

        val config = app.configStore.refresh()
        if (!config.hasRequiredKeys) {
            _uiState.update { it.copy(stage = PopupStage.MISSING_KEYS) }
            return
        }

        viewModelScope.launch {
            try {
                _uiState.update {
                    it.copy(
                        stage = PopupStage.TRANSCRIBING,
                        statusMessage = "1/2 Transcribing Malayalam (${config.sttModel})...",
                        errorMessage = null,
                    )
                }
                val transcript = app.elevenLabsApi.transcribeMalayalam(
                    audioFile = wavFile,
                    apiKey = config.elevenLabsApiKey,
                    sttModel = config.sttModel,
                )

                _uiState.update {
                    it.copy(
                        stage = PopupStage.PROOFREADING,
                        originalTranscript = transcript,
                        statusMessage = "2/2 Proofreading Malayalam (${config.geminiModel})...",
                    )
                }
                val corrected = app.geminiApi.proofreadMalayalam(
                    transcript = transcript,
                    apiKey = config.geminiApiKey,
                    geminiModel = config.geminiModel,
                )

                _uiState.update {
                    it.copy(
                        stage = PopupStage.EDITING,
                        originalTranscript = transcript,
                        editedMalayalam = corrected,
                        statusMessage = "",
                        errorMessage = null,
                    )
                }
            } catch (e: Exception) {
                val hasTranscript = _uiState.value.originalTranscript.isNotBlank()
                _uiState.update {
                    it.copy(
                        stage = if (hasTranscript) PopupStage.EDITING else PopupStage.READY,
                        editedMalayalam = if (hasTranscript && it.editedMalayalam.isBlank()) it.originalTranscript else it.editedMalayalam,
                        statusMessage = "",
                        errorMessage = e.message ?: "Processing failed. Please try again.",
                    )
                }
            }
        }
    }

    fun onEditedMalayalamChanged(newText: String) {
        _uiState.update { it.copy(editedMalayalam = newText, errorMessage = null) }
    }

    fun onSpeedChanged(newSpeed: Float) {
        val clamped = AppConfig.clampSpeed(newSpeed)
        app.configStore.updateSpeed(clamped)
        _uiState.update { it.copy(outputSpeed = clamped) }
    }

    fun generateAndSendToWhatsApp(onReadyToSend: (File) -> ShareTarget) {
        val text = _uiState.value.editedMalayalam.trim()
        if (text.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Enter or record Malayalam text first.") }
            return
        }

        stopPlayback()
        val config = app.configStore.refresh()
        if (!config.hasRequiredKeys) {
            _uiState.update { it.copy(stage = PopupStage.MISSING_KEYS) }
            return
        }

        viewModelScope.launch {
            try {
                val finalAudio = obtainFinalAudio(text, config)
                val target = onReadyToSend(finalAudio)
                _uiState.update {
                    it.copy(
                        stage = PopupStage.SENT,
                        hasGeneratedAudio = true,
                        lastShareTarget = target,
                        statusMessage = "",
                        errorMessage = null,
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        stage = PopupStage.EDITING,
                        statusMessage = "",
                        errorMessage = e.message ?: "Could not generate voice audio.",
                    )
                }
            }
        }
    }

    fun togglePreviewPlayback() {
        if (_uiState.value.isPlayingPreview) {
            stopPlayback()
            return
        }

        val text = _uiState.value.editedMalayalam.trim()
        if (text.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Enter Malayalam text to preview.") }
            return
        }

        val config = app.configStore.refresh()
        if (!config.hasRequiredKeys) {
            _uiState.update { it.copy(stage = PopupStage.MISSING_KEYS) }
            return
        }

        viewModelScope.launch {
            try {
                val audioFile = obtainFinalAudio(text, config)
                _uiState.update {
                    it.copy(
                        stage = PopupStage.EDITING,
                        hasGeneratedAudio = true,
                        statusMessage = "",
                        errorMessage = null,
                    )
                }
                playAudioFile(audioFile)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        stage = PopupStage.EDITING,
                        statusMessage = "",
                        errorMessage = e.message ?: "Preview failed.",
                    )
                }
            }
        }
    }

    private suspend fun obtainFinalAudio(text: String, config: AppConfig): File {
        val rawMp3 = if (cachedRawMp3?.exists() == true && cachedTextForMp3 == text) {
            cachedRawMp3!!
        } else {
            _uiState.update {
                it.copy(
                    stage = PopupStage.GENERATING_VOICE,
                    statusMessage = "Generating ${config.voiceName} voice (${config.ttsModel})...",
                    errorMessage = null,
                )
            }
            val voiceId = app.elevenLabsApi.findVoiceId(
                apiKey = config.elevenLabsApiKey,
                voiceName = config.voiceName,
            )
            val mp3Out = File(cacheDir, "malayalam_voice_${config.voiceName}.mp3")
            val synthesized = app.elevenLabsApi.synthesizeMalayalam(
                text = text,
                voiceId = voiceId,
                apiKey = config.elevenLabsApiKey,
                ttsModel = config.ttsModel,
                outputFile = mp3Out,
            )
            cachedRawMp3 = synthesized
            cachedTextForMp3 = text
            cachedFinalAudio = null
            synthesized
        }

        val speed = config.outputSpeed
        if (cachedFinalAudio?.exists() == true && abs(cachedFinalSpeed - speed) < 0.01f) {
            return cachedFinalAudio!!
        }

        val finalFile = if (abs(speed - 1.0f) < 0.01f) {
            rawMp3
        } else {
            val speedLabel = String.format(Locale.US, "%.2fx", speed)
            _uiState.update {
                it.copy(
                    stage = PopupStage.GENERATING_VOICE,
                    statusMessage = "Adjusting voice speed ($speedLabel)...",
                    errorMessage = null,
                )
            }
            try {
                val m4aOut = File(cacheDir, "malayalam_voice_${config.voiceName}_${speedLabel}.m4a")
                AudioSpeedProcessor.adjustSpeed(rawMp3, m4aOut, speed)
            } catch (_: Exception) {
                // Fall back to untouched MP3 if encoder fails on a specific device
                rawMp3
            }
        }

        cachedFinalAudio = finalFile
        cachedFinalSpeed = speed
        return finalFile
    }

    private fun playAudioFile(file: File) {
        stopPlayback()
        val player = MediaPlayer()
        try {
            player.setDataSource(file.absolutePath)
            player.setOnCompletionListener {
                stopPlayback()
            }
            player.setOnErrorListener { _, _, _ ->
                stopPlayback()
                true
            }
            player.prepare()
            player.start()
            mediaPlayer = player
            _uiState.update { it.copy(isPlayingPreview = true) }
        } catch (e: Exception) {
            player.release()
            _uiState.update {
                it.copy(
                    isPlayingPreview = false,
                    errorMessage = "Could not play audio preview: ${e.message}",
                )
            }
        }
    }

    fun stopPlayback() {
        mediaPlayer?.let { mp ->
            try {
                if (mp.isPlaying) mp.stop()
            } catch (_: Exception) {
            }
            mp.release()
        }
        mediaPlayer = null
        _uiState.update { it.copy(isPlayingPreview = false) }
    }

    private fun clearGeneratedCache() {
        cachedRawMp3 = null
        cachedTextForMp3 = null
        cachedFinalAudio = null
        cachedFinalSpeed = 1.0f
    }

    fun cancelRecording() {
        recorder.cancel()
        stopPlayback()
    }

    override fun onCleared() {
        super.onCleared()
        recorder.cancel()
        stopPlayback()
    }
}

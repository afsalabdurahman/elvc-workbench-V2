package com.malayalamvoicefixer.app.ui.setup

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.malayalamvoicefixer.app.VoiceFixerApp
import com.malayalamvoicefixer.app.data.AppConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SetupUiState(
    val geminiApiKey: String = "",
    val elevenLabsApiKey: String = "",
    val voiceName: String = AppConfig.DEFAULT_VOICE_NAME,
    val sttModel: String = AppConfig.DEFAULT_STT_MODEL,
    val geminiModel: String = AppConfig.DEFAULT_GEMINI_MODEL,
    val ttsModel: String = AppConfig.DEFAULT_TTS_MODEL,
    val outputSpeed: Float = AppConfig.DEFAULT_SPEED,
    val floatingBubbleEnabled: Boolean = false,
    val isVerifying: Boolean = false,
    val isSavedAndVerified: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
) {
    val hasKeys: Boolean
        get() = geminiApiKey.isNotBlank() && elevenLabsApiKey.isNotBlank()
}

class SetupViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VoiceFixerApp

    private val _uiState = MutableStateFlow(fromConfig(app.configStore.load()))
    val uiState: StateFlow<SetupUiState> = _uiState.asStateFlow()

    private fun fromConfig(cfg: AppConfig): SetupUiState = SetupUiState(
        geminiApiKey = cfg.geminiApiKey,
        elevenLabsApiKey = cfg.elevenLabsApiKey,
        voiceName = cfg.voiceName,
        sttModel = cfg.sttModel,
        geminiModel = cfg.geminiModel,
        ttsModel = cfg.ttsModel,
        outputSpeed = cfg.outputSpeed,
        floatingBubbleEnabled = cfg.floatingBubbleEnabled,
        isSavedAndVerified = cfg.hasRequiredKeys,
    )

    fun refreshFromStore() {
        val cfg = app.configStore.refresh()
        _uiState.update {
            it.copy(
                outputSpeed = cfg.outputSpeed,
                floatingBubbleEnabled = cfg.floatingBubbleEnabled,
            )
        }
    }

    fun onGeminiKeyChanged(value: String) {
        _uiState.update { it.copy(geminiApiKey = value, isSavedAndVerified = false, errorMessage = null, statusMessage = null) }
    }

    fun onElevenLabsKeyChanged(value: String) {
        _uiState.update { it.copy(elevenLabsApiKey = value, isSavedAndVerified = false, errorMessage = null, statusMessage = null) }
    }

    fun onVoiceNameChanged(value: String) {
        _uiState.update { it.copy(voiceName = value, errorMessage = null, statusMessage = null) }
    }

    fun onSttModelChanged(value: String) {
        _uiState.update { it.copy(sttModel = value, errorMessage = null, statusMessage = null) }
    }

    fun onGeminiModelChanged(value: String) {
        _uiState.update { it.copy(geminiModel = value, errorMessage = null, statusMessage = null) }
    }

    fun onTtsModelChanged(value: String) {
        _uiState.update { it.copy(ttsModel = value, errorMessage = null, statusMessage = null) }
    }

    fun onSpeedChanged(value: Float) {
        val clamped = AppConfig.clampSpeed(value)
        app.configStore.updateSpeed(clamped)
        _uiState.update { it.copy(outputSpeed = clamped) }
    }

    fun setFloatingBubbleEnabled(enabled: Boolean) {
        app.configStore.updateFloatingBubbleEnabled(enabled)
        _uiState.update { it.copy(floatingBubbleEnabled = enabled) }
    }

    fun saveAndVerifyKeys() {
        val current = _uiState.value
        val geminiKey = current.geminiApiKey.trim()
        val elevenKey = current.elevenLabsApiKey.trim()
        val voice = current.voiceName.trim().ifBlank { AppConfig.DEFAULT_VOICE_NAME }
        val stt = current.sttModel.trim().ifBlank { AppConfig.DEFAULT_STT_MODEL }
        val geminiModel = current.geminiModel.trim().ifBlank { AppConfig.DEFAULT_GEMINI_MODEL }
        val tts = current.ttsModel.trim().ifBlank { AppConfig.DEFAULT_TTS_MODEL }

        if (geminiKey.isEmpty() || elevenKey.isEmpty()) {
            _uiState.update {
                it.copy(errorMessage = "Please enter both your Google AI Studio API key and ElevenLabs API key.")
            }
            return
        }

        if (tts.equals("eleven_multilingual_v2", ignoreCase = true)) {
            _uiState.update {
                it.copy(errorMessage = "eleven_multilingual_v2 does not support Malayalam. Use eleven_v4 or eleven_v3.")
            }
            return
        }

        // Save encrypted keys immediately so user never loses typed keys
        val updatedConfig = AppConfig(
            geminiApiKey = geminiKey,
            elevenLabsApiKey = elevenKey,
            voiceName = voice,
            sttModel = stt,
            geminiModel = geminiModel,
            ttsModel = tts,
            outputSpeed = current.outputSpeed,
            floatingBubbleEnabled = current.floatingBubbleEnabled,
        )
        app.configStore.save(updatedConfig)

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isVerifying = true,
                    errorMessage = null,
                    statusMessage = "Verifying Google AI Studio key and ElevenLabs voice \"$voice\"...",
                )
            }
            try {
                app.geminiApi.validateApiKey(geminiKey, geminiModel)
                app.elevenLabsApi.findVoiceId(elevenKey, voice)
                _uiState.update {
                    it.copy(
                        isVerifying = false,
                        isSavedAndVerified = true,
                        voiceName = voice,
                        sttModel = stt,
                        geminiModel = geminiModel,
                        ttsModel = tts,
                        errorMessage = null,
                        statusMessage = "Verified! Gemini key & ElevenLabs voice \"$voice\" are ready.",
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isVerifying = false,
                        isSavedAndVerified = false,
                        statusMessage = null,
                        errorMessage = "Keys saved, but check failed: ${e.message}",
                    )
                }
            }
        }
    }
}

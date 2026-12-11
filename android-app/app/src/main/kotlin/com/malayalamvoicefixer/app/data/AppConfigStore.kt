package com.malayalamvoicefixer.app.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

data class AppConfig(
    val geminiApiKey: String = "",
    val elevenLabsApiKey: String = "",
    val voiceName: String = DEFAULT_VOICE_NAME,
    val sttModel: String = DEFAULT_STT_MODEL,
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val ttsModel: String = DEFAULT_TTS_MODEL,
    val outputSpeed: Float = DEFAULT_SPEED,
    val floatingBubbleEnabled: Boolean = false,
) {
    val hasRequiredKeys: Boolean
        get() = geminiApiKey.isNotBlank() && elevenLabsApiKey.isNotBlank()

    companion object {
        const val DEFAULT_VOICE_NAME = "default_voice"
        const val DEFAULT_STT_MODEL = "scribe_v3"
        const val DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite"
        const val DEFAULT_TTS_MODEL = "eleven_v4"
        const val DEFAULT_SPEED = 1.0f
        const val MIN_SPEED = 0.70f
        const val MAX_SPEED = 1.50f

        fun clampSpeed(value: Float): Float {
            val clamped = value.coerceIn(MIN_SPEED, MAX_SPEED)
            return (clamped * 20f).roundToInt() / 20f
        }
    }
}

class AppConfigStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(load())
    val config: StateFlow<AppConfig> = _config.asStateFlow()

    fun load(): AppConfig {
        val encryptedGemini = prefs.getString(KEY_GEMINI_API_KEY, "") ?: ""
        val encryptedEleven = prefs.getString(KEY_ELEVENLABS_API_KEY, "") ?: ""
        return AppConfig(
            geminiApiKey = SecureCrypto.decrypt(encryptedGemini).trim(),
            elevenLabsApiKey = SecureCrypto.decrypt(encryptedEleven).trim(),
            voiceName = (prefs.getString(KEY_VOICE_NAME, AppConfig.DEFAULT_VOICE_NAME) ?: AppConfig.DEFAULT_VOICE_NAME).trim().ifBlank { AppConfig.DEFAULT_VOICE_NAME },
            sttModel = (prefs.getString(KEY_STT_MODEL, AppConfig.DEFAULT_STT_MODEL) ?: AppConfig.DEFAULT_STT_MODEL).trim().ifBlank { AppConfig.DEFAULT_STT_MODEL },
            geminiModel = (prefs.getString(KEY_GEMINI_MODEL, AppConfig.DEFAULT_GEMINI_MODEL) ?: AppConfig.DEFAULT_GEMINI_MODEL).trim().ifBlank { AppConfig.DEFAULT_GEMINI_MODEL },
            ttsModel = (prefs.getString(KEY_TTS_MODEL, AppConfig.DEFAULT_TTS_MODEL) ?: AppConfig.DEFAULT_TTS_MODEL).trim().ifBlank { AppConfig.DEFAULT_TTS_MODEL },
            outputSpeed = AppConfig.clampSpeed(prefs.getFloat(KEY_OUTPUT_SPEED, AppConfig.DEFAULT_SPEED)),
            floatingBubbleEnabled = prefs.getBoolean(KEY_FLOATING_BUBBLE, false),
        )
    }

    fun refresh(): AppConfig {
        val current = load()
        _config.value = current
        return current
    }

    fun save(updated: AppConfig) {
        val normalized = updated.copy(
            geminiApiKey = updated.geminiApiKey.trim(),
            elevenLabsApiKey = updated.elevenLabsApiKey.trim(),
            voiceName = updated.voiceName.trim().ifBlank { AppConfig.DEFAULT_VOICE_NAME },
            sttModel = updated.sttModel.trim().ifBlank { AppConfig.DEFAULT_STT_MODEL },
            geminiModel = updated.geminiModel.trim().ifBlank { AppConfig.DEFAULT_GEMINI_MODEL },
            ttsModel = updated.ttsModel.trim().ifBlank { AppConfig.DEFAULT_TTS_MODEL },
            outputSpeed = AppConfig.clampSpeed(updated.outputSpeed),
        )
        prefs.edit {
            putString(KEY_GEMINI_API_KEY, SecureCrypto.encrypt(normalized.geminiApiKey))
            putString(KEY_ELEVENLABS_API_KEY, SecureCrypto.encrypt(normalized.elevenLabsApiKey))
            putString(KEY_VOICE_NAME, normalized.voiceName)
            putString(KEY_STT_MODEL, normalized.sttModel)
            putString(KEY_GEMINI_MODEL, normalized.geminiModel)
            putString(KEY_TTS_MODEL, normalized.ttsModel)
            putFloat(KEY_OUTPUT_SPEED, normalized.outputSpeed)
            putBoolean(KEY_FLOATING_BUBBLE, normalized.floatingBubbleEnabled)
        }
        _config.value = normalized
    }

    fun updateSpeed(speed: Float) {
        val clamped = AppConfig.clampSpeed(speed)
        prefs.edit { putFloat(KEY_OUTPUT_SPEED, clamped) }
        _config.value = _config.value.copy(outputSpeed = clamped)
    }

    fun updateFloatingBubbleEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_FLOATING_BUBBLE, enabled) }
        _config.value = _config.value.copy(floatingBubbleEnabled = enabled)
    }

    companion object {
        private const val PREFS_NAME = "malayalam_voice_fixer_prefs"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key_enc"
        private const val KEY_ELEVENLABS_API_KEY = "elevenlabs_api_key_enc"
        private const val KEY_VOICE_NAME = "voice_name"
        private const val KEY_STT_MODEL = "stt_model"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_TTS_MODEL = "tts_model"
        private const val KEY_OUTPUT_SPEED = "output_speed"
        private const val KEY_FLOATING_BUBBLE = "floating_bubble_enabled"
    }
}

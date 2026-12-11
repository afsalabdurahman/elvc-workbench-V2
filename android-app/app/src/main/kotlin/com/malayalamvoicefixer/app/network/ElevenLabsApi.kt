package com.malayalamvoicefixer.app.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class VoiceNotFoundException(message: String) : Exception(message)
class ElevenLabsApiException(message: String, val statusCode: Int = 0) : Exception(message)

@Serializable
private data class SttResponse(
    val text: String = "",
)

@Serializable
private data class VoiceItem(
    @SerialName("voice_id") val voiceId: String = "",
    val name: String = "",
)

@Serializable
private data class VoicesSearchResponse(
    val voices: List<VoiceItem> = emptyList(),
    @SerialName("has_more") val hasMore: Boolean = false,
    @SerialName("next_page_token") val nextPageToken: String? = null,
)

@Serializable
private data class VoicesListResponse(
    val voices: List<VoiceItem> = emptyList(),
)

@Serializable
private data class TtsRequestBody(
    val text: String,
    @SerialName("model_id") val modelId: String,
    @SerialName("language_code") val languageCode: String,
)

class ElevenLabsApi(
    private val client: OkHttpClient = defaultHttpClient(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun transcribeMalayalam(
        audioFile: File,
        apiKey: String,
        sttModel: String,
    ): String = withContext(Dispatchers.IO) {
        if (!audioFile.exists() || audioFile.length() <= 44L) {
            throw IllegalArgumentException("Recorded audio is empty. Please record your Malayalam voice again.")
        }

        val mimeType = if (audioFile.extension.equals("wav", ignoreCase = true)) {
            "audio/wav"
        } else {
            "audio/mpeg"
        }

        val multipartBody = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("model_id", sttModel.trim())
            .addFormDataPart("language_code", "ml")
            .addFormDataPart(
                "file",
                audioFile.name,
                audioFile.asRequestBody(mimeType.toMediaType())
            )
            .build()

        val request = Request.Builder()
            .url("$BASE_URL/v1/speech-to-text")
            .header("xi-api-key", apiKey.trim())
            .post(multipartBody)
            .build()

        client.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw ElevenLabsApiException(
                    extractErrorMessage(response.code, rawBody, "ElevenLabs STT failed"),
                    response.code,
                )
            }
            val parsed = json.decodeFromString<SttResponse>(rawBody)
            val transcript = parsed.text.trim()
            if (transcript.isEmpty()) {
                throw IllegalArgumentException(
                    "No Malayalam speech was detected. Please speak clearly and try again."
                )
            }
            transcript
        }
    }

    suspend fun findVoiceId(
        apiKey: String,
        voiceName: String,
    ): String = withContext(Dispatchers.IO) {
        val target = voiceName.trim()
        if (target.isEmpty()) {
            throw VoiceNotFoundException("Voice profile name is empty. Set your ElevenLabs voice profile name in Settings.")
        }

        var nextPageToken: String? = null
        while (true) {
            val urlBuilder = "$BASE_URL/v2/voices".toHttpUrl().newBuilder()
                .addQueryParameter("search", target)
                .addQueryParameter("page_size", "100")
            if (!nextPageToken.isNullOrBlank()) {
                urlBuilder.addQueryParameter("next_page_token", nextPageToken)
            }

            val request = Request.Builder()
                .url(urlBuilder.build())
                .header("xi-api-key", apiKey.trim())
                .get()
                .build()

            val page = client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw ElevenLabsApiException(
                        extractErrorMessage(response.code, rawBody, "Failed to search ElevenLabs voices"),
                        response.code,
                    )
                }
                json.decodeFromString<VoicesSearchResponse>(rawBody)
            }

            page.voices.firstOrNull { it.name.trim().equals(target, ignoreCase = true) }?.let {
                return@withContext it.voiceId
            }

            if (!page.hasMore || page.nextPageToken.isNullOrBlank()) break
            nextPageToken = page.nextPageToken
        }

        // Fallback across all account voices in case search indexing differs
        val allRequest = Request.Builder()
            .url("$BASE_URL/v1/voices")
            .header("xi-api-key", apiKey.trim())
            .get()
            .build()

        val allVoices = client.newCall(allRequest).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw ElevenLabsApiException(
                    extractErrorMessage(response.code, rawBody, "Failed to list ElevenLabs voices"),
                    response.code,
                )
            }
            json.decodeFromString<VoicesListResponse>(rawBody)
        }

        allVoices.voices.firstOrNull { it.name.trim().equals(target, ignoreCase = true) }?.let {
            return@withContext it.voiceId
        }

        throw VoiceNotFoundException(
            "Voice \"$target\" was not found in your ElevenLabs account. " +
                "Please add \"$target\" in ElevenLabs or update the voice profile name in Settings."
        )
    }

    suspend fun synthesizeMalayalam(
        text: String,
        voiceId: String,
        apiKey: String,
        ttsModel: String,
        outputFile: File,
    ): File = withContext(Dispatchers.IO) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            throw IllegalArgumentException("Malayalam text is empty. Enter text before sending.")
        }

        val normalizedModel = ttsModel.trim()
        if (normalizedModel.equals("eleven_multilingual_v2", ignoreCase = true)) {
            throw IllegalArgumentException(
                "eleven_multilingual_v2 does not support Malayalam. Use eleven_v4 or eleven_v3 in Settings."
            )
        }

        val payload = json.encodeToString(
            TtsRequestBody.serializer(),
            TtsRequestBody(
                text = cleanText,
                modelId = normalizedModel,
                languageCode = "ml",
            )
        )

        val url = "$BASE_URL/v1/text-to-speech/$voiceId".toHttpUrl().newBuilder()
            .addQueryParameter("output_format", "mp3_44100_128")
            .build()

        val request = Request.Builder()
            .url(url)
            .header("xi-api-key", apiKey.trim())
            .header("Accept", "audio/mpeg")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                throw ElevenLabsApiException(
                    extractErrorMessage(response.code, errBody, "ElevenLabs TTS failed"),
                    response.code,
                )
            }
            val bytes = response.body?.bytes()
                ?: throw IOException("ElevenLabs returned an empty audio stream.")
            if (bytes.isEmpty()) {
                throw IOException("ElevenLabs returned 0 bytes of audio.")
            }
            outputFile.parentFile?.mkdirs()
            outputFile.writeBytes(bytes)
            outputFile
        }
    }

    private fun extractErrorMessage(code: Int, rawBody: String, fallback: String): String {
        val detail = try {
            val root = json.parseToJsonElement(rawBody).jsonObject
            when (val detailElement = root["detail"]) {
                is JsonPrimitive -> detailElement.content
                is JsonObject -> {
                    (detailElement["message"] as? JsonPrimitive)?.content
                        ?: (detailElement["status"] as? JsonPrimitive)?.content
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
        return if (!detail.isNullOrBlank()) {
            "HTTP $code: $detail"
        } else {
            "$fallback (HTTP $code)"
        }
    }

    companion object {
        private const val BASE_URL = "https://api.elevenlabs.io"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}

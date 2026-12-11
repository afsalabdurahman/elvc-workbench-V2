package com.malayalamvoicefixer.app.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class GeminiApiException(message: String, val statusCode: Int = 0) : Exception(message)

@Serializable
private data class GeminiPart(val text: String = "")

@Serializable
private data class GeminiContent(
    val role: String? = null,
    val parts: List<GeminiPart> = emptyList(),
)

@Serializable
private data class GeminiGenerateRequest(
    @SerialName("system_instruction") val systemInstruction: GeminiContent,
    val contents: List<GeminiContent>,
)

@Serializable
private data class GeminiCandidate(
    val content: GeminiContent? = null,
)

@Serializable
private data class GeminiGenerateResponse(
    val candidates: List<GeminiCandidate> = emptyList(),
)

class GeminiApi(
    private val client: OkHttpClient = ElevenLabsApi.defaultHttpClient(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    suspend fun validateApiKey(
        apiKey: String,
        geminiModel: String,
    ) = withContext(Dispatchers.IO) {
        val model = geminiModel.trim().removePrefix("models/")
        val request = Request.Builder()
            .url("$BASE_URL/v1beta/models/$model")
            .header("x-goog-api-key", apiKey.trim())
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw GeminiApiException(
                    extractErrorMessage(response.code, rawBody, "Google AI Studio API key check failed"),
                    response.code,
                )
            }
        }
    }

    suspend fun proofreadMalayalam(
        transcript: String,
        apiKey: String,
        geminiModel: String,
    ): String = withContext(Dispatchers.IO) {
        val cleanTranscript = transcript.trim()
        if (cleanTranscript.isEmpty()) {
            throw IllegalArgumentException("Transcript is empty.")
        }

        val model = geminiModel.trim().removePrefix("models/")
        val requestPayload = GeminiGenerateRequest(
            systemInstruction = GeminiContent(
                parts = listOf(GeminiPart(text = MALAYALAM_PROOFREAD_PROMPT))
            ),
            contents = listOf(
                GeminiContent(
                    role = "user",
                    parts = listOf(GeminiPart(text = cleanTranscript))
                )
            ),
        )

        val request = Request.Builder()
            .url("$BASE_URL/v1beta/models/$model:generateContent")
            .header("x-goog-api-key", apiKey.trim())
            .post(
                json.encodeToString(GeminiGenerateRequest.serializer(), requestPayload)
                    .toRequestBody(JSON_MEDIA_TYPE)
            )
            .build()

        client.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw GeminiApiException(
                    extractErrorMessage(response.code, rawBody, "Gemini proofreading failed"),
                    response.code,
                )
            }

            val parsed = json.decodeFromString<GeminiGenerateResponse>(rawBody)
            val corrected = parsed.candidates
                .firstOrNull()
                ?.content
                ?.parts
                ?.joinToString("") { it.text }
                ?.trim()
                .orEmpty()

            if (corrected.isEmpty()) {
                throw GeminiApiException("Gemini returned an empty Malayalam correction. Please try again.")
            }
            corrected
        }
    }

    private fun extractErrorMessage(code: Int, rawBody: String, fallback: String): String {
        val message = try {
            val root = json.parseToJsonElement(rawBody).jsonObject
            val errorObj = root["error"]?.jsonObject
            (errorObj?.get("message") as? JsonPrimitive)?.content
        } catch (_: Exception) {
            null
        }
        return if (!message.isNullOrBlank()) {
            "HTTP $code: $message"
        } else {
            "$fallback (HTTP $code)"
        }
    }

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        const val MALAYALAM_PROOFREAD_PROMPT =
            "You are an expert Malayalam proofreader and editor. " +
                "Proofread and correct the Malayalam speech-to-text transcript provided by the user. " +
                "Fix wrong or misrecognized words, spelling mistakes, word spacing, and punctuation " +
                "while keeping the exact original meaning and natural spoken flow. " +
                "Return ONLY the corrected Malayalam text in Malayalam script, with no explanations, " +
                "notes, quotes, or markdown formatting."
    }
}

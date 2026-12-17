package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class CustomGeminiRestClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun verifyAndSelectFreeModel(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = apiKey.trim()
            require(cleanKey.isNotEmpty()) { "API key cannot be empty." }

            val request = Request.Builder()
                .url("$BASE_URL/models")
                .addHeader("x-goog-api-key", cleanKey)
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errMsg = parseApiError(rawBody, response.code)
                    throw IllegalStateException(errMsg)
                }

                val root = JSONObject(rawBody)
                val models = root.optJSONArray("models") ?: JSONArray()
                val supported = mutableListOf<String>()
                for (i in 0 until models.length()) {
                    val item = models.optJSONObject(i) ?: continue
                    val methods = item.optJSONArray("supportedGenerationMethods") ?: continue
                    var canGenerate = false
                    for (m in 0 until methods.length()) {
                        if (methods.optString(m) == "generateContent") {
                            canGenerate = true
                            break
                        }
                    }
                    if (canGenerate) {
                        val name = item.optString("name").removePrefix("models/")
                        if (name.startsWith("gemini") && !name.contains("embedding") && !name.contains("tts")) {
                            supported.add(name)
                        }
                    }
                }

                if (supported.isEmpty()) {
                    throw IllegalStateException("Key valid, but no Gemini generateContent models were listed.")
                }

                val preferredOrder = listOf(
                    "gemini-3.5-flash-lite",
                    "gemini-3.8-flash",
                    "gemini-4-hydrogen",
                    "gemini-2.5-flash-lite",
                    "gemini-2.5-flash"
                )
                preferredOrder.firstOrNull { pref -> supported.any { it == pref } }
                    ?: supported.firstOrNull { it.contains("flash-lite") }
                    ?: supported.firstOrNull { it.contains("flash") }
                    ?: supported.first()
            }
        }
    }

    suspend fun generateContent(
        apiKey: String,
        preferredModel: String,
        prompt: String,
        systemInstruction: String,
        historyPairs: List<Pair<String, String>> = emptyList(),
        responseSchema: JSONObject? = null,
        inlineMimeType: String? = null,
        inlineBase64Data: String? = null
    ): String = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        require(cleanKey.isNotEmpty()) { "Custom Gemini API key is empty." }

        val candidates = linkedSetOf(
            preferredModel.ifBlank { "gemini-3.5-flash-lite" },
            "gemini-3.5-flash-lite",
            "gemini-3.8-flash",
            "gemini-2.5-flash-lite",
            "gemini-4-hydrogen"
        ).toList()

        var lastError: Throwable? = null
        for (modelId in candidates) {
            try {
                return@withContext executeSingleModelCall(
                    apiKey = cleanKey,
                    modelId = modelId,
                    prompt = prompt,
                    systemInstruction = systemInstruction,
                    historyPairs = historyPairs,
                    responseSchema = responseSchema,
                    inlineMimeType = inlineMimeType,
                    inlineBase64Data = inlineBase64Data
                )
            } catch (e: HttpStatusException) {
                lastError = e
                // Only fall back to alternate free-tier models on 404 (model ID unavailable) or 429/503/504
                if (e.code !in listOf(404, 429, 503, 504)) {
                    throw e
                }
            }
        }
        throw (lastError ?: IllegalStateException("Custom Gemini API request failed."))
    }

    private fun executeSingleModelCall(
        apiKey: String,
        modelId: String,
        prompt: String,
        systemInstruction: String,
        historyPairs: List<Pair<String, String>>,
        responseSchema: JSONObject?,
        inlineMimeType: String?,
        inlineBase64Data: String?
    ): String {
        val contentsArray = JSONArray()
        for ((role, text) in historyPairs) {
            if (text.isBlank()) continue
            val restRole = if (role == "USER") "user" else "model"
            contentsArray.put(
                JSONObject().apply {
                    put("role", restRole)
                    put("parts", JSONArray().put(JSONObject().put("text", text)))
                }
            )
        }

        val userParts = JSONArray()
        if (!inlineMimeType.isNullOrBlank() && !inlineBase64Data.isNullOrBlank()) {
            userParts.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", inlineMimeType)
                        .put("data", inlineBase64Data)
                )
            )
        }
        userParts.put(JSONObject().put("text", prompt))

        contentsArray.put(
            JSONObject().apply {
                put("role", "user")
                put("parts", userParts)
            }
        )

        val bodyJson = JSONObject().apply {
            put("contents", contentsArray)
            if (systemInstruction.isNotBlank()) {
                put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
                )
            }
            if (responseSchema != null) {
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("responseMimeType", "application/json")
                        put("responseSchema", responseSchema)
                        put("maxOutputTokens", 4096)
                    }
                )
            }
        }

        val request = Request.Builder()
            .url("$BASE_URL/models/$modelId:generateContent")
            .addHeader("x-goog-api-key", apiKey)
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw HttpStatusException(response.code, parseApiError(raw, response.code))
            }
            val root = JSONObject(raw)
            val candidates = root.optJSONArray("candidates")
            val first = candidates?.optJSONObject(0)
            val content = first?.optJSONObject("content")
            val parts = content?.optJSONArray("parts")
            val out = StringBuilder()
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    out.append(parts.optJSONObject(i)?.optString("text").orEmpty())
                }
            }
            val text = out.toString()
            if (text.isBlank()) {
                throw IllegalStateException("Gemini API returned an empty response.")
            }
            return text
        }
    }

    private fun parseApiError(rawBody: String, code: Int): String {
        val parsed = runCatching {
            JSONObject(rawBody).optJSONObject("error")?.optString("message")
        }.getOrNull()
        return if (!parsed.isNullOrBlank()) {
            "Gemini API ($code): $parsed"
        } else {
            "Gemini API error HTTP $code"
        }
    }

    private class HttpStatusException(val code: Int, message: String) : IllegalStateException(message)

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
    }
}

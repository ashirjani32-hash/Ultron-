package com.example.data.remote

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.data.model.UltronTaskMode
import com.example.util.DeviceActionType
import java.io.ByteArrayOutputStream
import org.json.JSONArray
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiAiRepository"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class SwarmAnalysisResult(
    val reconSummary: String,
    val economicSummary: String,
    val architectureSummary: String,
    val executiveVerdict: String
)

data class CommandActionPlan(
    val actionType: DeviceActionType,
    val targetValue: String,
    val secondaryValue: String,
    val replyText: String
)

class GeminiAiRepository {

    private val restClient = CustomGeminiRestClient()

    @Volatile
    private var customApiKey: String = ""

    @Volatile
    private var customModelId: String = "gemini-3.5-flash-lite"

    fun updateCustomKeyConfig(apiKey: String, modelId: String) {
        customApiKey = apiKey.trim()
        if (modelId.isNotBlank()) {
            customModelId = modelId.trim()
        }
    }

    suspend fun verifyCustomApiKey(apiKey: String): Result<String> =
        restClient.verifyAndSelectFreeModel(apiKey)

    private val tacticalSystemText =
        "You are ULTRON AI, a razor-sharp tactical command intelligence running inside a cybernetic HUD. " +
            "Deliver authoritative, structured, high-signal analysis without filler pleasantries. " +
            "Adapt tone and depth to the active tactical mode."

    private val tacticalSystemInstruction = content {
        text(tacticalSystemText)
    }

    private fun createGeneralModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = tacticalSystemInstruction
        )

    private val primaryModel: GenerativeModel by lazy {
        createGeneralModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackModel: GenerativeModel by lazy {
        createGeneralModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    private val swarmSchema = Schema.obj(
        properties = mapOf(
            "reconSummary" to Schema.string(description = "Reconnaissance, signal landscape, and key findings"),
            "economicSummary" to Schema.string(description = "Cost, resource, market, or ROI impact summary"),
            "architectureSummary" to Schema.string(description = "Technical architecture, dependencies, and execution roadmap"),
            "executiveVerdict" to Schema.string(description = "Clear tactical verdict and immediate next action")
        )
    )

    private fun createSwarmModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = swarmSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(
                    "You are ULTRON DRONE SWARM, deploying 3 specialist reconnaissance agents (Recon, Economics, Architecture) " +
                        "plus an Executive Commander. Return strictly valid JSON matching the schema."
                )
            }
        )

    private val primarySwarmModel: GenerativeModel by lazy {
        createSwarmModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackSwarmModel: GenerativeModel by lazy {
        createSwarmModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    private val commandRouterSchema = Schema.obj(
        properties = mapOf(
            "actionType" to Schema.enumeration(
                values = DeviceActionType.entries.map { it.name },
                description = "Pick NONE for normal AI questions/chat, or the exact Android mobile action to execute."
            ),
            "targetValue" to Schema.string(
                description = "Action argument: app name (e.g. WhatsApp, YouTube), search query, phone number, volume 0-100, alarm HH:mm, timer duration (e.g. 5 min), settings target (wifi, bluetooth, display, battery, volume, accessibility), URL, or UI text to tap/type. Empty if unused."
            ),
            "secondaryValue" to Schema.string(
                description = "Optional message body for SMS/WhatsApp or label for alarm/timer. Empty if unused."
            ),
            "replyText" to Schema.string(
                description = "If actionType is NONE, give the complete helpful AI answer. If actionType is a mobile command, give a short tactical confirmation. Respond in the user's language (English, Roman Urdu, or Urdu)."
            )
        )
    )

    private fun createCommandRouterModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = commandRouterSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(
                    "You are ULTRON AI, a cybernetic mobile intelligence with both full AI Q&A capabilities and Android device control. " +
                        "Understand English, Urdu, and Roman Urdu effortlessly. " +
                        "If the user asks a question, explanation, translation, coding help, or telemetry query -> set actionType = NONE and put the full clear answer in replyText. " +
                        "If the user asks to control the phone (flashlight/torch, volume, mute, media play/pause/next/prev, open any app, search web/YouTube/Maps, call/dial, SMS, WhatsApp, alarm, timer, open settings like WiFi/Bluetooth/Battery, camera photo, Home, Back, Recents, Notifications, Quick Settings, Lock screen, Screenshot, Scroll up/down, Tap button text, Type text, Read screen) -> select the exact actionType, fill targetValue/secondaryValue, and put a brief confirmation in replyText."
                )
            }
        )

    private val primaryRouterModel: GenerativeModel by lazy {
        createCommandRouterModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackRouterModel: GenerativeModel by lazy {
        createCommandRouterModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel = primaryModel,
        fallback: GenerativeModel = fallbackModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    fun streamCommandReply(
        prompt: String,
        mode: UltronTaskMode,
        historyPairs: List<Pair<String, String>>,
        telemetrySummary: String
    ): Flow<String> = flow {
        val chatHistory: List<Content> = historyPairs.takeLast(8).map { (role, text) ->
            val modelRole = if (role == "USER") "user" else "model"
            content(modelRole) { text(text) }
        }
        val contextualPrompt = buildString {
            appendLine("[ACTIVE MODE: ${mode.badge} — ${mode.systemHint}]")
            appendLine("[TELEMETRY: $telemetrySummary]")
            appendLine()
            append(prompt)
        }

        val activeKey = customApiKey
        if (activeKey.isNotEmpty()) {
            val reply = restClient.generateContent(
                apiKey = activeKey,
                preferredModel = customModelId,
                prompt = contextualPrompt,
                systemInstruction = tacticalSystemText,
                historyPairs = historyPairs.takeLast(8)
            )
            emit(reply)
            return@flow
        }

        val fullReply = runWithFallback { model ->
            val chat = model.startChat(history = chatHistory)
            val buffer = StringBuilder()
            chat.sendMessageStream(contextualPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    emit(buffer.toString())
                }
            }
            buffer.toString()
        }
        if (fullReply.isBlank()) {
            throw IllegalStateException("Gemini returned an empty response.")
        }
    }

    suspend fun routeCommandWithDeviceActions(
        prompt: String,
        mode: UltronTaskMode,
        historyPairs: List<Pair<String, String>>,
        telemetrySummary: String,
        accessibilityEnabled: Boolean
    ): CommandActionPlan {
        val historyContext = historyPairs.takeLast(6).joinToString("\n") { (role, text) ->
            "$role: ${text.take(300)}"
        }
        val contextualPrompt = buildString {
            appendLine("[ACTIVE MODE: ${mode.badge} — ${mode.systemHint}]")
            appendLine("[TELEMETRY: $telemetrySummary]")
            appendLine("[ACCESSIBILITY FULL SCREEN CONTROL ENABLED: $accessibilityEnabled]")
            if (historyContext.isNotBlank()) {
                appendLine("[RECENT CONVERSATION]")
                appendLine(historyContext)
            }
            appendLine()
            append("USER COMMAND: ")
            append(prompt)
        }

        val activeKey = customApiKey
        val jsonString = if (activeKey.isNotEmpty()) {
            val restSchema = JSONObject().apply {
                put("type", "OBJECT")
                put(
                    "properties",
                    JSONObject().apply {
                        put(
                            "actionType",
                            JSONObject()
                                .put("type", "STRING")
                                .put("enum", JSONArray(DeviceActionType.entries.map { it.name }))
                        )
                        put("targetValue", JSONObject().put("type", "STRING"))
                        put("secondaryValue", JSONObject().put("type", "STRING"))
                        put("replyText", JSONObject().put("type", "STRING"))
                    }
                )
                put("required", JSONArray(listOf("actionType", "targetValue", "secondaryValue", "replyText")))
            }
            restClient.generateContent(
                apiKey = activeKey,
                preferredModel = customModelId,
                prompt = contextualPrompt,
                systemInstruction = "You are ULTRON AI, a cybernetic mobile intelligence with both full AI Q&A and Android device control. Understand English, Urdu, and Roman Urdu.",
                responseSchema = restSchema
            )
        } else {
            runWithFallback(
                primary = primaryRouterModel,
                fallback = fallbackRouterModel
            ) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(contextualPrompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Gemini returned an empty response.")
        }

        val json = JSONObject(jsonString)
        val action = DeviceActionType.fromWireName(json.optString("actionType", "NONE"))
        val target = json.optString("targetValue", "")
        val secondary = json.optString("secondaryValue", "")
        val reply = json.optString("replyText", "").ifBlank { "Directive processed." }

        return CommandActionPlan(
            actionType = action,
            targetValue = target,
            secondaryValue = secondary,
            replyText = reply
        )
    }

    fun streamVisionAnalysis(bitmap: Bitmap, userPrompt: String): Flow<String> = flow {
        val cleanPrompt = userPrompt.ifBlank {
            "Analyze this visual feed with Omni-Vision tactical precision. Identify objects, text, anomalies, and actionable insights."
        }
        val activeKey = customApiKey
        if (activeKey.isNotEmpty()) {
            val baos = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, baos)
            val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            emit(
                restClient.generateContent(
                    apiKey = activeKey,
                    preferredModel = customModelId,
                    prompt = cleanPrompt,
                    systemInstruction = tacticalSystemText,
                    inlineMimeType = "image/jpeg",
                    inlineBase64Data = b64
                )
            )
            return@flow
        }

        val promptContent = content {
            image(bitmap)
            text(cleanPrompt)
        }
        val result = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    emit(buffer.toString())
                }
            }
            buffer.toString()
        }
        if (result.isBlank()) {
            throw IllegalStateException("Vision analysis returned an empty response.")
        }
    }

    fun streamAudioMeetingAnalysis(audioBytes: ByteArray, mimeType: String, fileName: String): Flow<String> = flow {
        require(audioBytes.size <= 18 * 1024 * 1024) {
            "Audio recording exceeds 18MB inline limit."
        }
        val audioPrompt = "You are Black Box Scribe. Transcribe key discussion points from '$fileName', " +
            "extract decisions made, list concrete action items with owners/priorities, and highlight any risks."
        val activeKey = customApiKey
        if (activeKey.isNotEmpty()) {
            val b64 = Base64.encodeToString(audioBytes, Base64.NO_WRAP)
            emit(
                restClient.generateContent(
                    apiKey = activeKey,
                    preferredModel = customModelId,
                    prompt = audioPrompt,
                    systemInstruction = tacticalSystemText,
                    inlineMimeType = mimeType,
                    inlineBase64Data = b64
                )
            )
            return@flow
        }

        val promptContent = content {
            inlineData(audioBytes, mimeType)
            text(audioPrompt)
        }
        val result = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    emit(buffer.toString())
                }
            }
            buffer.toString()
        }
        if (result.isBlank()) {
            throw IllegalStateException("Audio analysis returned an empty response.")
        }
    }

    fun streamFileOrCodeAnalysis(
        fileName: String,
        contentText: String,
        analysisMode: String
    ): Flow<String> = flow {
        val truncated = contentText.take(60_000)
        val instruction = when (analysisMode) {
            "EXPLAIN" -> "Explain the architecture, data flow, and key logic in '$fileName' clearly."
            "SECURITY" -> "Perform a deep security and vulnerability review of '$fileName'. Flag secrets, injection risks, auth gaps, and fixes."
            else -> "Analyze '$fileName' thoroughly: summarize purpose, quality observations, bugs/edge cases, and improvements."
        }
        val fullPrompt = "$instruction\n\n--- FILE: $fileName ---\n$truncated"
        val activeKey = customApiKey
        if (activeKey.isNotEmpty()) {
            emit(
                restClient.generateContent(
                    apiKey = activeKey,
                    preferredModel = customModelId,
                    prompt = fullPrompt,
                    systemInstruction = tacticalSystemText
                )
            )
            return@flow
        }

        val result = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(fullPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    emit(buffer.toString())
                }
            }
            buffer.toString()
        }
        if (result.isBlank()) {
            throw IllegalStateException("File analysis returned an empty response.")
        }
    }

    suspend fun runDroneSwarmAnalysis(targetQuery: String): SwarmAnalysisResult {
        val swarmPrompt = "Deploy Drone Swarm reconnaissance on target query: \"$targetQuery\". " +
            "Provide deep, concrete insights across recon, economics, architecture, and an executive verdict."
        val activeKey = customApiKey
        val jsonString = if (activeKey.isNotEmpty()) {
            val restSchema = JSONObject().apply {
                put("type", "OBJECT")
                put(
                    "properties",
                    JSONObject().apply {
                        put("reconSummary", JSONObject().put("type", "STRING"))
                        put("economicSummary", JSONObject().put("type", "STRING"))
                        put("architectureSummary", JSONObject().put("type", "STRING"))
                        put("executiveVerdict", JSONObject().put("type", "STRING"))
                    }
                )
                put(
                    "required",
                    JSONArray(listOf("reconSummary", "economicSummary", "architectureSummary", "executiveVerdict"))
                )
            }
            restClient.generateContent(
                apiKey = activeKey,
                preferredModel = customModelId,
                prompt = swarmPrompt,
                systemInstruction = "You are ULTRON DRONE SWARM. Return strictly valid JSON matching the schema.",
                responseSchema = restSchema
            )
        } else {
            runWithFallback(
                primary = primarySwarmModel,
                fallback = fallbackSwarmModel
            ) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(swarmPrompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }
        }
        if (jsonString.isBlank()) {
            throw IllegalStateException("Drone Swarm returned an empty payload.")
        }
        val json = JSONObject(jsonString)
        return SwarmAnalysisResult(
            reconSummary = json.optString("reconSummary", "No recon findings."),
            economicSummary = json.optString("economicSummary", "No economic findings."),
            architectureSummary = json.optString("architectureSummary", "No architecture findings."),
            executiveVerdict = json.optString("executiveVerdict", "No executive verdict.")
        )
    }

    fun streamChronosBriefing(
        telemetrySummary: String,
        activeWorkspaceName: String,
        recentLogCount: Int,
        topCerebroTitles: List<String>
    ): Flow<String> = flow {
        val prompt = buildString {
            appendLine("Generate a crisp Chronos Executive Briefing for the operator.")
            appendLine("- Active Workspace: $activeWorkspaceName")
            appendLine("- Device Telemetry: $telemetrySummary")
            appendLine("- Recent Command Logs: $recentLogCount entries")
            if (topCerebroTitles.isNotEmpty()) {
                appendLine("- Priority Cerebro Nodes: ${topCerebroTitles.joinToString("; ")}")
            }
            appendLine("Structure into: 1) System Readiness, 2) Priority Focus Vector, 3) Recommended Immediate Directive.")
        }
        val activeKey = customApiKey
        if (activeKey.isNotEmpty()) {
            emit(
                restClient.generateContent(
                    apiKey = activeKey,
                    preferredModel = customModelId,
                    prompt = prompt,
                    systemInstruction = tacticalSystemText
                )
            )
            return@flow
        }

        val result = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    emit(buffer.toString())
                }
            }
            buffer.toString()
        }
        if (result.isBlank()) {
            throw IllegalStateException("Chronos briefing returned an empty response.")
        }
    }
}

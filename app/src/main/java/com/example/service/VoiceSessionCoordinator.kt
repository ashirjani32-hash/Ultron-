package com.example.service

import com.example.data.model.UltronTaskMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ContinuousVoiceState(
    val micLockedOn: Boolean = false,
    val recognizerListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val isThinking: Boolean = false,
    val partialTranscript: String = "",
    val streamingReply: String? = null,
    val statusNote: String = "Standby",
    val activeMode: UltronTaskMode = UltronTaskMode.NEURAL_CORE,
    val speechEnergy: Float = 0f,
    val speechTick: Long = 0L
)

interface VoiceServiceBridge {
    fun speakExternal(text: String)
    fun interruptSpeech()
}

object VoiceSessionCoordinator {
    private val _state = MutableStateFlow(ContinuousVoiceState())
    val state: StateFlow<ContinuousVoiceState> = _state.asStateFlow()

    @Volatile
    private var serviceBridge: VoiceServiceBridge? = null

    fun attachBridge(bridge: VoiceServiceBridge) {
        serviceBridge = bridge
    }

    fun detachBridge(bridge: VoiceServiceBridge) {
        if (serviceBridge === bridge) {
            serviceBridge = null
        }
    }

    fun speakThroughServiceIfActive(text: String): Boolean {
        val bridge = serviceBridge ?: return false
        if (!_state.value.micLockedOn || text.isBlank()) return false
        bridge.speakExternal(text)
        return true
    }

    fun interruptServiceSpeechIfActive() {
        serviceBridge?.interruptSpeech()
    }

    fun emitSpeechCadence(energy: Float) {
        _state.value = _state.value.copy(
            speechEnergy = energy.coerceIn(0f, 1f),
            speechTick = _state.value.speechTick + 1L
        )
    }

    fun clearSpeechCadence() {
        if (_state.value.speechEnergy != 0f) {
            _state.value = _state.value.copy(speechEnergy = 0f)
        }
    }

    fun update(transform: (ContinuousVoiceState) -> ContinuousVoiceState) {
        _state.value = transform(_state.value)
    }

    fun setActiveMode(mode: UltronTaskMode) {
        _state.value = _state.value.copy(activeMode = mode)
    }

    fun reset() {
        _state.value = ContinuousVoiceState(activeMode = _state.value.activeMode)
    }

    fun isStopDirective(text: String): Boolean {
        val norm = text.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (norm.isEmpty()) return false
        val stopCommands = listOf(
            "stop", "stop talking", "stop speaking", "ruko", "ruk", "ruk jao",
            "bas", "bas karo", "bus", "chup", "band", "band karo",
            "cancel", "quiet", "silence", "shut up", "wait", "hold on",
            "ultron stop", "hey ultron stop", "pause", "enough"
        )
        return stopCommands.any { cmd ->
            norm == cmd || norm.startsWith("$cmd ") || norm.endsWith(" $cmd")
        }
    }

    fun isLikelySelfEcho(heard: String, spokenLower: String): Boolean {
        if (spokenLower.isBlank()) return false
        val cleaned = heard.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.length < 3) return true
        val words = cleaned.split(" ").filter { it.length > 2 }
        if (words.isEmpty()) return false
        val matched = words.count { word -> spokenLower.contains(word) }
        return matched.toFloat() / words.size >= 0.72f
    }
}

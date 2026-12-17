package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class HudState(val label: String) {
    ONLINE("ONLINE"),
    LISTENING("LISTENING"),
    THINKING("THINKING"),
    SPEAKING("SPEAKING"),
    SLEEPING("SLEEPING"),
    MUTED("MUTED")
}

enum class AvatarMode(val label: String) {
    CYBERNETIC_FACE("Cybernetic Face"),
    NEURAL_ORB("Neural Reactor Orb")
}

enum class UltronTaskMode(val id: String, val badge: String, val systemHint: String) {
    NEURAL_CORE("NEURAL_CORE", "NEURAL CORE", "General tactical AI assistant. Be sharp, concise, and strategic."),
    CODE_ENGINE("CODE_ENGINE", "CODE ENGINE", "Senior systems architect & code engine. Provide clean technical solutions."),
    RECON_SCAN("RECON_SCAN", "RECON SCAN", "Intelligence & reconnaissance analyst. Focus on threats, metrics, and signals."),
    PURGE_PROTOCOL("PURGE_PROTOCOL", "PURGE PROTOCOL", "Cleanup, optimization, and defensive mitigation strategist."),
    SENTRY_WATCH("SENTRY_WATCH", "SENTRY WATCH", "Perimeter defense and anomaly monitor."),
    WORKSPACE_MATRIX("WORKSPACE_MATRIX", "WORKSPACE MATRIX", "Workflow orchestration and focus mode coordinator."),
    OMNI_VISION("OMNI_VISION", "OMNI-VISION", "Multimodal visual & optical intelligence analyst."),
    DRONE_SWARM("DRONE_SWARM", "DRONE SWARM", "Multi-angle reconnaissance swarm synthesizer."),
    CHRONOS_BRIEF("CHRONOS_BRIEF", "CHRONOS BRIEF", "Executive briefing and time-priority commander.")
}

enum class VoiceIdentityPreset(
    val id: String,
    val label: String,
    val languageTag: String,
    val pitch: Float,
    val rate: Float
) {
    ULTRON_DEEP("ULTRON_DEEP", "Ultron Deep", "en-US", 0.72f, 0.94f),
    ULTRON_HINDI("ULTRON_HINDI", "Ultron Hindi", "hi-IN", 0.78f, 0.96f),
    VISION("VISION", "Vision", "en-GB", 0.95f, 1.02f),
    APEX_BASS("APEX_BASS", "Apex Bass", "en-US", 0.62f, 0.88f),
    FRIDAY("FRIDAY", "FRIDAY", "en-IE", 1.18f, 1.08f)
}

enum class SfxEffect(val id: String, val label: String) {
    CORE_PULSE("CORE_PULSE", "Core Pulse"),
    HUD_CHIME("HUD_CHIME", "HUD Chime"),
    SONAR_PING("SONAR_PING", "Sonar Ping"),
    ALERT_SIREN("ALERT_SIREN", "Alert Siren"),
    PURGE_SWEEP("PURGE_SWEEP", "Purge Sweep"),
    LINK_HANDSHAKE("LINK_HANDSHAKE", "Link Handshake"),
    DATA_LOCK("DATA_LOCK", "Data Lock"),
    BOOT_SEQUENCE("BOOT_SEQUENCE", "Boot Sequence")
}

@Keep
@IgnoreExtraProperties
data class CommandLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "USER",
    val mode: String = UltronTaskMode.NEURAL_CORE.id,
    val content: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WorkspacePreset(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val accentHex: String = "#FF1F43",
    val sfxPreset: String = SfxEffect.CORE_PULSE.id,
    val focusMinutes: Long = 25L,
    val quickUrls: List<String> = emptyList(),
    val active: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CerebroNode(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val content: String = "",
    val tags: List<String> = emptyList(),
    val importance: Long = 5L,
    val linkedNodeIds: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DroneDossier(
    @DocumentId val id: String = "",
    val userId: String = "",
    val targetQuery: String = "",
    val reconSummary: String = "",
    val economicSummary: String = "",
    val architectureSummary: String = "",
    val executiveVerdict: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class DeviceTelemetry(
    val batteryPercent: Int = 0,
    val charging: Boolean = false,
    val batteryTempC: Float = 0f,
    val ramUsedMb: Long = 0L,
    val ramTotalMb: Long = 0L,
    val storageFreeGb: Float = 0f,
    val storageTotalGb: Float = 0f,
    val networkType: String = "OFFLINE",
    val ipAddress: String = "0.0.0.0",
    val linkSpeedMbps: Int = 0,
    val uptimeFormatted: String = "00:00:00"
)

data class LocalPreferences(
    val accentHex: String = "#FF1F43",
    val ttsEnabled: Boolean = true,
    val sfxEnabled: Boolean = true,
    val ttsPitch: Float = 0.72f,
    val ttsRate: Float = 0.94f,
    val voicePresetId: String = VoiceIdentityPreset.ULTRON_DEEP.id,
    val avatarMode: AvatarMode = AvatarMode.CYBERNETIC_FACE,
    val bridgeUrl: String = "http://192.168.1.100:8787",
    val bridgeSessionKey: String = "",
    val customGeminiApiKey: String = "",
    val customGeminiModel: String = "gemini-3.5-flash-lite"
)

data class MeetingRecording(
    val fileName: String,
    val filePath: String,
    val durationSec: Long,
    val timestampMs: Long,
    val summary: String? = null
)

data class SentryAlert(
    val id: String,
    val title: String,
    val detail: String,
    val severity: String,
    val timestampMs: Long
)

data class EndpointHealthReport(
    val url: String,
    val statusCode: Int,
    val latencyMs: Long,
    val protocol: String,
    val serverHeader: String,
    val reachable: Boolean,
    val error: String? = null
)

data class SslCertReport(
    val host: String,
    val port: Int,
    val protocol: String,
    val cipherSuite: String,
    val subject: String,
    val issuer: String,
    val validFrom: String,
    val validUntil: String,
    val sans: List<String>,
    val error: String? = null
)

data class PortScanEntry(
    val port: Int,
    val service: String,
    val open: Boolean,
    val latencyMs: Long
)

data class GitHubRepoReport(
    val fullName: String,
    val description: String,
    val stars: Int,
    val forks: Int,
    val openIssues: Int,
    val defaultBranch: String,
    val primaryLanguage: String,
    val languages: Map<String, Long>,
    val recentCommits: List<String>,
    val licenseName: String,
    val error: String? = null
)

sealed interface UiDataState<out T> {
    data object Loading : UiDataState<Nothing>
    data class Success<T>(val data: T) : UiDataState<T>
    data class Error(val message: String) : UiDataState<Nothing>
}

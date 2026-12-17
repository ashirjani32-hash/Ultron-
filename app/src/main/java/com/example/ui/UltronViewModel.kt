package com.example.ui

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.PreferencesDataStore
import com.example.data.model.AvatarMode
import com.example.data.model.CerebroNode
import com.example.data.model.CommandLog
import com.example.data.model.DeviceTelemetry
import com.example.data.model.DroneDossier
import com.example.data.model.EndpointHealthReport
import com.example.data.model.GitHubRepoReport
import com.example.data.model.HudState
import com.example.data.model.LocalPreferences
import com.example.data.model.MeetingRecording
import com.example.data.model.PortScanEntry
import com.example.data.model.SentryAlert
import com.example.data.model.SfxEffect
import com.example.data.model.SslCertReport
import com.example.data.model.UiDataState
import com.example.data.model.UltronTaskMode
import com.example.data.model.VoiceIdentityPreset
import com.example.data.model.WorkspacePreset
import com.example.data.remote.FirestoreRepository
import com.example.data.remote.GeminiAiRepository
import com.example.data.remote.NetworkReconService
import com.example.data.remote.OmniLinkBridgeService
import com.example.service.ContinuousVoiceState
import com.example.service.UltronAccessibilityService
import com.example.service.VoiceSessionCoordinator
import com.example.util.DeviceActionType
import com.example.util.DeviceControlExecutor
import com.example.util.DeviceTelemetryCollector
import com.example.util.TacticalAudioEngine
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private const val TAG = "UltronViewModel"
private const val STOP_TIMEOUT_MS = 5000L

class UltronViewModel(
    private val currentUserId: String,
    private val firestoreRepo: FirestoreRepository,
    private val aiRepo: GeminiAiRepository,
    private val prefsStore: PreferencesDataStore,
    private val reconService: NetworkReconService,
    private val bridgeService: OmniLinkBridgeService,
    private val telemetryCollector: DeviceTelemetryCollector,
    private val audioEngine: TacticalAudioEngine,
    private val deviceExecutor: DeviceControlExecutor,
    private val recordingsDir: File
) : ViewModel() {

    val preferences: StateFlow<LocalPreferences> = prefsStore.preferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = LocalPreferences()
        )

    val commandLogsState: StateFlow<UiDataState<List<CommandLog>>> =
        firestoreRepo.observeCommandLogs(currentUserId)
            .map<List<CommandLog>, UiDataState<List<CommandLog>>> { UiDataState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                val root = fsErr ?: error
                Log.w(TAG, "Error observing command logs", root)
                emit(UiDataState.Error(root.message ?: "Failed to sync command logs."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiDataState.Loading
            )

    val workspacePresetsState: StateFlow<UiDataState<List<WorkspacePreset>>> =
        firestoreRepo.observeWorkspacePresets(currentUserId)
            .map<List<WorkspacePreset>, UiDataState<List<WorkspacePreset>>> { UiDataState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                val root = fsErr ?: error
                Log.w(TAG, "Error observing workspace presets", root)
                emit(UiDataState.Error(root.message ?: "Failed to sync workspace presets."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiDataState.Loading
            )

    val cerebroNodesState: StateFlow<UiDataState<List<CerebroNode>>> =
        firestoreRepo.observeCerebroNodes(currentUserId)
            .map<List<CerebroNode>, UiDataState<List<CerebroNode>>> { UiDataState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                val root = fsErr ?: error
                Log.w(TAG, "Error observing cerebro nodes", root)
                emit(UiDataState.Error(root.message ?: "Failed to sync Cerebro nodes."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiDataState.Loading
            )

    val droneDossiersState: StateFlow<UiDataState<List<DroneDossier>>> =
        firestoreRepo.observeDroneDossiers(currentUserId)
            .map<List<DroneDossier>, UiDataState<List<DroneDossier>>> { UiDataState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                val root = fsErr ?: error
                Log.w(TAG, "Error observing drone dossiers", root)
                emit(UiDataState.Error(root.message ?: "Failed to sync Drone Swarm dossiers."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiDataState.Loading
            )

    val voiceSessionState: StateFlow<ContinuousVoiceState> = VoiceSessionCoordinator.state
    val accessibilityEnabled: StateFlow<Boolean> = UltronAccessibilityService.isConnected

    private val _hudState = MutableStateFlow(HudState.ONLINE)
    val hudState: StateFlow<HudState> = _hudState.asStateFlow()

    private val _activeMode = MutableStateFlow(UltronTaskMode.NEURAL_CORE)
    val activeMode: StateFlow<UltronTaskMode> = _activeMode.asStateFlow()

    private val _telemetry = MutableStateFlow(DeviceTelemetry())
    val telemetry: StateFlow<DeviceTelemetry> = _telemetry.asStateFlow()

    private val _streamingReply = MutableStateFlow<String?>(null)
    val streamingReply: StateFlow<String?> = _streamingReply.asStateFlow()

    private val _isAiBusy = MutableStateFlow(false)
    val isAiBusy: StateFlow<Boolean> = _isAiBusy.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    // Chronos Focus Timer
    private val _focusRemainingSec = MutableStateFlow(25 * 60L)
    val focusRemainingSec: StateFlow<Long> = _focusRemainingSec.asStateFlow()

    private val _focusRunning = MutableStateFlow(false)
    val focusRunning: StateFlow<Boolean> = _focusRunning.asStateFlow()

    private var focusTimerJob: Job? = null

    // Drone Swarm
    private val _swarmBusy = MutableStateFlow(false)
    val swarmBusy: StateFlow<Boolean> = _swarmBusy.asStateFlow()

    // Vision / Audio / File AI outputs
    private val _visionAnalysis = MutableStateFlow<String?>(null)
    val visionAnalysis: StateFlow<String?> = _visionAnalysis.asStateFlow()

    private val _visionBusy = MutableStateFlow(false)
    val visionBusy: StateFlow<Boolean> = _visionBusy.asStateFlow()

    private val _sentryArmed = MutableStateFlow(false)
    val sentryArmed: StateFlow<Boolean> = _sentryArmed.asStateFlow()

    private val _sentryAlerts = MutableStateFlow<List<SentryAlert>>(emptyList())
    val sentryAlerts: StateFlow<List<SentryAlert>> = _sentryAlerts.asStateFlow()

    private val _recordings = MutableStateFlow<List<MeetingRecording>>(emptyList())
    val recordings: StateFlow<List<MeetingRecording>> = _recordings.asStateFlow()

    private val _audioAnalysis = MutableStateFlow<String?>(null)
    val audioAnalysis: StateFlow<String?> = _audioAnalysis.asStateFlow()

    private val _audioBusy = MutableStateFlow(false)
    val audioBusy: StateFlow<Boolean> = _audioBusy.asStateFlow()

    private val _fileAnalysis = MutableStateFlow<String?>(null)
    val fileAnalysis: StateFlow<String?> = _fileAnalysis.asStateFlow()

    private val _fileBusy = MutableStateFlow(false)
    val fileBusy: StateFlow<Boolean> = _fileBusy.asStateFlow()

    // Network Recon
    private val _reconBusy = MutableStateFlow(false)
    val reconBusy: StateFlow<Boolean> = _reconBusy.asStateFlow()

    private val _endpointReport = MutableStateFlow<EndpointHealthReport?>(null)
    val endpointReport: StateFlow<EndpointHealthReport?> = _endpointReport.asStateFlow()

    private val _sslReport = MutableStateFlow<SslCertReport?>(null)
    val sslReport: StateFlow<SslCertReport?> = _sslReport.asStateFlow()

    private val _portScanResults = MutableStateFlow<List<PortScanEntry>>(emptyList())
    val portScanResults: StateFlow<List<PortScanEntry>> = _portScanResults.asStateFlow()

    private val _githubReport = MutableStateFlow<GitHubRepoReport?>(null)
    val githubReport: StateFlow<GitHubRepoReport?> = _githubReport.asStateFlow()

    // Omni-Link Bridge
    private val _bridgeStatus = MutableStateFlow("Standby — configure companion server URL and session key.")
    val bridgeStatus: StateFlow<String> = _bridgeStatus.asStateFlow()

    private val _bridgeClipboard = MutableStateFlow("")
    val bridgeClipboard: StateFlow<String> = _bridgeClipboard.asStateFlow()

    private val _bridgeBusy = MutableStateFlow(false)
    val bridgeBusy: StateFlow<Boolean> = _bridgeBusy.asStateFlow()

    // Optional Custom Gemini API Key
    private val _apiKeyStatus = MutableStateFlow("Built-in Firebase AI active (no key required)")
    val apiKeyStatus: StateFlow<String> = _apiKeyStatus.asStateFlow()

    private val _apiKeyBusy = MutableStateFlow(false)
    val apiKeyBusy: StateFlow<Boolean> = _apiKeyBusy.asStateFlow()

    init {
        viewModelScope.launch {
            prefsStore.preferencesFlow.collect { prefs ->
                audioEngine.sfxEnabled = prefs.sfxEnabled
                audioEngine.ttsEnabled = prefs.ttsEnabled
                aiRepo.updateCustomKeyConfig(prefs.customGeminiApiKey, prefs.customGeminiModel)
                if (prefs.customGeminiApiKey.isNotBlank()) {
                    _apiKeyStatus.value = "Custom Gemini API Key active • Model: ${prefs.customGeminiModel}"
                } else {
                    _apiKeyStatus.value = "Built-in Firebase AI active (works without API key)"
                }
                val preset = enumValues<VoiceIdentityPreset>()
                    .firstOrNull { it.id == prefs.voicePresetId }
                    ?: VoiceIdentityPreset.ULTRON_DEEP
                audioEngine.updateVoicePreset(preset, prefs.ttsPitch, prefs.ttsRate)
                if (!prefs.ttsEnabled && _hudState.value == HudState.ONLINE) {
                    _hudState.value = HudState.MUTED
                } else if (prefs.ttsEnabled && _hudState.value == HudState.MUTED) {
                    _hudState.value = HudState.ONLINE
                }
            }
        }

        viewModelScope.launch {
            while (isActive) {
                val snapshot = withContext(Dispatchers.IO) { telemetryCollector.collect() }
                _telemetry.value = snapshot
                delay(4000L)
            }
        }

        viewModelScope.launch {
            VoiceSessionCoordinator.state.collect { vs ->
                if (vs.micLockedOn) {
                    _hudState.value = when {
                        vs.isSpeaking -> HudState.SPEAKING
                        vs.isThinking -> HudState.THINKING
                        else -> HudState.LISTENING
                    }
                } else if (!_isAiBusy.value && _hudState.value == HudState.LISTENING) {
                    _hudState.value = if (preferences.value.ttsEnabled) HudState.ONLINE else HudState.MUTED
                }
            }
        }

        refreshRecordings()
    }

    fun onSpeakingStateChanged(speaking: Boolean) {
        if (speaking) {
            _hudState.value = HudState.SPEAKING
        } else if (_hudState.value == HudState.SPEAKING) {
            _hudState.value = when {
                VoiceSessionCoordinator.state.value.micLockedOn -> HudState.LISTENING
                preferences.value.ttsEnabled -> HudState.ONLINE
                else -> HudState.MUTED
            }
        }
    }

    fun setHudListening(listening: Boolean) {
        _hudState.value = when {
            listening || VoiceSessionCoordinator.state.value.micLockedOn -> HudState.LISTENING
            !preferences.value.ttsEnabled -> HudState.MUTED
            else -> HudState.ONLINE
        }
    }

    fun toggleSleepMode() {
        _hudState.value = if (_hudState.value == HudState.SLEEPING) {
            audioEngine.playSfx(SfxEffect.CORE_PULSE)
            when {
                VoiceSessionCoordinator.state.value.micLockedOn -> HudState.LISTENING
                preferences.value.ttsEnabled -> HudState.ONLINE
                else -> HudState.MUTED
            }
        } else {
            audioEngine.stopSpeaking()
            VoiceSessionCoordinator.interruptServiceSpeechIfActive()
            HudState.SLEEPING
        }
    }

    fun selectTaskMode(mode: UltronTaskMode) {
        _activeMode.value = mode
        VoiceSessionCoordinator.setActiveMode(mode)
        audioEngine.playSfx(SfxEffect.HUD_CHIME)
    }

    fun toggleAvatarMode() {
        val next = if (preferences.value.avatarMode == AvatarMode.CYBERNETIC_FACE) {
            AvatarMode.NEURAL_ORB
        } else {
            AvatarMode.CYBERNETIC_FACE
        }
        viewModelScope.launch { prefsStore.setAvatarMode(next) }
        audioEngine.playSfx(SfxEffect.CORE_PULSE)
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun submitCommand(rawPrompt: String, modeOverride: UltronTaskMode? = null) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty() || _isAiBusy.value) return
        val mode = modeOverride ?: _activeMode.value
        _activeMode.value = mode
        VoiceSessionCoordinator.setActiveMode(mode)

        viewModelScope.launch {
            _isAiBusy.value = true
            _hudState.value = HudState.THINKING
            _streamingReply.value = ""
            audioEngine.playSfx(SfxEffect.DATA_LOCK)

            firestoreRepo.addCommandLog(currentUserId, "USER", mode.id, prompt)

            val historyPairs = (commandLogsState.value as? UiDataState.Success)?.data
                ?.reversed()
                ?.takeLast(8)
                ?.map { it.role to it.content }
                ?: emptyList()

            val t = _telemetry.value
            val telemetrySummary =
                "BAT ${t.batteryPercent}% (${if (t.charging) "CHG" else "BAT"}, ${t.batteryTempC}°C) | " +
                    "RAM ${t.ramUsedMb}/${t.ramTotalMb}MB | NET ${t.networkType} ${t.ipAddress}"

            var latestReply = ""
            try {
                val plan = aiRepo.routeCommandWithDeviceActions(
                    prompt = prompt,
                    mode = mode,
                    historyPairs = historyPairs,
                    telemetrySummary = telemetrySummary,
                    accessibilityEnabled = accessibilityEnabled.value
                )

                if (plan.actionType == DeviceActionType.READ_SCREEN) {
                    val outcome = deviceExecutor.execute(DeviceActionType.READ_SCREEN)
                    if (outcome.screenSummary != null) {
                        aiRepo.streamCommandReply(
                            prompt = "User asked: \"$prompt\". Summarize what is visible on the device screen and answer clearly:\n${outcome.screenSummary}",
                            mode = mode,
                            historyPairs = historyPairs,
                            telemetrySummary = telemetrySummary
                        ).collect { partial ->
                            latestReply = partial
                            _streamingReply.value = partial
                        }
                    } else {
                        latestReply = outcome.messageOverride ?: plan.replyText
                    }
                } else {
                    val outcome = if (plan.actionType != DeviceActionType.NONE) {
                        deviceExecutor.execute(
                            actionType = plan.actionType,
                            targetValue = plan.targetValue,
                            secondaryValue = plan.secondaryValue
                        )
                    } else {
                        null
                    }
                    latestReply = outcome?.messageOverride ?: plan.replyText
                }

                firestoreRepo.addCommandLog(currentUserId, "ULTRON", mode.id, latestReply)
                _streamingReply.value = null
                _hudState.value = when {
                    VoiceSessionCoordinator.state.value.micLockedOn -> HudState.LISTENING
                    preferences.value.ttsEnabled -> HudState.ONLINE
                    else -> HudState.MUTED
                }
                audioEngine.playSfx(SfxEffect.HUD_CHIME)
                if (!VoiceSessionCoordinator.speakThroughServiceIfActive(latestReply)) {
                    audioEngine.speak(latestReply)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Command execution failed", e)
                _streamingReply.value = null
                _hudState.value = when {
                    VoiceSessionCoordinator.state.value.micLockedOn -> HudState.LISTENING
                    preferences.value.ttsEnabled -> HudState.ONLINE
                    else -> HudState.MUTED
                }
                _statusBanner.value = e.localizedMessage ?: "Gemini request failed."
            } finally {
                _isAiBusy.value = false
            }
        }
    }

    fun triggerChronosBriefing() {
        if (_isAiBusy.value) return
        _activeMode.value = UltronTaskMode.CHRONOS_BRIEF
        VoiceSessionCoordinator.setActiveMode(UltronTaskMode.CHRONOS_BRIEF)
        viewModelScope.launch {
            _isAiBusy.value = true
            _hudState.value = HudState.THINKING
            _streamingReply.value = ""
            audioEngine.playSfx(SfxEffect.BOOT_SEQUENCE)

            val t = _telemetry.value
            val telemetrySummary =
                "Battery ${t.batteryPercent}%, RAM ${t.ramUsedMb}/${t.ramTotalMb}MB, Storage Free ${"%.1f".format(t.storageFreeGb)}GB, Net ${t.networkType}"
            val presets = (workspacePresetsState.value as? UiDataState.Success)?.data ?: emptyList()
            val activeWorkspace = presets.firstOrNull { it.active }?.name ?: "Default Tactical Core"
            val logsCount = (commandLogsState.value as? UiDataState.Success)?.data?.size ?: 0
            val topNodes = (cerebroNodesState.value as? UiDataState.Success)?.data
                ?.take(3)
                ?.map { "${it.title} (P${it.importance})" }
                ?: emptyList()

            var finalBrief = ""
            try {
                aiRepo.streamChronosBriefing(
                    telemetrySummary = telemetrySummary,
                    activeWorkspaceName = activeWorkspace,
                    recentLogCount = logsCount,
                    topCerebroTitles = topNodes
                ).collect { partial ->
                    finalBrief = partial
                    _streamingReply.value = partial
                }
                firestoreRepo.addCommandLog(
                    currentUserId,
                    "ULTRON",
                    UltronTaskMode.CHRONOS_BRIEF.id,
                    finalBrief
                )
                _streamingReply.value = null
                _hudState.value = when {
                    VoiceSessionCoordinator.state.value.micLockedOn -> HudState.LISTENING
                    preferences.value.ttsEnabled -> HudState.ONLINE
                    else -> HudState.MUTED
                }
                if (!VoiceSessionCoordinator.speakThroughServiceIfActive(finalBrief)) {
                    audioEngine.speak(finalBrief)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chronos briefing failed", e)
                _streamingReply.value = null
                _hudState.value = if (VoiceSessionCoordinator.state.value.micLockedOn) {
                    HudState.LISTENING
                } else {
                    HudState.ONLINE
                }
                _statusBanner.value = e.localizedMessage ?: "Chronos briefing failed."
            } finally {
                _isAiBusy.value = false
            }
        }
    }

    fun clearAllCommandLogs() {
        val ids = (commandLogsState.value as? UiDataState.Success)?.data?.map { it.id }.orEmpty()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            audioEngine.playSfx(SfxEffect.PURGE_SWEEP)
            val result = firestoreRepo.clearCommandLogs(currentUserId, ids)
            result.onFailure {
                _statusBanner.value = it.localizedMessage ?: "Failed to purge command logs."
            }
        }
    }

    // --- Chronos Focus Timer ---
    fun toggleFocusTimer() {
        if (_focusRunning.value) {
            focusTimerJob?.cancel()
            _focusRunning.value = false
        } else {
            _focusRunning.value = true
            audioEngine.playSfx(SfxEffect.CORE_PULSE)
            focusTimerJob = viewModelScope.launch {
                while (isActive && _focusRemainingSec.value > 0L) {
                    delay(1000L)
                    _focusRemainingSec.value = (_focusRemainingSec.value - 1L).coerceAtLeast(0L)
                }
                if (_focusRemainingSec.value == 0L) {
                    _focusRunning.value = false
                    audioEngine.playSfx(SfxEffect.HUD_CHIME)
                    audioEngine.speak("Chronos focus cycle complete.")
                }
            }
        }
    }

    fun resetFocusTimer(minutes: Int = 25) {
        focusTimerJob?.cancel()
        _focusRunning.value = false
        _focusRemainingSec.value = minutes.coerceIn(1, 240) * 60L
    }

    // --- Matrix: Workspace Presets ---
    fun createWorkspacePreset(
        name: String,
        accentHex: String,
        sfxPreset: String,
        focusMinutes: Int,
        quickUrlsRaw: String
    ) {
        viewModelScope.launch {
            val urls = quickUrlsRaw.split(",", "\n").map { it.trim() }.filter { it.isNotEmpty() }
            val result = firestoreRepo.createWorkspacePreset(
                userId = currentUserId,
                name = name,
                accentHex = accentHex,
                sfxPreset = sfxPreset,
                focusMinutes = focusMinutes,
                quickUrls = urls,
                active = false
            )
            result.onSuccess {
                audioEngine.playSfx(SfxEffect.DATA_LOCK)
                _statusBanner.value = "Workspace preset '$name' saved."
            }.onFailure {
                _statusBanner.value = it.localizedMessage ?: "Failed to save workspace preset."
            }
        }
    }

    fun activateWorkspacePreset(preset: WorkspacePreset) {
        val allPresets = (workspacePresetsState.value as? UiDataState.Success)?.data ?: return
        viewModelScope.launch {
            val res = firestoreRepo.activateWorkspacePreset(currentUserId, preset.id, allPresets)
            res.onSuccess {
                prefsStore.setAccentHex(preset.accentHex)
                resetFocusTimer(preset.focusMinutes.toInt())
                val sfx = enumValues<SfxEffect>().firstOrNull { it.id == preset.sfxPreset }
                    ?: SfxEffect.CORE_PULSE
                audioEngine.playSfx(sfx)
                _statusBanner.value = "Activated workspace '${preset.name}'."
            }.onFailure {
                _statusBanner.value = it.localizedMessage ?: "Failed to activate workspace."
            }
        }
    }

    fun deleteWorkspacePreset(presetId: String) {
        viewModelScope.launch {
            firestoreRepo.deleteWorkspacePreset(currentUserId, presetId).onFailure {
                _statusBanner.value = it.localizedMessage ?: "Failed to delete workspace."
            }
        }
    }

    // --- Matrix: Drone Swarm ---
    fun launchDroneSwarm(targetQuery: String) {
        val query = targetQuery.trim()
        if (query.isEmpty() || _swarmBusy.value) return
        viewModelScope.launch {
            _swarmBusy.value = true
            _hudState.value = HudState.THINKING
            audioEngine.playSfx(SfxEffect.SONAR_PING)
            try {
                val report = aiRepo.runDroneSwarmAnalysis(query)
                firestoreRepo.addDroneDossier(
                    userId = currentUserId,
                    targetQuery = query,
                    reconSummary = report.reconSummary,
                    economicSummary = report.economicSummary,
                    architectureSummary = report.architectureSummary,
                    executiveVerdict = report.executiveVerdict
                ).onFailure {
                    _statusBanner.value = it.localizedMessage ?: "Failed to save dossier."
                }
                audioEngine.playSfx(SfxEffect.HUD_CHIME)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Drone swarm failed", e)
                _statusBanner.value = e.localizedMessage ?: "Drone Swarm analysis failed."
            } finally {
                _swarmBusy.value = false
                _hudState.value = if (preferences.value.ttsEnabled) HudState.ONLINE else HudState.MUTED
            }
        }
    }

    fun deleteDroneDossier(dossierId: String) {
        viewModelScope.launch {
            firestoreRepo.deleteDroneDossier(currentUserId, dossierId).onFailure {
                _statusBanner.value = it.localizedMessage ?: "Failed to delete dossier."
            }
        }
    }

    // --- Vision: Omni-Vision, Sentry Watch, Black Box Scribe, File & Code Processor ---
    fun analyzeVisionFrame(bitmap: Bitmap, prompt: String) {
        if (_visionBusy.value) return
        viewModelScope.launch {
            _visionBusy.value = true
            _visionAnalysis.value = ""
            _hudState.value = HudState.THINKING
            audioEngine.playSfx(SfxEffect.CORE_PULSE)
            try {
                aiRepo.streamVisionAnalysis(bitmap, prompt).collect { partial ->
                    _visionAnalysis.value = partial
                }
                audioEngine.playSfx(SfxEffect.HUD_CHIME)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Omni-Vision failed", e)
                _visionAnalysis.value = null
                _statusBanner.value = e.localizedMessage ?: "Omni-Vision analysis failed."
            } finally {
                _visionBusy.value = false
                _hudState.value = if (preferences.value.ttsEnabled) HudState.ONLINE else HudState.MUTED
            }
        }
    }

    fun toggleSentryWatch() {
        val armed = !_sentryArmed.value
        _sentryArmed.value = armed
        if (armed) {
            audioEngine.playSfx(SfxEffect.DATA_LOCK)
            _activeMode.value = UltronTaskMode.SENTRY_WATCH
        } else {
            audioEngine.playSfx(SfxEffect.PURGE_SWEEP)
        }
    }

    fun triggerSentryAlert(title: String = "Perimeter Anomaly Detected", detail: String = "Visual/Acoustic threshold tripped during Sentry Watch.") {
        audioEngine.playSfx(SfxEffect.ALERT_SIREN)
        val alert = SentryAlert(
            id = UUID.randomUUID().toString(),
            title = title,
            detail = detail,
            severity = "HIGH",
            timestampMs = System.currentTimeMillis()
        )
        _sentryAlerts.value = listOf(alert) + _sentryAlerts.value
    }

    fun dismissSentryAlert(alertId: String) {
        _sentryAlerts.value = _sentryAlerts.value.filterNot { it.id == alertId }
    }

    fun refreshRecordings() {
        viewModelScope.launch(Dispatchers.IO) {
            if (!recordingsDir.exists()) recordingsDir.mkdirs()
            val files = recordingsDir.listFiles { file ->
                file.isFile && (file.extension == "m4a" || file.extension == "mp4")
            }?.sortedByDescending { it.lastModified() } ?: emptyList()

            val mapped = files.map { file ->
                val durationSec = runCatching {
                    val retriever = MediaMetadataRetriever()
                    retriever.setDataSource(file.absolutePath)
                    val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    retriever.release()
                    ms / 1000L
                }.getOrDefault(0L)
                MeetingRecording(
                    fileName = file.name,
                    filePath = file.absolutePath,
                    durationSec = durationSec,
                    timestampMs = file.lastModified()
                )
            }
            _recordings.value = mapped
        }
    }

    fun analyzeMeetingRecording(recording: MeetingRecording) {
        if (_audioBusy.value) return
        viewModelScope.launch {
            _audioBusy.value = true
            _audioAnalysis.value = ""
            _hudState.value = HudState.THINKING
            audioEngine.playSfx(SfxEffect.SONAR_PING)
            try {
                val bytes = withContext(Dispatchers.IO) { File(recording.filePath).readBytes() }
                aiRepo.streamAudioMeetingAnalysis(bytes, "audio/mp4", recording.fileName)
                    .collect { partial -> _audioAnalysis.value = partial }
                audioEngine.playSfx(SfxEffect.HUD_CHIME)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Audio meeting analysis failed", e)
                _audioAnalysis.value = null
                _statusBanner.value = e.localizedMessage ?: "Failed to analyze meeting audio."
            } finally {
                _audioBusy.value = false
                _hudState.value = if (preferences.value.ttsEnabled) HudState.ONLINE else HudState.MUTED
            }
        }
    }

    fun deleteRecording(recording: MeetingRecording) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { File(recording.filePath).delete() }
            refreshRecordings()
        }
    }

    fun analyzeDocumentOrCode(fileName: String, content: String, mode: String) {
        if (_fileBusy.value) return
        viewModelScope.launch {
            _fileBusy.value = true
            _fileAnalysis.value = ""
            _hudState.value = HudState.THINKING
            audioEngine.playSfx(SfxEffect.DATA_LOCK)
            try {
                aiRepo.streamFileOrCodeAnalysis(fileName, content, mode).collect { partial ->
                    _fileAnalysis.value = partial
                }
                audioEngine.playSfx(SfxEffect.HUD_CHIME)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "File analysis failed", e)
                _fileAnalysis.value = null
                _statusBanner.value = e.localizedMessage ?: "Failed to inspect file."
            } finally {
                _fileBusy.value = false
                _hudState.value = if (preferences.value.ttsEnabled) HudState.ONLINE else HudState.MUTED
            }
        }
    }

    // --- Cerebro Knowledge Graph ---
    fun createCerebroNode(
        title: String,
        content: String,
        tagsRaw: String,
        importance: Int,
        linkedIds: List<String>
    ) {
        viewModelScope.launch {
            val tags = tagsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            firestoreRepo.createCerebroNode(
                userId = currentUserId,
                title = title,
                content = content,
                tags = tags,
                importance = importance,
                linkedNodeIds = linkedIds
            ).onSuccess {
                audioEngine.playSfx(SfxEffect.DATA_LOCK)
            }.onFailure {
                _statusBanner.value = it.localizedMessage ?: "Failed to create Cerebro node."
            }
        }
    }

    fun toggleCerebroLink(sourceNode: CerebroNode, targetNodeId: String) {
        if (sourceNode.id == targetNodeId) return
        val updatedLinks = if (targetNodeId in sourceNode.linkedNodeIds) {
            sourceNode.linkedNodeIds - targetNodeId
        } else {
            sourceNode.linkedNodeIds + targetNodeId
        }
        viewModelScope.launch {
            firestoreRepo.updateCerebroNode(
                userId = currentUserId,
                nodeId = sourceNode.id,
                title = sourceNode.title,
                content = sourceNode.content,
                tags = sourceNode.tags,
                importance = sourceNode.importance.toInt(),
                linkedNodeIds = updatedLinks
            ).onSuccess {
                audioEngine.playSfx(SfxEffect.LINK_HANDSHAKE)
            }.onFailure {
                _statusBanner.value = it.localizedMessage ?: "Failed to update node links."
            }
        }
    }

    fun updateCerebroNodeDetails(
        node: CerebroNode,
        title: String,
        content: String,
        tagsRaw: String,
        importance: Int
    ) {
        val tags = tagsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        viewModelScope.launch {
            firestoreRepo.updateCerebroNode(
                userId = currentUserId,
                nodeId = node.id,
                title = title,
                content = content,
                tags = tags,
                importance = importance,
                linkedNodeIds = node.linkedNodeIds
            ).onSuccess {
                audioEngine.playSfx(SfxEffect.DATA_LOCK)
            }.onFailure {
                _statusBanner.value = it.localizedMessage ?: "Failed to update node."
            }
        }
    }

    fun deleteCerebroNode(nodeId: String) {
        viewModelScope.launch {
            firestoreRepo.deleteCerebroNode(currentUserId, nodeId).onFailure {
                _statusBanner.value = it.localizedMessage ?: "Failed to delete node."
            }
        }
    }

    // --- Network Recon & Cloud Watchtower ---
    fun runEndpointHealthCheck(url: String) {
        if (_reconBusy.value || url.isBlank()) return
        viewModelScope.launch {
            _reconBusy.value = true
            audioEngine.playSfx(SfxEffect.SONAR_PING)
            _endpointReport.value = reconService.checkEndpointHealth(url)
            _reconBusy.value = false
        }
    }

    fun runSslInspection(host: String) {
        if (_reconBusy.value || host.isBlank()) return
        viewModelScope.launch {
            _reconBusy.value = true
            audioEngine.playSfx(SfxEffect.SONAR_PING)
            _sslReport.value = reconService.inspectSslCertificate(host)
            _reconBusy.value = false
        }
    }

    fun runPortScan(host: String) {
        if (_reconBusy.value || host.isBlank()) return
        viewModelScope.launch {
            _reconBusy.value = true
            audioEngine.playSfx(SfxEffect.SONAR_PING)
            _portScanResults.value = reconService.scanCommonPorts(host)
            _reconBusy.value = false
        }
    }

    fun runGitHubInspection(ownerRepo: String) {
        if (_reconBusy.value || ownerRepo.isBlank()) return
        viewModelScope.launch {
            _reconBusy.value = true
            audioEngine.playSfx(SfxEffect.SONAR_PING)
            _githubReport.value = reconService.inspectGitHubRepo(ownerRepo)
            _reconBusy.value = false
        }
    }

    // --- Omni-Link Desktop Bridge ---
    fun saveBridgeConfig(url: String, sessionKey: String) {
        viewModelScope.launch {
            prefsStore.setBridgeConfig(url, sessionKey)
            audioEngine.playSfx(SfxEffect.DATA_LOCK)
            _bridgeStatus.value = "Bridge credentials saved locally."
        }
    }

    fun pingBridge() {
        val url = preferences.value.bridgeUrl
        if (_bridgeBusy.value || url.isBlank()) return
        viewModelScope.launch {
            _bridgeBusy.value = true
            val res = bridgeService.pingServer(url)
            _bridgeStatus.value = res.message
            audioEngine.playSfx(if (res.success) SfxEffect.LINK_HANDSHAKE else SfxEffect.ALERT_SIREN)
            _bridgeBusy.value = false
        }
    }

    fun wakeWorkstation() {
        val prefs = preferences.value
        if (_bridgeBusy.value) return
        viewModelScope.launch {
            _bridgeBusy.value = true
            val res = bridgeService.wakeWorkstation(prefs.bridgeUrl, prefs.bridgeSessionKey)
            _bridgeStatus.value = res.message
            audioEngine.playSfx(if (res.success) SfxEffect.CORE_PULSE else SfxEffect.ALERT_SIREN)
            _bridgeBusy.value = false
        }
    }

    fun sendBridgeControl(command: String) {
        val prefs = preferences.value
        if (_bridgeBusy.value) return
        viewModelScope.launch {
            _bridgeBusy.value = true
            val res = bridgeService.sendSystemControl(prefs.bridgeUrl, prefs.bridgeSessionKey, command)
            _bridgeStatus.value = res.message
            audioEngine.playSfx(if (res.success) SfxEffect.HUD_CHIME else SfxEffect.ALERT_SIREN)
            _bridgeBusy.value = false
        }
    }

    fun relayToBridge(text: String) {
        val prefs = preferences.value
        if (_bridgeBusy.value || text.isBlank()) return
        viewModelScope.launch {
            _bridgeBusy.value = true
            val res = bridgeService.relayCommand(prefs.bridgeUrl, prefs.bridgeSessionKey, text)
            _bridgeStatus.value = res.message
            audioEngine.playSfx(if (res.success) SfxEffect.LINK_HANDSHAKE else SfxEffect.ALERT_SIREN)
            _bridgeBusy.value = false
        }
    }

    fun pushBridgeClipboard(text: String) {
        val prefs = preferences.value
        if (_bridgeBusy.value || text.isBlank()) return
        viewModelScope.launch {
            _bridgeBusy.value = true
            val res = bridgeService.pushEncryptedClipboard(prefs.bridgeUrl, prefs.bridgeSessionKey, text)
            _bridgeStatus.value = res.message
            audioEngine.playSfx(if (res.success) SfxEffect.DATA_LOCK else SfxEffect.ALERT_SIREN)
            _bridgeBusy.value = false
        }
    }

    fun fetchBridgeClipboard() {
        val prefs = preferences.value
        if (_bridgeBusy.value) return
        viewModelScope.launch {
            _bridgeBusy.value = true
            val res = bridgeService.fetchEncryptedClipboard(prefs.bridgeUrl, prefs.bridgeSessionKey)
            _bridgeStatus.value = res.message
            if (res.success && res.payload != null) {
                _bridgeClipboard.value = res.payload
                audioEngine.playSfx(SfxEffect.LINK_HANDSHAKE)
            } else {
                audioEngine.playSfx(SfxEffect.ALERT_SIREN)
            }
            _bridgeBusy.value = false
        }
    }

    // --- Audio Matrix & Theme Preferences ---
    fun playSfx(effect: SfxEffect) {
        audioEngine.playSfx(effect)
    }

    fun selectVoicePreset(preset: VoiceIdentityPreset) {
        viewModelScope.launch {
            prefsStore.setVoicePreset(preset)
            audioEngine.updateVoicePreset(preset, preset.pitch, preset.rate)
            audioEngine.speak("Voice matrix calibrated to ${preset.label}.")
        }
    }

    fun setTtsPitch(pitch: Float) {
        viewModelScope.launch { prefsStore.setTtsPitch(pitch) }
    }

    fun setTtsRate(rate: Float) {
        viewModelScope.launch { prefsStore.setTtsRate(rate) }
    }

    fun setTtsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setTtsEnabled(enabled)
            if (!enabled) {
                audioEngine.stopSpeaking()
                VoiceSessionCoordinator.interruptServiceSpeechIfActive()
            }
        }
    }

    fun setSfxEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setSfxEnabled(enabled) }
    }

    fun setAccentHex(hex: String) {
        viewModelScope.launch {
            prefsStore.setAccentHex(hex)
            audioEngine.playSfx(SfxEffect.CORE_PULSE)
        }
    }

    fun openMobileAccessibilitySettings() {
        deviceExecutor.openAccessibilitySettings()
    }

    fun runQuickDeviceAction(
        actionType: DeviceActionType,
        targetValue: String = "",
        secondaryValue: String = ""
    ) {
        val outcome = deviceExecutor.execute(actionType, targetValue, secondaryValue)
        if (!outcome.messageOverride.isNullOrBlank()) {
            _statusBanner.value = outcome.messageOverride
        }
    }

    fun saveAndVerifyCustomApiKey(rawKey: String) {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            clearCustomApiKey()
            return
        }
        if (_apiKeyBusy.value) return
        viewModelScope.launch {
            _apiKeyBusy.value = true
            _apiKeyStatus.value = "Verifying Gemini API key & detecting free-tier model..."
            val result = aiRepo.verifyCustomApiKey(trimmed)
            result.onSuccess { detectedModel ->
                prefsStore.setCustomGeminiConfig(trimmed, detectedModel)
                aiRepo.updateCustomKeyConfig(trimmed, detectedModel)
                audioEngine.playSfx(SfxEffect.LINK_HANDSHAKE)
                _apiKeyStatus.value = "Connected via Custom API Key • Model: $detectedModel"
                _statusBanner.value = "Gemini connected with your API key ($detectedModel)."
            }.onFailure { err ->
                audioEngine.playSfx(SfxEffect.ALERT_SIREN)
                val msg = err.localizedMessage ?: "API key verification failed."
                _apiKeyStatus.value = msg
                _statusBanner.value = msg
            }
            _apiKeyBusy.value = false
        }
    }

    fun clearCustomApiKey() {
        viewModelScope.launch {
            prefsStore.clearCustomGeminiConfig()
            aiRepo.updateCustomKeyConfig("", "gemini-3.5-flash-lite")
            audioEngine.playSfx(SfxEffect.CORE_PULSE)
            _apiKeyStatus.value = "Built-in Firebase AI active (works without API key)"
            _statusBanner.value = "Switched back to built-in Firebase AI (no key required)."
        }
    }

    override fun onCleared() {
        super.onCleared()
        focusTimerJob?.cancel()
        audioEngine.shutdown()
    }
}

package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.PreferencesDataStore
import com.example.data.model.SfxEffect
import com.example.data.model.UltronTaskMode
import com.example.data.model.VoiceIdentityPreset
import com.example.data.remote.FirestoreRepository
import com.example.data.remote.GeminiAiRepository
import com.example.util.DeviceActionType
import com.example.util.DeviceControlExecutor
import com.example.util.DeviceTelemetryCollector
import com.example.util.TacticalAudioEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class UltronVoiceService : Service(), VoiceServiceBridge {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var prefsStore: PreferencesDataStore
    private lateinit var audioEngine: TacticalAudioEngine
    private lateinit var aiRepo: GeminiAiRepository
    private lateinit var firestoreRepo: FirestoreRepository
    private lateinit var telemetryCollector: DeviceTelemetryCollector
    private lateinit var deviceExecutor: DeviceControlExecutor

    private var speechRecognizer: SpeechRecognizer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var activeAiJob: Job? = null
    private var prefsJob: Job? = null

    private var isContinuousActive = false
    private var currentSpokenLower = ""
    private val recentTurns = mutableListOf<Pair<String, String>>()

    private val restartRunnable = Runnable {
        if (isContinuousActive) {
            beginRecognitionCycle()
        }
    }

    private val endOfSpeechWatchdog = Runnable {
        if (isContinuousActive) {
            Log.w(TAG, "SpeechRecognizer watchdog reset after end-of-speech")
            createOrResetRecognizer()
            beginRecognitionCycle()
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        prefsStore = PreferencesDataStore(applicationContext)
        aiRepo = GeminiAiRepository()
        telemetryCollector = DeviceTelemetryCollector(applicationContext)
        deviceExecutor = DeviceControlExecutor(applicationContext)
        val dbId = getString(R.string.firestore_database_id)
        firestoreRepo = FirestoreRepository(FirebaseFirestore.getInstance(dbId))

        audioEngine = TacticalAudioEngine(applicationContext) { speaking ->
            mainHandler.post {
                if (!speaking) {
                    currentSpokenLower = ""
                }
                VoiceSessionCoordinator.update {
                    it.copy(
                        isSpeaking = speaking,
                        statusNote = when {
                            speaking -> "Speaking • Speak anytime to interrupt"
                            it.isThinking -> "Thinking..."
                            it.micLockedOn -> "Mic locked ON • Listening continuously"
                            else -> "Standby"
                        }
                    )
                }
                if (isContinuousActive) {
                    refreshNotification()
                }
            }
        }

        VoiceSessionCoordinator.attachBridge(this)

        prefsJob = serviceScope.launch {
            prefsStore.preferencesFlow.collect { prefs ->
                audioEngine.sfxEnabled = prefs.sfxEnabled
                audioEngine.ttsEnabled = prefs.ttsEnabled
                aiRepo.updateCustomKeyConfig(prefs.customGeminiApiKey, prefs.customGeminiModel)
                val preset = enumValues<VoiceIdentityPreset>()
                    .firstOrNull { it.id == prefs.voicePresetId }
                    ?: VoiceIdentityPreset.ULTRON_DEEP
                audioEngine.updateVoicePreset(preset, prefs.ttsPitch, prefs.ttsRate)
            }
        }
    }

    override fun speakExternal(text: String) {
        mainHandler.post {
            if (!isContinuousActive || text.isBlank()) return@post
            serviceScope.launch {
                val prefs = prefsStore.preferencesFlow.first()
                if (prefs.ttsEnabled) {
                    currentSpokenLower = text.lowercase()
                    audioEngine.speak(text)
                    refreshNotification()
                }
            }
        }
    }

    override fun interruptSpeech() {
        mainHandler.post {
            interruptSpeechAndCancelAi(keepMic = isContinuousActive, cancelAi = true)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_MIC -> {
                stopContinuousSession()
                return START_NOT_STICKY
            }
            ACTION_INTERRUPT_SPEAKING -> {
                interruptSpeechAndCancelAi(keepMic = true, cancelAi = true)
                return START_STICKY
            }
            ACTION_START_MIC, null -> {
                val modeId = intent?.getStringExtra(EXTRA_MODE_ID)
                if (!modeId.isNullOrBlank()) {
                    val mode = enumValues<UltronTaskMode>().firstOrNull { it.id == modeId }
                    if (mode != null) VoiceSessionCoordinator.setActiveMode(mode)
                }
                startContinuousSession()
            }
        }
        return START_STICKY
    }

    private fun startContinuousSession() {
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasMic) {
            VoiceSessionCoordinator.update {
                it.copy(micLockedOn = false, statusNote = "Microphone permission required.")
            }
            stopSelf()
            return
        }

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            VoiceSessionCoordinator.update {
                it.copy(micLockedOn = false, statusNote = "Speech recognition unavailable on device.")
            }
            stopSelf()
            return
        }

        val notification = buildNotification("Mic locked ON • Background & barge-in active")
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                0
            }
        )

        if (!isContinuousActive) {
            isContinuousActive = true
            acquireWakeLock()
            audioEngine.playSfx(SfxEffect.CORE_PULSE)
            VoiceSessionCoordinator.update {
                it.copy(
                    micLockedOn = true,
                    statusNote = "Mic locked ON • Background & barge-in active"
                )
            }
            createOrResetRecognizer()
            beginRecognitionCycle()
        } else {
            refreshNotification()
        }
    }

    private fun stopContinuousSession() {
        isContinuousActive = false
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.removeCallbacks(endOfSpeechWatchdog)
        activeAiJob?.cancel()
        activeAiJob = null
        currentSpokenLower = ""
        audioEngine.stopSpeaking()
        audioEngine.playSfx(SfxEffect.PURGE_SWEEP)
        destroyRecognizer()
        releaseWakeLock()
        VoiceSessionCoordinator.reset()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun interruptSpeechAndCancelAi(keepMic: Boolean, cancelAi: Boolean) {
        if (cancelAi) {
            activeAiJob?.cancel()
            activeAiJob = null
        }
        currentSpokenLower = ""
        audioEngine.stopSpeaking()
        VoiceSessionCoordinator.update {
            it.copy(
                isSpeaking = false,
                isThinking = if (cancelAi) false else it.isThinking,
                streamingReply = if (cancelAi) null else it.streamingReply,
                statusNote = if (keepMic) "Interrupted — listening..." else "Standby"
            )
        }
        if (isContinuousActive) refreshNotification()
    }

    private fun createOrResetRecognizer() {
        destroyRecognizer()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(applicationContext).apply {
            setRecognitionListener(createRecognitionListener())
        }
    }

    private fun destroyRecognizer() {
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    private fun beginRecognitionCycle() {
        if (!isContinuousActive) return
        mainHandler.removeCallbacks(endOfSpeechWatchdog)
        if (speechRecognizer == null) {
            createOrResetRecognizer()
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L)
        }
        runCatching {
            speechRecognizer?.startListening(intent)
            VoiceSessionCoordinator.update { it.copy(recognizerListening = true) }
        }.onFailure { err ->
            Log.w(TAG, "startListening failed, recreating recognizer", err)
            createOrResetRecognizer()
            scheduleRestart(450L)
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        mainHandler.removeCallbacks(restartRunnable)
        if (isContinuousActive) {
            mainHandler.postDelayed(restartRunnable, delayMs)
        }
    }

    private fun createRecognitionListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            mainHandler.removeCallbacks(endOfSpeechWatchdog)
            VoiceSessionCoordinator.update { it.copy(recognizerListening = true) }
        }

        override fun onBeginningOfSpeech() {
            mainHandler.removeCallbacks(endOfSpeechWatchdog)
        }

        override fun onRmsChanged(rmsdB: Float) {
            // Live voice level callback from SpeechRecognizer; barge-in is verified via partial/final text
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            VoiceSessionCoordinator.update { it.copy(recognizerListening = false) }
            mainHandler.removeCallbacks(endOfSpeechWatchdog)
            if (isContinuousActive) {
                mainHandler.postDelayed(endOfSpeechWatchdog, 6000L)
            }
        }

        override fun onError(error: Int) {
            mainHandler.removeCallbacks(endOfSpeechWatchdog)
            VoiceSessionCoordinator.update {
                it.copy(recognizerListening = false, partialTranscript = "")
            }
            if (!isContinuousActive) return
            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    VoiceSessionCoordinator.update {
                        it.copy(micLockedOn = false, statusNote = "Microphone permission denied.")
                    }
                    stopContinuousSession()
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_CLIENT,
                SpeechRecognizer.ERROR_AUDIO -> {
                    createOrResetRecognizer()
                    scheduleRestart(450L)
                }
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    scheduleRestart(150L)
                }
                else -> {
                    scheduleRestart(350L)
                }
            }
        }

        override fun onResults(results: Bundle?) {
            mainHandler.removeCallbacks(endOfSpeechWatchdog)
            VoiceSessionCoordinator.update {
                it.copy(recognizerListening = false, partialTranscript = "")
            }
            val spoken = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()

            if (spoken.isNotBlank()) {
                handleSpokenUtterance(spoken)
            }
            scheduleRestart(160L)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isBlank()) return

            VoiceSessionCoordinator.update { it.copy(partialTranscript = partial) }

            val currentState = VoiceSessionCoordinator.state.value
            if (currentState.isSpeaking) {
                val isStop = VoiceSessionCoordinator.isStopDirective(partial)
                val isUserVoice = partial.length >= 3 &&
                    !VoiceSessionCoordinator.isLikelySelfEcho(partial, currentSpokenLower)
                if (isStop || isUserVoice) {
                    interruptSpeechAndCancelAi(keepMic = true, cancelAi = isStop)
                }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun handleSpokenUtterance(spoken: String) {
        val currentState = VoiceSessionCoordinator.state.value
        val isStop = VoiceSessionCoordinator.isStopDirective(spoken)

        if (currentState.isSpeaking && !isStop &&
            VoiceSessionCoordinator.isLikelySelfEcho(spoken, currentSpokenLower)
        ) {
            return
        }

        if (isStop) {
            interruptSpeechAndCancelAi(keepMic = true, cancelAi = true)
            audioEngine.playSfx(SfxEffect.DATA_LOCK)
            VoiceSessionCoordinator.update {
                it.copy(statusNote = "Stopped by voice — listening for next command...")
            }
            refreshNotification()
            return
        }

        if (currentState.isSpeaking || currentState.isThinking) {
            interruptSpeechAndCancelAi(keepMic = true, cancelAi = true)
        }

        processVoiceCommand(spoken)
    }

    private fun processVoiceCommand(prompt: String) {
        val mode = VoiceSessionCoordinator.state.value.activeMode
        activeAiJob?.cancel()
        activeAiJob = serviceScope.launch {
            VoiceSessionCoordinator.update {
                it.copy(
                    isThinking = true,
                    streamingReply = "",
                    statusNote = "Thinking..."
                )
            }
            refreshNotification()
            audioEngine.playSfx(SfxEffect.DATA_LOCK)

            val uid = Firebase.auth.currentUser?.uid
            if (!uid.isNullOrBlank()) {
                firestoreRepo.addCommandLog(uid, "USER", mode.id, prompt)
            }

            val telemetry = withContext(Dispatchers.IO) { telemetryCollector.collect() }
            val telemetrySummary =
                "BAT ${telemetry.batteryPercent}% | RAM ${telemetry.ramUsedMb}/${telemetry.ramTotalMb}MB | NET ${telemetry.networkType}"

            var reply = ""
            try {
                val accEnabled = UltronAccessibilityService.isConnected.value
                val plan = aiRepo.routeCommandWithDeviceActions(
                    prompt = prompt,
                    mode = mode,
                    historyPairs = recentTurns.toList(),
                    telemetrySummary = telemetrySummary,
                    accessibilityEnabled = accEnabled
                )

                if (plan.actionType == DeviceActionType.READ_SCREEN) {
                    val outcome = withContext(Dispatchers.Main) {
                        deviceExecutor.execute(DeviceActionType.READ_SCREEN)
                    }
                    if (outcome.screenSummary != null) {
                        aiRepo.streamCommandReply(
                            prompt = "User asked: \"$prompt\". Summarize what is visible on the device screen and answer clearly:\n${outcome.screenSummary}",
                            mode = mode,
                            historyPairs = recentTurns.toList(),
                            telemetrySummary = telemetrySummary
                        ).collect { partial ->
                            reply = partial
                            VoiceSessionCoordinator.update { it.copy(streamingReply = partial) }
                        }
                    } else {
                        reply = outcome.messageOverride ?: plan.replyText
                    }
                } else {
                    val outcome = if (plan.actionType != DeviceActionType.NONE) {
                        withContext(Dispatchers.Main) {
                            deviceExecutor.execute(
                                actionType = plan.actionType,
                                targetValue = plan.targetValue,
                                secondaryValue = plan.secondaryValue
                            )
                        }
                    } else {
                        null
                    }
                    reply = outcome?.messageOverride ?: plan.replyText
                }

                recentTurns.add("USER" to prompt)
                recentTurns.add("ULTRON" to reply)
                if (recentTurns.size > 10) {
                    repeat(recentTurns.size - 10) { recentTurns.removeAt(0) }
                }

                if (!uid.isNullOrBlank()) {
                    firestoreRepo.addCommandLog(uid, "ULTRON", mode.id, reply)
                }

                VoiceSessionCoordinator.update {
                    it.copy(
                        isThinking = false,
                        streamingReply = null,
                        statusNote = if (isContinuousActive) "Speaking • Speak anytime to interrupt" else "Online"
                    )
                }

                val prefs = prefsStore.preferencesFlow.first()
                if (prefs.ttsEnabled && reply.isNotBlank()) {
                    currentSpokenLower = reply.lowercase()
                    audioEngine.speak(reply)
                } else {
                    audioEngine.playSfx(SfxEffect.HUD_CHIME)
                }
                refreshNotification()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Background voice Gemini error", e)
                VoiceSessionCoordinator.update {
                    it.copy(
                        isThinking = false,
                        streamingReply = null,
                        statusNote = e.localizedMessage ?: "AI error — still listening"
                    )
                }
                refreshNotification()
            }
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "UltronAI::ContinuousVoiceWakeLock")
            .apply {
                setReferenceCounted(false)
                acquire(4 * 60 * 60 * 1000L)
            }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Ultron Continuous Voice Link",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps Ultron AI hands-free microphone active in background and on lock screen."
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setSound(null, null)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(statusText: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            100,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            101,
            Intent(this, UltronVoiceService::class.java).apply { action = ACTION_STOP_MIC },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val interruptIntent = PendingIntent.getService(
            this,
            102,
            Intent(this, UltronVoiceService::class.java).apply { action = ACTION_INTERRUPT_SPEAKING },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("ULTRON AI • HANDS-FREE MIC ON")
            .setContentText(statusText)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_media_pause, "INTERRUPT", interruptIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "STOP MIC", stopIntent)
            .build()
    }

    private fun refreshNotification() {
        val note = VoiceSessionCoordinator.state.value.statusNote
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(note))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        VoiceSessionCoordinator.detachBridge(this)
        isContinuousActive = false
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.removeCallbacks(endOfSpeechWatchdog)
        activeAiJob?.cancel()
        prefsJob?.cancel()
        destroyRecognizer()
        releaseWakeLock()
        audioEngine.shutdown()
        VoiceSessionCoordinator.reset()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "UltronVoiceService"
        private const val CHANNEL_ID = "ultron_voice_channel"
        private const val NOTIFICATION_ID = 4041

        const val ACTION_START_MIC = "com.example.action.START_CONTINUOUS_MIC"
        const val ACTION_STOP_MIC = "com.example.action.STOP_CONTINUOUS_MIC"
        const val ACTION_INTERRUPT_SPEAKING = "com.example.action.INTERRUPT_SPEAKING"
        const val EXTRA_MODE_ID = "extra_mode_id"

        fun start(context: Context, mode: UltronTaskMode) {
            val intent = Intent(context, UltronVoiceService::class.java).apply {
                action = ACTION_START_MIC
                putExtra(EXTRA_MODE_ID, mode.id)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, UltronVoiceService::class.java).apply {
                action = ACTION_STOP_MIC
            }
            context.startService(intent)
        }

        fun interrupt(context: Context) {
            val intent = Intent(context, UltronVoiceService::class.java).apply {
                action = ACTION_INTERRUPT_SPEAKING
            }
            context.startService(intent)
        }
    }
}

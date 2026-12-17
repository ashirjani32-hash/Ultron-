package com.example.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.data.model.SfxEffect
import com.example.data.model.VoiceIdentityPreset
import com.example.service.VoiceSessionCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class TacticalAudioEngine(
    context: Context,
    private val onSpeakingStateChanged: (Boolean) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    @Volatile
    private var activeUtteranceId: String? = null

    @Volatile
    private var activeCleanText: String = ""

    @Volatile
    var sfxEnabled: Boolean = true

    @Volatile
    var ttsEnabled: Boolean = true

    @Volatile
    var currentPitch: Float = VoiceIdentityPreset.ULTRON_DEEP.pitch

    @Volatile
    var currentRate: Float = VoiceIdentityPreset.ULTRON_DEEP.rate

    @Volatile
    var currentLocale: Locale = Locale.forLanguageTag(VoiceIdentityPreset.ULTRON_DEEP.languageTag)

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                applyVoiceSettings()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        if (utteranceId == activeUtteranceId) {
                            VoiceSessionCoordinator.emitSpeechCadence(0.75f)
                            onSpeakingStateChanged(true)
                        }
                    }

                    override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                        if (utteranceId == activeUtteranceId) {
                            val text = activeCleanText
                            val word = if (start in 0..text.length && end in start..text.length) {
                                text.substring(start, end)
                            } else {
                                ""
                            }
                            val vowelCount = word.count { it.lowercaseChar() in "aeiouy" }
                            val energy = (0.48f + (vowelCount * 0.14f)).coerceIn(0.45f, 1.0f)
                            VoiceSessionCoordinator.emitSpeechCadence(energy)
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        if (utteranceId == activeUtteranceId) {
                            activeUtteranceId = null
                            activeCleanText = ""
                            VoiceSessionCoordinator.clearSpeechCadence()
                            onSpeakingStateChanged(false)
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (utteranceId == activeUtteranceId) {
                            activeUtteranceId = null
                            activeCleanText = ""
                            VoiceSessionCoordinator.clearSpeechCadence()
                            onSpeakingStateChanged(false)
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        if (utteranceId == activeUtteranceId) {
                            activeUtteranceId = null
                            activeCleanText = ""
                            VoiceSessionCoordinator.clearSpeechCadence()
                            onSpeakingStateChanged(false)
                        }
                    }

                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        if (utteranceId == activeUtteranceId) {
                            activeUtteranceId = null
                            activeCleanText = ""
                            VoiceSessionCoordinator.clearSpeechCadence()
                            onSpeakingStateChanged(false)
                        }
                    }
                })
            } else {
                Log.w("TacticalAudioEngine", "TTS init failed with status $status")
            }
        }
    }

    fun updateVoicePreset(preset: VoiceIdentityPreset, pitch: Float, rate: Float) {
        currentLocale = Locale.forLanguageTag(preset.languageTag)
        currentPitch = pitch
        currentRate = rate
        applyVoiceSettings()
    }

    private fun applyVoiceSettings() {
        val engine = tts ?: return
        if (!ttsReady) return
        engine.language = currentLocale
        engine.setPitch(currentPitch.coerceIn(0.4f, 1.8f))
        engine.setSpeechRate(currentRate.coerceIn(0.5f, 1.8f))
    }

    fun speak(text: String) {
        if (!ttsEnabled || !ttsReady || text.isBlank()) return
        applyVoiceSettings()
        val clean = text.replace(Regex("[*#`_]"), " ").take(1200)
        val utteranceId = UUID.randomUUID().toString()
        activeCleanText = clean
        activeUtteranceId = utteranceId
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
        }
        VoiceSessionCoordinator.emitSpeechCadence(0.68f)
        onSpeakingStateChanged(true)
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
    }

    fun stopSpeaking() {
        activeUtteranceId = null
        activeCleanText = ""
        VoiceSessionCoordinator.clearSpeechCadence()
        tts?.stop()
        onSpeakingStateChanged(false)
    }

    fun playSfx(effect: SfxEffect) {
        if (!sfxEnabled) return
        scope.launch {
            runCatching {
                val pcm = synthesizeEffect(effect)
                playPcm(pcm)
            }.onFailure {
                Log.w("TacticalAudioEngine", "SFX playback failed: ${it.message}")
            }
        }
    }

    private fun synthesizeEffect(effect: SfxEffect): ShortArray {
        val sampleRate = 22050
        return when (effect) {
            SfxEffect.CORE_PULSE -> toneSweep(sampleRate, 0.28f, 180.0, 520.0, 0.45)
            SfxEffect.HUD_CHIME -> dualTone(sampleRate, 0.22f, 880.0, 1320.0)
            SfxEffect.SONAR_PING -> toneSweep(sampleRate, 0.35f, 1450.0, 1420.0, 0.5)
            SfxEffect.ALERT_SIREN -> multiSweep(sampleRate, 0.55f, 620.0, 980.0, cycles = 3)
            SfxEffect.PURGE_SWEEP -> toneSweep(sampleRate, 0.38f, 1100.0, 140.0, 0.45)
            SfxEffect.LINK_HANDSHAKE -> dualTone(sampleRate, 0.26f, 523.25, 1046.5)
            SfxEffect.DATA_LOCK -> toneSweep(sampleRate, 0.18f, 440.0, 780.0, 0.4)
            SfxEffect.BOOT_SEQUENCE -> bootChords(sampleRate)
        }
    }

    private fun toneSweep(
        sampleRate: Int,
        durationSec: Float,
        startFreq: Double,
        endFreq: Double,
        amplitude: Double
    ): ShortArray {
        val count = (sampleRate * durationSec).toInt()
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val freq = startFreq + (endFreq - startFreq) * t
            val env = sin(PI * t) * exp(-1.5 * t)
            phase += 2.0 * PI * freq / sampleRate
            out[i] = (sin(phase) * env * amplitude * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun dualTone(sampleRate: Int, durationSec: Float, f1: Double, f2: Double): ShortArray {
        val count = (sampleRate * durationSec).toInt()
        val out = ShortArray(count)
        val half = count / 2
        for (i in 0 until count) {
            val freq = if (i < half) f1 else f2
            val localT = (if (i < half) i else i - half).toDouble() / half
            val env = exp(-3.2 * localT) * 0.45
            val angle = 2.0 * PI * freq * i / sampleRate
            out[i] = (sin(angle) * env * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun multiSweep(
        sampleRate: Int,
        durationSec: Float,
        lowFreq: Double,
        highFreq: Double,
        cycles: Int
    ): ShortArray {
        val count = (sampleRate * durationSec).toInt()
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val mod = 0.5 - 0.5 * kotlin.math.cos(2.0 * PI * cycles * t)
            val freq = lowFreq + (highFreq - lowFreq) * mod
            val env = sin(PI * t) * 0.42
            phase += 2.0 * PI * freq / sampleRate
            out[i] = (sin(phase) * env * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun bootChords(sampleRate: Int): ShortArray {
        val notes = doubleArrayOf(220.0, 329.63, 440.0, 659.25)
        val seg = (sampleRate * 0.14f).toInt()
        val out = ShortArray(seg * notes.size)
        notes.forEachIndexed { idx, freq ->
            for (i in 0 until seg) {
                val t = i.toDouble() / seg
                val env = sin(PI * t) * 0.42
                val sample = sin(2.0 * PI * freq * i / sampleRate) * env
                out[idx * seg + i] = (sample * Short.MAX_VALUE).toInt().toShort()
            }
        }
        return out
    }

    private fun playPcm(samples: ShortArray) {
        val sampleRate = 22050
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = maxOf(minBuf, samples.size * 2)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufferSize)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        track.write(samples, 0, samples.size)
        track.play()
        val durationMs = (samples.size * 1000L) / sampleRate + 80L
        Thread.sleep(durationMs)
        track.release()
    }

    fun shutdown() {
        activeUtteranceId = null
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}

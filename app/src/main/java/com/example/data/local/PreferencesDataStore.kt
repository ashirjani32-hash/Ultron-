package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AvatarMode
import com.example.data.model.LocalPreferences
import com.example.data.model.VoiceIdentityPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.ultronDataStore: DataStore<Preferences> by preferencesDataStore(name = "ultron_preferences")

class PreferencesDataStore(context: Context) {
    private val dataStore = context.applicationContext.ultronDataStore

    private object Keys {
        val ACCENT_HEX = stringPreferencesKey("accent_hex")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val SFX_ENABLED = booleanPreferencesKey("sfx_enabled")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val TTS_RATE = floatPreferencesKey("tts_rate")
        val VOICE_PRESET_ID = stringPreferencesKey("voice_preset_id")
        val AVATAR_MODE = stringPreferencesKey("avatar_mode")
        val BRIDGE_URL = stringPreferencesKey("bridge_url")
        val BRIDGE_SESSION_KEY = stringPreferencesKey("bridge_session_key")
        val CUSTOM_GEMINI_API_KEY = stringPreferencesKey("custom_gemini_api_key")
        val CUSTOM_GEMINI_MODEL = stringPreferencesKey("custom_gemini_model")
    }

    val preferencesFlow: Flow<LocalPreferences> = dataStore.data.map { prefs ->
        val avatarStr = prefs[Keys.AVATAR_MODE] ?: AvatarMode.CYBERNETIC_FACE.name
        val avatarMode = enumValues<AvatarMode>().firstOrNull { it.name == avatarStr }
            ?: AvatarMode.CYBERNETIC_FACE

        LocalPreferences(
            accentHex = prefs[Keys.ACCENT_HEX] ?: "#FF1F43",
            ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
            sfxEnabled = prefs[Keys.SFX_ENABLED] ?: true,
            ttsPitch = prefs[Keys.TTS_PITCH] ?: VoiceIdentityPreset.ULTRON_DEEP.pitch,
            ttsRate = prefs[Keys.TTS_RATE] ?: VoiceIdentityPreset.ULTRON_DEEP.rate,
            voicePresetId = prefs[Keys.VOICE_PRESET_ID] ?: VoiceIdentityPreset.ULTRON_DEEP.id,
            avatarMode = avatarMode,
            bridgeUrl = prefs[Keys.BRIDGE_URL] ?: "http://192.168.1.100:8787",
            bridgeSessionKey = prefs[Keys.BRIDGE_SESSION_KEY] ?: "",
            customGeminiApiKey = prefs[Keys.CUSTOM_GEMINI_API_KEY] ?: "",
            customGeminiModel = prefs[Keys.CUSTOM_GEMINI_MODEL] ?: "gemini-3.5-flash-lite"
        )
    }

    suspend fun setAccentHex(hex: String) {
        dataStore.edit { it[Keys.ACCENT_HEX] = hex }
    }

    suspend fun setTtsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.TTS_ENABLED] = enabled }
    }

    suspend fun setSfxEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.SFX_ENABLED] = enabled }
    }

    suspend fun setTtsPitch(pitch: Float) {
        dataStore.edit { it[Keys.TTS_PITCH] = pitch.coerceIn(0.4f, 1.8f) }
    }

    suspend fun setTtsRate(rate: Float) {
        dataStore.edit { it[Keys.TTS_RATE] = rate.coerceIn(0.5f, 1.8f) }
    }

    suspend fun setVoicePreset(preset: VoiceIdentityPreset) {
        dataStore.edit {
            it[Keys.VOICE_PRESET_ID] = preset.id
            it[Keys.TTS_PITCH] = preset.pitch
            it[Keys.TTS_RATE] = preset.rate
        }
    }

    suspend fun setAvatarMode(mode: AvatarMode) {
        dataStore.edit { it[Keys.AVATAR_MODE] = mode.name }
    }

    suspend fun setBridgeConfig(url: String, sessionKey: String) {
        dataStore.edit {
            it[Keys.BRIDGE_URL] = url.trim()
            it[Keys.BRIDGE_SESSION_KEY] = sessionKey.trim()
        }
    }

    suspend fun setCustomGeminiConfig(apiKey: String, modelId: String) {
        dataStore.edit {
            it[Keys.CUSTOM_GEMINI_API_KEY] = apiKey.trim()
            if (modelId.isNotBlank()) {
                it[Keys.CUSTOM_GEMINI_MODEL] = modelId.trim()
            }
        }
    }

    suspend fun clearCustomGeminiConfig() {
        dataStore.edit {
            it[Keys.CUSTOM_GEMINI_API_KEY] = ""
        }
    }
}

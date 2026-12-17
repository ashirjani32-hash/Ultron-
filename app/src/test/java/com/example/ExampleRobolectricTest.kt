package com.example

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesDataStore
import com.example.data.model.AvatarMode
import com.example.data.model.VoiceIdentityPreset
import com.example.data.remote.OmniLinkBridgeService
import com.example.service.UltronAccessibilityService
import com.example.service.UltronVoiceService
import com.example.service.VoiceSessionCoordinator
import com.example.util.DeviceActionType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun appName_matchesUltronAI() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Ultron AI", context.getString(R.string.app_name))
    }

    @Test
    fun omniLinkBridge_aes256Cbc_roundTripEncryption() {
        val service = OmniLinkBridgeService()
        val secretKey = "ultron-tactical-session-key-2026"
        val plaintext = """{"action":"CLIPBOARD_PUSH","content":"Target acquired"}"""
        val encrypted = service.encryptAes256Cbc(plaintext, secretKey)
        assertNotEquals(plaintext, encrypted)
        val decrypted = service.decryptAes256Cbc(encrypted, secretKey)
        assertEquals(plaintext, decrypted)
    }

    @Test
    fun preferencesDataStore_persistsTacticalSettingsAndCustomGeminiKey() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = PreferencesDataStore(context)
        store.setAccentHex("#00E5FF")
        store.setAvatarMode(AvatarMode.NEURAL_ORB)
        store.setVoicePreset(VoiceIdentityPreset.FRIDAY)
        store.setCustomGeminiConfig("test-free-key-123", "gemini-3.5-flash-lite")

        val prefs = store.preferencesFlow.first()
        assertEquals("#00E5FF", prefs.accentHex)
        assertEquals(AvatarMode.NEURAL_ORB, prefs.avatarMode)
        assertEquals(VoiceIdentityPreset.FRIDAY.id, prefs.voicePresetId)
        assertEquals("test-free-key-123", prefs.customGeminiApiKey)
        assertEquals("gemini-3.5-flash-lite", prefs.customGeminiModel)

        store.clearCustomGeminiConfig()
        assertEquals("", store.preferencesFlow.first().customGeminiApiKey)
    }

    @Test
    fun voiceSessionCoordinator_detectsBargeInStopDirectivesAndSelfEcho() {
        assertTrue(VoiceSessionCoordinator.isStopDirective("stop"))
        assertTrue(VoiceSessionCoordinator.isStopDirective("Ruko"))
        assertTrue(VoiceSessionCoordinator.isStopDirective("bas karo"))
        assertTrue(VoiceSessionCoordinator.isStopDirective("Ultron stop talking"))
        assertFalse(VoiceSessionCoordinator.isStopDirective("Check battery telemetry now"))

        val spoken = "battery level is eighty four percent and all tactical systems are nominal"
        assertTrue(VoiceSessionCoordinator.isLikelySelfEcho("battery level is eighty four percent", spoken))
        assertFalse(VoiceSessionCoordinator.isLikelySelfEcho("open diagnostics report", spoken))
    }

    @Test
    fun deviceActionType_parsesWireNames() {
        assertEquals(DeviceActionType.FLASHLIGHT_ON, DeviceActionType.fromWireName("FLASHLIGHT_ON"))
        assertEquals(DeviceActionType.OPEN_APP, DeviceActionType.fromWireName("open-app"))
        assertEquals(DeviceActionType.LOCK_SCREEN, DeviceActionType.fromWireName("LOCK_SCREEN"))
        assertEquals(DeviceActionType.NONE, DeviceActionType.fromWireName("unknown_action"))
    }

    @Test
    fun manifest_declaresMicrophoneAndAccessibilityServices() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val voiceComponent = ComponentName(context, UltronVoiceService::class.java)
        val voiceInfo = context.packageManager.getServiceInfo(voiceComponent, PackageManager.GET_META_DATA)
        assertTrue(
            (voiceInfo.foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) != 0
        )

        val accComponent = ComponentName(context, UltronAccessibilityService::class.java)
        val accInfo = context.packageManager.getServiceInfo(accComponent, PackageManager.GET_META_DATA)
        assertEquals(Manifest.permission.BIND_ACCESSIBILITY_SERVICE, accInfo.permission)
    }
}

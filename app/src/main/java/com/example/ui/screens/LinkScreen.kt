package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.SfxEffect
import com.example.data.model.VoiceIdentityPreset
import com.example.ui.UltronViewModel
import com.example.ui.auth.signOutUser
import com.example.ui.components.TacticalCard
import com.example.ui.components.TacticalSectionHeader
import com.example.ui.theme.LocalUltronPalette
import com.example.ui.theme.TacticalAccentPresets
import com.example.util.DeviceActionType
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LinkScreen(
    viewModel: UltronViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val bridgeStatus by viewModel.bridgeStatus.collectAsStateWithLifecycle()
    val bridgeClipboard by viewModel.bridgeClipboard.collectAsStateWithLifecycle()
    val bridgeBusy by viewModel.bridgeBusy.collectAsStateWithLifecycle()
    val accessibilityEnabled by viewModel.accessibilityEnabled.collectAsStateWithLifecycle()
    val apiKeyStatus by viewModel.apiKeyStatus.collectAsStateWithLifecycle()
    val apiKeyBusy by viewModel.apiKeyBusy.collectAsStateWithLifecycle()
    val palette = LocalUltronPalette.current

    var bridgeUrlInput by remember { mutableStateOf(prefs.bridgeUrl) }
    var sessionKeyInput by remember { mutableStateOf(prefs.bridgeSessionKey) }
    var customApiKeyInput by remember { mutableStateOf(prefs.customGeminiApiKey) }
    var relayInput by remember { mutableStateOf("") }
    var clipboardPushInput by remember { mutableStateOf("") }

    LaunchedEffect(prefs.bridgeUrl, prefs.bridgeSessionKey, prefs.customGeminiApiKey) {
        if (bridgeUrlInput.isBlank() && prefs.bridgeUrl.isNotBlank()) bridgeUrlInput = prefs.bridgeUrl
        if (sessionKeyInput.isBlank() && prefs.bridgeSessionKey.isNotBlank()) sessionKeyInput = prefs.bridgeSessionKey
        if (customApiKeyInput.isBlank() && prefs.customGeminiApiKey.isNotBlank()) customApiKeyInput = prefs.customGeminiApiKey
    }

    val currentUser = Firebase.auth.currentUser

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 0. Mobile Device Access & Hardware Control
            item {
                TacticalCard {
                    TacticalSectionHeader(
                        title = "Mobile Full Access & Control",
                        icon = Icons.Default.PhoneAndroid,
                        subtitle = if (accessibilityEnabled) {
                            "Accessibility Engine ACTIVE — system-wide voice control ready"
                        } else {
                            "Enable Accessibility for Lock, Screenshot, Back, Home, Scroll & Tap"
                        }
                    )

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (accessibilityEnabled) {
                                "STATUS: FULL ACCESS GRANTED (Torch, Volume, Media, Apps, Calls/SMS/WhatsApp, Alarms/Timers, Home/Back/Recents, Lock, Screenshot, Scroll, Tap & Screen Read)"
                            } else {
                                "STATUS: STANDARD ACCESS ONLY — Tap below and turn ON 'Ultron AI Mobile Control' in Android Accessibility Settings."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (accessibilityEnabled) palette.nominal else palette.caution,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    Button(
                        onClick = { viewModel.openMobileAccessibilitySettings() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("link_accessibility_settings_btn")
                    ) {
                        Text(
                            if (accessibilityEnabled) {
                                "MANAGE ACCESSIBILITY PERMISSIONS"
                            } else {
                                "ENABLE FULL MOBILE ACCESS"
                            }
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(onClick = { viewModel.runQuickDeviceAction(DeviceActionType.FLASHLIGHT_ON) }) {
                            Text("FLASH ON")
                        }
                        OutlinedButton(onClick = { viewModel.runQuickDeviceAction(DeviceActionType.FLASHLIGHT_OFF) }) {
                            Text("FLASH OFF")
                        }
                        OutlinedButton(onClick = { viewModel.runQuickDeviceAction(DeviceActionType.VOLUME_UP) }) {
                            Text("VOL +")
                        }
                        OutlinedButton(onClick = { viewModel.runQuickDeviceAction(DeviceActionType.VOLUME_DOWN) }) {
                            Text("VOL -")
                        }
                        OutlinedButton(onClick = { viewModel.runQuickDeviceAction(DeviceActionType.OPEN_SETTINGS, "wifi") }) {
                            Text("WIFI PANEL")
                        }
                        OutlinedButton(onClick = { viewModel.runQuickDeviceAction(DeviceActionType.SYSTEM_NOTIFICATIONS) }) {
                            Text("NOTIFS")
                        }
                        OutlinedButton(onClick = { viewModel.runQuickDeviceAction(DeviceActionType.TAKE_SCREENSHOT) }) {
                            Text("SCREENSHOT")
                        }
                        OutlinedButton(onClick = { viewModel.runQuickDeviceAction(DeviceActionType.LOCK_SCREEN) }) {
                            Text("LOCK PHONE")
                        }
                    }
                }
            }

            // 0b. Optional Custom Gemini API Key (Works with or without API key)
            item {
                TacticalCard {
                    TacticalSectionHeader(
                        title = "Gemini AI Engine & API Key",
                        icon = Icons.Default.Key,
                        subtitle = "Works without a key, or connect your free Gemini API key"
                    )

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = apiKeyStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (prefs.customGeminiApiKey.isNotBlank()) {
                                palette.info
                            } else {
                                palette.nominal
                            },
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    OutlinedTextField(
                        value = customApiKeyInput,
                        onValueChange = { customApiKeyInput = it },
                        label = { Text("Optional Gemini API Key (AIza...)") },
                        placeholder = { Text("Leave empty to use built-in Firebase AI") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_gemini_api_key_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { viewModel.saveAndVerifyCustomApiKey(customApiKeyInput) },
                            enabled = !apiKeyBusy && customApiKeyInput.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("save_gemini_key_btn")
                        ) {
                            Text(if (apiKeyBusy) "CONNECTING..." else "SAVE & CONNECT KEY")
                        }
                        OutlinedButton(
                            onClick = {
                                customApiKeyInput = ""
                                viewModel.clearCustomApiKey()
                            },
                            enabled = !apiKeyBusy && (prefs.customGeminiApiKey.isNotBlank() || customApiKeyInput.isNotBlank()),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("clear_gemini_key_btn")
                        ) {
                            Text("USE BUILT-IN (NO KEY)")
                        }
                    }
                }
            }

            // 1. Omni-Link Desktop Bridge
            item {
                TacticalCard {
                    TacticalSectionHeader(
                        title = "Omni-Link Desktop Bridge",
                        icon = Icons.Default.Computer,
                        subtitle = "AES-256-CBC encrypted workstation control & clipboard"
                    )

                    OutlinedTextField(
                        value = bridgeUrlInput,
                        onValueChange = { bridgeUrlInput = it },
                        label = { Text("Companion Server URL") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bridge_url_input")
                    )

                    OutlinedTextField(
                        value = sessionKeyInput,
                        onValueChange = { sessionKeyInput = it },
                        label = { Text("AES-256-CBC Session Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bridge_key_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { viewModel.saveBridgeConfig(bridgeUrlInput, sessionKeyInput) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("save_bridge_btn")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("SAVE CONFIG")
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.saveBridgeConfig(bridgeUrlInput, sessionKeyInput)
                                viewModel.pingBridge()
                            },
                            enabled = !bridgeBusy,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ping_bridge_btn")
                        ) {
                            Icon(Icons.Default.NetworkPing, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("PING SERVER")
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = bridgeStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    Text("Workstation & Media Controls", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(onClick = { viewModel.wakeWorkstation() }, enabled = !bridgeBusy) {
                            Icon(Icons.Default.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("WAKE PC")
                        }
                        OutlinedButton(onClick = { viewModel.sendBridgeControl("MEDIA_PLAY_PAUSE") }, enabled = !bridgeBusy) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("PLAY/PAUSE")
                        }
                        OutlinedButton(onClick = { viewModel.sendBridgeControl("MEDIA_NEXT") }, enabled = !bridgeBusy) {
                            Icon(Icons.Default.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("NEXT")
                        }
                        OutlinedButton(onClick = { viewModel.sendBridgeControl("VOLUME_UP") }, enabled = !bridgeBusy) {
                            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("VOL +")
                        }
                        OutlinedButton(onClick = { viewModel.sendBridgeControl("VOLUME_DOWN") }, enabled = !bridgeBusy) {
                            Icon(Icons.AutoMirrored.Filled.VolumeDown, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("VOL -")
                        }
                        OutlinedButton(onClick = { viewModel.sendBridgeControl("VOLUME_MUTE") }, enabled = !bridgeBusy) {
                            Icon(Icons.AutoMirrored.Filled.VolumeMute, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("MUTE")
                        }
                        OutlinedButton(onClick = { viewModel.sendBridgeControl("SYSTEM_LOCK") }, enabled = !bridgeBusy) {
                            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("LOCK PC")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = relayInput,
                            onValueChange = { relayInput = it },
                            label = { Text("Relay Command to Workstation") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                viewModel.relayToBridge(relayInput)
                                relayInput = ""
                            },
                            enabled = !bridgeBusy && relayInput.isNotBlank()
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Relay Command")
                        }
                    }

                    OutlinedTextField(
                        value = clipboardPushInput,
                        onValueChange = { clipboardPushInput = it },
                        label = { Text("Encrypted Clipboard Text") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.pushBridgeClipboard(clipboardPushInput) },
                            enabled = !bridgeBusy && clipboardPushInput.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("PUSH CLIPBOARD")
                        }
                        OutlinedButton(
                            onClick = { viewModel.fetchBridgeClipboard() },
                            enabled = !bridgeBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("FETCH CLIPBOARD")
                        }
                    }

                    if (bridgeClipboard.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Decrypted Clipboard:\n$bridgeClipboard",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }

            // 2. Audio Matrix & Voice Identity
            item {
                TacticalCard {
                    TacticalSectionHeader(
                        title = "Audio Matrix & Voice Synthesis",
                        icon = Icons.Default.GraphicEq,
                        subtitle = "Synthesized SFX soundboard & TTS voice profiles"
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Tactical SFX Engine", style = MaterialTheme.typography.bodyLarge)
                        Switch(
                            checked = prefs.sfxEnabled,
                            onCheckedChange = { viewModel.setSfxEnabled(it) },
                            modifier = Modifier.testTag("sfx_toggle_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Ultron Spoken Replies (TTS)", style = MaterialTheme.typography.bodyLarge)
                        Switch(
                            checked = prefs.ttsEnabled,
                            onCheckedChange = { viewModel.setTtsEnabled(it) },
                            modifier = Modifier.testTag("tts_toggle_switch")
                        )
                    }

                    Text("Soundboard (7 Tactical SFX + Boot Sequence)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SfxEffect.entries.forEach { effect ->
                            OutlinedButton(
                                onClick = { viewModel.playSfx(effect) },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                                modifier = Modifier.testTag("sfx_btn_${effect.id}")
                            ) {
                                Text(effect.label, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    Text("Voice Identity Presets", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VoiceIdentityPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = prefs.voicePresetId == preset.id,
                                onClick = { viewModel.selectVoicePreset(preset) },
                                leadingIcon = {
                                    Icon(Icons.Default.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("voice_preset_${preset.id}")
                            )
                        }
                    }

                    Text(
                        text = "TTS Pitch: ${"%.2f".format(prefs.ttsPitch)}",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = prefs.ttsPitch,
                        onValueChange = { viewModel.setTtsPitch(it) },
                        valueRange = 0.5f..1.6f
                    )

                    Text(
                        text = "Speech Rate: ${"%.2f".format(prefs.ttsRate)}",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = prefs.ttsRate,
                        onValueChange = { viewModel.setTtsRate(it) },
                        valueRange = 0.6f..1.6f
                    )
                }
            }

            // 3. Tactical Accent Color & Account
            item {
                TacticalCard {
                    TacticalSectionHeader(
                        title = "HUD Theme & Identity",
                        icon = Icons.Default.Palette,
                        subtitle = currentUser?.email ?: "Authenticated Operator"
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TacticalAccentPresets.forEach { preset ->
                            val selected = prefs.accentHex.equals(preset.hex, ignoreCase = true)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) preset.color else MaterialTheme.colorScheme.outlineVariant,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable { viewModel.setAccentHex(preset.hex) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .testTag("accent_preset_${preset.id}")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f), CircleShape)
                                ) {
                                    Surface(color = preset.color, modifier = Modifier.fillMaxSize()) {}
                                }
                                Text(preset.label, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    Button(
                        onClick = {
                            signOutUser(credentialManager, scope)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sign_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = stringResource(R.string.cd_sign_out),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("DISCONNECT & SIGN OUT")
                    }
                }
            }
        }
    }
}

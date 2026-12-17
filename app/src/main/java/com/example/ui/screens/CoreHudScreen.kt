package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Workspaces
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.CommandLog
import com.example.data.model.HudState
import com.example.data.model.UiDataState
import com.example.data.model.UltronTaskMode
import com.example.service.UltronVoiceService
import com.example.ui.UltronViewModel
import com.example.util.DeviceActionType
import com.example.ui.components.TacticalCard
import com.example.ui.components.TacticalSectionHeader
import com.example.ui.components.TelemetryChip
import com.example.ui.components.UltronCoreHud
import com.example.ui.theme.LocalUltronPalette
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun CoreHudScreen(
    viewModel: UltronViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalUltronPalette.current

    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val hudState by viewModel.hudState.collectAsStateWithLifecycle()
    val activeMode by viewModel.activeMode.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val streamingReply by viewModel.streamingReply.collectAsStateWithLifecycle()
    val isAiBusy by viewModel.isAiBusy.collectAsStateWithLifecycle()
    val focusRemainingSec by viewModel.focusRemainingSec.collectAsStateWithLifecycle()
    val focusRunning by viewModel.focusRunning.collectAsStateWithLifecycle()
    val logsState by viewModel.commandLogsState.collectAsStateWithLifecycle()
    val presetsState by viewModel.workspacePresetsState.collectAsStateWithLifecycle()
    val voiceSessionState by viewModel.voiceSessionState.collectAsStateWithLifecycle()
    val accessibilityEnabled by viewModel.accessibilityEnabled.collectAsStateWithLifecycle()

    var commandInput by remember { mutableStateOf("") }
    var showClearLogsDialog by remember { mutableStateOf(false) }

    val activeWorkspace = (presetsState as? UiDataState.Success)
        ?.data
        ?.firstOrNull { it.active }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            UltronVoiceService.start(context, activeMode)
        }
    }

    fun toggleContinuousMic() {
        if (voiceSessionState.micLockedOn) {
            UltronVoiceService.stop(context)
            return
        }
        val micGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val permsToRequest = buildList {
            if (!micGranted) add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val notifGranted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!notifGranted) add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        if (!micGranted || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && permsToRequest.isNotEmpty())) {
            permissionLauncher.launch(permsToRequest.toTypedArray())
        } else {
            UltronVoiceService.start(context, activeMode)
        }
    }

    if (showClearLogsDialog) {
        AlertDialog(
            onDismissRequest = { showClearLogsDialog = false },
            title = { Text(stringResource(R.string.clear_logs_title)) },
            text = { Text(stringResource(R.string.clear_logs_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllCommandLogs()
                        showClearLogsDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_clear_logs_btn")
                ) {
                    Text(stringResource(R.string.confirm_purge))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearLogsDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp)
        ) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Live Ultron Core HUD
                item {
                    UltronCoreHud(
                        hudState = hudState,
                        avatarMode = prefs.avatarMode,
                        onToggleAvatarMode = { viewModel.toggleAvatarMode() },
                        onToggleSleep = { viewModel.toggleSleepMode() },
                        speechEnergy = voiceSessionState.speechEnergy,
                        speechTick = voiceSessionState.speechTick
                    )
                }

                // 1b. Persistent Continuous Mic & Barge-In Banner
                if (voiceSessionState.micLockedOn) {
                    item {
                        TacticalCard(
                            borderColor = if (voiceSessionState.isSpeaking) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                palette.info
                            },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Mic,
                                        contentDescription = null,
                                        tint = palette.info,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.continuous_mic_active_title),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.info
                                    )
                                }
                                Text(
                                    text = if (voiceSessionState.isSpeaking) {
                                        "SPEAKING + MIC ON"
                                    } else {
                                        "LOCK-SCREEN READY"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (voiceSessionState.isSpeaking) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        palette.nominal
                                    }
                                )
                            }

                            Text(
                                text = voiceSessionState.statusNote,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            if (voiceSessionState.partialTranscript.isNotBlank()) {
                                Text(
                                    text = "HEARING: \"${voiceSessionState.partialTranscript}\"",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.info
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.continuous_mic_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (voiceSessionState.isSpeaking || voiceSessionState.isThinking) {
                                    Button(
                                        onClick = { UltronVoiceService.interrupt(context) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("interrupt_speech_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Stop,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(stringResource(R.string.btn_interrupt_speech))
                                    }
                                }
                                OutlinedButton(
                                    onClick = { UltronVoiceService.stop(context) },
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("stop_continuous_mic_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MicOff,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.btn_stop_mic),
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }

                // 1c. Mobile Control & Full Access Banner
                item {
                    TacticalCard(
                        borderColor = if (accessibilityEnabled) {
                            palette.nominal.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.outline
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PhoneAndroid,
                                    contentDescription = null,
                                    tint = if (accessibilityEnabled) palette.nominal else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "MOBILE DEVICE CONTROL",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = if (accessibilityEnabled) "FULL ACCESS ACTIVE" else "STANDARD ACCESS",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (accessibilityEnabled) palette.nominal else palette.caution
                            )
                        }

                        if (!accessibilityEnabled) {
                            Text(
                                text = "Torch, Volume, Media, Apps, Calls, Alarms work now. Enable Accessibility for Home, Back, Scroll, Tap, Screenshot & Lock Screen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { viewModel.openMobileAccessibilitySettings() },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("enable_full_mobile_access_btn")
                            ) {
                                Text("GRANT FULL MOBILE ACCESS (ACCESSIBILITY)")
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.runQuickDeviceAction(DeviceActionType.FLASHLIGHT_ON) }
                                ) { Text("TORCH ON", style = MaterialTheme.typography.labelSmall) }
                                OutlinedButton(
                                    onClick = { viewModel.runQuickDeviceAction(DeviceActionType.FLASHLIGHT_OFF) }
                                ) { Text("TORCH OFF", style = MaterialTheme.typography.labelSmall) }
                                OutlinedButton(
                                    onClick = { viewModel.runQuickDeviceAction(DeviceActionType.OPEN_SETTINGS, "wifi") }
                                ) { Text("WIFI", style = MaterialTheme.typography.labelSmall) }
                                OutlinedButton(
                                    onClick = { viewModel.runQuickDeviceAction(DeviceActionType.TAKE_SCREENSHOT) }
                                ) { Text("SCREENSHOT", style = MaterialTheme.typography.labelSmall) }
                                OutlinedButton(
                                    onClick = { viewModel.runQuickDeviceAction(DeviceActionType.LOCK_SCREEN) }
                                ) { Text("LOCK", style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                    }
                }

                // 2. Active Workspace & Task Mode Badges
                item {
                    TacticalCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Workspaces,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "WORKSPACE: ${(activeWorkspace?.name ?: "CORE DEFAULT").uppercase()}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = activeMode.badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            UltronTaskMode.entries.forEach { mode ->
                                val selected = activeMode == mode
                                FilterChip(
                                    selected = selected,
                                    onClick = { viewModel.selectTaskMode(mode) },
                                    label = {
                                        Text(
                                            text = mode.badge,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.primary
                                    ),
                                    modifier = Modifier.testTag("mode_chip_${mode.id}")
                                )
                            }
                        }
                    }
                }

                // 3. Real-time Device Telemetry Bar
                item {
                    TacticalCard {
                        TacticalSectionHeader(
                            title = "Device Telemetry",
                            icon = Icons.Default.Memory,
                            subtitle = "UPTIME ${telemetry.uptimeFormatted}"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val batColor = when {
                                telemetry.batteryPercent <= 15 -> palette.critical
                                telemetry.charging -> palette.nominal
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            TelemetryChip(
                                label = "Power",
                                value = "${telemetry.batteryPercent}% ${if (telemetry.charging) "⚡" else ""} ${"%.1f".format(telemetry.batteryTempC)}°C",
                                valueColor = batColor
                            )
                            TelemetryChip(
                                label = "Memory",
                                value = "${telemetry.ramUsedMb}/${telemetry.ramTotalMb} MB"
                            )
                            TelemetryChip(
                                label = "Storage Free",
                                value = "${"%.1f".format(telemetry.storageFreeGb)}/${"%.0f".format(telemetry.storageTotalGb)} GB"
                            )
                            TelemetryChip(
                                label = "Network",
                                value = "${telemetry.networkType} • ${telemetry.linkSpeedMbps} Mbps",
                                valueColor = if (telemetry.networkType == "OFFLINE") palette.critical else palette.info
                            )
                            TelemetryChip(
                                label = "Local IPv4",
                                value = telemetry.ipAddress
                            )
                        }
                    }
                }

                // 4. Chronos Focus Timer & Executive Briefing
                item {
                    val mins = focusRemainingSec / 60L
                    val secs = focusRemainingSec % 60L
                    val formattedTimer = String.format(Locale.US, "%02d:%02d", mins, secs)
                    TacticalCard {
                        TacticalSectionHeader(
                            title = "Chronos Command",
                            icon = Icons.Default.Timer,
                            subtitle = if (focusRunning) "FOCUS LOCK ENGAGED" else "STANDBY"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = formattedTimer,
                                style = MaterialTheme.typography.displayLarge,
                                color = if (focusRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(
                                    onClick = { viewModel.toggleFocusTimer() },
                                    modifier = Modifier.testTag("chronos_toggle_btn")
                                ) {
                                    Icon(
                                        imageVector = if (focusRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                                        contentDescription = if (focusRunning) "Stop Focus Timer" else "Start Focus Timer",
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (focusRunning) "STOP" else "START")
                                }
                                IconButton(
                                    onClick = {
                                        viewModel.resetFocusTimer((activeWorkspace?.focusMinutes ?: 25L).toInt())
                                    },
                                    modifier = Modifier.testTag("chronos_reset_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Reset Focus Timer"
                                    )
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = { viewModel.triggerChronosBriefing() },
                            enabled = !isAiBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chronos_brief_btn"),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Summarize,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("CHRONOS EXECUTIVE BRIEFING")
                        }
                    }
                }

                // 5. Macro Protocol Quick-Launchers
                item {
                    TacticalCard {
                        TacticalSectionHeader(
                            title = "Macro Protocols",
                            icon = Icons.Default.Bolt
                        )
                        val macros = listOf(
                            Triple("System Diagnostic", UltronTaskMode.RECON_SCAN, "Analyze current device telemetry and recommend thermal/memory optimizations."),
                            Triple("Code Audit", UltronTaskMode.CODE_ENGINE, "List a 5-point security and concurrency hardening checklist for modern Android apps."),
                            Triple("Purge Protocol", UltronTaskMode.PURGE_PROTOCOL, "Outline an immediate operational cleanup sequence to eliminate distractions and technical debt."),
                            Triple("Threat Brief", UltronTaskMode.SENTRY_WATCH, "Provide a concise cyber-security readiness brief for mobile and workstation endpoints.")
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            macros.forEach { (label, mode, prompt) ->
                                OutlinedButton(
                                    onClick = { viewModel.submitCommand(prompt, mode) },
                                    enabled = !isAiBusy,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("macro_${mode.id}")
                                ) {
                                    Text(label, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }

                // 6. Live Streaming AI Reply Card
                val activeStreamText = voiceSessionState.streamingReply ?: streamingReply
                val streamBusy = isAiBusy || voiceSessionState.isThinking
                if (streamBusy || !activeStreamText.isNullOrBlank()) {
                    item {
                        TacticalCard(
                            borderColor = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    text = "ULTRON NEURAL STREAM • ${activeMode.badge}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = activeStreamText?.ifBlank { "Synthesizing tactical response..." }
                                    ?: "Synthesizing tactical response...",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // 7. Command Transcript Header
                item {
                    val logs = (logsState as? UiDataState.Success)?.data.orEmpty()
                    TacticalSectionHeader(
                        title = "Command Transcript (${logs.size})",
                        icon = Icons.Default.Terminal,
                        trailing = {
                            if (logs.isNotEmpty()) {
                                IconButton(
                                    onClick = { showClearLogsDialog = true },
                                    modifier = Modifier.testTag("clear_logs_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteSweep,
                                        contentDescription = "Clear Command Logs",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    )
                }

                // 8. Command Transcript Items
                when (val state = logsState) {
                    is UiDataState.Loading -> {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                    is UiDataState.Error -> {
                        item {
                            TacticalCard(borderColor = MaterialTheme.colorScheme.error) {
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                    is UiDataState.Success -> {
                        if (state.data.isEmpty()) {
                            item {
                                TacticalCard {
                                    Text(
                                        text = "No tactical directives logged yet. Issue a voice or text command below.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            items(state.data, key = { it.id.ifBlank { it.hashCode().toString() } }) { log ->
                                CommandLogCard(log)
                            }
                        }
                    }
                }
            }

            // Bottom Command Input Bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = { toggleContinuousMic() },
                        modifier = Modifier.testTag("voice_command_btn")
                    ) {
                        Icon(
                            imageVector = if (voiceSessionState.micLockedOn) {
                                Icons.Default.MicOff
                            } else {
                                Icons.Default.Mic
                            },
                            contentDescription = stringResource(R.string.cd_voice_command),
                            tint = if (voiceSessionState.micLockedOn) {
                                palette.info
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                    }

                    OutlinedTextField(
                        value = commandInput,
                        onValueChange = { commandInput = it },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("command_input_field"),
                        placeholder = {
                            Text(
                                "Transmit directive to Ultron...",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        )
                    )

                    IconButton(
                        onClick = {
                            val text = commandInput.trim()
                            if (text.isNotEmpty()) {
                                viewModel.submitCommand(text)
                                commandInput = ""
                            }
                        },
                        enabled = !isAiBusy && commandInput.isNotBlank(),
                        modifier = Modifier.testTag("send_command_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.cd_send_command),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CommandLogCard(log: CommandLog) {
    val isUser = log.role == "USER"
    val timeText = remember(log.createdAt) {
        log.createdAt?.toDate()?.let {
            SimpleDateFormat("HH:mm:ss", Locale.US).format(it)
        } ?: "NOW"
    }
    TacticalCard(
        borderColor = if (isUser) {
            MaterialTheme.colorScheme.outline
        } else {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        },
        containerColor = if (isUser) {
            MaterialTheme.colorScheme.surfaceContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${log.role} • ${log.mode}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (isUser) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
            )
            Text(
                text = timeText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = log.content,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

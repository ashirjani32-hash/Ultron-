package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Workspaces
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.DroneDossier
import com.example.data.model.SfxEffect
import com.example.data.model.UiDataState
import com.example.data.model.UltronTaskMode
import com.example.data.model.WorkspacePreset
import com.example.ui.UltronViewModel
import com.example.ui.components.TacticalCard
import com.example.ui.components.TacticalSectionHeader
import com.example.ui.theme.TacticalAccentPresets
import com.example.ui.theme.parseHexColor
import kotlin.math.roundToInt

@Composable
fun MatrixScreen(
    viewModel: UltronViewModel,
    onNavigateToCore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val presetsState by viewModel.workspacePresetsState.collectAsStateWithLifecycle()
    val dossiersState by viewModel.droneDossiersState.collectAsStateWithLifecycle()
    val swarmBusy by viewModel.swarmBusy.collectAsStateWithLifecycle()

    var showCreatePreset by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("") }
    var selectedHex by remember { mutableStateOf(TacticalAccentPresets.first().hex) }
    var selectedSfx by remember { mutableStateOf(SfxEffect.CORE_PULSE.id) }
    var focusMinutes by remember { mutableFloatStateOf(25f) }
    var quickUrlsText by remember { mutableStateOf("https://github.com, https://news.ycombinator.com") }

    var swarmQuery by remember { mutableStateOf("") }
    var conciergeQuery by remember { mutableStateOf("") }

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
            // 1. Workspace Presets Section
            item {
                TacticalCard {
                    TacticalSectionHeader(
                        title = "Workspace Matrix",
                        icon = Icons.Default.Workspaces,
                        subtitle = "Mode presets, accent overrides & tactical quick links",
                        trailing = {
                            OutlinedButton(
                                onClick = { showCreatePreset = !showCreatePreset },
                                modifier = Modifier.testTag("toggle_create_workspace_btn")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (showCreatePreset) "CLOSE" else "NEW MODE")
                            }
                        }
                    )

                    AnimatedVisibility(visible = showCreatePreset) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = presetName,
                                onValueChange = { presetName = it },
                                label = { Text("Workspace Name (e.g., Night Ops)") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("workspace_name_input")
                            )

                            Text("Tactical Accent Color", style = MaterialTheme.typography.labelMedium)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TacticalAccentPresets.forEach { preset ->
                                    val selected = selectedHex.equals(preset.hex, ignoreCase = true)
                                    Surface(
                                        shape = CircleShape,
                                        color = preset.color,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .border(
                                                width = if (selected) 3.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                                                shape = CircleShape
                                            )
                                            .clickable { selectedHex = preset.hex }
                                    ) {}
                                }
                            }

                            Text("Activation SFX", style = MaterialTheme.typography.labelMedium)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SfxEffect.entries.take(6).forEach { sfx ->
                                    FilterChip(
                                        selected = selectedSfx == sfx.id,
                                        onClick = {
                                            selectedSfx = sfx.id
                                            viewModel.playSfx(sfx)
                                        },
                                        label = { Text(sfx.label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }

                            Text(
                                text = "Focus Duration: ${focusMinutes.roundToInt()} min",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Slider(
                                value = focusMinutes,
                                onValueChange = { focusMinutes = it },
                                valueRange = 5f..120f
                            )

                            OutlinedTextField(
                                value = quickUrlsText,
                                onValueChange = { quickUrlsText = it },
                                label = { Text("Quick URLs (comma-separated)") },
                                modifier = Modifier.fillMaxWidth()
                            )

                            Button(
                                onClick = {
                                    if (presetName.isNotBlank()) {
                                        viewModel.createWorkspacePreset(
                                            name = presetName,
                                            accentHex = selectedHex,
                                            sfxPreset = selectedSfx,
                                            focusMinutes = focusMinutes.roundToInt(),
                                            quickUrlsRaw = quickUrlsText
                                        )
                                        presetName = ""
                                        showCreatePreset = false
                                    }
                                },
                                enabled = presetName.isNotBlank(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("save_workspace_btn")
                            ) {
                                Text("SAVE WORKSPACE PRESET")
                            }
                        }
                    }
                }
            }

            // Workspace Presets List
            when (val state = presetsState) {
                is UiDataState.Loading -> {
                    item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                }
                is UiDataState.Error -> {
                    item {
                        TacticalCard(borderColor = MaterialTheme.colorScheme.error) {
                            Text(state.message, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                is UiDataState.Success -> {
                    if (state.data.isEmpty()) {
                        item {
                            TacticalCard {
                                Text(
                                    text = "No custom workspaces configured. Tap NEW MODE above to build your first tactical preset.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(state.data, key = { it.id.ifBlank { it.name } }) { preset ->
                            WorkspacePresetCard(
                                preset = preset,
                                onActivate = { viewModel.activateWorkspacePreset(preset) },
                                onDelete = { viewModel.deleteWorkspacePreset(preset.id) },
                                onOpenUrl = { url -> openExternalUrl(context, url) }
                            )
                        }
                    }
                }
            }

            // 2. Web Concierge & Macro Protocols
            item {
                TacticalCard {
                    TacticalSectionHeader(
                        title = "Web Concierge & Macros",
                        icon = Icons.Default.Public,
                        subtitle = "Direct reconnaissance launchers & multi-step sequences"
                    )
                    OutlinedTextField(
                        value = conciergeQuery,
                        onValueChange = { conciergeQuery = it },
                        label = { Text("Search query, video topic, or flight route") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("web_concierge_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val q = Uri.encode(conciergeQuery.ifBlank { "AI cybersecurity news" })
                                openExternalUrl(context, "https://www.google.com/search?q=$q")
                            },
                            modifier = Modifier.testTag("concierge_web_btn")
                        ) {
                            Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("WEB SEARCH")
                        }
                        OutlinedButton(
                            onClick = {
                                val q = Uri.encode(conciergeQuery.ifBlank { "system architecture deep dive" })
                                openExternalUrl(context, "https://www.youtube.com/results?search_query=$q")
                            },
                            modifier = Modifier.testTag("concierge_yt_btn")
                        ) {
                            Icon(Icons.Default.PlayCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("YOUTUBE")
                        }
                        OutlinedButton(
                            onClick = {
                                val q = Uri.encode(conciergeQuery.ifBlank { "flights to Tokyo" })
                                openExternalUrl(context, "https://www.google.com/travel/flights?q=$q")
                            },
                            modifier = Modifier.testTag("concierge_flight_btn")
                        ) {
                            Icon(Icons.Default.AirplanemodeActive, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("FLIGHTS")
                        }
                    }

                    Text("Multi-Step Macro Triggers", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                viewModel.resetFocusTimer(25)
                                viewModel.toggleFocusTimer()
                                viewModel.triggerChronosBriefing()
                                onNavigateToCore()
                            },
                            modifier = Modifier.testTag("macro_morning_ops")
                        ) {
                            Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("MORNING OPS")
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.selectTaskMode(UltronTaskMode.CODE_ENGINE)
                                viewModel.resetFocusTimer(45)
                                viewModel.toggleFocusTimer()
                                viewModel.playSfx(SfxEffect.DATA_LOCK)
                                onNavigateToCore()
                            },
                            modifier = Modifier.testTag("macro_deep_dev")
                        ) {
                            Icon(Icons.Default.Hub, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("DEEP DEV 45M")
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.toggleSentryWatch()
                                viewModel.playSfx(SfxEffect.SONAR_PING)
                            },
                            modifier = Modifier.testTag("macro_sentry_arm")
                        ) {
                            Icon(Icons.Default.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("TOGGLE SENTRY")
                        }
                    }
                }
            }

            // 3. Drone Swarm Intelligence
            item {
                TacticalCard {
                    TacticalSectionHeader(
                        title = "Drone Swarm Intelligence",
                        icon = Icons.Default.Radar,
                        subtitle = "Multi-agent Recon, Economics, Architecture & Executive Verdict"
                    )
                    OutlinedTextField(
                        value = swarmQuery,
                        onValueChange = { swarmQuery = it },
                        label = { Text("Enter target topic, technology, or market query") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("drone_swarm_input")
                    )
                    Button(
                        onClick = {
                            if (swarmQuery.isNotBlank()) {
                                viewModel.launchDroneSwarm(swarmQuery)
                                swarmQuery = ""
                            }
                        },
                        enabled = !swarmBusy && swarmQuery.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("deploy_swarm_btn")
                    ) {
                        if (swarmBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("SWARM SYNTHESIZING DOSSIER...")
                        } else {
                            Text("DEPLOY DRONE SWARM")
                        }
                    }
                }
            }

            // Drone Swarm Dossiers List
            when (val state = dossiersState) {
                is UiDataState.Loading -> {
                    item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                }
                is UiDataState.Error -> {
                    item {
                        TacticalCard(borderColor = MaterialTheme.colorScheme.error) {
                            Text(state.message, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                is UiDataState.Success -> {
                    items(state.data, key = { it.id.ifBlank { it.targetQuery } }) { dossier ->
                        DroneDossierCard(
                            dossier = dossier,
                            onDelete = { viewModel.deleteDroneDossier(dossier.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspacePresetCard(
    preset: WorkspacePreset,
    onActivate: () -> Unit,
    onDelete: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val accent = parseHexColor(preset.accentHex, MaterialTheme.colorScheme.primary)
    TacticalCard(
        borderColor = if (preset.active) accent else MaterialTheme.colorScheme.outline
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Column {
                    Text(
                        text = preset.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${preset.focusMinutes}m focus • ${preset.sfxPreset}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (preset.active) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = accent.copy(alpha = 0.18f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                            Text("ACTIVE", style = MaterialTheme.typography.labelSmall, color = accent)
                        }
                    }
                } else {
                    OutlinedButton(onClick = onActivate) {
                        Text("ACTIVATE", style = MaterialTheme.typography.labelSmall)
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete Workspace Preset",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        if (preset.quickUrls.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                preset.quickUrls.forEach { url ->
                    OutlinedButton(
                        onClick = { onOpenUrl(url) },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = url.removePrefix("https://").removePrefix("http://").take(24),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DroneDossierCard(
    dossier: DroneDossier,
    onDelete: () -> Unit
) {
    var expanded by remember { mutableStateOf(true) }
    TacticalCard(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "DRONE DOSSIER",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = dossier.targetQuery,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Row {
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = "Toggle Dossier Details"
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete Dossier",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DossierSection("RECON SUMMARY", dossier.reconSummary)
                DossierSection("ECONOMIC SUMMARY", dossier.economicSummary)
                DossierSection("ARCHITECTURE SUMMARY", dossier.architectureSummary)
                DossierSection("EXECUTIVE VERDICT", dossier.executiveVerdict, highlight = true)
            }
        }
    }
}

@Composable
private fun DossierSection(label: String, body: String, highlight: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (highlight) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

private fun openExternalUrl(context: Context, rawUrl: String) {
    val normalized = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
        rawUrl
    } else {
        "https://$rawUrl"
    }
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(normalized)))
    }
}

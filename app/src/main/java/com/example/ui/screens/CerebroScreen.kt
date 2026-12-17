package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Http
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Router
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.CerebroNode
import com.example.data.model.UiDataState
import com.example.ui.UltronViewModel
import com.example.ui.components.TacticalCard
import com.example.ui.components.TacticalSectionHeader
import com.example.ui.theme.LocalUltronPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class CerebroSubTab(val label: String) {
    GRAPH("Knowledge Graph"),
    RECON("Network Recon")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CerebroScreen(
    viewModel: UltronViewModel,
    modifier: Modifier = Modifier
) {
    val palette = LocalUltronPalette.current
    var activeTab by remember { mutableStateOf(CerebroSubTab.GRAPH) }

    val nodesState by viewModel.cerebroNodesState.collectAsStateWithLifecycle()
    val reconBusy by viewModel.reconBusy.collectAsStateWithLifecycle()
    val endpointReport by viewModel.endpointReport.collectAsStateWithLifecycle()
    val sslReport by viewModel.sslReport.collectAsStateWithLifecycle()
    val portScanResults by viewModel.portScanResults.collectAsStateWithLifecycle()
    val githubReport by viewModel.githubReport.collectAsStateWithLifecycle()

    // Node Creation Form
    var showCreateNode by remember { mutableStateOf(false) }
    var nodeTitle by remember { mutableStateOf("") }
    var nodeContent by remember { mutableStateOf("") }
    var nodeTags by remember { mutableStateOf("intel, core") }
    var nodeImportance by remember { mutableFloatStateOf(7f) }
    var editingNode by remember { mutableStateOf<CerebroNode?>(null) }
    var linkingNode by remember { mutableStateOf<CerebroNode?>(null) }

    // Recon Inputs
    var endpointUrl by remember { mutableStateOf("https://api.github.com") }
    var sslHost by remember { mutableStateOf("firebase.google.com") }
    var portScanHost by remember { mutableStateOf("1.1.1.1") }
    var githubRepoInput by remember { mutableStateOf("square/okhttp") }

    val nodesList = (nodesState as? UiDataState.Success)?.data.orEmpty()

    editingNode?.let { target ->
        var editTitle by remember(target.id) { mutableStateOf(target.title) }
        var editContent by remember(target.id) { mutableStateOf(target.content) }
        var editTags by remember(target.id) { mutableStateOf(target.tags.joinToString(", ")) }
        var editImp by remember(target.id) { mutableFloatStateOf(target.importance.toFloat()) }

        AlertDialog(
            onDismissRequest = { editingNode = null },
            title = { Text("Edit Cerebro Node") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        label = { Text("Title") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = editContent,
                        onValueChange = { editContent = it },
                        label = { Text("Content") },
                        minLines = 3
                    )
                    OutlinedTextField(
                        value = editTags,
                        onValueChange = { editTags = it },
                        label = { Text("Tags (comma-separated)") },
                        singleLine = true
                    )
                    Text("Importance: ${editImp.roundToInt()}/10", style = MaterialTheme.typography.labelMedium)
                    Slider(value = editImp, onValueChange = { editImp = it }, valueRange = 1f..10f, steps = 8)
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateCerebroNodeDetails(target, editTitle, editContent, editTags, editImp.roundToInt())
                    editingNode = null
                }) {
                    Text("SAVE")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingNode = null }) { Text("CANCEL") }
            }
        )
    }

    linkingNode?.let { source ->
        val candidates = nodesList.filter { it.id != source.id }
        AlertDialog(
            onDismissRequest = { linkingNode = null },
            title = { Text("Link Nodes to '${source.title}'") },
            text = {
                if (candidates.isEmpty()) {
                    Text("Create another Cerebro node first to establish links.")
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        candidates.forEach { candidate ->
                            val isLinked = candidate.id in source.linkedNodeIds
                            FilterChip(
                                selected = isLinked,
                                onClick = {
                                    viewModel.toggleCerebroLink(source, candidate.id)
                                    linkingNode = null
                                },
                                label = { Text(candidate.title, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { linkingNode = null }) { Text("DONE") }
            }
        )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CerebroSubTab.entries.forEach { tab ->
                        FilterChip(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) },
                            modifier = Modifier.testTag("cerebro_tab_${tab.name}")
                        )
                    }
                }
            }

            if (activeTab == CerebroSubTab.GRAPH) {
                item {
                    TacticalCard {
                        TacticalSectionHeader(
                            title = "Cerebro Knowledge Graph",
                            icon = Icons.Default.Hub,
                            subtitle = "${nodesList.size} neural memory nodes synced",
                            trailing = {
                                OutlinedButton(
                                    onClick = { showCreateNode = !showCreateNode },
                                    modifier = Modifier.testTag("toggle_create_node_btn")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (showCreateNode) "CLOSE" else "NEW NODE")
                                }
                            }
                        )

                        if (nodesList.isNotEmpty()) {
                            CerebroGraphCanvas(
                                nodes = nodesList,
                                accentColor = MaterialTheme.colorScheme.primary,
                                linkColor = palette.info,
                                nodeCoreColor = MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                        }

                        AnimatedVisibility(visible = showCreateNode) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = nodeTitle,
                                    onValueChange = { nodeTitle = it },
                                    label = { Text("Node Title") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("cerebro_title_input")
                                )
                                OutlinedTextField(
                                    value = nodeContent,
                                    onValueChange = { nodeContent = it },
                                    label = { Text("Memory Content / Intelligence Notes") },
                                    minLines = 2,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("cerebro_content_input")
                                )
                                OutlinedTextField(
                                    value = nodeTags,
                                    onValueChange = { nodeTags = it },
                                    label = { Text("Tags (comma-separated)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = "Priority Importance: ${nodeImportance.roundToInt()} / 10",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Slider(
                                    value = nodeImportance,
                                    onValueChange = { nodeImportance = it },
                                    valueRange = 1f..10f,
                                    steps = 8
                                )
                                Button(
                                    onClick = {
                                        if (nodeTitle.isNotBlank() && nodeContent.isNotBlank()) {
                                            viewModel.createCerebroNode(
                                                title = nodeTitle,
                                                content = nodeContent,
                                                tagsRaw = nodeTags,
                                                importance = nodeImportance.roundToInt(),
                                                linkedIds = emptyList()
                                            )
                                            nodeTitle = ""
                                            nodeContent = ""
                                            showCreateNode = false
                                        }
                                    },
                                    enabled = nodeTitle.isNotBlank() && nodeContent.isNotBlank(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("save_cerebro_node_btn")
                                ) {
                                    Text("COMMIT MEMORY NODE")
                                }
                            }
                        }
                    }
                }

                when (val state = nodesState) {
                    is UiDataState.Loading -> {
                        item {
                            Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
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
                                        "Cerebro memory matrix is empty. Create a node to begin building your knowledge graph.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            items(state.data, key = { it.id.ifBlank { it.title } }) { node ->
                                CerebroNodeCard(
                                    node = node,
                                    allNodes = state.data,
                                    onEdit = { editingNode = node },
                                    onLink = { linkingNode = node },
                                    onDelete = { viewModel.deleteCerebroNode(node.id) }
                                )
                            }
                        }
                    }
                }
            } else {
                // Network Recon & Cloud Watchtower
                item {
                    TacticalCard {
                        TacticalSectionHeader(
                            title = "Endpoint Health Check",
                            icon = Icons.Default.Http,
                            subtitle = "Live HTTP status, latency & server headers"
                        )
                        OutlinedTextField(
                            value = endpointUrl,
                            onValueChange = { endpointUrl = it },
                            label = { Text("Target URL") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("recon_endpoint_input")
                        )
                        Button(
                            onClick = { viewModel.runEndpointHealthCheck(endpointUrl) },
                            enabled = !reconBusy && endpointUrl.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("recon_endpoint_btn")
                        ) {
                            Text("PROBE ENDPOINT")
                        }
                        endpointReport?.let { rep ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = if (rep.reachable) "HTTP ${rep.statusCode} • ${rep.latencyMs}ms • ${rep.protocol}" else "UNREACHABLE • ${rep.error}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (rep.reachable) palette.nominal else palette.critical
                                    )
                                    Text("Server: ${rep.serverHeader}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }

                item {
                    TacticalCard {
                        TacticalSectionHeader(
                            title = "SSL/TLS Certificate Inspector",
                            icon = Icons.Default.Lock,
                            subtitle = "Inspect X.509 chain, cipher suite & validity"
                        )
                        OutlinedTextField(
                            value = sslHost,
                            onValueChange = { sslHost = it },
                            label = { Text("Hostname (e.g., firebase.google.com)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("recon_ssl_input")
                        )
                        Button(
                            onClick = { viewModel.runSslInspection(sslHost) },
                            enabled = !reconBusy && sslHost.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("recon_ssl_btn")
                        ) {
                            Text("INSPECT TLS CERT")
                        }
                        sslReport?.let { cert ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (cert.error != null) {
                                        Text(cert.error, color = palette.critical, style = MaterialTheme.typography.bodySmall)
                                    } else {
                                        Text("${cert.protocol} • ${cert.cipherSuite}", style = MaterialTheme.typography.titleSmall, color = palette.info)
                                        Text("Subject: ${cert.subject}", style = MaterialTheme.typography.bodySmall)
                                        Text("Issuer: ${cert.issuer}", style = MaterialTheme.typography.bodySmall)
                                        Text("Valid: ${cert.validFrom} → ${cert.validUntil}", style = MaterialTheme.typography.bodySmall)
                                        if (cert.sans.isNotEmpty()) {
                                            Text("SANs: ${cert.sans.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    TacticalCard {
                        TacticalSectionHeader(
                            title = "TCP Port Scanner",
                            icon = Icons.Default.Router,
                            subtitle = "Concurrent 16-port tactical socket probe"
                        )
                        OutlinedTextField(
                            value = portScanHost,
                            onValueChange = { portScanHost = it },
                            label = { Text("Host or IPv4 Address") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("recon_port_input")
                        )
                        Button(
                            onClick = { viewModel.runPortScan(portScanHost) },
                            enabled = !reconBusy && portScanHost.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("recon_port_btn")
                        ) {
                            Text("SCAN COMMON PORTS")
                        }
                        if (portScanResults.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                portScanResults.forEach { entry ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (entry.open) palette.nominal.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(
                                            1.dp,
                                            if (entry.open) palette.nominal else MaterialTheme.colorScheme.outlineVariant
                                        )
                                    ) {
                                        Text(
                                            text = "${entry.port} (${entry.service}): ${if (entry.open) "OPEN ${entry.latencyMs}ms" else "CLOSED"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (entry.open) palette.nominal else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    TacticalCard {
                        TacticalSectionHeader(
                            title = "GitHub Repository Inspector",
                            icon = Icons.Default.Code,
                            subtitle = "Live GitHub REST API telemetry, languages & commits"
                        )
                        OutlinedTextField(
                            value = githubRepoInput,
                            onValueChange = { githubRepoInput = it },
                            label = { Text("owner/repo (e.g., square/okhttp)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("recon_github_input")
                        )
                        Button(
                            onClick = { viewModel.runGitHubInspection(githubRepoInput) },
                            enabled = !reconBusy && githubRepoInput.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("recon_github_btn")
                        ) {
                            Icon(Icons.Default.CloudQueue, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("INSPECT REPOSITORY")
                        }

                        githubReport?.let { repo ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (repo.error != null) {
                                        Text(repo.error, color = palette.critical, style = MaterialTheme.typography.bodySmall)
                                    } else {
                                        Text(repo.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text(repo.description, style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            "★ ${repo.stars}  •  Forks ${repo.forks}  •  Issues ${repo.openIssues}  •  ${repo.primaryLanguage}  •  ${repo.licenseName}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = palette.info
                                        )
                                        if (repo.recentCommits.isNotEmpty()) {
                                            Text("Recent Commits:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                            repo.recentCommits.forEach { commit ->
                                                Text("• $commit", style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CerebroGraphCanvas(
    nodes: List<CerebroNode>,
    accentColor: Color,
    linkColor: Color,
    nodeCoreColor: Color
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val count = nodes.size.coerceAtMost(18)
            val cx = size.width / 2f
            val cy = size.height / 2f
            val rx = size.width * 0.36f
            val ry = size.height * 0.34f

            val positions = HashMap<String, Offset>()
            for (i in 0 until count) {
                val node = nodes[i]
                val angle = (2.0 * PI * i / count) - PI / 2.0
                val ringScale = if (i % 2 == 0) 1.0f else 0.68f
                val pos = Offset(
                    x = cx + (rx * ringScale * cos(angle)).toFloat(),
                    y = cy + (ry * ringScale * sin(angle)).toFloat()
                )
                positions[node.id] = pos
            }

            // Draw links
            for (i in 0 until count) {
                val node = nodes[i]
                val start = positions[node.id] ?: continue
                node.linkedNodeIds.forEach { targetId ->
                    val end = positions[targetId]
                    if (end != null) {
                        drawLine(
                            color = linkColor.copy(alpha = 0.6f),
                            start = start,
                            end = end,
                            strokeWidth = 2.dp.toPx()
                        )
                    }
                }
            }

            // Draw nodes
            for (i in 0 until count) {
                val node = nodes[i]
                val pos = positions[node.id] ?: continue
                val radius = (8f + node.importance.toFloat() * 1.3f).dp.toPx()
                drawCircle(color = accentColor.copy(alpha = 0.25f), radius = radius * 1.45f, center = pos)
                drawCircle(color = nodeCoreColor, radius = radius, center = pos)
                drawCircle(
                    color = accentColor,
                    radius = radius,
                    center = pos,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                )
            }
        }
    }
}

@Composable
private fun CerebroNodeCard(
    node: CerebroNode,
    allNodes: List<CerebroNode>,
    onEdit: () -> Unit,
    onLink: () -> Unit,
    onDelete: () -> Unit
) {
    val linkedTitles = remember(node.linkedNodeIds, allNodes) {
        node.linkedNodeIds.mapNotNull { id -> allNodes.firstOrNull { it.id == id }?.title }
    }
    TacticalCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "PRIORITY ${node.importance}/10",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = node.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Row {
                IconButton(onClick = onLink) {
                    Icon(Icons.Default.Link, contentDescription = "Link Related Nodes")
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit Node")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete Node", tint = MaterialTheme.colorScheme.error)
                }
            }
        }

        Text(text = node.content, style = MaterialTheme.typography.bodyMedium)

        if (node.tags.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                node.tags.forEach { tag ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = "#$tag",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        if (linkedTitles.isNotEmpty()) {
            Text(
                text = "Linked: ${linkedTitles.joinToString(" • ")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

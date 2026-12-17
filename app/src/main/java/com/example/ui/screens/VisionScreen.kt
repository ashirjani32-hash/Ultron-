package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.UltronViewModel
import com.example.ui.components.TacticalCard
import com.example.ui.components.TacticalSectionHeader
import com.example.ui.theme.LocalUltronPalette
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class VisionSubTab(val label: String) {
    OMNI_VISION("Omni-Vision"),
    SENTRY("Sentry Watch"),
    BLACK_BOX("Black Box"),
    FILE_CODE("File & Code")
}

@Composable
fun VisionScreen(
    viewModel: UltronViewModel,
    recordingsDir: File,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = LocalUltronPalette.current

    var activeTab by remember { mutableStateOf(VisionSubTab.OMNI_VISION) }

    // CameraX & Vision states
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var capturedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var visionPrompt by remember { mutableStateOf("") }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    val visionAnalysis by viewModel.visionAnalysis.collectAsStateWithLifecycle()
    val visionBusy by viewModel.visionBusy.collectAsStateWithLifecycle()

    // Sentry states
    val sentryArmed by viewModel.sentryArmed.collectAsStateWithLifecycle()
    val sentryAlerts by viewModel.sentryAlerts.collectAsStateWithLifecycle()

    // Black Box states
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var isRecordingAudio by remember { mutableStateOf(false) }
    var recordingElapsedSec by remember { mutableLongStateOf(0L) }
    var mediaRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val audioAnalysis by viewModel.audioAnalysis.collectAsStateWithLifecycle()
    val audioBusy by viewModel.audioBusy.collectAsStateWithLifecycle()

    // File & Code Processor states
    var pickedFileName by remember { mutableStateOf("") }
    var pickedFileContent by remember { mutableStateOf("") }
    var fileMode by remember { mutableStateOf("ANALYZE") }
    val fileAnalysis by viewModel.fileAnalysis.collectAsStateWithLifecycle()
    val fileBusy by viewModel.fileBusy.collectAsStateWithLifecycle()

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPermission = granted }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasAudioPermission = granted }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            decodeScaledBitmap(context, uri)?.let { bmp ->
                capturedBitmap = bmp
            }
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val (name, text) = readDocumentText(context, uri)
            pickedFileName = name
            pickedFileContent = text
        }
    }

    LaunchedEffect(isRecordingAudio) {
        if (isRecordingAudio) {
            recordingElapsedSec = 0L
            while (isRecordingAudio) {
                delay(1000L)
                recordingElapsedSec++
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                mediaRecorder?.stop()
                mediaRecorder?.release()
            }
            mediaRecorder = null
        }
    }

    fun startMeetingRecording() {
        if (!recordingsDir.exists()) recordingsDir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val outFile = File(recordingsDir, "blackbox_$stamp.m4a")
        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        runCatching {
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(96000)
                setAudioSamplingRate(44100)
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
            isRecordingAudio = true
        }.onFailure {
            Log.e("VisionScreen", "MediaRecorder start failed", it)
            runCatching { recorder.release() }
        }
    }

    fun stopMeetingRecording() {
        runCatching {
            mediaRecorder?.stop()
            mediaRecorder?.release()
        }
        mediaRecorder = null
        isRecordingAudio = false
        viewModel.refreshRecordings()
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VisionSubTab.entries.forEach { tab ->
                        FilterChip(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) },
                            modifier = Modifier.testTag("vision_tab_${tab.name}")
                        )
                    }
                }
            }

            when (activeTab) {
                VisionSubTab.OMNI_VISION -> {
                    item {
                        TacticalCard {
                            TacticalSectionHeader(
                                title = "Omni-Vision Optical Feed",
                                icon = Icons.Default.Visibility,
                                subtitle = "Live CameraX capture or zero-permission Photo Picker"
                            )

                            if (hasCameraPermission) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(220.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                ) {
                                    AndroidView(
                                        factory = { ctx ->
                                            val previewView = PreviewView(ctx)
                                            val providerFuture = ProcessCameraProvider.getInstance(ctx)
                                            providerFuture.addListener({
                                                runCatching {
                                                    val cameraProvider = providerFuture.get()
                                                    val preview = Preview.Builder().build().also {
                                                        it.surfaceProvider = previewView.surfaceProvider
                                                    }
                                                    val capture = ImageCapture.Builder()
                                                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                                        .build()
                                                    imageCapture = capture
                                                    cameraProvider.unbindAll()
                                                    cameraProvider.bindToLifecycle(
                                                        lifecycleOwner,
                                                        CameraSelector.DEFAULT_BACK_CAMERA,
                                                        preview,
                                                        capture
                                                    )
                                                }.onFailure {
                                                    Log.e("VisionScreen", "CameraX bind failed", it)
                                                }
                                            }, ContextCompat.getMainExecutor(ctx))
                                            previewView
                                        },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            "Camera access is required for live optical capture.",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Button(
                                            onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                                            modifier = Modifier.testTag("grant_camera_btn")
                                        ) {
                                            Text("ENABLE CAMERA FEED")
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val capture = imageCapture ?: return@Button
                                        capture.takePicture(
                                            ContextCompat.getMainExecutor(context),
                                            object : ImageCapture.OnImageCapturedCallback() {
                                                override fun onCaptureSuccess(image: ImageProxy) {
                                                    val bmp = imageProxyToBitmap(image)
                                                    image.close()
                                                    if (bmp != null) capturedBitmap = bmp
                                                }

                                                override fun onError(exception: ImageCaptureException) {
                                                    Log.e("VisionScreen", "Capture error", exception)
                                                }
                                            }
                                        )
                                    },
                                    enabled = hasCameraPermission && imageCapture != null,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("capture_frame_btn")
                                ) {
                                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("CAPTURE")
                                }

                                OutlinedButton(
                                    onClick = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("pick_visual_media_btn")
                                ) {
                                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("PICK IMAGE")
                                }
                            }

                            capturedBitmap?.let { bmp ->
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Captured Optical Frame",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(170.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                            }

                            OutlinedTextField(
                                value = visionPrompt,
                                onValueChange = { visionPrompt = it },
                                label = { Text("Analysis Directive (optional)") },
                                modifier = Modifier.fillMaxWidth()
                            )

                            Button(
                                onClick = {
                                    capturedBitmap?.let { bmp ->
                                        viewModel.analyzeVisionFrame(bmp, visionPrompt)
                                    }
                                },
                                enabled = capturedBitmap != null && !visionBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("analyze_vision_btn")
                            ) {
                                if (visionBusy) {
                                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("ANALYZING FRAME...")
                                } else {
                                    Text("ANALYZE WITH OMNI-VISION")
                                }
                            }

                            if (!visionAnalysis.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = visionAnalysis.orEmpty(),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                viewModel.relayToBridge("OMNI-VISION FINDINGS:\n${visionAnalysis.orEmpty()}")
                                            },
                                            modifier = Modifier.testTag("relay_vision_bridge_btn")
                                        ) {
                                            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("RELAY TO DESKTOP BRIDGE")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                VisionSubTab.SENTRY -> {
                    item {
                        TacticalCard(
                            borderColor = if (sentryArmed) palette.caution else MaterialTheme.colorScheme.outline
                        ) {
                            TacticalSectionHeader(
                                title = "Sentry Watch Perimeter",
                                icon = Icons.Default.Shield,
                                subtitle = if (sentryArmed) "PERIMETER ARMED" else "DISARMED",
                                trailing = {
                                    Switch(
                                        checked = sentryArmed,
                                        onCheckedChange = { viewModel.toggleSentryWatch() },
                                        modifier = Modifier.testTag("sentry_arm_switch")
                                    )
                                }
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        viewModel.triggerSentryAlert(
                                            title = "Perimeter Breach Triggered",
                                            detail = "Operator or optical sensor tripped tactical alert."
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("trigger_sentry_alert_btn")
                                ) {
                                    Icon(Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("TRIGGER ALERT")
                                }
                            }

                            if (sentryAlerts.isEmpty()) {
                                Text(
                                    "No active tactical alerts in perimeter queue.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                sentryAlerts.forEach { alert ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    Icons.Default.Warning,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                                Column {
                                                    Text(alert.title, style = MaterialTheme.typography.titleSmall)
                                                    Text(alert.detail, style = MaterialTheme.typography.bodySmall)
                                                }
                                            }
                                            OutlinedButton(onClick = { viewModel.dismissSentryAlert(alert.id) }) {
                                                Text("DISMISS", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                VisionSubTab.BLACK_BOX -> {
                    item {
                        TacticalCard {
                            TacticalSectionHeader(
                                title = "Black Box Meeting Scribe",
                                icon = Icons.Default.GraphicEq,
                                subtitle = "Local M4A capture & Gemini transcription/action items"
                            )

                            val recTime = String.format(
                                Locale.US,
                                "%02d:%02d",
                                recordingElapsedSec / 60L,
                                recordingElapsedSec % 60L
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isRecordingAudio) "REC $recTime" else "READY",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = if (isRecordingAudio) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                )

                                Button(
                                    onClick = {
                                        if (isRecordingAudio) {
                                            stopMeetingRecording()
                                        } else if (hasAudioPermission) {
                                            startMeetingRecording()
                                        } else {
                                            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isRecordingAudio) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                    ),
                                    modifier = Modifier.testTag("blackbox_record_btn")
                                ) {
                                    Icon(
                                        imageVector = if (isRecordingAudio) Icons.Default.Stop else Icons.Default.FiberManualRecord,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isRecordingAudio) "STOP & SAVE" else "RECORD MEETING")
                                }
                            }

                            if (recordings.isEmpty()) {
                                Text(
                                    "No Black Box recordings saved yet.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                recordings.forEach { rec ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(rec.fileName, style = MaterialTheme.typography.titleSmall)
                                                Text(
                                                    "${rec.durationSec}s audio",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                OutlinedButton(
                                                    onClick = { viewModel.analyzeMeetingRecording(rec) },
                                                    enabled = !audioBusy
                                                ) {
                                                    Text("SCRIBE", style = MaterialTheme.typography.labelSmall)
                                                }
                                                IconButton(onClick = { viewModel.deleteRecording(rec) }) {
                                                    Icon(
                                                        Icons.Default.Delete,
                                                        contentDescription = "Delete Recording",
                                                        tint = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (audioBusy || !audioAnalysis.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            "BLACK BOX TRANSCRIPT & ACTION ITEMS",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = audioAnalysis?.ifBlank { "Transcribing and extracting action items..." }
                                                ?: "Transcribing...",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                VisionSubTab.FILE_CODE -> {
                    item {
                        TacticalCard {
                            TacticalSectionHeader(
                                title = "File & Code Processor",
                                icon = Icons.Default.Code,
                                subtitle = "Inspect source files, logs, or configs with Gemini"
                            )

                            OutlinedButton(
                                onClick = {
                                    documentPickerLauncher.launch(arrayOf("text/*", "application/json", "application/xml", "*/*"))
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pick_document_btn")
                            ) {
                                Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (pickedFileName.isBlank()) "SELECT DOCUMENT OR CODE FILE" else "FILE: $pickedFileName")
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf("ANALYZE" to "Analyze", "EXPLAIN" to "Explain Code", "SECURITY" to "Security Review").forEach { (id, label) ->
                                    FilterChip(
                                        selected = fileMode == id,
                                        onClick = { fileMode = id },
                                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    viewModel.analyzeDocumentOrCode(
                                        pickedFileName.ifBlank { "snippet.txt" },
                                        pickedFileContent,
                                        fileMode
                                    )
                                },
                                enabled = pickedFileContent.isNotBlank() && !fileBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("run_file_analysis_btn")
                            ) {
                                if (fileBusy) {
                                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("INSPECTING FILE...")
                                } else {
                                    Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("RUN $fileMode")
                                }
                            }

                            if (!fileAnalysis.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = fileAnalysis.orEmpty(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun decodeScaledBitmap(context: Context, uri: Uri, maxDim: Int = 1280): Bitmap? {
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val original = BitmapFactory.decodeStream(stream) ?: return null
            val scale = minOf(maxDim.toFloat() / original.width, maxDim.toFloat() / original.height, 1f)
            if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    original,
                    (original.width * scale).toInt(),
                    (original.height * scale).toInt(),
                    true
                )
            } else {
                original
            }
        }
    }.getOrNull()
}

private fun imageProxyToBitmap(image: ImageProxy): Bitmap? {
    return runCatching {
        val buffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val rotation = image.imageInfo.rotationDegrees.toFloat()
        if (rotation != 0f) {
            val matrix = Matrix().apply { postRotate(rotation) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        } else {
            raw
        }
    }.getOrNull()
}

private fun readDocumentText(context: Context, uri: Uri): Pair<String, String> {
    var displayName = "document.txt"
    runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                displayName = cursor.getString(idx) ?: displayName
            }
        }
    }
    val text = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            input.bufferedReader().readText().take(60_000)
        }.orEmpty()
    }.getOrDefault("")
    return displayName to text
}

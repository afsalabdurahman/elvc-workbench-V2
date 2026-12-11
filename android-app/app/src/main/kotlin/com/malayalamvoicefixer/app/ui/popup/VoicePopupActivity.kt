package com.malayalamvoicefixer.app.ui.popup

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.malayalamvoicefixer.app.MainActivity
import com.malayalamvoicefixer.app.data.AppConfig
import com.malayalamvoicefixer.app.ui.theme.EmeraldBright
import com.malayalamvoicefixer.app.ui.theme.EmeraldPrimary
import com.malayalamvoicefixer.app.ui.theme.ErrorRed
import com.malayalamvoicefixer.app.ui.theme.MalayalamVoiceFixerTheme
import com.malayalamvoicefixer.app.whatsapp.ShareTarget
import com.malayalamvoicefixer.app.whatsapp.WhatsAppSender
import java.util.Locale
import kotlin.math.abs

/**
 * Compact floating popup displayed over WhatsApp.
 * Handles: Record -> Stop -> Transcribe & Proofread -> Edit Text -> Generate Cloned Voice -> Send to WhatsApp.
 */
class VoicePopupActivity : ComponentActivity() {
    private val viewModel: VoicePopupViewModel by viewModels()
    private var pendingAutoStart: Boolean = true

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.onMicPermissionGranted(autoStartRecording = pendingAutoStart)
        } else {
            Toast.makeText(this, "Microphone permission is needed to record Malayalam voice.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingAutoStart = intent.getBooleanExtra(EXTRA_AUTO_START_RECORDING, true)
        val hasMic = hasMicPermission()
        viewModel.initialize(hasMicPermission = hasMic, autoStartRecording = pendingAutoStart)
        if (!hasMic && viewModel.uiState.value.stage == PopupStage.NEED_MIC_PERMISSION) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }

        setContent {
            MalayalamVoiceFixerTheme {
                val state by viewModel.uiState.collectAsState()
                VoicePopupContent(
                    state = state,
                    onClose = {
                        viewModel.cancelRecording()
                        finish()
                    },
                    onOpenSettings = {
                        viewModel.cancelRecording()
                        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    },
                    onRequestMic = {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onStartRecording = {
                        if (hasMicPermission()) {
                            viewModel.startRecording()
                        } else {
                            pendingAutoStart = true
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    onStopRecording = { viewModel.stopRecordingAndProcess() },
                    onTextChanged = { viewModel.onEditedMalayalamChanged(it) },
                    onSpeedChanged = { viewModel.onSpeedChanged(it) },
                    onCopyText = { copyToClipboard(state.editedMalayalam) },
                    onTogglePreview = { viewModel.togglePreviewPlayback() },
                    onSendToWhatsApp = {
                        viewModel.generateAndSendToWhatsApp { audioFile ->
                            val target = WhatsAppSender.sendAudioToWhatsApp(this, audioFile)
                            if (target == ShareTarget.SYSTEM_CHOOSER) {
                                Toast.makeText(
                                    this,
                                    "WhatsApp not found — opening share sheet.",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                            target
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingAutoStart = intent.getBooleanExtra(EXTRA_AUTO_START_RECORDING, true)
        viewModel.initialize(hasMicPermission = hasMicPermission(), autoStartRecording = pendingAutoStart)
    }

    override fun onDestroy() {
        super.onDestroy()
        viewModel.cancelRecording()
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun copyToClipboard(text: String) {
        if (text.isBlank()) return
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Corrected Malayalam", text))
        Toast.makeText(this, "Copied Malayalam text", Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val EXTRA_AUTO_START_RECORDING = "auto_start_recording"

        fun createIntent(context: Context, autoStartRecording: Boolean = true): Intent {
            return Intent(context, VoicePopupActivity::class.java).apply {
                putExtra(EXTRA_AUTO_START_RECORDING, autoStartRecording)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
        }
    }
}

@Composable
private fun VoicePopupContent(
    state: VoicePopupUiState,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestMic: () -> Unit,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onTextChanged: (String) -> Unit,
    onSpeedChanged: (Float) -> Unit,
    onCopyText: () -> Unit,
    onTogglePreview: () -> Unit,
    onSendToWhatsApp: () -> Unit,
) {
    var showOriginal by remember { mutableStateOf(false) }
    var showSpeedSlider by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (state.stage != PopupStage.RECORDING &&
                        state.stage != PopupStage.TRANSCRIBING &&
                        state.stage != PopupStage.PROOFREADING &&
                        state.stage != PopupStage.GENERATING_VOICE
                    ) {
                        onClose()
                    }
                },
            )
            .padding(horizontal = 16.dp, vertical = 24.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 12.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(EmeraldPrimary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Malayalam Voice Fixer",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                "Voice: %s · Speed: %.2fx",
                                state.voiceName,
                                state.outputSpeed,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Error Banner
                if (!state.errorMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.errorMessage,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                when (state.stage) {
                    PopupStage.MISSING_KEYS -> {
                        Text(
                            text = "Add your Google AI Studio and ElevenLabs API keys first to start fixing Malayalam voice.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = onOpenSettings,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Open App & Add API Keys")
                        }
                    }

                    PopupStage.NEED_MIC_PERMISSION -> {
                        Text(
                            text = "Allow microphone access so you can record Malayalam voice inside WhatsApp.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = onRequestMic,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Allow Microphone")
                        }
                    }

                    PopupStage.READY -> {
                        Button(
                            onClick = onStartRecording,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                        ) {
                            Icon(Icons.Rounded.Mic, contentDescription = null, tint = Color.White)
                            Spacer(Modifier.width(8.dp))
                            Text("Start Recording Malayalam", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    PopupStage.RECORDING -> {
                        RecordingView(
                            durationMs = state.recordingDurationMs,
                            amplitude = state.amplitude,
                            onStop = onStopRecording,
                            onCancel = onClose,
                        )
                    }

                    PopupStage.TRANSCRIBING,
                    PopupStage.PROOFREADING,
                    PopupStage.GENERATING_VOICE -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(26.dp),
                                strokeWidth = 3.dp,
                                color = EmeraldBright,
                            )
                            Spacer(Modifier.width(14.dp))
                            Text(
                                text = state.statusMessage.ifBlank { "Working..." },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }

                    PopupStage.EDITING,
                    PopupStage.SENT -> {
                        // Collapsible original transcript comparison
                        if (state.originalTranscript.isNotBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showOriginal = !showOriginal }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Original transcript",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = if (showOriginal) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            AnimatedVisibility(visible = showOriginal) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 10.dp),
                                ) {
                                    Text(
                                        text = state.originalTranscript,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(10.dp),
                                    )
                                }
                            }
                        }

                        // Editable Malayalam description box
                        OutlinedTextField(
                            value = state.editedMalayalam,
                            onValueChange = onTextChanged,
                            label = { Text("Corrected Malayalam (editable)") },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                            maxLines = 6,
                            shape = RoundedCornerShape(14.dp),
                        )

                        Spacer(Modifier.height(10.dp))

                        // Compact tools row: Copy, Preview Play, Speed toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilledTonalButton(
                                onClick = onCopyText,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Copy", maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = onTogglePreview,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(
                                    imageVector = if (state.isPlayingPreview) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (state.isPlayingPreview) "Stop" else "Listen", maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = { showSpeedSlider = !showSpeedSlider },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(String.format(Locale.US, "%.2fx", state.outputSpeed), maxLines = 1)
                            }
                        }

                        AnimatedVisibility(visible = showSpeedSlider) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = String.format(Locale.US, "Output speed: %.2fx", state.outputSpeed),
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (abs(state.outputSpeed - 1.0f) >= 0.01f) {
                                        TextButton(onClick = { onSpeedChanged(1.0f) }) {
                                            Text("Reset")
                                        }
                                    }
                                }
                                Slider(
                                    value = state.outputSpeed,
                                    onValueChange = onSpeedChanged,
                                    valueRange = AppConfig.MIN_SPEED..AppConfig.MAX_SPEED,
                                    steps = 15,
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        // Bottom primary actions: Record Again + Send Voice to WhatsApp
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = onStartRecording,
                                modifier = Modifier.height(50.dp),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Record again", modifier = Modifier.size(18.dp))
                            }
                            Button(
                                onClick = onSendToWhatsApp,
                                enabled = state.editedMalayalam.isNotBlank(),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (state.stage == PopupStage.SENT) "Send Voice Again" else "Send Voice to WhatsApp",
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordingView(
    durationMs: Long,
    amplitude: Float,
    onStop: () -> Unit,
    onCancel: () -> Unit,
) {
    val totalSeconds = durationMs / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    val timerText = String.format(Locale.US, "%02d:%02d", minutes, seconds)

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Live pulsing amplitude bars
        Row(
            modifier = Modifier.height(44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            val weights = listOf(0.45f, 0.75f, 1.0f, 0.85f, 1.0f, 0.7f, 0.45f)
            weights.forEachIndexed { idx, w ->
                val targetHeight = (10f + (amplitude * 32f * w) + if (idx % 2 == 0) 4f else 0f).dp
                val barHeight by animateDpAsState(
                    targetValue = targetHeight,
                    animationSpec = tween(durationMillis = 90),
                    label = "ampBar$idx",
                )
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .height(barHeight)
                        .clip(RoundedCornerShape(3.dp))
                        .background(EmeraldBright),
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = "Recording Malayalam · $timerText",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("Cancel")
            }
            Button(
                onClick = onStop,
                modifier = Modifier
                    .weight(1.6f)
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ErrorRed),
            ) {
                Icon(Icons.Rounded.Stop, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(6.dp))
                Text("Stop Recording", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}

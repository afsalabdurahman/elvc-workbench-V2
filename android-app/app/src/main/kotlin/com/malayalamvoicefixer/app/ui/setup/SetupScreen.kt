package com.malayalamvoicefixer.app.ui.setup

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.malayalamvoicefixer.app.data.AppConfig
import com.malayalamvoicefixer.app.ui.theme.EmeraldBright
import com.malayalamvoicefixer.app.ui.theme.EmeraldPrimary
import java.util.Locale
import kotlin.math.abs

data class SystemIntegrationStatus(
    val hasMicPermission: Boolean = false,
    val isImeEnabled: Boolean = false,
    val isImeSelected: Boolean = false,
    val hasOverlayPermission: Boolean = false,
)

@Composable
fun SetupScreen(
    state: SetupUiState,
    systemStatus: SystemIntegrationStatus,
    onGeminiKeyChanged: (String) -> Unit,
    onElevenLabsKeyChanged: (String) -> Unit,
    onVoiceNameChanged: (String) -> Unit,
    onSttModelChanged: (String) -> Unit,
    onGeminiModelChanged: (String) -> Unit,
    onTtsModelChanged: (String) -> Unit,
    onSpeedChanged: (Float) -> Unit,
    onSaveAndVerify: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onOpenKeyboardSettings: () -> Unit,
    onOpenKeyboardPicker: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onToggleFloatingBubble: (Boolean) -> Unit,
    onTryPopupNow: () -> Unit,
) {
    var showGeminiKey by remember { mutableStateOf(false) }
    var showElevenKey by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // App Title Banner
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(EmeraldPrimary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Malayalam Voice Fixer",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Grammarly-style Malayalam voice fixer for WhatsApp",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Step 1: API Keys Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Key,
                            contentDescription = null,
                            tint = EmeraldPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "1. API Keys Setup",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        if (state.isSavedAndVerified) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Verified",
                                tint = EmeraldBright,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    Text(
                        text = "Keys are encrypted on-device with Android Keystore and never shared anywhere else.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    OutlinedTextField(
                        value = state.geminiApiKey,
                        onValueChange = onGeminiKeyChanged,
                        label = { Text("Google AI Studio API Key (Gemini)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showGeminiKey = !showGeminiKey }) {
                                Icon(
                                    imageVector = if (showGeminiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Toggle key visibility",
                                )
                            }
                        },
                    )

                    OutlinedTextField(
                        value = state.elevenLabsApiKey,
                        onValueChange = onElevenLabsKeyChanged,
                        label = { Text("ElevenLabs API Key") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        visualTransformation = if (showElevenKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showElevenKey = !showElevenKey }) {
                                Icon(
                                    imageVector = if (showElevenKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Toggle key visibility",
                                )
                            }
                        },
                    )

                    // Collapsible Voice & Speed settings
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showAdvanced = !showAdvanced }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = String.format(
                                Locale.US,
                                "Voice & Speed Settings (%s · %.2fx)",
                                state.voiceName,
                                state.outputSpeed,
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    AnimatedVisibility(visible = showAdvanced) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = state.voiceName,
                                onValueChange = onVoiceNameChanged,
                                label = { Text("ElevenLabs Voice Profile Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = String.format(Locale.US, "Output audio speed: %.2fx", state.outputSpeed),
                                    style = MaterialTheme.typography.bodyMedium,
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

                            OutlinedTextField(
                                value = state.sttModel,
                                onValueChange = onSttModelChanged,
                                label = { Text("ElevenLabs STT Model") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                            )
                            OutlinedTextField(
                                value = state.geminiModel,
                                onValueChange = onGeminiModelChanged,
                                label = { Text("Gemini Model") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                            )
                            OutlinedTextField(
                                value = state.ttsModel,
                                onValueChange = onTtsModelChanged,
                                label = { Text("ElevenLabs TTS Model (eleven_v4 or eleven_v3)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                            )
                        }
                    }

                    if (!state.errorMessage.isNullOrBlank()) {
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

                    if (!state.statusMessage.isNullOrBlank()) {
                        Surface(
                            color = EmeraldPrimary.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = state.statusMessage,
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }

                    Button(
                        onClick = onSaveAndVerify,
                        enabled = !state.isVerifying && state.hasKeys,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                    ) {
                        if (state.isVerifying) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.5.dp,
                                color = Color.White,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("Verifying...", color = Color.White)
                        } else {
                            Text("OK — Save & Verify Keys", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Step 2: WhatsApp Integration (Keyboard + Floating Bubble)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "2. Use Inside WhatsApp",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )

                    // Microphone permission row
                    IntegrationRow(
                        icon = Icons.Rounded.Mic,
                        title = "Microphone Permission",
                        subtitle = if (systemStatus.hasMicPermission) "Allowed — ready to record" else "Required to record Malayalam speech",
                        isReady = systemStatus.hasMicPermission,
                        action = {
                            if (!systemStatus.hasMicPermission) {
                                FilledTonalButton(onClick = onRequestMicPermission) {
                                    Text("Allow")
                                }
                            }
                        },
                    )

                    // Keyboard setup row
                    IntegrationRow(
                        icon = Icons.Rounded.Keyboard,
                        title = "Inside Keyboard Icon",
                        subtitle = when {
                            systemStatus.isImeSelected -> "Active! Open WhatsApp and tap the mic bar."
                            systemStatus.isImeEnabled -> "Enabled — switch to it from the bottom-right keyboard icon in WhatsApp."
                            else -> "Enable Malayalam Voice Fixer Keyboard in Android settings."
                        },
                        isReady = systemStatus.isImeEnabled,
                        action = {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (!systemStatus.isImeEnabled) {
                                    FilledTonalButton(onClick = onOpenKeyboardSettings) {
                                        Text("Enable")
                                    }
                                } else {
                                    OutlinedButton(onClick = onOpenKeyboardPicker) {
                                        Text("Switch")
                                    }
                                }
                            }
                        },
                    )

                    // Floating Grammarly-style bubble row
                    IntegrationRow(
                        icon = Icons.Rounded.BubbleChart,
                        title = "Floating Icon Over WhatsApp",
                        subtitle = if (systemStatus.hasOverlayPermission) {
                            "Keep Gboard untouched & tap the floating mic bubble over WhatsApp."
                        } else {
                            "Grant Draw Over Other Apps to show a floating Grammarly-style mic icon."
                        },
                        isReady = systemStatus.hasOverlayPermission && state.floatingBubbleEnabled,
                        action = {
                            if (!systemStatus.hasOverlayPermission) {
                                FilledTonalButton(onClick = onRequestOverlayPermission) {
                                    Text("Allow")
                                }
                            } else {
                                Switch(
                                    checked = state.floatingBubbleEnabled,
                                    onCheckedChange = onToggleFloatingBubble,
                                )
                            }
                        },
                    )
                }
            }

            // Quick test launcher right inside the main app
            Button(
                onClick = onTryPopupNow,
                enabled = state.hasKeys,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
            ) {
                Icon(Icons.Rounded.Mic, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(8.dp))
                Text("Record Malayalam & Send to WhatsApp Now", color = Color.White, fontWeight = FontWeight.SemiBold)
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun IntegrationRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isReady: Boolean,
    action: @Composable () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isReady) EmeraldBright else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            action()
        }
    }
}

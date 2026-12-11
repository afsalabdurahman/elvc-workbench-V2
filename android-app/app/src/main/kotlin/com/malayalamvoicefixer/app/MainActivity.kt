package com.malayalamvoicefixer.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import com.malayalamvoicefixer.app.overlay.FloatingBubbleService
import com.malayalamvoicefixer.app.ui.popup.VoicePopupActivity
import com.malayalamvoicefixer.app.ui.setup.SetupScreen
import com.malayalamvoicefixer.app.ui.setup.SetupViewModel
import com.malayalamvoicefixer.app.ui.setup.SystemIntegrationStatus
import com.malayalamvoicefixer.app.ui.theme.MalayalamVoiceFixerTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val viewModel: SetupViewModel by viewModels()
    private val systemStatus = MutableStateFlow(SystemIntegrationStatus())

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshSystemStatus()
        if (!granted) {
            Toast.makeText(this, "Microphone permission is required to record Malayalam voice.", Toast.LENGTH_LONG).show()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        // Start floating bubble regardless; notification permission is optional on API 33+
        startFloatingBubbleIfAllowed()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        refreshSystemStatus()

        setContent {
            MalayalamVoiceFixerTheme {
                val state by viewModel.uiState.collectAsState()
                val status by systemStatus.collectAsState()

                SetupScreen(
                    state = state,
                    systemStatus = status,
                    onGeminiKeyChanged = viewModel::onGeminiKeyChanged,
                    onElevenLabsKeyChanged = viewModel::onElevenLabsKeyChanged,
                    onVoiceNameChanged = viewModel::onVoiceNameChanged,
                    onSttModelChanged = viewModel::onSttModelChanged,
                    onGeminiModelChanged = viewModel::onGeminiModelChanged,
                    onTtsModelChanged = viewModel::onTtsModelChanged,
                    onSpeedChanged = viewModel::onSpeedChanged,
                    onSaveAndVerify = viewModel::saveAndVerifyKeys,
                    onRequestMicPermission = {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onOpenKeyboardSettings = {
                        startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                    },
                    onOpenKeyboardPicker = {
                        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                        imm.showInputMethodPicker()
                    },
                    onRequestOverlayPermission = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName"),
                        )
                        startActivity(intent)
                    },
                    onToggleFloatingBubble = { enable ->
                        if (enable) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                startFloatingBubbleIfAllowed()
                            }
                        } else {
                            viewModel.setFloatingBubbleEnabled(false)
                            FloatingBubbleService.stop(this)
                        }
                    },
                    onTryPopupNow = {
                        startActivity(VoicePopupActivity.createIntent(this, autoStartRecording = true))
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshFromStore()
        refreshSystemStatus()
    }

    private fun startFloatingBubbleIfAllowed() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Grant 'Display over other apps' first.", Toast.LENGTH_SHORT).show()
            return
        }
        viewModel.setFloatingBubbleEnabled(true)
        FloatingBubbleService.start(this)
        refreshSystemStatus()
    }

    private fun refreshSystemStatus() {
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val hasOverlay = Settings.canDrawOverlays(this)
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        val enabledImes = imm?.enabledInputMethodList.orEmpty()
        val isImeEnabled = enabledImes.any { it.packageName == packageName }
        val defaultIme = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
        val isImeSelected = defaultIme.startsWith("$packageName/")

        systemStatus.value = SystemIntegrationStatus(
            hasMicPermission = hasMic,
            isImeEnabled = isImeEnabled,
            isImeSelected = isImeSelected,
            hasOverlayPermission = hasOverlay,
        )
    }
}

package com.malayalamvoicefixer.app.ime

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import com.malayalamvoicefixer.app.MainActivity
import com.malayalamvoicefixer.app.R
import com.malayalamvoicefixer.app.VoiceFixerApp
import com.malayalamvoicefixer.app.ui.popup.VoicePopupActivity
import java.util.Locale

/**
 * Custom Android Keyboard (InputMethodService) displaying the Malayalam Voice Fixer icon
 * right inside WhatsApp (or any chat app). Tapping the mic icon opens the compact
 * VoicePopupActivity over WhatsApp with recording started automatically.
 */
class MalayalamVoiceImeService : InputMethodService() {
    private var profileBadge: TextView? = null

    override fun onCreateInputView(): View {
        val view = layoutInflater.inflate(R.layout.ime_keyboard_view, null)
        profileBadge = view.findViewById(R.id.ime_profile_badge)
        refreshBadge()

        view.findViewById<View>(R.id.ime_record_btn).setOnClickListener {
            openVoicePopup(autoRecord = true)
        }

        view.findViewById<View>(R.id.ime_settings_btn).setOnClickListener {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }

        view.findViewById<View>(R.id.ime_switch_keyboard_btn).setOnClickListener {
            switchToPreviousOrPicker()
        }

        view.findViewById<View>(R.id.ime_space_btn).setOnClickListener {
            currentInputConnection?.commitText(" ", 1)
        }

        view.findViewById<View>(R.id.ime_backspace_btn).setOnClickListener {
            currentInputConnection?.deleteSurroundingText(1, 0)
        }

        return view
    }

    override fun onStartInputView(editorInfo: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(editorInfo, restarting)
        refreshBadge()
    }

    private fun refreshBadge() {
        val config = (application as VoiceFixerApp).configStore.refresh()
        val speedFormatted = String.format(Locale.US, "%.2fx", config.outputSpeed)
        profileBadge?.text = if (config.hasRequiredKeys) {
            "${config.voiceName} · $speedFormatted"
        } else {
            "Setup API keys"
        }
    }

    private fun openVoicePopup(autoRecord: Boolean) {
        // Hide the IME panel cleanly so the user's normal keyboard can edit Malayalam text
        // inside VoicePopupActivity if needed.
        requestHideSelf(0)
        val intent = VoicePopupActivity.createIntent(this, autoStartRecording = autoRecord)
        startActivity(intent)
    }

    private fun switchToPreviousOrPicker() {
        val switched = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            switchToPreviousInputMethod()
        } else {
            false
        }
        if (!switched) {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showInputMethodPicker()
        }
    }
}

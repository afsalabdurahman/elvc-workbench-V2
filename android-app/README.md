# Malayalam Voice Fixer — Android App

Grammarly-style Malayalam voice fixer built for WhatsApp using Kotlin + Jetpack Compose.

## Features
- **API Keys Setup Screen:** Enter your Google AI Studio (Gemini) and ElevenLabs API keys once (encrypted on-device with Android Keystore). Includes live verification for both keys and your configured ElevenLabs voice profile.
- **Two Ways to Trigger Inside WhatsApp:**
  1. **Inside Keyboard Icon (`InputMethodService`):** Enable **Malayalam Voice Fixer Keyboard**, switch to it inside WhatsApp, and tap the mic bar.
  2. **Floating Grammarly-Style Bubble:** Grant **Display over other apps**, toggle the floating mic icon ON, keep Gboard/Samsung Keyboard untouched, and tap the floating bubble over WhatsApp.
- **Small Editable Popup Over WhatsApp:** Record voice → Stop → ElevenLabs Scribe (`scribe_v3`) + Google Gemini proofreads the transcript → edit any words → listen preview or tweak output speed (`0.70x–1.50x`, pitch-preserved on-device) → tap **Send Voice to WhatsApp** to synthesize clear speech (`eleven_v4`) and share directly to WhatsApp.

## Build Debug APK
```bash
cd android-app
./gradlew assembleDebug
```
The installable APK is generated at:
`android-app/app/build/outputs/apk/debug/app-debug.apk`

# elvc-workbench-V2

**Electrolarynx & Assistive Voice Restoration Workbench (Web + Android)** — record or upload speech, transcribe with ElevenLabs Scribe, proofread and edit transcripts with Google Gemini, adjust output playback speed locally, and regenerate clear natural speech with ElevenLabs Text-to-Speech.

See **[DESCRIPTION.md](DESCRIPTION.md)** for the full architecture, workflow walkthrough, and privacy design.

---

## Visual Walkthrough

| 1. Tap Mic on Keyboard | 2. Live Recording Wave & Red Stop |
| :---: | :---: |
| ![Tap Mic on Keyboard](docs/screenshots/01_keyboard_mic.jpg) | ![Live Recording Wave](docs/screenshots/02_recording_wave.jpg) |

| 3. Editable AI Proofread Box | 4. Preview Clear Voice & Send |
| :---: | :---: |
| ![Editable Transcript](docs/screenshots/03_editable_transcript.jpg) | ![Clear Voice Preview](docs/screenshots/04_clear_voice_preview.jpg) |

| 5. Delivered Directly in WhatsApp |
| :---: |
| ![Delivered in WhatsApp](docs/screenshots/05_sent_whatsapp.jpg) |

---

## Components
- **Web Workbench ([app.py](app.py))**: Python + Streamlit app with instant in-browser voice recording, file upload (`mp3`, `wav`, `m4a`, `ogg`, `webm`), editable corrected text with copy/regenerate controls, and local pitch-preserving output speed control (`0.70x–1.50x` via FFmpeg).
- **Android App ([android-app/](android-app/))**: Native Kotlin + Jetpack Compose app with Android Keystore encrypted API key setup, custom keyboard (`InputMethodService`), Grammarly-style floating overlay bubble, compact editable popup, on-device WSOLA speed adjustment, and direct WhatsApp voice sharing.

---

## Quick Start (Web Workbench)

1. **Install dependencies**
   ```bash
   python3 -m venv .venv
   source .venv/bin/activate
   pip install -r requirements.txt
   ```

2. **Configure API keys in `.env`**
   ```bash
   cp .env.example .env
   ```
   Fill in your own `ELEVENLABS_API_KEY`, `GEMINI_API_KEY`, and `ELEVENLABS_VOICE_NAME` inside `.env`.

3. **Run the app**
   ```bash
   streamlit run app.py
   ```

## Build Android App
```bash
cd android-app
./gradlew testDebugUnitTest assembleDebug
```

---

## Privacy & Security
- **No API keys or secrets** are stored in this repository (`.env` is gitignored; Android keys are encrypted on-device with Android Keystore AES-256-GCM).
- **No personal voice recordings or audio/video files** are committed (`*.mp3`, `*.wav`, `*.m4a`, `*.ogg`, `*.webm`, `*.mp4`, etc. are excluded in `.gitignore`).

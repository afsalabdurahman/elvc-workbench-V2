# elvc-workbench-V2 — Project Description

## Overview

**elvc-workbench-V2** is an assistive speech restoration workbench built to turn unclear, noisy, or robotic electrolarynx/disordered speech into natural, clear voice notes — available both as a **Python/Streamlit Web Workbench** and a **native Android App** tailored for **WhatsApp**.

The end-to-end pipeline preserves user control at every step:
1. **Capture:** Record speech instantly in-browser or inside WhatsApp (or upload an audio file).
2. **Transcribe:** Convert speech to text using **ElevenLabs Scribe** (`scribe_v3`).
3. **Proofread & Edit:** Clean up misrecognized words, spelling, spacing, and punctuation with **Google Gemini**, then review and edit any word directly in an editable text box.
4. **Synthesize Clear Speech:** Generate natural speech using **ElevenLabs Text-to-Speech** (`eleven_v4` / `eleven_v3`) with the user's configured voice profile.
5. **Local Speed Control & Delivery:** Fine-tune output tempo (`0.70x–1.50x`, pitch-preserved locally with zero extra API credits), preview the audio, and download or send directly into WhatsApp.

---

## Architecture

```text
┌───────────────────────────┐
│  Audio Input (Mic / File) │
└─────────────┬─────────────┘
              ▼
┌───────────────────────────┐
│  1. Speech-to-Text        │  ElevenLabs Scribe (scribe_v3)
└─────────────┬─────────────┘
              ▼
┌───────────────────────────┐
│  2. AI Proofreading       │  Google Gemini (editable transcript box)
└─────────────┬─────────────┘
              ▼
┌───────────────────────────┐
│  3. Clear Voice Synthesis │  ElevenLabs TTS (eleven_v4, user voice profile)
└─────────────┬─────────────┘
              ▼
┌───────────────────────────┐
│  4. Local Speed Control   │  FFmpeg atempo (Web) / Kotlin WSOLA (Android)
└─────────────┬─────────────┘
              ▼
┌───────────────────────────┐
│  Preview / Download / WA  │  MP3 player & download / Direct WhatsApp share
└───────────────────────────┘
```

---

## Visual Showcase

### 1. Trigger Inside WhatsApp Keyboard
Tap the **Voice Fixer** mic icon right on the keyboard toolbar (or use the optional Grammarly-style floating overlay icon while keeping your normal keyboard untouched).

![Keyboard Mic Icon](docs/screenshots/01_keyboard_mic.jpg)

### 2. Live Recording Waveform & Red Stop Button
The keyboard slides away cleanly while capturing 16 kHz audio with a real-time sound-reactive waveform, timer, and prominent red stop button.

![Live Recording Waveform](docs/screenshots/02_recording_wave.jpg)

### 3. AI Proofreading & Editable Transcript Box
After stopping, speech is transcribed and proofread automatically. Any word can be edited directly before generating the output audio.

![Editable Transcript](docs/screenshots/03_editable_transcript.jpg)

### 4. Clear Restored Voice Preview & Speed Adjustment
Pressing the confirmation tick synthesizes crystal-clear speech and lets you preview playback and adjust output speed locally (`0.70x–1.50x`) without spending extra API credits.

![Clear Voice Preview](docs/screenshots/04_clear_voice_preview.jpg)

### 5. Delivered Directly in WhatsApp
Pressing **Send Voice to WhatsApp** attaches the generated voice file via Android `FileProvider` and delivers it straight to WhatsApp.

![Delivered in WhatsApp](docs/screenshots/05_sent_whatsapp.jpg)

---

## Repository Structure

```text
elvc-workbench-V2/
├── app.py                     # Streamlit Web Workbench (STT -> Gemini -> TTS -> FFmpeg speed)
├── requirements.txt           # Official Python dependencies
├── .env.example               # Template for local API keys and model IDs (never commit .env)
├── .gitignore                 # Excludes secrets, personal voice/audio files, videos, builds
├── README.md                  # Quick-start guide and overview
├── DESCRIPTION.md             # Detailed architecture and feature walkthrough
├── docs/screenshots/          # Anonymized UI workflow screenshots
└── android-app/               # Native Kotlin + Jetpack Compose Android app
    ├── app/src/main/kotlin/com/malayalamvoicefixer/app/
    │   ├── data/              # Android Keystore AES-256-GCM encryption & AppConfigStore
    │   ├── network/           # Direct OkHttp clients for ElevenLabs & Google Gemini
    │   ├── audio/             # 16 kHz WAV AudioRecord + pure-Kotlin WSOLA speed processor
    │   ├── ime/               # Custom Android Keyboard (InputMethodService)
    │   ├── overlay/           # Draggable Grammarly-style FloatingBubbleService
    │   ├── whatsapp/          # FileProvider + direct WhatsApp ACTION_SEND integration
    │   └── ui/                # Material 3 Compose SetupScreen & translucent VoicePopupActivity
    └── app/src/test/          # JUnit tests for speed bounds, WSOLA DSP, and WAV headers
```

---

## Privacy & Security Safeguards

1. **Zero Hardcoded Secrets:** All API keys (`ELEVENLABS_API_KEY`, `GEMINI_API_KEY`) are supplied by the user locally via `.env` (web) or the first-launch Setup screen (Android).
2. **Hardware-Backed On-Device Storage (Android):** User API keys are encrypted with AES-256-GCM using Android Keystore (`SecureCrypto.kt`) and `android:allowBackup="false"`.
3. **No Personal Voice Recordings Committed:** `.gitignore` explicitly blocks `.env*`, all audio formats (`*.mp3`, `*.wav`, `*.m4a`, `*.ogg`, `*.webm`, `*.aac`, `*.flac`, `*.opus`), demo videos (`*.mp4`, `*.mov`), and compiled build outputs (`*.apk`, `*.aab`, `local.properties`).
4. **Anonymized Documentation:** All committed placeholders and screenshots contain zero personal identifiers, real voice profile names, or credentials.

---

## Configuration (`.env.example`)

| Variable | Purpose | Default |
| :--- | :--- | :--- |
| `ELEVENLABS_API_KEY` | Your ElevenLabs API key | *(empty — user supplied)* |
| `GEMINI_API_KEY` | Your Google AI Studio API key | *(empty — user supplied)* |
| `ELEVENLABS_VOICE_NAME` | Voice profile name in your ElevenLabs account | `YOUR_VOICE_PROFILE` |
| `ELEVENLABS_STT_MODEL` | ElevenLabs Speech-to-Text model ID | `scribe_v3` |
| `ELEVENLABS_TTS_MODEL` | ElevenLabs TTS model ID (`eleven_v4` or `eleven_v3`) | `eleven_v4` |
| `GEMINI_MODEL` | Google Gemini model ID for proofreading | `gemini-4-hydrogen` |

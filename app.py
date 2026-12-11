from __future__ import annotations

import hashlib
import json
import mimetypes
import os
import shutil
import subprocess
import tempfile
from pathlib import Path

import streamlit as st
from dotenv import dotenv_values, load_dotenv
from elevenlabs.client import ElevenLabs
from elevenlabs.core.api_error import ApiError as ElevenLabsApiError
from google import genai
from google.genai import errors as genai_errors
from google.genai import types as genai_types

ENV_PATH = Path(__file__).resolve().parent / ".env"
SUPPORTED_AUDIO_TYPES = ["mp3", "wav", "m4a", "ogg", "webm"]
UNSUPPORTED_TTS_MODELS = {"eleven_multilingual_v2"}

MALAYALAM_PROOFREAD_PROMPT = (
    "You are an expert Malayalam proofreader and editor. "
    "Proofread and correct the Malayalam speech-to-text transcript provided by the user. "
    "Fix wrong or misrecognized words, spelling mistakes, word spacing, and punctuation "
    "while keeping the exact original meaning and natural spoken flow. "
    "Return ONLY the corrected Malayalam text in Malayalam script, with no explanations, "
    "notes, quotes, or markdown formatting."
)


class VoiceNotFoundError(Exception):
    """Raised when the configured ElevenLabs voice name cannot be found."""


def get_config() -> dict[str, str]:
    """Load configuration from .env (via python-dotenv) with environment fallback."""
    load_dotenv(dotenv_path=ENV_PATH)
    file_values = dotenv_values(ENV_PATH) if ENV_PATH.exists() else {}

    def read_setting(key: str, default: str = "") -> str:
        value = (file_values.get(key) or "").strip()
        if value:
            return value
        return (os.getenv(key) or default).strip()

    return {
        "elevenlabs_api_key": read_setting("ELEVENLABS_API_KEY"),
        "gemini_api_key": read_setting("GEMINI_API_KEY"),
        "voice_name": read_setting("ELEVENLABS_VOICE_NAME", "YOUR_VOICE_PROFILE"),
        "stt_model": read_setting("ELEVENLABS_STT_MODEL", "scribe_v3"),
        "tts_model": read_setting("ELEVENLABS_TTS_MODEL", "eleven_v4"),
        "gemini_model": read_setting("GEMINI_MODEL", "gemini-4-hydrogen"),
    }


def format_api_error(exc: Exception) -> str:
    """Return a concise, readable error string for API exceptions."""
    if isinstance(exc, ElevenLabsApiError):
        detail = None
        if isinstance(exc.body, dict):
            raw_detail = exc.body.get("detail")
            if isinstance(raw_detail, dict):
                detail = raw_detail.get("message") or raw_detail.get("status")
            elif isinstance(raw_detail, str):
                detail = raw_detail
        status = f"HTTP {exc.status_code}" if exc.status_code else "API error"
        return f"{status}: {detail}" if detail else f"{status}: {exc}"

    if isinstance(exc, genai_errors.APIError):
        message = getattr(exc, "message", None) or str(exc)
        code = getattr(exc, "code", None)
        return f"HTTP {code}: {message}" if code else message

    return str(exc) or exc.__class__.__name__


def guess_audio_mime_type(filename: str, fallback: str | None = None) -> str:
    """Infer MIME type for uploaded audio files."""
    if fallback:
        return fallback
    guessed, _ = mimetypes.guess_type(filename)
    return guessed or "application/octet-stream"


def transcribe_malayalam(
    client: ElevenLabs,
    filename: str,
    audio_bytes: bytes,
    mime_type: str,
    stt_model: str,
) -> str:
    """Transcribe Malayalam audio using ElevenLabs Speech-to-Text (Scribe)."""
    response = client.speech_to_text.convert(
        file=(filename, audio_bytes, mime_type),
        model_id=stt_model,
        language_code="ml",
    )
    transcript = (getattr(response, "text", None) or "").strip()
    if not transcript:
        raise ValueError(
            "No speech was detected in the audio file. Please check that the recording is not silent and try again."
        )
    return transcript


def proofread_malayalam(
    client: genai.Client,
    transcript: str,
    gemini_model: str,
) -> str:
    """Proofread and correct a Malayalam transcript using Google Gemini."""
    response = client.models.generate_content(
        model=gemini_model,
        contents=transcript,
        config=genai_types.GenerateContentConfig(
            system_instruction=MALAYALAM_PROOFREAD_PROMPT,
        ),
    )
    corrected = (response.text or "").strip()
    if not corrected:
        raise ValueError("Gemini returned an empty response. Please try again.")
    return corrected


def find_voice_id(client: ElevenLabs, voice_name: str) -> str:
    """Find an ElevenLabs voice_id by matching its profile name."""
    target = voice_name.strip().lower()
    if not target:
        raise VoiceNotFoundError(
            "ELEVENLABS_VOICE_NAME is empty in .env. Please set it to your ElevenLabs voice profile name."
        )

    next_page_token: str | None = None
    while True:
        response = client.voices.search(
            search=voice_name.strip(),
            page_size=100,
            next_page_token=next_page_token,
        )
        for voice in response.voices:
            if (voice.name or "").strip().lower() == target:
                return voice.voice_id
        if not response.has_more or not response.next_page_token:
            break
        next_page_token = response.next_page_token

    # Fallback check across all account voices in case search indexing differs.
    all_voices = client.voices.get_all()
    for voice in all_voices.voices:
        if (voice.name or "").strip().lower() == target:
            return voice.voice_id

    raise VoiceNotFoundError(
        f'Voice "{voice_name}" was not found in your ElevenLabs account. '
        f'Please add a voice named "{voice_name}" to your ElevenLabs account '
        "(or update ELEVENLABS_VOICE_NAME in .env) and try again."
    )


def synthesize_malayalam(
    client: ElevenLabs,
    text: str,
    voice_id: str,
    tts_model: str,
) -> bytes:
    """Convert corrected Malayalam text to MP3 audio using ElevenLabs TTS."""
    clean_text = text.strip()
    if not clean_text:
        raise ValueError("Corrected text is empty. Enter some Malayalam text before generating audio.")

    if tts_model.strip().lower() in UNSUPPORTED_TTS_MODELS:
        raise ValueError(
            f'TTS model "{tts_model}" does not support Malayalam. '
            "Update ELEVENLABS_TTS_MODEL in .env to eleven_v4 or eleven_v3."
        )

    audio_stream = client.text_to_speech.convert(
        voice_id=voice_id,
        text=clean_text,
        model_id=tts_model,
        language_code="ml",
        output_format="mp3_44100_128",
    )
    audio_bytes = b"".join(chunk for chunk in audio_stream if isinstance(chunk, bytes))
    if not audio_bytes:
        raise ValueError("ElevenLabs returned empty audio output. Please try again.")
    return audio_bytes


def render_copy_button(text: str) -> None:
    """Render a copy-to-clipboard button for the corrected Malayalam text."""
    encoded_text = (
        json.dumps(text)
        .replace("<", "\\u003c")
        .replace(">", "\\u003e")
        .replace("&", "\\u0026")
        .replace("\u2028", "\\u2028")
        .replace("\u2029", "\\u2029")
    )
    html = f"""
    <style>
        body {{ margin: 0; padding: 0; background: transparent; }}
        #copy-btn {{
            width: 100%;
            padding: 0.45rem 0.85rem;
            font-size: 0.875rem;
            font-weight: 500;
            font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif;
            border-radius: 0.5rem;
            border: 1px solid #d0d4dc;
            background: #f0f2f6;
            color: #262730;
            cursor: pointer;
            transition: background-color 0.15s ease;
        }}
        #copy-btn:hover {{
            background: #e2e6ee;
        }}
        @media (prefers-color-scheme: dark) {{
            #copy-btn {{
                background: #262730;
                color: #fafafa;
                border-color: #4a4d57;
            }}
            #copy-btn:hover {{
                background: #343642;
            }}
        }}
    </style>
    <button id="copy-btn" type="button">Copy text</button>
    <script>
        const btn = document.getElementById("copy-btn");
        const textToCopy = {encoded_text};

        function setCopiedState() {{
            btn.textContent = "Copied!";
            setTimeout(() => {{ btn.textContent = "Copy text"; }}, 1800);
        }}

        function fallbackCopy(str) {{
            const area = document.createElement("textarea");
            area.value = str;
            area.style.position = "fixed";
            area.style.opacity = "0";
            document.body.appendChild(area);
            area.focus();
            area.select();
            try {{
                document.execCommand("copy");
                setCopiedState();
            }} finally {{
                document.body.removeChild(area);
            }}
        }}

        btn.addEventListener("click", async () => {{
            if (navigator.clipboard && navigator.clipboard.writeText) {{
                try {{
                    await navigator.clipboard.writeText(textToCopy);
                    setCopiedState();
                    return;
                }} catch (err) {{
                    // Fall back when clipboard API is blocked in an iframe.
                }}
            }}
            fallbackCopy(textToCopy);
        }});
    </script>
    """
    st.iframe(html, height=44)


def reset_results() -> None:
    """Clear previously generated outputs when a new audio input is selected."""
    for key in ("original_transcript", "corrected_text", "output_audio", "output_filename"):
        st.session_state.pop(key, None)


def find_ffmpeg() -> str | None:
    """Locate the ffmpeg executable on PATH or common Homebrew locations."""
    for candidate in (shutil.which("ffmpeg"), "/opt/homebrew/bin/ffmpeg", "/usr/local/bin/ffmpeg"):
        if candidate and Path(candidate).is_file():
            return candidate
    return None


@st.cache_data(show_spinner=False, max_entries=16)
def adjust_audio_speed(audio_bytes: bytes, speed: float) -> bytes:
    """Adjust MP3 playback speed locally using FFmpeg atempo (pitch-preserving)."""
    if abs(speed - 1.0) < 1e-6:
        return audio_bytes

    if not 0.5 <= speed <= 2.0:
        raise ValueError("Output speed must be between 0.50x and 2.00x.")

    ffmpeg_bin = find_ffmpeg()
    if not ffmpeg_bin:
        raise RuntimeError(
            "FFmpeg is not installed, so output speed adjustment is unavailable. Playing original 1.00x audio."
        )

    with tempfile.TemporaryDirectory() as tmp_dir:
        in_path = Path(tmp_dir) / "input.mp3"
        out_path = Path(tmp_dir) / "output.mp3"
        in_path.write_bytes(audio_bytes)

        result = subprocess.run(
            [
                ffmpeg_bin,
                "-y",
                "-i",
                str(in_path),
                "-filter:a",
                f"atempo={speed:.2f}",
                "-c:a",
                "libmp3lame",
                "-b:a",
                "128k",
                str(out_path),
            ],
            capture_output=True,
            text=True,
            check=False,
        )
        if result.returncode != 0 or not out_path.is_file():
            raise RuntimeError("Could not adjust output audio speed with FFmpeg. Playing original 1.00x audio.")

        return out_path.read_bytes()


def format_download_filename(base_filename: str, speed: float) -> str:
    """Include speed suffix in the downloaded MP3 filename when speed != 1.00x."""
    if abs(speed - 1.0) < 1e-6:
        return base_filename
    path = Path(base_filename)
    return f"{path.stem}_{speed:.2f}x{path.suffix or '.mp3'}"


def reset_output_speed() -> None:
    """Reset the output speed slider back to normal (1.00x)."""
    st.session_state["output_speed"] = 1.0


def run_voice_fix_pipeline(
    config: dict[str, str],
    audio_filename: str,
    audio_bytes: bytes,
    audio_mime: str,
    output_stem: str,
) -> None:
    """Run STT -> Gemini proofreading -> ElevenLabs TTS and store results in session state."""
    elevenlabs_client = ElevenLabs(api_key=config["elevenlabs_api_key"])
    gemini_client = genai.Client(api_key=config["gemini_api_key"])

    try:
        with st.spinner("Step 1/3: Transcribing Malayalam audio with ElevenLabs Scribe..."):
            original_transcript = transcribe_malayalam(
                client=elevenlabs_client,
                filename=audio_filename,
                audio_bytes=audio_bytes,
                mime_type=audio_mime,
                stt_model=config["stt_model"],
            )
        st.session_state["original_transcript"] = original_transcript

        with st.spinner("Step 2/3: Proofreading and correcting Malayalam text with Gemini..."):
            corrected_text = proofread_malayalam(
                client=gemini_client,
                transcript=original_transcript,
                gemini_model=config["gemini_model"],
            )
        st.session_state["corrected_text"] = corrected_text
        st.session_state.pop("output_audio", None)

        with st.spinner(
            f'Step 3/3: Generating Malayalam speech with ElevenLabs voice "{config["voice_name"]}"...'
        ):
            voice_id = find_voice_id(elevenlabs_client, config["voice_name"])
            output_audio = synthesize_malayalam(
                client=elevenlabs_client,
                text=corrected_text,
                voice_id=voice_id,
                tts_model=config["tts_model"],
            )

        st.session_state["output_audio"] = output_audio
        st.session_state["output_filename"] = f"{output_stem}_fixed.mp3"

    except VoiceNotFoundError as exc:
        st.error(str(exc))
    except ValueError as exc:
        st.error(str(exc))
    except (ElevenLabsApiError, genai_errors.APIError) as exc:
        st.error(f"API request failed: {format_api_error(exc)}")
    except Exception as exc:
        st.error(f"Unexpected error: {format_api_error(exc)}")


def main() -> None:
    st.set_page_config(
        page_title="Malayalam Voice Fixer",
        page_icon="🎙️",
        layout="wide",
    )

    st.title("Malayalam Voice Fixer")
    st.caption(
        "Record Malayalam voice instantly or upload an audio file to transcribe with ElevenLabs Scribe, "
        "proofread with Google Gemini, and regenerate clean Malayalam audio with ElevenLabs Text-to-Speech."
    )

    config = get_config()

    missing_keys: list[str] = []
    if not config["elevenlabs_api_key"]:
        missing_keys.append("ELEVENLABS_API_KEY")
    if not config["gemini_api_key"]:
        missing_keys.append("GEMINI_API_KEY")

    if missing_keys:
        keys_formatted = ", ".join(f"`{key}`" for key in missing_keys)
        st.warning(
            f"Missing required API key(s) in `.env`: {keys_formatted}. "
            "Add your keys to the `.env` file and refresh this page to run the app."
        )

    tts_model_invalid = config["tts_model"].strip().lower() in UNSUPPORTED_TTS_MODELS
    if tts_model_invalid:
        st.error(
            f'Configured `ELEVENLABS_TTS_MODEL` (`{config["tts_model"]}`) does not support Malayalam. '
            "Please update it to `eleven_v4` or `eleven_v3` in `.env`."
        )

    st.session_state.setdefault("output_speed", 1.0)

    top_left, top_right = st.columns([4, 1], vertical_alignment="center")
    with top_left:
        input_mode = st.segmented_control(
            "Audio source",
            options=["Record Voice", "Upload Audio File"],
            default="Record Voice",
            selection_mode="single",
            required=True,
            label_visibility="collapsed",
        )
    with top_right:
        current_speed = float(st.session_state["output_speed"])
        popover_label = (
            f"⚙️ Settings ({current_speed:.2f}x)"
            if abs(current_speed - 1.0) >= 1e-6
            else "⚙️ Settings"
        )
        with st.popover(popover_label, width="stretch"):
            output_speed = st.slider(
                "Output audio speed",
                min_value=0.70,
                max_value=1.50,
                step=0.05,
                format="%.2fx",
                key="output_speed",
                help="Adjusts both the audio player and downloaded MP3 speed locally (pitch-preserved, no extra API credits).",
            )
            st.caption("0.70x slower · 1.00x normal · 1.50x faster")
            if abs(output_speed - 1.0) >= 1e-6:
                st.button("Reset to 1.00x", on_click=reset_output_speed, width="stretch")

    audio_source = None
    auto_fix = False
    is_recording_mode = input_mode == "Record Voice"

    if is_recording_mode:
        audio_source = st.audio_input(
            "Record Malayalam voice",
            sample_rate=16000,
            help="Click the microphone icon to record instant Malayalam speech right in your browser.",
        )
        auto_fix = st.toggle(
            "Auto-fix immediately after recording",
            value=False,
            help="Automatically transcribe, proofread, and generate fixed audio as soon as you stop recording.",
        )
    else:
        audio_source = st.file_uploader(
            "Upload a Malayalam voice/audio file",
            type=SUPPORTED_AUDIO_TYPES,
            help="Supported formats: mp3, wav, m4a, ogg, webm",
        )

    audio_bytes = b""
    audio_filename = "recorded_voice.wav" if is_recording_mode else "audio.mp3"
    audio_mime = "audio/wav" if is_recording_mode else "application/octet-stream"
    output_stem = "malayalam_voice"
    audio_is_valid = False
    file_signature = None

    if audio_source is not None:
        audio_bytes = audio_source.getvalue()
        audio_filename = audio_source.name or audio_filename
        audio_mime = guess_audio_mime_type(
            audio_filename,
            audio_source.type or ("audio/wav" if is_recording_mode else None),
        )
        output_stem = "malayalam_voice" if is_recording_mode else (Path(audio_filename).stem or "malayalam_voice")

        if not audio_bytes:
            if is_recording_mode:
                st.error("The recorded audio is empty. Please record your Malayalam voice again.")
            else:
                st.error("The uploaded audio file is empty (0 bytes). Please upload a valid Malayalam audio file.")
            reset_results()
        else:
            audio_is_valid = True
            file_signature = (
                input_mode,
                audio_filename,
                len(audio_bytes),
                hashlib.sha256(audio_bytes).hexdigest(),
            )
            if st.session_state.get("uploaded_file_signature") != file_signature:
                st.session_state["uploaded_file_signature"] = file_signature
                reset_results()

            if not is_recording_mode:
                st.caption(f"Uploaded audio: {audio_filename}")
                st.audio(audio_bytes, format=audio_mime)

    can_process = bool(audio_is_valid and not missing_keys and not tts_model_invalid)
    should_auto_process = bool(
        is_recording_mode
        and auto_fix
        and can_process
        and file_signature is not None
        and st.session_state.get("last_processed_signature") != file_signature
    )

    clicked_fix = st.button("Fix Malayalam Voice", type="primary", disabled=not can_process)

    if clicked_fix or should_auto_process:
        st.session_state["last_processed_signature"] = file_signature
        run_voice_fix_pipeline(
            config=config,
            audio_filename=audio_filename,
            audio_bytes=audio_bytes,
            audio_mime=audio_mime,
            output_stem=output_stem,
        )

    if "original_transcript" in st.session_state:
        st.divider()

        if "output_audio" in st.session_state:
            st.subheader("Fixed Malayalam Audio")
            try:
                playback_audio = adjust_audio_speed(st.session_state["output_audio"], output_speed)
                effective_speed = output_speed
            except RuntimeError as exc:
                st.warning(str(exc))
                playback_audio = st.session_state["output_audio"]
                effective_speed = 1.0

            base_filename = st.session_state.get("output_filename", "malayalam_fixed.mp3")
            download_filename = format_download_filename(base_filename, effective_speed)

            if abs(effective_speed - 1.0) >= 1e-6:
                st.caption(f"Output speed: `{effective_speed:.2f}x` (pitch-preserved)")
            st.audio(playback_audio, format="audio/mp3")
            st.download_button(
                label="Download MP3",
                data=playback_audio,
                file_name=download_filename,
                mime="audio/mpeg",
            )

        col_original, col_corrected = st.columns(2)

        with col_original:
            st.subheader("Original transcript")
            with st.container(border=True):
                st.write(st.session_state["original_transcript"])

        with col_corrected:
            st.subheader("Corrected text")
            edited_text = st.text_area(
                "Corrected text",
                key="corrected_text",
                height=220,
                label_visibility="collapsed",
            )

            copy_col, regen_col = st.columns([1, 1.4])
            with copy_col:
                render_copy_button(edited_text)

            with regen_col:
                can_regenerate = bool(not missing_keys and not tts_model_invalid)
                if st.button("Regenerate Audio", disabled=not can_regenerate, width="stretch"):
                    elevenlabs_client = ElevenLabs(api_key=config["elevenlabs_api_key"])
                    try:
                        with st.spinner(
                            f'Generating Malayalam speech with ElevenLabs voice "{config["voice_name"]}"...'
                        ):
                            voice_id = find_voice_id(elevenlabs_client, config["voice_name"])
                            output_audio = synthesize_malayalam(
                                client=elevenlabs_client,
                                text=edited_text,
                                voice_id=voice_id,
                                tts_model=config["tts_model"],
                            )
                        st.session_state["output_audio"] = output_audio
                        if "output_filename" not in st.session_state:
                            st.session_state["output_filename"] = "malayalam_fixed.mp3"
                        st.rerun()
                    except VoiceNotFoundError as exc:
                        st.error(str(exc))
                    except ValueError as exc:
                        st.error(str(exc))
                    except ElevenLabsApiError as exc:
                        st.error(f"ElevenLabs API error: {format_api_error(exc)}")
                    except Exception as exc:
                        st.error(f"Unexpected error: {format_api_error(exc)}")

    st.caption(
        f"Voice: `{config['voice_name']}` · STT: `{config['stt_model']}` · "
        f"Gemini: `{config['gemini_model']}` · TTS: `{config['tts_model']}` · "
        f"Speed: `{output_speed:.2f}x`"
    )


if __name__ == "__main__":
    main()

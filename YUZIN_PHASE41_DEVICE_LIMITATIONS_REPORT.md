# Yuzin Phase 41 — Device & Environment Limitations Report

## Explicitly Unverified Outside Container
1. **No Android Emulator / No ADB in Container:** No instrumented UI tests, live emulator screenshots, or `adb` runtime log captures could be executed.
2. **Physical Hardware Acoustic Testing:** Real microphone sensitivity, background noise cancellation, acoustic echo cancellation, barge-in timing, and vendor-specific `SpeechRecognizer` quirks require physical Android devices.
3. **Installed Vendor TTS Voices & Audio Routing:** Actual Hindi/English/Hinglish voice quality, offline voice pack availability, Bluetooth headset connect/disconnect transitions, and OS audio-focus interruptions (calls/alarms/media) require device verification.
4. **Live Cloud Services:** Live Gemini Firebase AI Logic responses and deployed FastAPI backend endpoints were not exercised end-to-end inside this offline container.
5. **Python Backend Environment:** `fastapi`, `firebase_admin`, and `httpx` wheels are not installed in this container, leaving 5 backend test files skipped and 2 `httpx.MockTransport` test files unable to execute here.

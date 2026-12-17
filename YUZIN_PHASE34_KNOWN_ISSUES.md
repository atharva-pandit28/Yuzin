# YUZIN PHASE 34 — KNOWN ISSUES & EXTERNAL GATES

**Date:** 2026-12-11  

---

## 1. Known Environment & External Verification Gates (Not Executed in Container)

The following items could not be verified live inside the isolated build container and remain external staging/device verification gates:

1. **Python Third-Party Wheel Suites (7 Backend Modules):**
   - `fastapi` / `httpx` / `uvicorn` / `firebase_admin` wheels are absent from the bare container Python environment, preventing execution of:
     - `test_eval_history_ownership_and_policy`
     - `test_eval_reliability_engine`
     - `test_eval_runner_and_comparison`
     - `test_asgi_uvicorn`
     - `test_firebase_admin_sdk`
     - `test_groq_provider`
     - `test_groq_orchestration_and_streaming`
   - *Action required:* Run full `pytest` inside the Docker/venv backend environment where `requirements.txt` dependencies are installed.
2. **Live Generative Model Tone Evaluation (Gemini & Groq):**
   - Live Gemini Firebase AI Logic responses and live Groq API (`llama-3.3-70b-versatile`) streaming were not executed against live keys inside this offline container.
3. **Physical Device / Emulator UI & Voice Hardware Verification:**
   - Live microphone speech recognition latency, physical `TextToSpeechService` audio routing over Bluetooth/speaker, and visual inspection of `StudioConversationIntelScreen` on a streaming emulator/physical device remain outside container scope (no `adb`/live emulator access).
4. **Live Firebase Staging Deployment:**
   - Production Firestore security rules (`firestore.rules`), App Check attestation enforcement, and multi-device real-time sync require deployment against live Firebase staging.

---

## 2. Minor Remediations Completed During Phase 34 Verification

- Fixed `MemoryIntelligenceCoordinator.evaluateAndApplyUserMessage` so `settings.memoryEnabled` updates persist and publish even when a message evaluates to `PolicyFormationOutcome.Ignored` (eliminating an intermittent `DISABLED` vs `ACTIVE` race in `YuzinPhase33MemoryEngineTest`).
- Replaced deprecated `Icons.Rounded.FactCheck` with `Icons.AutoMirrored.Rounded.FactCheck` in `StudioConversationIntelScreen.kt`.
- Resolved circular type import between `engine.py` and `prompt_builder.py` via `TYPE_CHECKING`.

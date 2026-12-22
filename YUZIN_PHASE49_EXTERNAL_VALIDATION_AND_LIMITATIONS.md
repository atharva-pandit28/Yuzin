# Yuzin Phase 49 — External Validation Gates & Known Limitations

Every item below could **not** be executed or certified inside this offline build container and must be completed externally before general public launch.

| # | Gate | Status | Required External Action |
| --- | --- | --- | --- |
| 1 | Live Gemini Firebase AI Logic verification | `CONFIGURED_NOT_VERIFIED` | Test live EN/Hinglish/Hindi streaming replies, retries, App Check attestation, and billing/quota on a real device against `gen-lang-client-0148336519`. |
| 2 | Live Groq inference & Teacher Council verification | `IMPLEMENTED_NOT_CONFIGURED` | Install `backend/requirements.txt` in a server environment, configure server-side `GROQ_API_KEY` + `YUZIN_GROQ_ENABLED`, and run live smoke + streaming tests (keep `auto_switching_enabled = False`). |
| 3 | Backend Python full suite (`httpx`/`fastapi`/`firebase_admin`) | `BLOCKED` | Run `pytest`/`unittest` inside a Python env with `backend/requirements.txt` installed to clear the 4 import-blocked and 3 `httpx`/`fastapi`-dependent modules. |
| 4 | Physical-device reminder, timer, alarm & audio verification | `CONFIGURED_NOT_VERIFIED` | Verify audible WAV playback, volume/DND/ringer modes, vibration, Doze/OEM battery wakeup, lock-screen alert UI, and voice AM/PM clarification on physical Android devices. |
| 5 | Production upload keystore & signed release APK/AAB | `BLOCKED` | Provision `my-upload-key.jks` + secrets externally; build and sign the production release artifact. |
| 6 | R8 / ProGuard minification validation | `BLOCKED` | Add explicit Retrofit/OkHttp/DataStore keep rules to `proguard-rules.pro`, enable `isMinifyEnabled = true`, and regression-test on a real device. |
| 7 | Git / GitHub repository sync | `UNVERIFIED` | Workspace is not a Git repository (`fatal: not a git repository`). Push/verify branch and tag externally if needed. |
| 8 | Room v17 schema export & indexing | Deferred | Keep Room v16 now; plan `exportSchema = true` and composite indices for a future v17 migration. |
| 9 | Manual UI/UX, TalkBack & font-scale QA | `CONFIGURED_NOT_VERIFIED` | Verify visual polish, contrast, IME behavior, and TalkBack navigation across small phones, foldables, and tablets. |
| 10 | Move synthetic secret self-test literals to `src/test` | Hygiene backlog | Relocate dummy `gsk_...` / `sk-...` literals from `src/main` before store submission to silence static secret-scanner false positives. |

# YUZIN PHASE 28.8 — KNOWN ISSUES, LIMITATIONS & DEFERRED ITEMS

## 1. Environment & Test Execution Notes

1. **Sequential Small-Batch Robolectric Execution Recommended:**
   - All 44 test suites (786 tests) pass 100% when executed in small sequential batches (`--no-daemon --max-workers=1 -Dorg.gradle.parallel=false`).
   - When heavy Compose/Room Robolectric suites were packed into large single-JVM invocations (7+ suites in one Gradle process), intermittent `ShadowLooper` / DataStore timing contention was observed in `YuzinPhase14HardeningTest`, `YuzinPhase28_3NavigationAndHistoryTest` (`07`), and `YuzinPhase28_7ActionsTimerAnnouncementTest` (`05`, `14`, `20`). Running each of those classes cleanly passes 100% with zero test/code modifications.
2. **No Live Android Device / Streaming ADB Testing Available:**
   - All UI and navigation checks were verified under Robolectric SDK 36 JVM Compose runners and `apksigner` / `aapt2` static verification; live physical device / emulator rendering was not available in the build container.
3. **Transient Tooling Notes:**
   - `compile_applet` experienced a 504 gateway timeout during verification; direct `gradle :app:compileDebugKotlin` and `gradle :app:assembleDebug` completed cleanly.

---

## 2. File Modularity Follow-Ups

- Every newly extracted Studio component in `app/src/main/java/com/example/ui/screens/studio/` stays cleanly under 440 lines (`105–437` lines).
- Six consolidated screen/dialog host files remain slightly above 500 lines (`AdvancedStudioScreen.kt` 664 lines, `TrainingLabScreen.kt` 564 lines, `KnowledgeIntelligenceSection.kt` 562 lines, `DiagnosticsScreen.kt` 548 lines, `TrainingLabSections.kt` 520 lines, `KnowledgeStudioDialogs.kt` 517 lines, plus `YuzinNavigationShell.kt` 700 lines) and can be split further cleanly if desired without functional impact.
- Two pre-existing Compose icon deprecation warnings remain outside Phase 28.8 scope (`AccountDialogs.kt:202` `Icons.Filled.OpenInNew` and `ReminderCard.kt:228` `Icons.Rounded.VolumeUp`).

---

## 3. Intentionally Deferred / Non-Configured Capabilities

- **Embeddings Provider (`EMBEDDING_PROVIDER_NOT_CONFIGURED`):** Retrieval currently operates via sparse lexical/BM25 local matching (`SemanticKnowledgeRetriever`). Dense neural embeddings require an explicitly configured provider in a later milestone.
- **Cloud Training Worker & GPU Fine-Tuning (`WORKER_NOT_CONFIGURED` / `TRAINING_PROVIDER_NOT_CONFIGURED`):** Training Lab curates local datasets, behaviour examples, and governance policies; no external GPU worker is provisioned.
- **Live Info Feeds (`LiveFeedStatus.NOT_CONNECTED`):** Feed source registration and health scaffolds exist, with external connectors unconfigured by default.
- **Teacher Council Providers (OpenAI & Claude):** Displayed as read-only governance specifications (`Not configured`) with zero external SDK calls or keys.
- **Future Intelligence Engines:** Knowledge Engine (Phase 28.9+), Emotional Intelligence, and Memory Intelligence remain informational readiness stubs only.

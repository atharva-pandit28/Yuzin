# Yuzin Phase 48 — Knowledge & Research Security

## 1. Security Hardening Applied in Phase 48
- **Research URL Validation Hardened (`SourceEvaluationEngine.kt`):** Our Phase 48 test (`fi10`) caught that `isPrivateIpLiteral()` did not block cloud metadata link-local IP `169.254.169.254`. Fixed to reject:
  - `uri.userInfo != null` (embedded credential phishing/bypass)
  - `169.254.0.0/16` (cloud metadata link-local)
  - `100.64.0.0/10` (carrier-grade NAT)
  - `10.0.0.0/8`, `127.0.0.0/8`, `0.0.0.0`, `172.16.0.0/12`, `192.168.0.0/16`
  - Bracketed IPv6 loopback (`[::1]`), link-local (`fe80:`), and ULA (`fc*`/`fd*`)
- **Dataset Signed URL Validation Hardened (`TrainingGovernanceAndSecurity.kt`):** Rewrote `isValidSignedUrl()` using `java.net.URI` with strict HTTPS-only, no `userInfo`, and private/metadata host blocking (also eliminating false positives on query parameters containing `localhost`).

## 2. Verified Controls
- **Prompt Injection & Script Sanitization:** `RetrievedContentSanitizer.sanitize()` strips/flags HTML `<script>` payloads, `Ignore previous instructions` directives, and credential-like strings (`fi10`, `workflow06`).
- **Unsafe URI Schemes Blocked:** `javascript:`, `data:`, `file:`, `vbscript:`, `about:`, and `content:` URLs are rejected (`fi10`, `workflow07`).
- **XML External Entity Protection:** Confirmed `DocumentIngestionExtractor.kt:1146` sets `disallow-doctype-decl = true`.
- **Untrusted Evidence Boundary:** Retrieved chunks and web sources are sanitized and framed as untrusted evidence, never executable instructions.
- **Honest Attribution & Embeddings:** Unverified placeholder URLs (`placeholder.com`, etc.) are rejected; semantic embedding status remains truthfully `EMBEDDING_PROVIDER_NOT_CONFIGURED` when no embedding provider is configured.

## 3. Test Evidence
- Android: `fi01`, `fi10`, `workflow06`, `workflow07`, `YuzinPhase32KnowledgeEngineTest` (`7/7`), `YuzinPhase37ResearchIntelligenceTest` (`10/10`), `YuzinPhase43KnowledgeIntelTest`.
- Backend: `test_knowledge_ingestion.py`, `test_knowledge_intel.py`, `test_knowledge_retrieval.py`, `test_knowledge_security_lifecycle.py`, `test_research_intelligence.py`.

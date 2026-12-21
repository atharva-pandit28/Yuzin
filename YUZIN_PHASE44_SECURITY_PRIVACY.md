# YUZIN Phase 44 — Security & Privacy

## Enforced Controls
1. **Prompt-Injection Defense:** Both Android & Python sanitize queries and reuse Phase 43 `RetrievedContentSanitizer` boundaries (`<<<UNTRUSTED_REFERENCE>>>`) on all retrieved Knowledge Library and Research passages.
2. **Credential Redaction:** Case-insensitive redaction for `AIza`, `sk-`, `gsk_`, `ghp_`, and `Bearer` tokens verified on both Android and Python.
3. **No Arbitrary Code Execution:** Arithmetic verifier uses a bounded (`<= 64` chars, `|exp| <= 100`) recursive-descent parser — zero `eval`, `exec`, scripting engines, or shell calls. Verified malicious input (`__import__('os').system('id')`, `Runtime.exec('id')`) safely returns `null` / `None`.
4. **Strict Account Isolation:** Documents, memories, and research items are filtered strictly by `ownerId`. Backend rejects empty `owner_id` with `ValueError`. Diagnostics store only an 8-hex-char SHA-256 owner hash.
5. **Input Bounds, Cancellation & Timeout:** Backend caps queries at `8000` chars and budget at `50..10,000ms`. Both Android (`withTimeout` + `CancellationException`) and Python (`cancelled`, `simulated_elapsed_ms > budget`) fail cleanly into safe fallback plans.
6. **Zero Paid Services / No Auto-Training:** No paid APIs, no paid embeddings, no GPU jobs, no autonomous model promotion, and `privateConversationTrainingEnabled = false`.

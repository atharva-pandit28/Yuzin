# YUZIN Phase 43 — Knowledge-Grounded Conversation

## Intent Detection (`KnowledgeChatGrounder.detectIntent`)
Detects five knowledge-specific intents without hijacking normal Gemini Firebase AI Logic chat:
- `EXPLAIN_FROM_NOTES` (e.g., *"Explain this from my notes"*)
- `LIST_MY_KNOWLEDGE` (e.g., *"What do I have saved in my knowledge library?"*)
- `COMPARE_DOCUMENTS` (e.g., *"Compare both documents on solar"*)
- `FIND_CONTRADICTIONS` (e.g., *"Are there any contradictions in my sources?"*)
- `SUMMARIZE_TOPIC` (e.g., *"Summarize my library"*)

## Safe Context Construction
- Every passage is wrapped with `<<<UNTRUSTED_REFERENCE source="...">>>` ... `<<<END_UNTRUSTED_REFERENCE>>>` and sanitized for prompt injection and credentials.
- Separates `[PERSONAL KNOWLEDGE LIBRARY EVIDENCE]`, `[SAVED EXTERNAL RESEARCH EVIDENCE]`, `[CONFLICTS DETECTED]`, and `[LIMITATIONS / MISSING EVIDENCE]`.
- `YuzinViewModel.groundKnowledgeChatPacket(query)` exposes the packet read-only; existing Gemini chat routing remains intact.

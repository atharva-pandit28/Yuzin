# YUZIN PHASE 34 — MULTILINGUAL CONVERSATION REPORT

**Date:** 2026-12-11  
**Languages Covered:** English (`en-US` / `en-IN`), Hindi Devanagari (`hi-IN`), Romanized Hinglish (`en-IN`)  

---

## 1. Language Resolution & Turn-Level Switching

Both `MultilingualConversationManager.kt` (Android) and `backend/app/conversation_intel/multilingual.py` (Backend) implement consistent language resolution:

1. **Devanagari Script Detection:** Any turn containing Unicode Devanagari (`\u0900-\u097F`) resolves to `Hindi` (`spokenLocaleTag = "hi-IN"`) unless overridden by an explicit switch phrase (`"in english"`, `"english mein"`).
2. **Romanized Hinglish Detection:** Latin text containing natural Hinglish vocabulary markers (`yaar`, `samjhao`, `batao`, `kaise`, `kya`, `nahi`, `haan`, `bhai`, `abhi`, etc.) resolves to `Hinglish` (`codeMixed = true`, `spokenLocaleTag = "en-IN"`).
3. **Explicit English Preservation:** When a user whose profile preference is `Hindi` or `Hinglish` writes a clean English prompt (e.g., `"Explain JWT verification in FastAPI endpoints."`) without Hinglish markers or Hindi script, Yuzin **respects the user's current turn language (`English`)** rather than translating technical prose awkwardly back into Hindi.
4. **Explicit Switch Overrides:** Commands like `"hindi mein batao"`, `"in hindi"`, `"english mein"`, or `"hinglish"` immediately steer effective response language on that turn.

---

## 2. Natural Hindi & Hinglish Style Rules

- **Hindi Tone:** Uses natural friendly `'तुम' (tum)` framing rather than stiff bureaucratic `'आप' (aap)`, while preserving warmth and calm care during distress (with localized crisis helpline support including India `112` / Tele-MANAS and `988`).
- **Clarification Prompts:** Ambiguity clarification questions (`"Which topic or item are you referring to?"`) automatically localize to natural Devanagari Hindi (`"किस विषय या संदेश के बारे में बात कर रहे हो?..."`) or natural Hinglish (`"Kis topic ya cheez ke baare mein puch rahe ho?..."`).

---

## 3. Technical Identifier Preservation

Technical identifiers (`JWT`, `API`, `FastAPI`, `Kotlin`, `Room`, `SQLite`, `PostgreSQL`, `JSON`, `SSE`, `HTTP`, `Android`, `Firebase`, `Firestore`, `Python`, etc.) are extracted into `preservedTechnicalTerms` and explicitly marked in the adaptation directive so answers in Hindi/Hinglish keep exact identifiers untranslated for accuracy.

---

## 4. Verification Summary

- Backend dev & held-out suites verified Hinglish (`p34_dev_lang_hinglish_10`), Hindi (`p34_dev_lang_hindi_11`, `p34_hold_distress_hindi_06`), and English preservation (`p34_hold_lang_english_preserve_04`) at **100% accuracy**.
- Android `YuzinPhase34ConversationIntelTest` (`06`) and `EmotionalEvaluationAdapter` (`dev_multilingual_en_preserve`, `held_hinglish_detect`) passed **100%**.

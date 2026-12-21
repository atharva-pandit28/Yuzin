from __future__ import annotations

import re

from app.conversation_intel.models import MultilingualDetection
from app.schemas.contracts import ContextTurn

_DEVANAGARI_RE = re.compile(r"[\u0900-\u097F]")
_LATIN_RE = re.compile(r"[A-Za-z]")
_HINGLISH_WORDS_RE = re.compile(
    r"\b(mujhe|mujhko|humko|tujhe|tumhe|isko|iske|uska|uske|iska|iski|kya|kyun|"
    r"kyunki|kaise|kaisa|kaisi|yaar|bhai|dost|nahi|nhi|haan|han|acha|accha|mast|"
    r"badhiya|chahiye|fayda|nuksan|nuqsan|matlab|samajh|samjhao|samjha|batao|"
    r"bataiye|bata|pehle|pehla|doosra|dusra|teesra|tisra|thoda|zaroor|bolna|"
    r"bolo|karein|karna|karo|abhi|baad|mein|se|ke|ka|ki|ko|par|aur|bhi|sab|"
    r"kuch|yahi|wahi|woh|phir|lekin|magar|agar|toh|hoon|hun|raha|rahi|theek|thik)\b"
)
_HINGLISH_PHRASES = (
    "kar raha",
    "kar rahi",
    "kaam kar",
    "raha tha",
    "rahi thi",
    "raha hoon",
    "kya scene",
    "kya haal",
    "kaise ho",
    "thak gaya",
    "thak gayi",
    "theek hai",
    "thik hai",
    "samajh nahi",
    "dimag kharab",
    "maza aa",
    "fail ho gaya",
    "clear ho gaya",
    "ab batao",
    "ek example",
    "aur batao",
    "aur samjhao",
    "iska matlab",
    "short mein",
    "simple mein",
)
_STRONG_SINGLE_HINGLISH = frozenset(
    {
        "mujhe",
        "isko",
        "iska",
        "iski",
        "kyunki",
        "samjhao",
        "samjha",
        "batao",
        "bataiye",
        "nahi",
        "chahiye",
        "fayda",
        "nuksan",
        "pehle",
        "doosra",
        "dusra",
        "teesra",
        "yaar",
        "bhai",
        "kya",
        "kaise",
        "kyun",
        "acha",
        "accha",
        "theek",
    }
)
_TECH_TERM_RE = re.compile(
    r"\b(?:Yuzin|API|REST|JSON|SQL|NoSQL|HTTP|HTTPS|SSE|Room|Compose|Jetpack|Kotlin|Python|FastAPI|"
    r"Firestore|Firebase|Groq|Gemini|ChatGPT|OpenAI|Claude|TensorFlow|PyTorch|Docker|Kubernetes|"
    r"GitHub|TypeScript|JavaScript|OAuth|JWT|UID|AppCheck|TTS|STT)\b|`[^`]+`"
)


class MultilingualConversationManager:
    """
    Phase 34 language and code-switching detector covering English, Hindi (Devanagari),
    and Hinglish (Romanized Hindi + English) without forcing Hindi/Hinglish onto English turns
    or guessing language from user location.
    """

    @staticmethod
    def looks_like_hinglish(text: str) -> bool:
        low = (text or "").lower()
        if any(phrase in low for phrase in _HINGLISH_PHRASES):
            return True
        matches = set(_HINGLISH_WORDS_RE.findall(low))
        if len(matches) >= 2:
            return True
        return any(m in _STRONG_SINGLE_HINGLISH for m in matches)

    @staticmethod
    def detect_explicit_switch(text: str) -> str | None:
        low = (text or "").lower()
        if any(
            marker in low
            for marker in (
                "in hinglish",
                "hinglish mein",
                "hinglish me",
                "speak hinglish",
                "reply in hinglish",
                "hinglish please",
            )
        ):
            return "Hinglish"
        if any(
            marker in low
            for marker in (
                "in hindi",
                "hindi mein",
                "hindi me",
                "speak hindi",
                "reply in hindi",
                "hindi please",
                "हिंदी में",
                "हिन्दी में",
            )
        ):
            return "Hindi"
        if any(
            marker in low
            for marker in (
                "in english",
                "english mein",
                "english me",
                "speak english",
                "reply in english",
                "english please",
            )
        ):
            return "English"
        return None

    def detect(
        self,
        *,
        user_message: str,
        history: tuple[ContextTurn, ...] | list[ContextTurn] = (),
        preferred_language: str | None = None,
    ) -> MultilingualDetection:
        clean = (user_message or "").strip()
        has_dev = bool(_DEVANAGARI_RE.search(clean))
        has_lat = bool(_LATIN_RE.search(clean))
        if has_dev and has_lat:
            script = "mixed"
        elif has_dev:
            script = "devanagari"
        else:
            script = "latin"

        preserved = tuple(dict.fromkeys(m.group(0).strip("`") for m in _TECH_TERM_RE.finditer(clean)))[:8]

        explicit_current = self.detect_explicit_switch(clean)
        if explicit_current is not None:
            return MultilingualDetection(
                effective_language=explicit_current,
                detected_script=script,
                explicit_switch_requested=explicit_current,
                preserved_technical_terms=preserved,
                spoken_locale_tag="hi-IN" if explicit_current == "Hindi" else "en-IN",
                confidence=0.98,
            )

        if has_dev:
            return MultilingualDetection(
                effective_language="Hindi",
                detected_script=script,
                explicit_switch_requested=None,
                preserved_technical_terms=preserved,
                spoken_locale_tag="hi-IN",
                confidence=0.96,
            )

        if self.looks_like_hinglish(clean):
            return MultilingualDetection(
                effective_language="Hinglish",
                detected_script=script,
                explicit_switch_requested=None,
                preserved_technical_terms=preserved,
                spoken_locale_tag="en-IN",
                confidence=0.9,
            )

        # Preserve prior explicit language switch or short follow-up continuity
        prior_users = [
            t.content.strip()
            for t in history
            if t.role.strip().lower() == "user" and t.content.strip() and t.content.strip() != clean
        ]
        for prev in reversed(prior_users):
            prior_explicit = self.detect_explicit_switch(prev)
            if prior_explicit is not None:
                return MultilingualDetection(
                    effective_language=prior_explicit,
                    detected_script=script,
                    explicit_switch_requested=None,
                    preserved_technical_terms=preserved,
                    spoken_locale_tag="hi-IN" if prior_explicit == "Hindi" else "en-IN",
                    confidence=0.88,
                )

        words = clean.split()
        if len(words) <= 7 and prior_users:
            for prev in reversed(prior_users[-3:]):
                if _DEVANAGARI_RE.search(prev):
                    return MultilingualDetection(
                        effective_language="Hindi",
                        detected_script=script,
                        preserved_technical_terms=preserved,
                        spoken_locale_tag="hi-IN",
                        confidence=0.82,
                    )
                if self.looks_like_hinglish(prev):
                    return MultilingualDetection(
                        effective_language="Hinglish",
                        detected_script=script,
                        preserved_technical_terms=preserved,
                        spoken_locale_tag="en-IN",
                        confidence=0.8,
                    )

        pref = (preferred_language or "").strip().lower()
        # Only honor explicit user preference if user didn't send an unambiguous full English sentence
        if pref == "hindi" and len(words) <= 3:
            lang = "Hindi"
        elif pref == "hinglish" and len(words) <= 3:
            lang = "Hinglish"
        else:
            lang = "English"

        return MultilingualDetection(
            effective_language=lang,
            detected_script=script,
            preserved_technical_terms=preserved,
            spoken_locale_tag="hi-IN" if lang == "Hindi" else "en-IN",
            confidence=0.92 if lang == "English" and has_lat else 0.8,
        )

    @staticmethod
    def build_language_directive(detection: MultilingualDetection) -> str:
        tech_note = ""
        if detection.preserved_technical_terms:
            terms = ", ".join(detection.preserved_technical_terms)
            tech_note = f" Keep exact technical terms/identifiers untranslated where clearer ({terms})."

        if detection.effective_language == "Hindi":
            return (
                "LANGUAGE & REGISTER (HINDI / हिंदी): Reply in natural colloquial Hindi (Devanagari script) "
                "using warm 'तुम' rather than stiff corporate 'आप' unless formal context clearly requires it."
                f"{tech_note}"
            )
        if detection.effective_language == "Hinglish":
            return (
                "LANGUAGE & REGISTER (HINGLISH): Reply in natural conversational Hinglish using Latin script "
                "(not Devanagari), balancing warmth with clarity and without forced slang."
                f"{tech_note}"
            )
        return (
            "LANGUAGE & REGISTER (ENGLISH): Reply in clear, natural English. Do not force Hindi or Hinglish "
            "phrases unless the user switches."
            f"{tech_note}"
        )

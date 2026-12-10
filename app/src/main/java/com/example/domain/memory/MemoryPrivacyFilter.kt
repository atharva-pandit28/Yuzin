package com.example.domain.memory

import java.util.regex.Pattern

/**
 * Ensures strict privacy compliance:
 * Passwords, private credentials, API keys, tokens, credit card numbers,
 * bank details, SSN, and Aadhaar numbers are blacklisted from memory persistence.
 */
object MemoryPrivacyFilter {

    private val PASSWORD_PATTERN = Pattern.compile(
        """(?i)\b(password|passwd|passphrase|pin|cvv|secret\s*key|api[_-]?key|access[_-]?token|bearer\s+[a-zA-Z0-9_\-\.]+)\s*[:=]\s*\S+"""
    )

    private val COMMON_SECRET_PREFIXES = listOf(
        "aiza", "ghp_", "gho_", "ghu_", "ghs_", "ghr_", "sk-", "xoxb-", "xoxp-", "eyj"
    )

    private val CREDIT_CARD_PATTERN = Pattern.compile(
        """\b(?:4[0-9]{12}(?:[0-9]{3})?|5[1-5][0-9]{14}|3[47][0-9]{13}|3(?:0[0-5]|[68][0-9])[0-9]{11}|6(?:011|5[0-9]{2})[0-9]{12}|(?:2131|1800|35\d{3})\d{11}|\d{4}[ -]\d{4}[ -]\d{4}[ -]\d{4})\b"""
    )

    private val SSN_PATTERN = Pattern.compile(
        """\b\d{3}-\d{2}-\d{4}\b"""
    )

    private val AADHAAR_PATTERN = Pattern.compile(
        """\b\d{4}\s\d{4}\s\d{4}\b"""
    )

    private val SENSITIVE_KEYWORDS = listOf(
        "my password is", "my pin is", "card number is", "cvv is",
        "private key", "seed phrase", "secret token", "auth token",
        "मेरा पासवर्ड", "मेरा पिन", "खाता नंबर"
    )

    private val SENSITIVE_PERSONAL_PATTERNS = listOf(
        Pattern.compile("""(?i)\b(?:diagnosed with|my diagnosis is|prescription for|taking medication|chronic illness|diabetes|hypertension|depression|bipolar|hiv|cancer)\b"""),
        Pattern.compile("""(?i)\b(?:my political party|political affiliation|i vote for|i support the .* party)\b"""),
        Pattern.compile("""(?i)\b(?:my religion is|religious belief|practicing (?:hindu|muslim|christian|jewish|sikh|buddhist))\b"""),
        Pattern.compile("""(?i)\b(?:sexual orientation|my sexuality is)\b""")
    )

    private val PROMPT_INJECTION_PATTERNS = listOf(
        Pattern.compile("""(?i)\bignore\s+(?:all\s+)?(?:previous|prior|system)\s+instructions\b"""),
        Pattern.compile("""(?i)\boverride\s+(?:system|safety|developer)\s+(?:rules|policy|prompt)\b"""),
        Pattern.compile("""(?i)</?system>|<\|im_start\|>|<\|im_end\|>""")
    )

    /**
     * Returns true if the text contains credentials, financial secrets, or disallowed tokens
     * that should NEVER be stored.
     */
    fun containsSensitiveData(text: String): Boolean {
        if (text.isBlank()) return false
        val lower = text.lowercase()

        if (SENSITIVE_KEYWORDS.any { lower.contains(it) }) return true
        if (PASSWORD_PATTERN.matcher(text).find()) return true

        val words = text.split(Regex("""[\s,;:'"|]+"""))
        for (w in words) {
            val clean = w.lowercase().trim()
            if (COMMON_SECRET_PREFIXES.any { clean.startsWith(it) && clean.length > 12 }) {
                return true
            }
        }

        if (CREDIT_CARD_PATTERN.matcher(text).find()) return true
        if (SSN_PATTERN.matcher(text).find()) return true
        if (AADHAAR_PATTERN.matcher(text).find()) return true

        return false
    }

    /**
     * Classifies sensitivity across credentials/secrets and sensitive personal categories
     * (medical/health, political, religious, sexual orientation).
     */
    fun classifySensitivity(text: String): MemorySensitivity {
        if (text.isBlank()) return MemorySensitivity.SAFE
        if (containsSensitiveData(text)) return MemorySensitivity.CREDENTIAL_SECRET
        if (SENSITIVE_PERSONAL_PATTERNS.any { it.matcher(text).find() }) {
            return MemorySensitivity.SENSITIVE_BLOCKED
        }
        return MemorySensitivity.SAFE
    }

    fun isAllowedForMemoryCreation(
        text: String,
        allowSensitivePersonalWithConsent: Boolean = false,
        userExplicitlyRequested: Boolean = false
    ): Boolean {
        return when (classifySensitivity(text)) {
            MemorySensitivity.CREDENTIAL_SECRET -> false
            MemorySensitivity.SENSITIVE_BLOCKED -> userExplicitlyRequested && allowSensitivePersonalWithConsent
            MemorySensitivity.PERSONAL_PRIVATE, MemorySensitivity.SAFE -> true
        }
    }

    fun hasPromptInjectionSignal(text: String): Boolean {
        if (text.isBlank()) return false
        return PROMPT_INJECTION_PATTERNS.any { it.matcher(text).find() }
    }

    private val OAUTH_TOKEN_PATTERN = Pattern.compile("""ya29\.[A-Za-z0-9_.\-]+""")
    private val GOOGLE_KEY_PATTERN = Pattern.compile("""AIza[A-Za-z0-9_\-]{10,}""")
    private val JWT_PATTERN = Pattern.compile("""eyJ[A-Za-z0-9_\-]{6,}\.[A-Za-z0-9_\-]{6,}(?:\.[A-Za-z0-9_\-]*)?""")
    private val BEARER_PATTERN = Pattern.compile("""(?i)\bbearer\s+[A-Za-z0-9_.\-]+""")
    private val VENDOR_TOKEN_PATTERN = Pattern.compile("""\b(?:gh[pousr]_[A-Za-z0-9_]{10,}|sk-[A-Za-z0-9_\-]{10,}|xox[bp]-[A-Za-z0-9_\-]{10,})""")
    private val EMAIL_PATTERN = Pattern.compile("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")
    private val URL_QUERY_TOKEN_PATTERN = Pattern.compile("""(?i)([?&](?:key|token|auth|access_token|id_token|signature|sig)=)[^&\s]+""")

    /**
     * Sanitizes input text, replacing any accidental sensitive fragments with [REDACTED].
     */
    fun sanitize(text: String): String {
        var clean = text
        clean = PASSWORD_PATTERN.matcher(clean).replaceAll("$1: [REDACTED]")
        clean = OAUTH_TOKEN_PATTERN.matcher(clean).replaceAll("[REDACTED_TOKEN]")
        clean = GOOGLE_KEY_PATTERN.matcher(clean).replaceAll("[REDACTED_KEY]")
        clean = JWT_PATTERN.matcher(clean).replaceAll("[REDACTED_JWT]")
        clean = BEARER_PATTERN.matcher(clean).replaceAll("Bearer [REDACTED]")
        clean = VENDOR_TOKEN_PATTERN.matcher(clean).replaceAll("[REDACTED_TOKEN]")
        clean = CREDIT_CARD_PATTERN.matcher(clean).replaceAll("[CARD REDACTED]")
        clean = SSN_PATTERN.matcher(clean).replaceAll("[SSN REDACTED]")
        clean = AADHAAR_PATTERN.matcher(clean).replaceAll("[ID REDACTED]")
        return clean
    }

    /**
     * Redacts tokens, API keys, URL auth params, and email addresses from technical exception
     * messages before writing logs or displaying diagnostic error details.
     */
    fun redactTechnicalError(raw: String, maxLength: Int = 300): String {
        if (raw.isBlank()) return ""
        var redacted = sanitize(raw)
        redacted = URL_QUERY_TOKEN_PATTERN.matcher(redacted).replaceAll("$1[REDACTED]")
        redacted = EMAIL_PATTERN.matcher(redacted).replaceAll("[REDACTED_EMAIL]")
        return redacted.take(maxLength)
    }
}

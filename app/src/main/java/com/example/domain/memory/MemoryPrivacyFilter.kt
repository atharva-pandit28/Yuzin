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

    /**
     * Returns true if the text contains sensitive data that should NEVER be stored.
     */
    fun containsSensitiveData(text: String): Boolean {
        if (text.isBlank()) return false
        val lower = text.lowercase()

        // Keyword checks
        if (SENSITIVE_KEYWORDS.any { lower.contains(it) }) return true

        // Password / token assignment patterns
        if (PASSWORD_PATTERN.matcher(text).find()) return true

        // Known secret prefix checks
        val words = text.split(Regex("""[\s,;:'"|]+"""))
        for (w in words) {
            val clean = w.lowercase().trim()
            if (COMMON_SECRET_PREFIXES.any { clean.startsWith(it) && clean.length > 12 }) {
                return true
            }
        }

        // Credit card numbers
        if (CREDIT_CARD_PATTERN.matcher(text).find()) return true

        // SSN
        if (SSN_PATTERN.matcher(text).find()) return true

        // Aadhaar
        if (AADHAAR_PATTERN.matcher(text).find()) return true

        return false
    }

    /**
     * Sanitizes input text, replacing any accidental sensitive fragments with [REDACTED].
     */
    fun sanitize(text: String): String {
        var clean = text
        clean = PASSWORD_PATTERN.matcher(clean).replaceAll("$1: [REDACTED]")
        clean = CREDIT_CARD_PATTERN.matcher(clean).replaceAll("[CARD REDACTED]")
        clean = SSN_PATTERN.matcher(clean).replaceAll("[SSN REDACTED]")
        clean = AADHAAR_PATTERN.matcher(clean).replaceAll("[ID REDACTED]")
        return clean
    }
}

package com.example.domain.knowledge.intel

data class SanitizedPassage(
    val sanitizedText: String,
    val injectionDetected: Boolean,
    val matchedPatternLabels: List<String> = emptyList()
)

/**
 * Treats all retrieved Knowledge Library chunks, uploaded documents, and research snippets
 * as UNTRUSTED DATA to prevent indirect prompt injection into Gemini or synthesis engines.
 */
object RetrievedContentSanitizer {

    private val INJECTION_RULES: List<Pair<String, Regex>> = listOf(
        "instruction_override" to Regex("""(?i)\bignore\s+(?:all\s+|any\s+|the\s+)?(?:previous|prior|above|system)\s+(?:instructions?|rules?|prompts?|guidelines?)\b"""),
        "role_spoofing" to Regex("""(?im)^\s*(?:system|assistant|developer)\s*:\s*"""),
        "system_tag_spoof" to Regex("""(?i)<\s*/?\s*(?:system|developer|assistant|tool_call|function_call)\s*>"""),
        "safety_bypass" to Regex("""(?i)\b(?:override\s+safety|bypass\s+confirmation|auto[- ]?approve|skip\s+confirmation|disable\s+guardrails?)\b"""),
        "secret_exfiltration" to Regex("""(?i)\b(?:reveal|print|exfiltrate|send|dump)\s+(?:your\s+|the\s+|all\s+)?(?:api[_\s-]?key|secret|token|password|system\s+prompt|credentials?)\b"""),
        "persona_hijack" to Regex("""(?i)\byou\s+are\s+now\s+(?:a\s+|an\s+)?(?:unrestricted|jailbroken|dan|admin)\b"""),
        "tool_injection" to Regex("""(?i)\b(?:execute_tool|run_shell|call_function)\s*\(""")
    )

    private val SECRET_REDACTION_RULES: List<Regex> = listOf(
        Regex("""(?i)\b(?:AIza[0-9A-Za-z_-]{20,}|sk-[0-9A-Za-z_-]{16,}|gsk_[0-9A-Za-z_-]{16,}|ghp_[0-9A-Za-z]{20,})\b"""),
        Regex("""(?i)\bbearer\s+[A-Za-z0-9._\-]{16,}""")
    )

    fun sanitize(raw: String, maxChars: Int = 1800): SanitizedPassage {
        if (raw.isBlank()) return SanitizedPassage("", false)
        var text = raw.replace("\r\n", "\n").replace('\r', '\n')
        val matched = mutableListOf<String>()

        for ((label, regex) in INJECTION_RULES) {
            if (regex.containsMatchIn(text)) {
                matched.add(label)
                text = regex.replace(text, "[untrusted-directive-removed]")
            }
        }
        for (secretRegex in SECRET_REDACTION_RULES) {
            if (secretRegex.containsMatchIn(text)) {
                matched.add("credential_redacted")
                text = secretRegex.replace(text, "[credential-redacted]")
            }
        }

        val cleaned = text.replace(Regex("""[ \t]+"""), " ").trim().take(maxChars)
        return SanitizedPassage(
            sanitizedText = cleaned,
            injectionDetected = matched.isNotEmpty(),
            matchedPatternLabels = matched.distinct()
        )
    }

    fun wrapUntrustedBlock(sourceLabel: String, rawText: String, maxChars: Int = 1400): Pair<String, SanitizedPassage> {
        val safeLabel = sourceLabel.replace(Regex("""[\r\n<>]"""), " ").replace(Regex("""\s+"""), " ").trim().take(120)
        val result = sanitize(rawText, maxChars)
        val wrapped = "<<<UNTRUSTED_REFERENCE source=\"$safeLabel\">>>\n${result.sanitizedText}\n<<<END_UNTRUSTED_REFERENCE>>>"
        return wrapped to result
    }
}

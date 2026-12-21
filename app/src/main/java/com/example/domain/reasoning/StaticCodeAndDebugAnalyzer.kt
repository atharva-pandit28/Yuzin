package com.example.domain.reasoning

import com.example.domain.knowledge.intel.RetrievedContentSanitizer
import com.example.domain.specialized.CapabilityRuntimeState

/**
 * Phase 45 Static Code Understanding, Debugging, 10-Category Security Scanner,
 * and Test Proposal Generator.
 *
 * Never compiles or executes untrusted code. Sandbox state is always NOT_CONFIGURED.
 */
object StaticCodeAndDebugAnalyzer {

    private data class SecurityRule(
        val ruleId: String,
        val category: String,
        val severity: SecuritySeverity,
        val baseConfidence: FindingConfidence,
        val pattern: Regex,
        val explanation: String,
        val remediation: String
    )

    private val SECURITY_RULES: List<SecurityRule> = listOf(
        SecurityRule(
            ruleId = "sec_hardcoded_credentials",
            category = "hardcoded_credentials",
            severity = SecuritySeverity.CRITICAL,
            baseConfidence = FindingConfidence.CONFIRMED_STATIC_PATTERN,
            pattern = Regex("""(?i)(?:\b(?:api[_-]?key|secret|password|passwd|auth[_-]?token|private[_-]?key)\s*[:=]\s*["'][^"']{6,}["']|\b(?:AIza[0-9A-Za-z_-]{20,}|sk-[0-9A-Za-z_-]{16,}|gsk_[0-9A-Za-z_-]{16,}|ghp_[0-9A-Za-z]{20,})\b)"""),
            explanation = "Possible hardcoded credential, token, or API key literal detected in source text.",
            remediation = "Move secrets to environment variables, Secrets panel / BuildConfig, or a secure vault; rotate any exposed key."
        ),
        SecurityRule(
            ruleId = "sec_unsafe_input_handling",
            category = "unsafe_input_handling",
            severity = SecuritySeverity.MEDIUM,
            baseConfidence = FindingConfidence.CONTEXT_DEPENDENT,
            pattern = Regex("""(?i)(?:\b(?:readLine|getParameter|req\.query|req\.body|intent\.getStringExtra)\b|\binput\s*\(|!!(?=\s|$|\.|[,;)]))"""),
            explanation = "External input or unchecked non-null assertion appears without visible validation in this snippet.",
            remediation = "Validate type, bounds, allowed characters, and nullability before passing external input to downstream logic."
        ),
        SecurityRule(
            ruleId = "sec_injection_risks",
            category = "injection_risks",
            severity = SecuritySeverity.HIGH,
            baseConfidence = FindingConfidence.POTENTIAL_VULNERABILITY,
            pattern = Regex("""(?i)(?:\b(?:SELECT|INSERT|UPDATE|DELETE)\b[^;\n]*(?:\+|\$\{|\bf"|%\s*\()|\brawQuery\s*\(|\binnerHTML\s*=|\bdangerouslySetInnerHTML\b|\bMarkup\s*\()"""),
            explanation = "Dynamic query or HTML/template concatenation indicates a potential SQL, script, or markup injection vector.",
            remediation = "Use parameterized queries/prepared statements and safe framework text bindings or escaping."
        ),
        SecurityRule(
            ruleId = "sec_insecure_deserialization",
            category = "insecure_deserialization",
            severity = SecuritySeverity.HIGH,
            baseConfidence = FindingConfidence.POTENTIAL_VULNERABILITY,
            pattern = Regex("""(?i)(?:\bObjectInputStream\b|\bpickle\.loads?\s*\(|\bmarshal\.loads?\s*\(|\byaml\.load\s*\((?![^)]*SafeLoader))"""),
            explanation = "Potentially unsafe object deserialization API detected; untrusted payloads may trigger arbitrary code execution.",
            remediation = "Use strict schema-validated formats (JSON/Protobuf) or safe loaders (e.g., yaml.safe_load)."
        ),
        SecurityRule(
            ruleId = "sec_missing_authz_checks",
            category = "missing_authorization_checks",
            severity = SecuritySeverity.HIGH,
            baseConfidence = FindingConfidence.CONTEXT_DEPENDENT,
            pattern = Regex("""(?i)(?:\ballow[_ -]?all\b|@PermitAll|\bskip[_ -]?auth\b|\bdisable[_ -]?auth\b|if\s*\(\s*true\s*\)\s*//.*auth|allow\s+read,\s*write\s*:\s*if\s+true|\bno\s+auth\s+check\b|\bTODO[:\s]+auth)"""),
            explanation = "Bypassed, overly permissive, or missing authorization guard pattern detected.",
            remediation = "Enforce explicit authenticated identity and owner/role checks server-side and in security rules."
        ),
        SecurityRule(
            ruleId = "sec_sensitive_data_exposure",
            category = "sensitive_data_exposure",
            severity = SecuritySeverity.MEDIUM,
            baseConfidence = FindingConfidence.POTENTIAL_VULNERABILITY,
            pattern = Regex("""(?i)(?:\b(?:Log\.[deiwv]|println|print|console\.log|logger\.(?:info|debug|warn|error))\s*\([^)]*(?:password|passwd|secret|token|api[_-]?key|credential|ssn)|http://(?!localhost|127\.0\.0\.1|10\.0\.2\.2))"""),
            explanation = "Potential exposure of sensitive values in logs or unencrypted HTTP transport detected.",
            remediation = "Redact credentials/PII before logging and enforce HTTPS/TLS for all remote network traffic."
        ),
        SecurityRule(
            ruleId = "sec_unsafe_file_operations",
            category = "unsafe_file_operations",
            severity = SecuritySeverity.MEDIUM,
            baseConfidence = FindingConfidence.CONTEXT_DEPENDENT,
            pattern = Regex("""(?i)(?:\.\./|\.\.\\|\bFile\s*\(\s*(?:req|user|input|param|path|filename)|\bopen\s*\(\s*(?:req|user|input|param|path|filename)|\bcreateTempFile\b)"""),
            explanation = "Path traversal sequence or file operation using potentially untrusted path input detected.",
            remediation = "Canonicalize paths, verify they remain under an allowed base directory, and reject '..' traversal segments."
        ),
        SecurityRule(
            ruleId = "sec_dangerous_shell_invocation",
            category = "dangerous_shell_invocation",
            severity = SecuritySeverity.HIGH,
            baseConfidence = FindingConfidence.CONFIRMED_STATIC_PATTERN,
            pattern = Regex("""(?i)(?:\bRuntime\.getRuntime\s*\(\s*\)\s*\.exec\s*\(|\bProcessBuilder\s*\(|\bos\.system\s*\(|\bsubprocess\.\w+\s*\([^)]*shell\s*=\s*True|\beval\s*\(|\bexec\s*\()"""),
            explanation = "Dynamic shell command execution or runtime code evaluation API detected.",
            remediation = "Avoid eval/exec/shell=True; prefer direct library APIs or strict allowlisted argument arrays without shell interpolation."
        ),
        SecurityRule(
            ruleId = "sec_weak_crypto",
            category = "weak_crypto",
            severity = SecuritySeverity.MEDIUM,
            baseConfidence = FindingConfidence.CONFIRMED_STATIC_PATTERN,
            pattern = Regex("""(?i)(?:\b(?:MD5|SHA-?1|DES|RC4)\b|AES/ECB|\bhashlib\.(?:md5|sha1)\b)"""),
            explanation = "Legacy/weak cryptographic hash or cipher mode detected (collision or pattern-leakage risk).",
            remediation = "Use SHA-256/SHA-512, AES-GCM, and Argon2id/scrypt/PBKDF2 with modern parameters for passwords."
        ),
        SecurityRule(
            ruleId = "sec_inadequate_error_handling",
            category = "inadequate_error_handling",
            severity = SecuritySeverity.LOW,
            baseConfidence = FindingConfidence.CONTEXT_DEPENDENT,
            pattern = Regex("""(?is)(?:catch\s*\([^)]*\)\s*\{\s*(?://[^\n]*)?\s*\}|\bexcept(?:\s+\w+)?\s*:\s*pass\b)"""),
            explanation = "Empty catch or silent except: pass block may swallow failures and hide security or data-loss bugs.",
            remediation = "Handle exceptions explicitly, preserve cancellation exceptions, and surface safe actionable errors."
        )
    )

    private val COMMENT_REGEX = Regex("""(?m)(?://.*$|/\*[\s\S]*?\*/|#.*$)""")

    fun analyze(rawInput: String): CodeAnalysisReport {
        val text = rawInput.replace("\r\n", "\n").replace('\r', '\n')
        val sanitizedCheck = RetrievedContentSanitizer.sanitize(text, maxChars = 6000)
        val commentsInjectionDetected = extractComments(text).any { comment ->
            RetrievedContentSanitizer.sanitize(comment, maxChars = 800).injectionDetected
        }

        val language = detectLanguage(text)
        val understanding = buildUnderstanding(text, language, commentsInjectionDetected)
        val stackTrace = parseStackTrace(text)
        val findings = scanSecurity(text)
        val reviewNotes = buildReviewNotes(text, understanding, stackTrace, findings, commentsInjectionDetected)
        val proposedTests = generateTestProposals(understanding, stackTrace, findings)

        // Note: We never expose raw secret values in findings or notes.
        val safeDisclaimer = if (sanitizedCheck.matchedPatternLabels.contains("credential_redacted")) {
            "Code was statically inspected only (credential-like values redacted) — NOT compiled, executed, or passed in a sandbox."
        } else {
            "Code was statically inspected only — NOT compiled, executed, or passed in a sandbox."
        }

        return CodeAnalysisReport(
            understanding = understanding,
            stackTrace = stackTrace,
            securityFindings = findings,
            reviewNotes = reviewNotes,
            proposedTests = proposedTests,
            executionSandboxState = CapabilityRuntimeState.NOT_CONFIGURED,
            executionAttempted = false,
            executionDisclaimer = safeDisclaimer,
            securityCertificationClaimed = false
        )
    }

    fun scanSecurity(source: String): List<StaticSecurityFinding> {
        if (source.isBlank()) return emptyList()
        val lines = source.replace("\r\n", "\n").split('\n')
        val findings = mutableListOf<StaticSecurityFinding>()

        for (rule in SECURITY_RULES) {
            val match = rule.pattern.find(source) ?: continue
            val lineNumber = source.substring(0, match.range.first).count { it == '\n' } + 1
            val lineText = lines.getOrNull(lineNumber - 1).orEmpty().trim()
            val isCommentLine = lineText.startsWith("//") || lineText.startsWith("#") || lineText.startsWith("*")
            val isTestOrExample = Regex("""(?i)\b(?:example|dummy|placeholder|sample|mock|fake)\b""").containsMatchIn(lineText)

            val confidence = when {
                isCommentLine && rule.ruleId != "sec_missing_authz_checks" -> FindingConfidence.POSSIBLE_FALSE_POSITIVE
                isTestOrExample && rule.ruleId == "sec_hardcoded_credentials" -> FindingConfidence.POSSIBLE_FALSE_POSITIVE
                else -> rule.baseConfidence
            }

            findings.add(
                StaticSecurityFinding(
                    ruleId = rule.ruleId,
                    category = rule.category,
                    severity = rule.severity,
                    confidence = confidence,
                    explanation = rule.explanation,
                    remediation = rule.remediation,
                    lineNumber = lineNumber
                )
            )
        }
        return findings.sortedByDescending { it.severity.rank }
    }

    fun looksLikeCodeOrTrace(text: String): Boolean {
        if (text.isBlank()) return false
        return Regex(
            """(?i)(```|\bfun\s+\w+\s*\(|\bdef\s+\w+\s*\(|\bclass\s+\w+|\bfunction\s+\w+|\bSELECT\s+.+\s+FROM\b|\bimport\s+[\w.]+|\btry\s*\{|\bcatch\s*\(|Exception\b|Traceback \(most recent call last\)|\bGradle\b|\bbuild failed\b|\bstack ?trace\b|\bsecurity review\b|\bcode review\b|\brefactor\b|\bdebug\b)"""
        ).containsMatchIn(text)
    }

    fun detectLanguage(text: String): String = when {
        Regex("""\b(fun\s+\w+|val\s+\w+|var\s+\w+|data class|suspend fun)\b""").containsMatchIn(text) -> "Kotlin"
        Regex("""\b(def\s+\w+|elif\b|except\b|Traceback \(most recent call last\)|from\s+\w+\s+import)""").containsMatchIn(text) -> "Python"
        Regex("""\b(public\s+class|private\s+static|System\.out\.println|NullPointerException)""").containsMatchIn(text) -> "Java"
        Regex("""\b(function\s+\w+|const\s+\w+|let\s+\w+|console\.log|dangerouslySetInnerHTML)""").containsMatchIn(text) -> "JavaScript/TypeScript"
        Regex("""(?i)\b(SELECT\s+.+\s+FROM|INSERT\s+INTO|UPDATE\s+\w+\s+SET|DELETE\s+FROM)\b""").containsMatchIn(text) -> "SQL"
        Regex("""(?i)(implementation\s*\(|build\.gradle|FAILURE:\s+Build failed)""").containsMatchIn(text) -> "Gradle/Kotlin DSL"
        Regex("""\b(bash|sh\s+-c|#!/bin/(?:ba)?sh|subprocess|os\.system)\b""").containsMatchIn(text) -> "Shell"
        else -> "Unknown/Plaintext"
    }

    private fun extractComments(text: String): List<String> =
        COMMENT_REGEX.findAll(text).map { it.value }.toList()

    private fun buildUnderstanding(
        text: String,
        language: String,
        commentsSanitized: Boolean
    ): CodeUnderstandingSummary {
        val lines = text.split('\n')
        val symbols = linkedSetOf<String>()
        Regex("""\b(?:fun|def|function|class|interface|object|data class)\s+([A-Za-z_][A-Za-z0-9_]*)""")
            .findAll(text)
            .take(16)
            .forEach { symbols.add(it.groupValues[1]) }

        val imports = linkedSetOf<String>()
        Regex("""(?m)^\s*(?:import|from)\s+([A-Za-z0-9_.*]+)""")
            .findAll(text)
            .take(12)
            .forEach { imports.add(it.groupValues[1]) }

        val branchCount = Regex("""\b(?:if|else if|elif|when|switch|case|for|while|catch|except)\b""")
            .findAll(text)
            .count()

        val hasErrorHandling = Regex("""\b(?:try|catch|except|finally|runCatching|Result\.failure)\b""").containsMatchIn(text)
        val entryNote = when {
            Regex("""\b(?:fun\s+main|def\s+main|if\s+__name__\s*==\s*['"]__main__['"]|public\s+static\s+void\s+main)\b""").containsMatchIn(text) ->
                "Explicit main entry point detected."
            symbols.isNotEmpty() -> "No main entry point; primary symbols start with ${symbols.first()}."
            else -> "Snippet appears partial or declarative; full repository context not present."
        }

        return CodeUnderstandingSummary(
            language = language,
            lineCount = lines.size,
            symbols = symbols.toList(),
            importsOrDeps = imports.toList(),
            branchCount = branchCount,
            hasErrorHandling = hasErrorHandling,
            likelyEntryNote = entryNote,
            codeCommentsSanitized = commentsSanitized
        )
    }

    fun parseStackTrace(text: String): StackTraceAnalysis {
        val javaMatch = Regex("""([A-Za-z0-9_.$]+(?:Exception|Error)):\s*([^\n]+)""").find(text)
        val pythonHeader = Regex("""Traceback \(most recent call last\):""").containsMatchIn(text)
        val pythonErr = Regex("""(?m)^([A-Za-z_][A-Za-z0-9_]*(?:Error|Exception)):\s*(.+)$""").find(text)
        val gradleFail = Regex("""FAILURE:\s*Build failed with an exception\.""").containsMatchIn(text)

        val frames = Regex("""(?m)(?:^\s*at\s+[^\n]+|^\s*File\s+"[^"]+",\s+line\s+\d+[^\n]*)""")
            .findAll(text)
            .map { it.value.trim().take(120) }
            .take(5)
            .toList()

        if (javaMatch == null && !pythonHeader && pythonErr == null && !gradleFail && frames.isEmpty()) {
            return StackTraceAnalysis(
                detected = false,
                errorType = "None",
                symptomSummary = "No stack trace or compiler failure header detected.",
                likelyRootCause = "Not applicable — static inspection only.",
                suggestedFixSteps = emptyList(),
                regressionRisks = emptyList(),
                topFrames = emptyList()
            )
        }

        val errorType = when {
            gradleFail -> "GradleBuildFailure"
            javaMatch != null -> javaMatch.groupValues[1].substringAfterLast('.')
            pythonErr != null -> pythonErr.groupValues[1]
            else -> "RuntimeStackTrace"
        }

        val detail = (javaMatch?.groupValues?.getOrNull(2) ?: pythonErr?.groupValues?.getOrNull(2) ?: "Check build/runtime logs").trim()
        val safeDetail = RetrievedContentSanitizer.sanitize(detail, maxChars = 180).sanitizedText

        val rootCause = when {
            errorType.contains("NullPointer") || errorType.contains("AttributeError") ->
                "Dereferenced a null/None value before validating initialization or API response shape."
            errorType.contains("IndexOutOfBounds") || errorType.contains("IndexError") || errorType.contains("KeyError") ->
                "Collection or map access assumed an index/key existed without bounds or membership checking."
            errorType.contains("ClassCast") || errorType.contains("TypeError") ->
                "Incompatible runtime type passed across a function boundary or deserialization step."
            errorType.contains("Security") || errorType.contains("Permission") ->
                "Missing runtime permission, manifest declaration, or authorization check."
            errorType.contains("Gradle") || errorType.contains("Unresolved") ->
                "Missing dependency, mismatched import/symbol, or incompatible compiler/version catalog entry."
            errorType.contains("Timeout") ->
                "Blocking I/O or slow downstream operation exceeded configured execution budget."
            else -> "Likely defect near the top application frame; verify preconditions and input assumptions."
        }

        val fixSteps = listOf(
            "Inspect the top application frame first (distinguishing library internals from your code).",
            "Add explicit precondition/null/bounds checks around the failing line before mutating state.",
            "Write a minimal failing regression unit test reproducing '$errorType' before applying the fix."
        )
        val regressionRisks = listOf(
            "Silent fallback values can mask real contract violations upstream.",
            "Changing method signatures or nullability may affect callers outside this snippet."
        )

        return StackTraceAnalysis(
            detected = true,
            errorType = errorType,
            symptomSummary = "$errorType: $safeDetail",
            likelyRootCause = rootCause,
            suggestedFixSteps = fixSteps,
            regressionRisks = regressionRisks,
            topFrames = frames
        )
    }

    private fun buildReviewNotes(
        text: String,
        understanding: CodeUnderstandingSummary,
        stackTrace: StackTraceAnalysis,
        findings: List<StaticSecurityFinding>,
        commentsInjectionDetected: Boolean
    ): List<String> {
        val notes = mutableListOf<String>()
        if (commentsInjectionDetected) {
            notes.add("Untrusted instruction-like directive detected inside code comments and neutralized as passive data.")
        }
        if (understanding.branchCount >= 6) {
            notes.add("High branching count (${understanding.branchCount}) suggests decomposing nested logic for readability and testability.")
        }
        if (!understanding.hasErrorHandling && understanding.lineCount >= 6 && !stackTrace.detected) {
            notes.add("No explicit error handling found in this snippet; verify failure modes for I/O or external inputs.")
        }
        if (findings.isNotEmpty()) {
            notes.add("Static security scan flagged ${findings.size} concern(s); highest severity is ${findings.first().severity.label}.")
        }
        if (Regex("""\bTODO\b|\bFIXME\b|\bHACK\b""").containsMatchIn(text)) {
            notes.add("Deferred maintenance marker (TODO/FIXME/HACK) present in code.")
        }
        notes.add("Static review only — compile/runtime behavior depends on repository context not inspected here.")
        return notes
    }

    private fun generateTestProposals(
        understanding: CodeUnderstandingSummary,
        stackTrace: StackTraceAnalysis,
        findings: List<StaticSecurityFinding>
    ): List<TestCaseProposal> {
        val proposals = mutableListOf<TestCaseProposal>()
        proposals.add(
            TestCaseProposal(
                title = "Nominal happy-path behavior for ${understanding.symbols.firstOrNull() ?: "target unit"}",
                kind = "functional",
                rationale = "Confirms expected output on standard valid input.",
                executed = false
            )
        )
        proposals.add(
            TestCaseProposal(
                title = "Empty, null, and extreme boundary inputs",
                kind = "edge_case",
                rationale = "Guards against off-by-one errors, null dereferences, and empty collection failures.",
                executed = false
            )
        )
        if (stackTrace.detected) {
            proposals.add(
                TestCaseProposal(
                    title = "Regression test reproducing ${stackTrace.errorType}",
                    kind = "regression",
                    rationale = "Prevents re-introducing the reported failure symptom.",
                    executed = false
                )
            )
        }
        if (findings.isNotEmpty()) {
            val top = findings.first()
            proposals.add(
                TestCaseProposal(
                    title = "Security regression test for ${top.category}",
                    kind = "security",
                    rationale = "Verifies remediation blocks suspicious input or unauthorized access (${top.severity.label}).",
                    executed = false
                )
            )
        }
        if (understanding.hasErrorHandling) {
            proposals.add(
                TestCaseProposal(
                    title = "Failure propagation and cancellation handling",
                    kind = "failure_mode",
                    rationale = "Ensures errors are surfaced safely without swallowing exceptions or cancellation.",
                    executed = false
                )
            )
        }
        return proposals
    }
}

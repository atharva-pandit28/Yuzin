package com.example.domain.reasoning

import com.example.domain.specialized.DomainReasoningStrategies
import kotlin.math.abs

/**
 * Phase 45 Mathematical, Unit-Consistency, Sign/Boundary, and Contradiction Verifier.
 *
 * Reuses Phase 44's safe recursive-descent evaluator (`DomainReasoningStrategies.evaluateArithmetic`).
 * Never uses `eval`, never executes code, and never claims formal symbolic proofs.
 */
object AdvancedMathVerifier {

    private val EQUATION_REGEX = Regex("""([0-9][0-9.\s+\-*/()^]{0,48}[0-9)])\s*=\s*(-?\d+(?:\.\d+)?)""")
    private val BARE_EXPR_REGEX = Regex("""(?<![\w.])(\d+(?:\.\d+)?(?:\s*[+\-*/^]\s*\d+(?:\.\d+)?)+)(?![\w.])""")
    private val VAR_ASSIGN_REGEX = Regex("""\b([a-zA-Z])\s*=\s*(-?\d+(?:\.\d+)?)\b""")
    private val PERCENT_REGEX = Regex("""(-?\d+(?:\.\d+)?)\s*%""")
    private val SYMBOLIC_HINT_REGEX = Regex("""(?i)\b(?:integral|integrate|derivative|differentiate|limit\s+as|eigenvalue|matrix\s+rank|prove\s+that|differential\s+equation|laplace|fourier|taylor\s+series|solve\s+for\s+[a-z])\b|[∫∑∏∂√]""")

    private val UNIT_GROUPS: List<Pair<String, Regex>> = listOf(
        "length" to Regex("""(?i)\b\d+(?:\.\d+)?\s*(mm|cm|m|km|in|inch|inches|ft|feet|mi|miles?)\b"""),
        "mass" to Regex("""(?i)\b\d+(?:\.\d+)?\s*(mg|g|kg|oz|lb|lbs)\b"""),
        "time" to Regex("""(?i)\b\d+(?:\.\d+)?\s*(ms|sec|secs|seconds?|min|mins|minutes?|hr|hrs|hours?|days?)\b"""),
        "data" to Regex("""(?i)\b\d+(?:\.\d+)?\s*(kb|mb|gb|tb|bytes?)\b"""),
        "currency" to Regex("""(?i)(?:(\$|€|£|₹)\s*\d|\b\d+(?:\.\d+)?\s*(usd|eur|gbp|inr|rs)\b)""")
    )

    private const val TOLERANCE = 1e-4

    fun verify(text: String): AdvancedMathResult {
        val verified = mutableListOf<String>()
        val mismatches = mutableListOf<String>()
        val boundaryWarnings = mutableListOf<String>()
        val contradictions = mutableListOf<String>()
        val unitChecks = mutableListOf<UnitCheckResult>()

        // 1. Check equations with claimed answers via Phase 44 recursive-descent parser
        val seenExpr = mutableSetOf<String>()
        for (match in EQUATION_REGEX.findAll(text)) {
            val expr = match.groupValues[1].trim()
            val claimed = match.groupValues[2].toDoubleOrNull() ?: continue
            if (!seenExpr.add(expr)) continue
            val computed = DomainReasoningStrategies.evaluateArithmetic(expr)
            if (computed == null) {
                if (Regex("""/\s*0(?:\.0+)?(?![\d.])""").containsMatchIn(expr)) {
                    boundaryWarnings.add("Division by zero detected in '$expr'.")
                }
                continue
            }
            if (abs(computed - claimed) <= TOLERANCE) {
                verified.add("$expr = ${formatNumber(computed)} (matches claimed ${formatNumber(claimed)})")
            } else {
                mismatches.add("$expr evaluates to ${formatNumber(computed)}, not ${formatNumber(claimed)} (tolerance ±$TOLERANCE)")
            }
        }

        // 2. If no claimed equations, evaluate standalone arithmetic expressions
        if (verified.isEmpty() && mismatches.isEmpty()) {
            for (match in BARE_EXPR_REGEX.findAll(text)) {
                val expr = match.groupValues[1].trim()
                if (!seenExpr.add(expr)) continue
                val computed = DomainReasoningStrategies.evaluateArithmetic(expr)
                if (computed == null) {
                    if (Regex("""/\s*0(?:\.0+)?(?![\d.])""").containsMatchIn(expr)) {
                        boundaryWarnings.add("Division by zero detected in '$expr'.")
                    }
                    continue
                }
                verified.add("$expr = ${formatNumber(computed)}")
                if (verified.size >= 6) break
            }
        }

        // 3. Sign & boundary checks
        if (Regex("""(?i)(?:sqrt|√)\s*\(\s*-\d""").containsMatchIn(text)) {
            boundaryWarnings.add("Square root of a negative number requires complex numbers.")
        }
        if (Regex("""(?i)\b(?:log|ln)\s*\(\s*(?:0|-\d)""").containsMatchIn(text)) {
            boundaryWarnings.add("Logarithm of zero or a negative number is undefined on the real line.")
        }
        if (Regex("""/\s*0(?:\.0+)?(?![\d.])""").containsMatchIn(text) && boundaryWarnings.none { it.contains("Division by zero") }) {
            boundaryWarnings.add("Explicit division by zero detected.")
        }
        for (pctMatch in PERCENT_REGEX.findAll(text)) {
            val pct = pctMatch.groupValues[1].toDoubleOrNull() ?: continue
            if (pct < 0.0) {
                boundaryWarnings.add("Negative percentage (${formatNumber(pct)}%) — verify sign convention (e.g., decline vs invalid rate).")
            } else if (pct > 100.0 && Regex("""(?i)\b(?:probability|chance|completion|accuracy|share)\b""").containsMatchIn(text)) {
                boundaryWarnings.add("Percentage above 100% (${formatNumber(pct)}%) appears alongside a bounded metric.")
            }
        }

        // 4. Unit consistency / mismatch detection
        for ((dimension, regex) in UNIT_GROUPS) {
            val foundUnits = regex.findAll(text).mapNotNull { m ->
                val raw = m.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.lowercase()
                normalizeUnit(dimension, raw)
            }.toSet()
            if (foundUnits.size > 1) {
                unitChecks.add(
                    UnitCheckResult(
                        dimension = dimension,
                        consistent = false,
                        detail = "Mixed $dimension units detected (${foundUnits.joinToString(", ")}); convert before combining."
                    )
                )
            } else if (foundUnits.size == 1) {
                unitChecks.add(
                    UnitCheckResult(
                        dimension = dimension,
                        consistent = true,
                        detail = "Single $dimension unit (${foundUnits.first()}) used."
                    )
                )
            }
        }

        // 5. Numeric contradiction detection (conflicting variable assignments & budget vs cost)
        val varValues = mutableMapOf<String, MutableSet<Double>>()
        for (m in VAR_ASSIGN_REGEX.findAll(text)) {
            val name = m.groupValues[1].lowercase()
            val value = m.groupValues[2].toDoubleOrNull() ?: continue
            varValues.getOrPut(name) { linkedSetOf() }.add(value)
        }
        for ((name, vals) in varValues) {
            if (vals.size > 1) {
                val spread = (vals.maxOrNull() ?: 0.0) - (vals.minOrNull() ?: 0.0)
                if (spread > TOLERANCE) {
                    contradictions.add("Variable '$name' has conflicting values: ${vals.joinToString(", ") { formatNumber(it) }}.")
                }
            }
        }
        val budgetMatch = Regex("""(?i)\bbudget(?:\s+is|\s+of|=|:)?\s*\$?(\d+(?:\.\d+)?)""").find(text)
        val costMatch = Regex("""(?i)\b(?:total\s+)?cost(?:\s+is|\s+of|=|:)?\s*\$?(\d+(?:\.\d+)?)""").find(text)
        if (budgetMatch != null && costMatch != null) {
            val budget = budgetMatch.groupValues[1].toDoubleOrNull()
            val cost = costMatch.groupValues[1].toDoubleOrNull()
            if (budget != null && cost != null && cost > budget + TOLERANCE) {
                contradictions.add("Constraint conflict: stated cost (${formatNumber(cost)}) exceeds budget (${formatNumber(budget)}).")
            }
        }

        val requiresSymbolic = SYMBOLIC_HINT_REGEX.containsMatchIn(text) ||
            (verified.isEmpty() && mismatches.isEmpty() && Regex("""[a-zA-Z]\s*[\^*/+-]\s*[a-zA-Z]""").containsMatchIn(text))

        val assumptionsNote = when {
            requiresSymbolic -> "Symbolic, calculus, or proof steps require external CAS or careful human verification; local verifier checks arithmetic only."
            verified.isNotEmpty() || mismatches.isNotEmpty() -> "Arithmetic checked locally with tolerance ±$TOLERANCE via safe recursive-descent parser."
            else -> "No standalone numeric expressions evaluated; verify units and assumptions manually."
        }

        return AdvancedMathResult(
            verifiedExpressions = verified,
            mismatches = mismatches,
            boundaryWarnings = boundaryWarnings,
            contradictions = contradictions,
            unitChecks = unitChecks,
            requiresSymbolicOrExternal = requiresSymbolic,
            assumptionsNote = assumptionsNote,
            formalProofClaimed = false
        )
    }

    fun looksLikeMath(text: String): Boolean =
        EQUATION_REGEX.containsMatchIn(text) ||
            BARE_EXPR_REGEX.containsMatchIn(text) ||
            SYMBOLIC_HINT_REGEX.containsMatchIn(text) ||
            UNIT_GROUPS.any { (_, r) -> r.findAll(text).count() >= 2 } ||
            Regex("""(?i)\b(?:budget|calculate|equation|formula|percentage|probability|verify math)\b""").containsMatchIn(text)

    private fun normalizeUnit(dimension: String, raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return when (dimension) {
            "length" -> when (raw) {
                "inch", "inches", "in" -> "in"
                "feet", "ft" -> "ft"
                "mile", "miles", "mi" -> "mi"
                else -> raw
            }
            "mass" -> when (raw) {
                "lbs", "lb" -> "lb"
                else -> raw
            }
            "time" -> when (raw) {
                "sec", "secs", "second", "seconds" -> "s"
                "min", "mins", "minute", "minutes" -> "min"
                "hr", "hrs", "hour", "hours" -> "hr"
                "day", "days" -> "day"
                else -> raw
            }
            "data" -> if (raw == "byte" || raw == "bytes") "b" else raw
            "currency" -> when (raw) {
                "$", "usd" -> "USD"
                "€", "eur" -> "EUR"
                "£", "gbp" -> "GBP"
                "₹", "inr", "rs" -> "INR"
                else -> raw.uppercase()
            }
            else -> raw
        }
    }

    private fun formatNumber(value: Double): String {
        val rounded = value.toLong()
        return if (abs(value - rounded) < 1e-9) {
            rounded.toString()
        } else {
            "%.4f".format(java.util.Locale.US, value).trimEnd('0').trimEnd('.')
        }
    }
}

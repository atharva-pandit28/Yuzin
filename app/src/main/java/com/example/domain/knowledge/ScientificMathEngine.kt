package com.example.domain.knowledge

import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Deterministic quantitative, statistical, geometric, and physical-science computation
 * engine with explicit formula attribution, step-by-step substitution, and boundary checks.
 */
object ScientificMathEngine {

    fun evaluate(userMessage: String, userName: String): String? {
        val rawLower = userMessage.lowercase(Locale.ROOT).trim().removeSuffix("?").removeSuffix(".").trim()
        val name = userName.ifBlank { "Friend" }

        // 1. 2x2 Simultaneous Linear Equations: "2x + y = 7, x - y = 2"
        evaluateLinearSystem2x2(rawLower)?.let { return it }

        // 2. Quadratic Equations: "solve x^2 - 5x + 6 = 0" or "2x^2 + 3x - 2 = 0"
        evaluateQuadratic(rawLower)?.let { return it }

        // 3. Linear Inequalities: "solve 2x + 4 < 10" or "3x - 5 >= 10"
        evaluateLinearInequality(rawLower)?.let { return it }

        // 4. Logarithms: log10(100), log2(32), ln(10)
        evaluateLogarithm(rawLower)?.let { return it }

        // 5. Percentages, Percentage Change, Ratios, Successive Discounts, Average Speed, Compound / Simple Interest
        evaluatePercentagesAndFinance(rawLower)?.let { return it }

        // 6. Statistics & Combinatorics (mean, median, range, std dev, variance, nCr, nPr)
        evaluateStatisticsAndCombinatorics(rawLower)?.let { return it }

        // 7. Geometry & Mensuration (circle, triangle, rectangle, sphere, cylinder, cube, pythagoras)
        evaluateGeometry(rawLower)?.let { return it }

        // 8. Trigonometry: sin(30), cos(60 deg), tan(45)
        evaluateTrigonometry(rawLower)?.let { return it }

        // 9. Expanded Unit Conversions (Celsius/Fahrenheit/Kelvin, km/mi/m/ft, km/h <-> m/s, kg/lbs/g, L/mL, J/cal)
        evaluateExpandedUnitConversion(rawLower)?.let { return it }

        // 10. Scientific & Physics Equations with dimensional sanity checks
        evaluateScientificFormula(rawLower, name)?.let { return it }

        return null
    }

    private fun evaluateLinearSystem2x2(lower: String): String? {
        val eqPattern = Regex("""([+-]?\s*\d*(?:\.\d+)?)\s*x\s*([+-])\s*(\d*(?:\.\d+)?)\s*y\s*=\s*(-?\d+(?:\.\d+)?)""")
        val matches = eqPattern.findAll(lower).toList()
        if (matches.size != 2) return null

        fun extractEq(m: MatchResult): Triple<Double, Double, Double>? {
            val a = parseCoeff(m.groupValues[1].replace(" ", "")) ?: return null
            val bSign = if (m.groupValues[2] == "-") -1.0 else 1.0
            val bMag = parseCoeff(m.groupValues[3].replace(" ", "")) ?: return null
            val b = bSign * bMag
            val c = m.groupValues[4].toDoubleOrNull() ?: return null
            return Triple(a, b, c)
        }

        val eq1 = extractEq(matches[0]) ?: return null
        val eq2 = extractEq(matches[1]) ?: return null
        val (a1, b1, c1) = eq1
        val (a2, b2, c2) = eq2

        val det = a1 * b2 - a2 * b1
        if (abs(det) < 1e-9) {
            val consistent = abs(a1 * c2 - a2 * c1) < 1e-9 && abs(b1 * c2 - b2 * c1) < 1e-9
            return if (consistent) {
                "Linear System Result: Infinitely many solutions (the two equations represent the same line, determinant = 0)."
            } else {
                "Linear System Result: No solution (parallel inconsistent lines, determinant = 0)."
            }
        }

        val x = (c1 * b2 - c2 * b1) / det
        val y = (a1 * c2 - a2 * c1) / det
        val check1 = a1 * x + b1 * y
        val check2 = a2 * x + b2 * y

        return "2×2 Linear System Solution:\n" +
            "• Determinant D = (${fmt(a1)})(${fmt(b2)}) - (${fmt(a2)})(${fmt(b1)}) = ${fmt(det)}\n" +
            "• Solution: x = ${fmt(x)}, y = ${fmt(y)}\n" +
            "• [Verified: Eq1 = ${fmt(check1)} (expected ${fmt(c1)}), Eq2 = ${fmt(check2)} (expected ${fmt(c2)})]"
    }

    private fun evaluateLogarithm(lower: String): String? {
        val logRegex = Regex("""^(?:what is\s+|calculate\s+|find\s+)?(log10|log2|ln|log)\s*\(?\s*(-?\d+(?:\.\d+)?)\s*\)?$""")
        val m = logRegex.find(lower) ?: return null
        val fn = m.groupValues[1]
        val arg = m.groupValues[2].toDoubleOrNull() ?: return null
        if (arg <= 0.0) {
            return "$fn(${fmt(arg)}) is undefined over real numbers because the logarithm argument must be strictly > 0."
        }
        val result = when (fn) {
            "ln" -> kotlin.math.ln(arg)
            "log2" -> kotlin.math.log2(arg)
            else -> kotlin.math.log10(arg)
        }
        val baseLabel = when (fn) {
            "ln" -> "base e"
            "log2" -> "base 2"
            else -> "base 10"
        }
        return "$fn(${fmt(arg)}) ($baseLabel) = ${fmt(result)}."
    }

    private fun evaluateQuadratic(lower: String): String? {
        val cleaned = lower
            .replace("solve", "")
            .replace("roots of", "")
            .replace("find roots", "")
            .replace(" ", "")
        val quadRegex = Regex("""^(-?\d*(?:\.\d+)?)x\^2([+-]\d*(?:\.\d+)?)x([+-]\d+(?:\.\d+)?)=0$""")
        val match = quadRegex.find(cleaned) ?: return null

        val a = parseCoeff(match.groupValues[1]) ?: return null
        val b = parseCoeff(match.groupValues[2]) ?: return null
        val c = match.groupValues[3].toDoubleOrNull() ?: return null
        if (a == 0.0) return null

        val discriminant = b * b - 4.0 * a * c
        val twoA = 2.0 * a

        return when {
            discriminant > 1e-9 -> {
                val sqrtD = sqrt(discriminant)
                val x1 = (-b + sqrtD) / twoA
                val x2 = (-b - sqrtD) / twoA
                val check1 = a * x1 * x1 + b * x1 + c
                val check2 = a * x2 * x2 + b * x2 + c
                "Quadratic Solution (${match.value}):\n" +
                    "• Discriminant Δ = b² - 4ac = ${fmt(b)}² - 4(${fmt(a)})(${fmt(c)}) = ${fmt(discriminant)} (> 0, two distinct real roots)\n" +
                    "• Formula: x = (-b ± √Δ) / 2a\n" +
                    "• Roots: x = ${fmt(x1)} and x = ${fmt(x2)}\n" +
                    "• [Verified: f(${fmt(x1)}) = ${fmt(check1)}, f(${fmt(x2)}) = ${fmt(check2)}]"
            }
            abs(discriminant) <= 1e-9 -> {
                val x = -b / twoA
                val check = a * x * x + b * x + c
                "Quadratic Solution (${match.value}):\n" +
                    "• Discriminant Δ = b² - 4ac = 0 (one repeated real root)\n" +
                    "• Root: x = ${fmt(x)} [Verified: f(${fmt(x)}) = ${fmt(check)}]"
            }
            else -> {
                val realPart = -b / twoA
                val imagPart = sqrt(-discriminant) / abs(twoA)
                "Quadratic Solution (${match.value}):\n" +
                    "• Discriminant Δ = ${fmt(discriminant)} (< 0, no real roots)\n" +
                    "• Complex conjugate roots: x = ${fmt(realPart)} ± ${fmt(imagPart)}i"
            }
        }
    }

    private fun evaluateLinearInequality(lower: String): String? {
        val cleaned = lower.replace("solve", "").replace(" ", "")
        val regex = Regex("""^(-?\d*(?:\.\d+)?)x([+-]\d+(?:\.\d+)?)(<=|>=|<|>) (-?\d+(?:\.\d+)?)$""".replace(" ", ""))
        val match = regex.find(cleaned) ?: return null
        val a = parseCoeff(match.groupValues[1]) ?: return null
        if (a == 0.0) return null
        val b = match.groupValues[2].toDoubleOrNull() ?: return null
        val op = match.groupValues[3]
        val rhs = match.groupValues[4].toDoubleOrNull() ?: return null

        val bound = (rhs - b) / a
        val flippedOp = if (a < 0) when (op) {
            "<" -> ">"
            ">" -> "<"
            "<=" -> ">="
            ">=" -> "<="
            else -> op
        } else op

        return "Linear Inequality Solution: x $flippedOp ${fmt(bound)} (subtract ${fmt(b)}, divide by ${fmt(a)})."
    }

    private fun evaluatePercentagesAndFinance(lower: String): String? {
        // Percentage change from A to B
        val pctChangeRegex = Regex("""percentage (?:change|increase|decrease) from (-?\d+(?:\.\d+)?) to (-?\d+(?:\.\d+)?)""")
        pctChangeRegex.find(lower)?.let { m ->
            val oldVal = m.groupValues[1].toDoubleOrNull()
            val newVal = m.groupValues[2].toDoubleOrNull()
            if (oldVal != null && newVal != null) {
                if (oldVal == 0.0) return "Percentage change from 0 is undefined because dividing by the initial value 0 is not possible."
                val change = ((newVal - oldVal) / abs(oldVal)) * 100.0
                val direction = if (change >= 0) "increase" else "decrease"
                return "Percentage $direction from ${fmt(oldVal)} to ${fmt(newVal)}: Formula = ((New - Old) / |Old|) × 100 = ${fmt(abs(change))}% $direction (${fmt(change)}%)."
            }
        }

        // Increase/Decrease X by P%
        val adjustRegex = Regex("""(increase|decrease)\s+(\d+(?:\.\d+)?)\s+by\s+(\d+(?:\.\d+)?)\s*%""")
        adjustRegex.find(lower)?.let { m ->
            val mode = m.groupValues[1]
            val base = m.groupValues[2].toDoubleOrNull()
            val pct = m.groupValues[3].toDoubleOrNull()
            if (base != null && pct != null) {
                val delta = base * (pct / 100.0)
                val out = if (mode == "increase") base + delta else base - delta
                return "${mode.replaceFirstChar { it.uppercase() }} ${fmt(base)} by ${fmt(pct)}%: ${fmt(base)} ${if (mode == "increase") "+" else "-"} ${fmt(delta)} = ${fmt(out)}."
            }
        }

        // Divide Total in ratio A:B(:C)
        val ratioRegex = Regex("""divide\s+(\d+(?:\.\d+)?)\s+in\s+(?:the\s+)?ratio\s+(\d+(?:\.\d+)?):(\d+(?:\.\d+)?)(?::(\d+(?:\.\d+)?))?""")
        ratioRegex.find(lower)?.let { m ->
            val total = m.groupValues[1].toDoubleOrNull()
            val parts = listOfNotNull(
                m.groupValues[2].toDoubleOrNull(),
                m.groupValues[3].toDoubleOrNull(),
                m.groupValues[4].takeIf { it.isNotBlank() }?.toDoubleOrNull()
            )
            val sumParts = parts.sum()
            if (total != null && sumParts > 0) {
                val shares = parts.map { (it / sumParts) * total }
                return "Dividing ${fmt(total)} in ratio ${parts.joinToString(":") { fmt(it) }} (total parts = ${fmt(sumParts)}): ${shares.joinToString(" : ") { fmt(it) }}."
            }
        }

        // Compound Interest: principal P rate R time T
        if (lower.contains("compound interest")) {
            val p = extractTaggedNumber(lower, "principal", "p")
            val r = extractTaggedNumber(lower, "rate", "r")
            val t = extractTaggedNumber(lower, "time", "years", "t")
            if (p != null && r != null && t != null && t >= 0) {
                val amount = p * (1.0 + r / 100.0).pow(t)
                val ci = amount - p
                return "Compound Interest (annual compounding, A = P(1 + r/100)^t):\n" +
                    "• P = ${fmt(p)}, r = ${fmt(r)}%, t = ${fmt(t)} years\n" +
                    "• Total Amount A = ${fmt(amount)}\n" +
                    "• Compound Interest CI = A - P = ${fmt(ci)}"
            }
        }

        // Simple Interest
        if (lower.contains("simple interest")) {
            val p = extractTaggedNumber(lower, "principal", "p")
            val r = extractTaggedNumber(lower, "rate", "r")
            val t = extractTaggedNumber(lower, "time", "years", "t")
            if (p != null && r != null && t != null && t >= 0) {
                val si = (p * r * t) / 100.0
                return "Simple Interest (SI = P×r×t / 100): SI = ${fmt(si)}, Total Amount = ${fmt(p + si)}."
            }
        }

        return null
    }

    private fun evaluateStatisticsAndCombinatorics(lower: String): String? {
        // nCr / choose and nPr
        val ncrRegex = Regex("""\b(\d+)\s*(?:c|ncr|choose)\s*(\d+)\b""")
        ncrRegex.find(lower)?.let { m ->
            val n = m.groupValues[1].toIntOrNull()
            val r = m.groupValues[2].toIntOrNull()
            if (n != null && r != null) {
                if (r > n || n > 20) return "Combination C($n, $r) requires 0 <= r <= n (and integer computation up to n=20 locally)."
                val res = nCr(n, r)
                return "Combination ${n}C${r} = ${n}! / (${r}! × ${n - r}!) = $res."
            }
        }

        val nprRegex = Regex("""\b(\d+)\s*(?:p|npr)\s*(\d+)\b""")
        nprRegex.find(lower)?.let { m ->
            val n = m.groupValues[1].toIntOrNull()
            val r = m.groupValues[2].toIntOrNull()
            if (n != null && r != null) {
                if (r > n || n > 20) return "Permutation P($n, $r) requires 0 <= r <= n (up to n=20 locally)."
                var res = 1L
                for (i in 0 until r) res *= (n - i)
                return "Permutation ${n}P${r} = ${n}! / ${n - r}! = $res."
            }
        }

        // List stats: mean / average / median / range / variance / standard deviation
        val wantsStat = listOf("mean of", "average of", "median of", "standard deviation of", "variance of", "range of")
            .any { lower.contains(it) }
        if (!wantsStat) return null

        val nums = Regex("""-?\d+(?:\.\d+)?""").findAll(lower)
            .mapNotNull { it.value.toDoubleOrNull() }
            .toList()
        if (nums.size < 2) return "Please provide at least 2 numeric values to compute statistics."

        val sorted = nums.sorted()
        val mean = nums.sum() / nums.size
        val median = if (sorted.size % 2 == 1) {
            sorted[sorted.size / 2]
        } else {
            (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0
        }
        val range = sorted.last() - sorted.first()
        val popVariance = nums.sumOf { (it - mean).pow(2) } / nums.size
        val popStdDev = sqrt(popVariance)
        val sampleVariance = nums.sumOf { (it - mean).pow(2) } / (nums.size - 1)
        val sampleStdDev = sqrt(sampleVariance)

        return when {
            lower.contains("standard deviation") || lower.contains("variance") ->
                "Descriptive Statistics for [${nums.joinToString(", ") { fmt(it) }}] (n = ${nums.size}):\n" +
                    "• Mean = ${fmt(mean)}\n" +
                    "• Population Variance (σ²) = ${fmt(popVariance)} | Population Std Dev (σ) = ${fmt(popStdDev)}\n" +
                    "• Sample Variance (s²) = ${fmt(sampleVariance)} | Sample Std Dev (s) = ${fmt(sampleStdDev)}"
            lower.contains("median") ->
                "Median of sorted values [${sorted.joinToString(", ") { fmt(it) }}] is ${fmt(median)} (Mean = ${fmt(mean)}, Range = ${fmt(range)})."
            lower.contains("range") ->
                "Range of [${sorted.joinToString(", ") { fmt(it) }}] = Max (${fmt(sorted.last())}) - Min (${fmt(sorted.first())}) = ${fmt(range)}."
            else ->
                "Mean (average) of ${nums.size} numbers [${nums.joinToString(", ") { fmt(it) }}] = ${fmt(nums.sum())} / ${nums.size} = ${fmt(mean)} (Median = ${fmt(median)})."
        }
    }

    private fun evaluateGeometry(lower: String): String? {
        // Circle area or circumference
        if (lower.contains("circle") && (lower.contains("area") || lower.contains("circumference"))) {
            val r = extractTaggedNumber(lower, "radius", "r")
            if (r != null) {
                if (r < 0) return "Circle radius cannot be negative."
                val area = PI * r * r
                val circum = 2.0 * PI * r
                return "Circle (radius r = ${fmt(r)}):\n" +
                    "• Area = πr² ≈ ${fmt(area)} sq units\n" +
                    "• Circumference = 2πr ≈ ${fmt(circum)} units"
            }
        }

        // Triangle area (base & height) or Pythagorean hypotenuse
        if (lower.contains("hypotenuse") || (lower.contains("pythagor") && lower.contains("sides"))) {
            val nums = Regex("""\d+(?:\.\d+)?""").findAll(lower).mapNotNull { it.value.toDoubleOrNull() }.toList()
            if (nums.size >= 2) {
                val a = nums[0]
                val b = nums[1]
                val c = sqrt(a * a + b * b)
                return "Pythagorean Theorem (c = √(a² + b²)): For legs ${fmt(a)} and ${fmt(b)}, hypotenuse c = √(${fmt(a * a)} + ${fmt(b * b)}) = ${fmt(c)} units."
            }
        }

        if (lower.contains("triangle") && lower.contains("area")) {
            val base = extractTaggedNumber(lower, "base", "b")
            val height = extractTaggedNumber(lower, "height", "h")
            if (base != null && height != null && base >= 0 && height >= 0) {
                val area = 0.5 * base * height
                return "Triangle Area = ½ × base × height = 0.5 × ${fmt(base)} × ${fmt(height)} = ${fmt(area)} sq units."
            }
        }

        // Rectangle area & perimeter
        if (lower.contains("rectangle") && (lower.contains("area") || lower.contains("perimeter"))) {
            val l = extractTaggedNumber(lower, "length", "l")
            val w = extractTaggedNumber(lower, "width", "breadth", "w")
            if (l != null && w != null && l >= 0 && w >= 0) {
                return "Rectangle (${fmt(l)} × ${fmt(w)}): Area = ${fmt(l * w)} sq units | Perimeter = ${fmt(2 * (l + w))} units."
            }
        }

        // Sphere volume & surface area
        if (lower.contains("sphere") && (lower.contains("volume") || lower.contains("surface area"))) {
            val r = extractTaggedNumber(lower, "radius", "r")
            if (r != null && r >= 0) {
                val vol = (4.0 / 3.0) * PI * r.pow(3)
                val sa = 4.0 * PI * r * r
                return "Sphere (r = ${fmt(r)}): Volume = (4/3)πr³ ≈ ${fmt(vol)} cubic units | Surface Area = 4πr² ≈ ${fmt(sa)} sq units."
            }
        }

        // Cylinder volume & surface area
        if (lower.contains("cylinder") && (lower.contains("volume") || lower.contains("surface area"))) {
            val r = extractTaggedNumber(lower, "radius", "r")
            val h = extractTaggedNumber(lower, "height", "h")
            if (r != null && h != null && r >= 0 && h >= 0) {
                val vol = PI * r * r * h
                val sa = 2.0 * PI * r * (r + h)
                return "Cylinder (r = ${fmt(r)}, h = ${fmt(h)}): Volume = πr²h ≈ ${fmt(vol)} cubic units | Total Surface Area = 2πr(r+h) ≈ ${fmt(sa)} sq units."
            }
        }

        return null
    }

    private fun evaluateTrigonometry(lower: String): String? {
        val trigRegex = Regex("""^(?:what is\s+)?(sin|cos|tan)\s*\(?\s*(-?\d+(?:\.\d+)?)\s*(deg|degrees|rad|radians)?\s*\)?$""")
        val match = trigRegex.find(lower) ?: return null
        val fn = match.groupValues[1]
        val value = match.groupValues[2].toDoubleOrNull() ?: return null
        val unitTag = match.groupValues[3]
        val isRadians = unitTag.startsWith("rad")
        val radians = if (isRadians) value else Math.toRadians(value)
        val unitLabel = if (isRadians) "radians" else "degrees"

        val result = when (fn) {
            "sin" -> sin(radians)
            "cos" -> cos(radians)
            "tan" -> {
                if (abs(cos(radians)) < 1e-12) {
                    return "tan(${fmt(value)} $unitLabel) is undefined (cos = 0, vertical asymptote)."
                }
                tan(radians)
            }
            else -> return null
        }

        val cleanRes = if (abs(result) < 1e-12) 0.0 else result
        return "$fn(${fmt(value)} $unitLabel) = ${fmt(cleanRes)}."
    }

    private fun evaluateExpandedUnitConversion(lower: String): String? {
        val clean = lower
            .replace("convert", "")
            .replace("how many", "")
            .trim()
        val unitRegex = Regex("""^(-?\d+(?:\.\d+)?)\s*(k|kelvin|km/h|kmph|kph|m/s|mps|meters?|m|feet|ft|inches?|in|cm|liters?|litres?|l|ml|milliliters?|millilitres?|hours?|hrs?|hr|minutes?|mins?|min|seconds?|secs?|sec|joules?|j|calories?|cal|grams?|g)\s+(?:to|in|into)\s+(k|kelvin|km/h|kmph|kph|m/s|mps|meters?|m|feet|ft|inches?|in|cm|liters?|litres?|l|ml|milliliters?|millilitres?|hours?|hrs?|hr|minutes?|mins?|min|seconds?|secs?|sec|joules?|j|calories?|cal|grams?|g|c|celsius|f|fahrenheit|kg|kilograms?)$""")
        val tempKelvinRegex = Regex("""^(-?\d+(?:\.\d+)?)\s*(c|celsius|f|fahrenheit)\s+(?:to|in|into)\s+(k|kelvin)$""")

        tempKelvinRegex.find(clean)?.let { m ->
            val v = m.groupValues[1].toDoubleOrNull() ?: return null
            val from = m.groupValues[2]
            val k = if (from.startsWith("c")) v + 273.15 else ((v - 32.0) * 5.0 / 9.0) + 273.15
            return "${fmt(v)}°${if (from.startsWith("c")) "C" else "F"} equals ${fmt(k)} K."
        }

        val m = unitRegex.find(clean) ?: return null
        val v = m.groupValues[1].toDoubleOrNull() ?: return null
        val from = normalizeUnit(m.groupValues[2])
        val to = normalizeUnit(m.groupValues[3])

        val converted: Pair<Double, String>? = when {
            from == "kelvin" && to == "celsius" -> (v - 273.15) to "°C"
            from == "kelvin" && to == "fahrenheit" -> ((v - 273.15) * 9.0 / 5.0 + 32.0) to "°F"
            from == "km/h" && to == "m/s" -> (v / 3.6) to "m/s"
            from == "m/s" && to == "km/h" -> (v * 3.6) to "km/h"
            from == "meters" && to == "feet" -> (v * 3.28084) to "ft"
            from == "feet" && to == "meters" -> (v / 3.28084) to "m"
            from == "meters" && to == "cm" -> (v * 100.0) to "cm"
            from == "cm" && to == "meters" -> (v / 100.0) to "m"
            from == "inches" && to == "cm" -> (v * 2.54) to "cm"
            from == "cm" && to == "inches" -> (v / 2.54) to "inches"
            from == "liters" && to == "ml" -> (v * 1000.0) to "mL"
            from == "ml" && to == "liters" -> (v / 1000.0) to "L"
            from == "hours" && to == "minutes" -> (v * 60.0) to "minutes"
            from == "minutes" && to == "hours" -> (v / 60.0) to "hours"
            from == "minutes" && to == "seconds" -> (v * 60.0) to "seconds"
            from == "seconds" && to == "minutes" -> (v / 60.0) to "minutes"
            from == "hours" && to == "seconds" -> (v * 3600.0) to "seconds"
            from == "joules" && to == "calories" -> (v / 4.184) to "cal"
            from == "calories" && to == "joules" -> (v * 4.184) to "J"
            from == "grams" && to == "kg" -> (v / 1000.0) to "kg"
            else -> null
        }

        return converted?.let { "${fmt(v)} ${m.groupValues[2]} equals ${fmt(it.first)} ${it.second}." }
    }

    private fun evaluateScientificFormula(lower: String, name: String): String? {
        // 1. Ohm's Law: V = I * R
        if (lower.contains("ohm") || (lower.contains("voltage") && lower.contains("current") && lower.contains("resistance"))) {
            val i = extractTaggedNumber(lower, "current", "i", "amps", "ampere")
            val r = extractTaggedNumber(lower, "resistance", "r", "ohms")
            val v = extractTaggedNumber(lower, "voltage", "v", "volts")
            return when {
                i != null && r != null ->
                    "Ohm's Law (V = I × R): Voltage V = ${fmt(i)} A × ${fmt(r)} Ω = ${fmt(i * r)} V."
                v != null && r != null -> if (r == 0.0) {
                    "Resistance R cannot be zero in I = V / R (short-circuit boundary), $name."
                } else {
                    "Ohm's Law (I = V / R): Current I = ${fmt(v)} V / ${fmt(r)} Ω = ${fmt(v / r)} A."
                }
                v != null && i != null -> if (i == 0.0) {
                    "Current I cannot be zero when solving R = V / I."
                } else {
                    "Ohm's Law (R = V / I): Resistance R = ${fmt(v)} V / ${fmt(i)} A = ${fmt(v / i)} Ω."
                }
                else -> null
            }
        }

        // 2. Kinetic Energy: KE = 0.5 * m * v^2
        if (lower.contains("kinetic energy")) {
            val m = extractTaggedNumber(lower, "mass", "m")
            val v = extractTaggedNumber(lower, "velocity", "speed", "v")
            if (m != null && v != null) {
                if (m < 0) return "Mass cannot be negative in classical kinetic energy KE = ½mv²."
                val ke = 0.5 * m * v * v
                return "Kinetic Energy Formula (KE = ½mv²):\n" +
                    "• Substituting m = ${fmt(m)} kg and v = ${fmt(v)} m/s:\n" +
                    "• KE = 0.5 × ${fmt(m)} × ${fmt(v)}² = ${fmt(ke)} Joules (J) [Dimension check: kg·(m/s)² = J]"
            }
        }

        // 3. Gravitational Potential Energy: PE = m * g * h
        if (lower.contains("potential energy")) {
            val m = extractTaggedNumber(lower, "mass", "m")
            val h = extractTaggedNumber(lower, "height", "h")
            if (m != null && h != null) {
                if (m < 0) return "Mass cannot be negative."
                val g = 9.81
                val pe = m * g * h
                return "Gravitational Potential Energy (PE = m·g·h with g = 9.81 m/s²): PE = ${fmt(m)} × 9.81 × ${fmt(h)} = ${fmt(pe)} Joules (J)."
            }
        }

        // 4. Newton's Second Law: F = m * a
        if ((lower.contains("force") || lower.contains("newton")) &&
            lower.contains("mass") && lower.contains("acceleration")
        ) {
            val m = extractTaggedNumber(lower, "mass", "m")
            val a = extractTaggedNumber(lower, "acceleration", "a")
            if (m != null && a != null) {
                if (m < 0) return "Mass cannot be negative."
                return "Newton's Second Law (F = m × a): Force F = ${fmt(m)} kg × ${fmt(a)} m/s² = ${fmt(m * a)} Newtons (N)."
            }
        }

        // 5. Speed = Distance / Time
        if ((lower.contains("speed") || lower.contains("velocity")) &&
            lower.contains("distance") && lower.contains("time")
        ) {
            val d = extractTaggedNumber(lower, "distance", "d")
            val t = extractTaggedNumber(lower, "time", "t")
            if (d != null && t != null) {
                if (t <= 0) return "Time interval must be greater than zero to compute speed (v = d / t)."
                return "Kinematics Formula (v = d / t): Speed v = ${fmt(d)} / ${fmt(t)} = ${fmt(d / t)} (distance-units per time-unit)."
            }
        }

        // 6. Density = mass / volume
        if (lower.contains("density") && lower.contains("mass") && lower.contains("volume")) {
            val m = extractTaggedNumber(lower, "mass", "m")
            val v = extractTaggedNumber(lower, "volume", "vol")
            if (m != null && v != null) {
                if (v <= 0) return "Volume must be greater than zero to calculate density (ρ = m / V)."
                return "Density Formula (ρ = m / V): ρ = ${fmt(m)} / ${fmt(v)} = ${fmt(m / v)} (mass per unit volume)."
            }
        }

        return null
    }

    private fun extractTaggedNumber(lower: String, vararg labels: String): Double? {
        for (label in labels) {
            val pattern = Regex("""\b${Regex.escape(label)}\s*(?:=|of|is|:)?\s*(-?\d+(?:\.\d+)?)""")
            pattern.find(lower)?.let { match ->
                match.groupValues[1].toDoubleOrNull()?.let { return it }
            }
        }
        return null
    }

    private fun parseCoeff(raw: String): Double? {
        return when (raw) {
            "", "+" -> 1.0
            "-" -> -1.0
            else -> raw.toDoubleOrNull()
        }
    }

    private fun nCr(n: Int, r: Int): Long {
        val k = minOf(r, n - r)
        var res = 1L
        for (i in 1..k) {
            res = res * (n - k + i) / i
        }
        return res
    }

    private fun normalizeUnit(raw: String): String = when {
        raw == "k" || raw == "kelvin" -> "kelvin"
        raw == "c" || raw == "celsius" -> "celsius"
        raw == "f" || raw == "fahrenheit" -> "fahrenheit"
        raw in setOf("km/h", "kmph", "kph") -> "km/h"
        raw in setOf("m/s", "mps") -> "m/s"
        raw in setOf("meter", "meters", "m") -> "meters"
        raw in setOf("foot", "feet", "ft") -> "feet"
        raw in setOf("inch", "inches", "in") -> "inches"
        raw == "cm" -> "cm"
        raw in setOf("liter", "liters", "litre", "litres", "l") -> "liters"
        raw in setOf("ml", "milliliter", "milliliters", "millilitre", "millilitres") -> "ml"
        raw in setOf("hour", "hours", "hrs", "hr") -> "hours"
        raw in setOf("minute", "minutes", "mins", "min") -> "minutes"
        raw in setOf("second", "seconds", "secs", "sec") -> "seconds"
        raw in setOf("joule", "joules", "j") -> "joules"
        raw in setOf("calorie", "calories", "cal") -> "calories"
        raw in setOf("gram", "grams", "g") -> "grams"
        raw in setOf("kg", "kilogram", "kilograms") -> "kg"
        else -> raw
    }

    private fun fmt(value: Double): String {
        val cleaned = if (abs(value) < 1e-9) 0.0 else value
        if (abs(cleaned - cleaned.toLong()) < 1e-9 && abs(cleaned) <= 1e14) {
            return cleaned.toLong().toString()
        }
        return String.format(Locale.US, "%.4f", cleaned).trimEnd('0').trimEnd('.')
    }
}

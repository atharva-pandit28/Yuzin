"""Phase 45 mathematical, unit-consistency, boundary, and contradiction verifier.

Reuses Phase 44's safe recursive-descent arithmetic evaluator (zero eval).
"""

from __future__ import annotations

import re
from typing import Dict, List, Optional, Set, Tuple

from app.specialized.strategies import evaluate_arithmetic

from .models import AdvancedMathResult, UnitCheckResult

_TOLERANCE = 1e-4
_EQUATION_RE = re.compile(r"([0-9][0-9.\s+\-*/()^]{0,48}[0-9)])\s*=\s*(-?\d+(?:\.\d+)?)")
_BARE_EXPR_RE = re.compile(r"(?<![\w.])(\d+(?:\.\d+)?(?:\s*[+\-*/^]\s*\d+(?:\.\d+)?)+)(?![\w.])")
_VAR_ASSIGN_RE = re.compile(r"\b([a-zA-Z])\s*=\s*(-?\d+(?:\.\d+)?)\b")
_PERCENT_RE = re.compile(r"(-?\d+(?:\.\d+)?)\s*%")
_SYMBOLIC_RE = re.compile(
    r"\b(?:integral|integrate|derivative|differentiate|limit\s+as|eigenvalue|matrix\s+rank|"
    r"prove\s+that|differential\s+equation|laplace|fourier|taylor\s+series|solve\s+for\s+[a-z])\b|[∫∑∏∂√]",
    re.IGNORECASE,
)

_UNIT_GROUPS: List[Tuple[str, re.Pattern[str]]] = [
    ("length", re.compile(r"\b\d+(?:\.\d+)?\s*(mm|cm|m|km|in|inch|inches|ft|feet|mi|miles?)\b", re.IGNORECASE)),
    ("mass", re.compile(r"\b\d+(?:\.\d+)?\s*(mg|g|kg|oz|lb|lbs)\b", re.IGNORECASE)),
    ("time", re.compile(r"\b\d+(?:\.\d+)?\s*(ms|sec|secs|seconds?|min|mins|minutes?|hr|hrs|hours?|days?)\b", re.IGNORECASE)),
    ("data", re.compile(r"\b\d+(?:\.\d+)?\s*(kb|mb|gb|tb|bytes?)\b", re.IGNORECASE)),
    ("currency", re.compile(r"(?:(\$|€|£|₹)\s*\d|\b\d+(?:\.\d+)?\s*(usd|eur|gbp|inr|rs)\b)", re.IGNORECASE)),
]


def _fmt(val: float) -> str:
    if abs(val - round(val)) < 1e-9:
        return str(int(round(val)))
    return f"{val:.4f}".rstrip("0").rstrip(".")


def _normalize_unit(dimension: str, raw: Optional[str]) -> Optional[str]:
    if not raw:
        return None
    r = raw.lower()
    if dimension == "length":
        return {"inch": "in", "inches": "in", "feet": "ft", "mile": "mi", "miles": "mi"}.get(r, r)
    if dimension == "mass":
        return "lb" if r == "lbs" else r
    if dimension == "time":
        return {
            "sec": "s", "secs": "s", "second": "s", "seconds": "s",
            "mins": "min", "minute": "min", "minutes": "min",
            "hrs": "hr", "hour": "hr", "hours": "hr", "days": "day",
        }.get(r, r)
    if dimension == "data":
        return "b" if r in ("byte", "bytes") else r
    if dimension == "currency":
        return {"$": "USD", "usd": "USD", "€": "EUR", "eur": "EUR", "£": "GBP", "gbp": "GBP", "₹": "INR", "inr": "INR", "rs": "INR"}.get(r, r.upper())
    return r


def looks_like_math(text: str) -> bool:
    if not text:
        return False
    return bool(
        _EQUATION_RE.search(text)
        or _BARE_EXPR_RE.search(text)
        or _SYMBOLIC_RE.search(text)
        or any(len(pat.findall(text)) >= 2 for _, pat in _UNIT_GROUPS)
        or re.search(r"\b(?:budget|calculate|equation|formula|percentage|probability|verify math)\b", text, re.IGNORECASE)
    )


def verify_math(text: str) -> AdvancedMathResult:
    verified: List[str] = []
    mismatches: List[str] = []
    boundary_warnings: List[str] = []
    contradictions: List[str] = []
    unit_checks: List[UnitCheckResult] = []
    seen_expr: Set[str] = set()

    for m in _EQUATION_RE.finditer(text or ""):
        expr = m.group(1).strip()
        try:
            claimed = float(m.group(2))
        except ValueError:
            continue
        if expr in seen_expr:
            continue
        seen_expr.add(expr)
        computed = evaluate_arithmetic(expr)
        if computed is None:
            if re.search(r"/\s*0(?:\.0+)?(?![\d.])", expr):
                boundary_warnings.append(f"Division by zero detected in '{expr}'.")
            continue
        if abs(computed - claimed) <= _TOLERANCE:
            verified.append(f"{expr} = {_fmt(computed)} (matches claimed {_fmt(claimed)})")
        else:
            mismatches.append(f"{expr} evaluates to {_fmt(computed)}, not {_fmt(claimed)} (tolerance ±{_TOLERANCE})")

    if not verified and not mismatches:
        for m in _BARE_EXPR_RE.finditer(text or ""):
            expr = m.group(1).strip()
            if expr in seen_expr:
                continue
            seen_expr.add(expr)
            computed = evaluate_arithmetic(expr)
            if computed is None:
                if re.search(r"/\s*0(?:\.0+)?(?![\d.])", expr):
                    boundary_warnings.append(f"Division by zero detected in '{expr}'.")
                continue
            verified.append(f"{expr} = {_fmt(computed)}")
            if len(verified) >= 6:
                break

    if re.search(r"(?:sqrt|√)\s*\(\s*-\d", text or "", re.IGNORECASE):
        boundary_warnings.append("Square root of a negative number requires complex numbers.")
    if re.search(r"\b(?:log|ln)\s*\(\s*(?:0|-\d)", text or "", re.IGNORECASE):
        boundary_warnings.append("Logarithm of zero or a negative number is undefined on the real line.")
    if re.search(r"/\s*0(?:\.0+)?(?![\d.])", text or "") and not any("Division by zero" in w for w in boundary_warnings):
        boundary_warnings.append("Explicit division by zero detected.")

    for pm in _PERCENT_RE.finditer(text or ""):
        pct = float(pm.group(1))
        if pct < 0.0:
            boundary_warnings.append(f"Negative percentage ({_fmt(pct)}%) — verify sign convention.")
        elif pct > 100.0 and re.search(r"\b(?:probability|chance|completion|accuracy|share)\b", text or "", re.IGNORECASE):
            boundary_warnings.append(f"Percentage above 100% ({_fmt(pct)}%) appears alongside a bounded metric.")

    for dim, pat in _UNIT_GROUPS:
        units: Set[str] = set()
        for m in pat.finditer(text or ""):
            raw = next((g for g in m.groups() if g), None)
            norm = _normalize_unit(dim, raw)
            if norm:
                units.add(norm)
        if len(units) > 1:
            unit_checks.append(UnitCheckResult(dim, False, f"Mixed {dim} units detected ({', '.join(sorted(units))}); convert before combining."))
        elif len(units) == 1:
            unit_checks.append(UnitCheckResult(dim, True, f"Single {dim} unit ({next(iter(units))}) used."))

    var_vals: Dict[str, Set[float]] = {}
    for vm in _VAR_ASSIGN_RE.finditer(text or ""):
        name = vm.group(1).lower()
        val = float(vm.group(2))
        var_vals.setdefault(name, set()).add(val)
    for name, vals in var_vals.items():
        if len(vals) > 1 and (max(vals) - min(vals)) > _TOLERANCE:
            contradictions.append(f"Variable '{name}' has conflicting values: {', '.join(_fmt(v) for v in sorted(vals))}.")

    b_match = re.search(r"\bbudget(?:\s+is|\s+of|=|:)?\s*\$?(\d+(?:\.\d+)?)", text or "", re.IGNORECASE)
    c_match = re.search(r"\b(?:total\s+)?cost(?:\s+is|\s+of|=|:)?\s*\$?(\d+(?:\.\d+)?)", text or "", re.IGNORECASE)
    if b_match and c_match:
        budget = float(b_match.group(1))
        cost = float(c_match.group(1))
        if cost > budget + _TOLERANCE:
            contradictions.append(f"Constraint conflict: stated cost ({_fmt(cost)}) exceeds budget ({_fmt(budget)}).")

    requires_symbolic = bool(_SYMBOLIC_RE.search(text or "")) or (
        not verified and not mismatches and bool(re.search(r"[a-zA-Z]\s*[\^*/+-]\s*[a-zA-Z]", text or ""))
    )
    if requires_symbolic:
        note = "Symbolic, calculus, or proof steps require external CAS or manual verification; local verifier checks arithmetic only."
    elif verified or mismatches:
        note = f"Arithmetic checked locally with tolerance ±{_TOLERANCE} via safe recursive-descent parser."
    else:
        note = "No standalone numeric expressions evaluated; verify units and assumptions manually."

    return AdvancedMathResult(
        verified_expressions=verified,
        mismatches=mismatches,
        boundary_warnings=boundary_warnings,
        contradictions=contradictions,
        unit_checks=unit_checks,
        requires_symbolic_or_external=requires_symbolic,
        assumptions_note=note,
        formal_proof_claimed=False,
    )

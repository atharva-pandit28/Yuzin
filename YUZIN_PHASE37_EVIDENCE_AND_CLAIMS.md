# YUZIN PHASE 37: EVIDENCE ANALYSIS & CLAIM SYNTHESIS

**Components:** `EvidenceAndSynthesisEngine.kt` (Android); `backend/app/research/evidence.py`, `backend/app/research/synthesis.py` (Backend)

---

## 1. Claim Extraction & Attribution Model

`EvidenceAndSynthesisEngine.extractClaims` (Android) and `EvidenceAnalyzer.analyze` (backend) decompose retrieved evidence against planned sub-questions into structured `ClaimEvidenceRecord` / `ClaimRecord` objects.

Each claim captures:
- `claimId` / `claimText`
- **`statementType`** (`FACT`, `INTERPRETATION`, `ESTIMATE`, `OPINION`) classified by epistemic hedging vs. multi-source factual corroboration (`estimateMarkers`, `opinionMarkers`, `supporting.size > 1`).
- **`status`** (`ClaimVerificationStatus` / `EvidenceStatus`):
  - `SUPPORTED`: Cross-source corroboration across `>= 2` independent domains with healthy quality (`>= 0.48` Android / equivalent backend confidence) and zero contradictions or time-sensitive staleness.
  - `PARTIALLY_SUPPORTED`: Single-domain support or time-sensitive claim missing explicit publication timestamps (`caveat` surfaced inline).
  - `CONFLICTING`: Contradicting evidence or affirmative vs. negative divergence detected across sources (`supportingCitationIndices` vs. `contradictingCitationIndices`).
  - `OUTDATED`: Time-sensitive query backed only by dated sources (`RecencyStatus.DATED`).
  - `UNVERIFIED`: Low authority or insufficient topical relevance.
  - `INSUFFICIENT_EVIDENCE`: Zero valid supporting evidence items returned.
- `supportingSourceIds` / `contradictingSourceIds`
- `supportingCitationIndices` / `contradictingCitationIndices`
- `confidence` (`0.0f..1.0f`) & `caveat`

---

## 2. Strict Grounded Synthesis & Anti-Fabrication Guards

`EvidenceAndSynthesisEngine.synthesize` and `ResearchSynthesizer.synthesize` enforce:
1. **Honest insufficiency:** When `sources.isEmpty()` or `overallStatus == INSUFFICIENT_EVIDENCE`, emits an explicit inability-to-verify response (`"I could not verify sufficient source-backed evidence for ..."`), names unavailable adapters, and guarantees **zero fabricated `[n]` tags or URLs**.
2. **Inline source attribution:** Every claim line carries only verified `[n]` indices matching `sources.map { it.citationIndex }`; a post-synthesis regex pass strips any non-existent `[k]` reference.
3. **Statement-type prefixes:** `INTERPRETATION`, `ESTIMATE`, and `OPINION` (`Perspective`) are explicitly labeled so opinions and projections are never disguised as verified facts.
4. **Publication vs. retrieval clarity:** Each `[n]` entry in the `Sources:` footer displays authority tier, explicit publication date (`Published <date>` or `Publication date unavailable`), and validated URI.
5. **Citation coverage tracking:** `citationCoverageRatio` tracks the fraction of synthesized claims backed by valid inline citations (`1.0` when all claims have verified citations).

# YUZIN PHASE 37: SOURCE QUALITY & CREDIBILITY MODEL

**Components:** `SourceEvaluationEngine.kt`, `ResearchSource.kt`, `EvidenceAndSynthesisEngine.kt` (Android); `backend/app/research/quality.py` (Backend)

---

## 1. Authority Classification Hierarchy

Every retrieved source is classified into one of 6 `SourceAuthorityTier` ranks (`ResearchSource.kt` / `quality.py`):

1. **`PRIMARY_OFFICIAL` (base score 95–100):** Government domains (`.gov`, `.gov.in`, `.gov.uk`, `.gov.au`, `.nic.in`, `.mil`), international bodies (`who.int`, `un.org`, `worldbank.org`, `imf.org`, `europa.eu`), national regulatory/research bodies (`rbi.org.in`, `sebi.gov`, `isro.gov`, `nasa.gov`, `cdc.gov`, `nih.gov`, `icmr.gov`), judiciary/parliament.
2. **`PEER_REVIEWED_ACADEMIC` (base score 84–90):** `.edu`, `.ac.in`, `.ac.uk`, `nature.com`, `science.org`, `thelancet.com`, `nejm.org`, `arxiv.org`, `pubmed`, `ieee.org`, `acm.org`, `sciencedirect.com`, `springer.com`, `plos.org`.
3. **`ESTABLISHED_INSTITUTION_NEWS` (base score 72–78):** `reuters.com`, `apnews.com`, `bbc.com`, `thehindu.com`, `indianexpress.com`, `livemint.com`, `bloomberg.com`, `ft.com`, `economist.com`, `pbs.org`, `npr.org`, and `.org` institutional portals.
4. **`REFERENCE_ENCYCLOPEDIA` (base score 68):** Official engineering/reference hosts (`developer.android.com`, `kotlinlang.org`, `docs.python.org`, `ietf.org`, `w3.org`, `firebase.google.com`, `cloud.google.com`, `developer.mozilla.org`, `fastapi.tiangolo.com`, `wikipedia.org`, `britannica.com`, `mayoclinic.org`, `clevelandclinic.org`).
5. **`GENERAL_WEB` (base score 45):** Other valid public HTTPS sites and redirect URIs.
6. **`LOW_CONFIDENCE` (base score 15):** User blogs, forums, social rumor boards (`reddit.com`, `quora.com`, `medium.com`, `blogspot.*`, `wordpress.com`), or empty domain.

---

## 2. Composite Scoring, Timestamps & Risk Flags

`EvidenceAndSynthesisEngine.assessAndRank` (and backend `SourceQualityAssessor`) scores each deduplicated source:
- **Weighted quality score (`0.05..1.0`):** `0.70 * authority_adjusted + 0.30 * stopword_filtered_relevance`
- **Recency adjustment (for time-sensitive queries):**
  - Separate tracking of **`publicationDate` (`updatedAt`)** vs **`retrievedAtMs`** — retrieval timestamp is NEVER misreported as publication date.
  - `DATED` (> 365 days or `<= currentYear - 2`): `-0.30` penalty.
  - `UNDATED`: `-0.08` penalty + explicit caveat (`"Publication date unavailable"`).
- **Conflict-of-interest / promotional risk:** Detects markers (`sponsored`, `affiliate link`, `paid partnership`, `advertorial`) and applies a `-0.18` penalty + `conflictOfInterestRisk = true`.
- **Prompt-injection penalty:** Sources where `SourceSanitizer` stripped untrusted instructions incur a `-0.25` quality penalty.

---

## 3. Corroboration & Verification Confidence

`SourceEvaluationEngine.evaluate(...)` aggregates source diversity and produces:
- `HIGH`: `>= 2` independent publisher domains + top-tier (`PRIMARY_OFFICIAL` / `PEER_REVIEWED_ACADEMIC` / `ESTABLISHED_INSTITUTION_NEWS`) + not outdated + no conflicts.
- `MODERATE`: `>= 2` independent domains OR established institution tier+.
- `LIMITED`: Single source / general or low-confidence tier.
- `UNVERIFIED`: Zero valid external sources after URL filtering.

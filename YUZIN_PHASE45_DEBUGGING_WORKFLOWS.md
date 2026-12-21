# Yuzin Phase 45 — Debugging Workflows

## Supported Error & Trace Formats
- Java/Kotlin exceptions (`NullPointerException`, `IndexOutOfBoundsException`, `ClassCastException`, `SecurityException`, timeout exceptions, etc.).
- Python tracebacks (`Traceback (most recent call last):` with `KeyError`, `AttributeError`, `IndexError`, `TypeError`, etc.).
- Gradle build failures (`FAILURE: Build failed with an exception.`).

## Symptom vs. Root Cause Separation
- `symptomSummary`: Sanitized error header and message (`maxChars = 180`).
- `likelyRootCause`: Targeted root-cause hypothesis based on error class.
- `topFrames`: Up to 5 extracted stack frames.
- `suggestedFixSteps`: Ordered triage steps starting with the top application frame and minimal failing regression test.
- `regressionRisks`: Warns against silent fallbacks and signature/nullability breakage.

## Verification
Tested on Java NPE (`dev_02` + Android unit test) and Python `KeyError` traceback (`held_06` + Python unit test).

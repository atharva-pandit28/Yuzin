# Yuzin Phase 45 — Static Code Security Analysis

## 10 Covered Categories
1. `hardcoded_credentials` (`CRITICAL`)
2. `unsafe_input_handling` (`MEDIUM`)
3. `injection_risks` (`HIGH`)
4. `insecure_deserialization` (`HIGH`)
5. `missing_authorization_checks` (`HIGH`)
6. `sensitive_data_exposure` (`MEDIUM`)
7. `unsafe_file_operations` (`MEDIUM`)
8. `dangerous_shell_invocation` (`HIGH`)
9. `weak_crypto` (`MEDIUM`)
10. `inadequate_error_handling` (`LOW`)

## Confidence Labels
`CONFIRMED_STATIC_PATTERN`, `POTENTIAL_VULNERABILITY`, `CONTEXT_DEPENDENT`, `POSSIBLE_FALSE_POSITIVE`, `NOT_ANALYZED`. Example/placeholder credentials and comment-line matches downgrade to `POSSIBLE_FALSE_POSITIVE` (excluding `TODO auth` reminders).

## Bug Caught & Fixed During Verification
Removed an erroneous trailing `\b` after `\(` in `sec_unsafe_input_handling` in both `StaticCodeAndDebugAnalyzer.kt` and `code_analyzer.py` so `input("name")` matches reliably.

## Honest Disclosure
`securityCertificationClaimed = false`. Heuristic static rules are not a SAST replacement or security certification.

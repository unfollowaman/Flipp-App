# Flipp-App — Phase 4B.6 Master Prompt
## Runtime Validation, Stress Testing, Compatibility & Migration-Readiness Closure

### Mission

Execute one substantial, evidence-driven engineering batch building on Phase 4B.5. Work across the related workstreams below without stopping for approval after every small task. Inspect the repository first, establish the actual baseline, then complete all safe work in scope. If one workstream is blocked, continue with independent workstreams and document the blocker.

The objective is to strengthen the PdfBox pilot, create repeatable validation infrastructure, close testable compatibility gaps, and produce an honest migration-readiness assessment. This phase is **not** permission to migrate production PDF operations.

---

## 1. Non-negotiable boundaries

1. Keep both pilot flags `false`:
   - `DEFAULT_PDFBOX_PILOT_ENABLED = false`
   - `DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED = false`
2. Do not change production routing or migrate any of the 17 production tools from iTextG/PdfRenderer to PdfBox.
3. Do not change `PdfUtils.kt`, `UnlockPdfScreen.kt`, or production tool behaviour. If a narrowly scoped, behaviour-neutral testability seam is genuinely necessary, explain why and keep it isolated.
4. No user-facing experimental toggle, silent fallback, or automatic engine switching.
5. iTextG remains the production and rollback baseline.
6. Do not add QPDF, JNI, NDK, native libraries, `jp2-android`, or another native dependency. No broad R8 keep rules or blanket `-dontwarn`.
7. Preserve Phase 4B.5 JPX policy: operations that do not need image pixels must preserve `/JPXDecode` streams without forcing decode. Guard only actual decode/encode boundaries. Catch only the narrowly justified missing-class condition; never broadly swallow `LinkageError` or unrelated failures.
8. Preserve owner-permission parity. Never strip owner restrictions after only user-password authentication. Check owner authentication before setting `isAllSecurityToBeRemoved = true` or writing output.
9. Flipp-created single-password files (user password == owner password) must continue to unlock in the pilot.
10. Never log passwords, password-derived values, document contents, or sensitive paths. Do not overstate Java password zeroisation while immutable `String` copies remain.
11. Do not fabricate Android ART, OEM SAF, signed-release, R8-runtime, or physical-device results.
12. Do not create, guess, or substitute signing credentials. If the keystore is absent, record the exact release-packaging blocker.
13. No commits, pushes, releases, public uploads, or destructive repository operations.
14. Avoid unrelated refactors, dependency upgrades, UI redesigns, and broad formatting churn.
15. If repository reality differs from this prompt, inspect and report the discrepancy; do not blindly force the code to match assumptions.

## 2. Verify Phase 4B.5 baseline

Treat the following as reported claims to verify against the current checkout:

- Both pilot flags are false.
- `PdfUtils.kt`, `UnlockPdfScreen.kt`, and all 17 production tools remain on their existing production paths.
- Existing Phase 4B.5 reports:
  - `PHASE_4B5_COMPATIBILITY_REPORT.md`
  - `PHASE_4B5_ANDROID_RUNTIME_REPORT.md`
  - `PHASE_4B5_R8_RUNTIME_REPORT.md`
  - `PHASE_4B5_FINAL_MIGRATION_GATE_REPORT.md`
- Reported tests: app 44 suites / 274 tests; prototype 7/7.
- Reported debug APK: 21,224,257 bytes.
- Reported lint: 0 errors, 62 debug warnings, 63 release warnings.
- Reported R8 compilation and external reachable-caller R8 run succeeded, with no missing classes.
- Physical Android device/emulator, Android ART execution, real OEM SAF providers, signed release packaging, and minified-runtime execution remain unverified.
- No local signing keystore was available; release packaging stopped at `:app:packageRelease`.
- Only narrowly scoped JP2 decoder/encoder `-dontwarn` rules were added.
- Owner-authentication checks were added before removing PDF security.

Inspect the working tree before edits. Preserve user changes. Run the baseline tests before modifying code. Record exact commands, exit codes, counts, warnings, and artifact sizes. Do not claim a reliable historical diff if Git history is unavailable.

## 3. Workstream A — Baseline integrity and architecture audit

- Inspect modules, Gradle configuration, dependency graph, pilot flags, production routing, adapters, R8 rules, test sources, fixtures, and phase reports.
- Confirm all 17 production tools remain on their existing iTextG/PdfRenderer paths.
- Confirm neither pilot flag is enabled in any production build configuration.
- Confirm no prohibited QPDF/JNI/NDK/native dependency has appeared.
- Check manifest permissions and network capability.
- Compare sensitive files with prior phase state where reliable history exists; otherwise state the limitation.
- Run baseline tests and builds before edits.

**Output:** baseline section in the Phase 4B.6 report, including pre-existing failures.

## 4. Workstream B — Encryption and owner-permission matrix

Expand deterministic tests for these cases:

### Flipp-created single-password PDFs
- R=5 and R=6 where supported.
- Correct, wrong, empty, and missing/null password input where API distinguishes them.
- Correct password must unlock successfully.
- Wrong/empty/missing password must map to the intended error.
- Failed operations must produce zero output bytes, no partial destination, and no stale temporary files.
- Successful output must be readable and no longer encrypted.

### External PDFs with distinct user and owner passwords
- User password only.
- Owner password only.
- Wrong user and wrong owner passwords.
- Empty user password with non-empty owner password.
- Empty/null input.
- Unencrypted input.

Verify actual owner-authentication/access-permission state before any security-removal operation. User-only authentication must never silently broaden access by removing restrictions. Preserve parity with iTextG under `unethicalreading = false`: reject cases the production baseline rejects.

### Permission and failure atomicity
- Where fixtures permit, test print/copy/modify restrictions.
- Verify user-only authentication is rejected before writing output.
- Verify all failure paths close streams/documents, remove scratch files, and leave no partial output.
- Do not infer successful security removal from a non-empty output alone; reopen and inspect the result.

**Output:** case-by-case table with expected result, actual result, test name, and evidence.

## 5. Workstream C — JPX/JPEG 2000 preservation and decode boundary

- Inspect call graph for `JPXFilter`, `JP2Decoder`, and `JP2Encoder`.
- Confirm metadata inspection, encryption inspection, ordinary text extraction, and unlock do not unnecessarily decode JPEG 2000 pixels.
- Add deterministic encrypted and unencrypted `/JPXDecode` fixtures where practical.
- For preservation operations, verify stream/filter data remains present and structurally intact and resulting PDFs remain parseable.
- Do not claim visual fidelity unless the image was actually decoded and inspected with a supported decoder.
- Exercise the real decode boundary with decoder classes unavailable; require controlled `ProcessingFailure` or the correct existing error.
- Confirm unrelated `LinkageError` is not caught or misreported as missing JPX support.
- Test malformed/unusual JPX streams for crashes, hangs, resource leaks, or uncontrolled errors.
- Verify only the two narrowly scoped JP2 `-dontwarn` rules exist; warning suppression is not runtime decoder support.

Important: never reject a whole PDF merely because it contains `/JPXDecode`. An unlock or inspection operation may preserve image streams without decoding them.

**Output:** call-path evidence, fixture coverage, limitations, and test results.

## 6. Workstream D — Android ART and SAF validation

First inspect whether a usable emulator/device and Android system image are available.

If available:
- Run relevant pilot tests on Android ART.
- Record API level and device/emulator identity.
- Test install/launch, R=5/R=6 unlock, wrong-password rejection, owner-permission rejection, JPX preservation, and error mapping.
- Test SAF import/export and capture redacted logcat evidence.
- Test cancellation and resource cleanup.

If unavailable:
- Do not present host JVM tests as Android runtime verification.
- Add or improve Android instrumentation tests that can be run later.
- Cover persisted URI permission, revoked permission, missing source, provider I/O failure, read-only destination, cancellation during read/write, interrupted streams, duplicate display names, and URI identity.
- Use realistic `ContentResolver`/`DocumentsProvider` test doubles or instrumentation providers where appropriate. A simple JVM mock is not OEM-provider validation.
- Verify error mapping, especially `PermissionDenied` versus `ProcessingFailure`.
- Verify stream closure and cancellation behaviour.
- Document exact commands, prerequisites, and execution steps.

Do not add broad storage permissions or bypass SAF.

**Output:** clearly distinguish JVM tests, instrumentation tests compiled but not executed, emulator/device tests executed, and real OEM provider tests executed.

## 7. Workstream E — R8/minified runtime

- Inspect R8 configuration, dependency graph, mapping/configuration outputs, and pilot reachability.
- Determine whether a minified validation artifact or isolated validation variant can be created without changing production routing or default flags.
- If safe, add a non-production validation harness that makes the pilot adapter reachable only in that validation configuration.
- Keep ordinary production release behaviour and default flags unchanged.
- If Android ART is available, install and execute the minified artifact and exercise adapter construction, R=5/R=6 unlock, password rejection, owner-permission rejection, JPX preservation, decode failure, error mapping, and cleanup.
- If execution is impossible, build and inspect the artifact but label runtime behaviour **NOT VERIFIED**.
- Do not add broad keep rules to silence R8. Explain any dynamic/reflection reachability assumptions.

Report these separately: R8 compilation, minified artifact creation, static output inspection, and Android ART execution.

## 8. Workstream F — Lifecycle, resource, and stress testing

Add repeatable tests for:
- Repeated R=5/R=6 unlocks.
- Repeated encrypted/unencrypted metadata inspection.
- Repeated text extraction.
- Repeated JPX-preserving operations.
- Wrong-password loops.
- Cancellation during processing.
- Input/output stream failures.
- Malformed and truncated PDFs.
- Large PDFs within reasonable CI limits.
- Sequential and, only if contract permits, concurrent operations.

Assert stream/document closure, scratch-directory cleanup, absence of partial outputs, and no unbounded retained references or temp files. Record iteration counts, fixture sizes, elapsed time, and measurable resource data.

Do not infer ART memory behaviour from host JVM measurements. If PSS/RSS, file descriptors, or low-memory behaviour cannot be measured on Android, mark them unverified. Avoid unsupported performance claims and unfair benchmarks.

**Output:** stress tests plus resource/lifecycle report.

## 9. Workstream G — Error mapping and malformed-input robustness

Create an error matrix covering:
- Missing password.
- Invalid password.
- Unsupported encryption.
- Corrupted/malformed PDF.
- Permission denied.
- Missing source file.
- Provider I/O failure.
- Unsupported JPX decode.
- Unexpected internal failure.

Compare PdfBox pilot mapping with iTextG. Preserve meaningful differences rather than forcing false parity. Ensure no password, sensitive path, or raw document data leaks through logs or user-facing exceptions. Add regression tests for defects found. Malformed input must not cause uncontrolled crashes, hangs, or output corruption.

**Output:** error-parity table and regression tests.

## 10. Workstream H — Security, dependencies, and release audit

- Verify no `INTERNET`, `ACCESS_NETWORK_STATE`, broad storage permissions, or accidental permission expansion.
- Camera permission must remain optional and only used where needed.
- Inspect runtime dependency graph for PdfBox/BouncyCastle, iTextG/SpongyCastle, QPDF, JNI, and native libraries.
- Inspect APK contents for unexpected `.so` files/native payloads.
- Review R8 rules for broad keeps, warning suppressions, and accidental pilot exposure.
- Review password handling, logs, temporary files, URI permissions, and exception messages.
- Run debug, lint, and relevant minified builds.
- Attempt release packaging only if configured credentials exist. If keystore is absent, report the exact failure and stop. Never invent credentials.
- Passing unit tests/lint does not establish release readiness.

**Output:** security/dependency/release-readiness findings.

## 11. Test quality requirements

- Assert behaviour, not merely method execution.
- Use deterministic fixtures and explicit assertions.
- Never pass tests by swallowing exceptions or accepting any failure.
- Do not weaken/delete failing tests to obtain a green suite.
- Name tests descriptively and map them to requirements.
- Avoid duplicating large binary fixtures; generate deterministically where practical.
- Explain the risk each new test protects against.
- Run focused tests after each workstream, then all relevant suites.
- Finish with a clean verification run, not only UP-TO-DATE task results.
- Report exact commands, exit codes, counts, skips, failures, warnings, and artifact sizes.
- If a command/test is unavailable, state why and what alternative work was completed.

## 12. Required reports and changelog

Create new reports without rewriting historical reports:

1. `PHASE_4B6_BASELINE_AND_SCOPE_REPORT.md`
2. `PHASE_4B6_COMPATIBILITY_AND_SECURITY_REPORT.md`
3. `PHASE_4B6_ANDROID_SAF_RUNTIME_REPORT.md`
4. `PHASE_4B6_R8_MINIFIED_RUNTIME_REPORT.md`
5. `PHASE_4B6_STRESS_AND_RESOURCE_REPORT.md`
6. `PHASE_4B6_FINAL_MIGRATION_GATE_REPORT.md`

Add a concise Phase 4B.6 entry to `CHANGELOG.md`; preserve historical entries.

Every report must distinguish:
- Implemented.
- Tested and passed.
- Tested and failed.
- Not tested.
- Not testable in current environment.
- Inferred but not directly verified.

The final gate report must include a requirement-by-requirement status table, evidence references (source files, test names, Gradle tasks, report sections), remaining blockers, blocker classification (engineering defect/environment limitation/product-policy decision), and a reasoned GO / CONDITIONAL GO / NO-GO verdict.

## 13. Migration gate rules

Production migration remains **NO-GO** if any critical item is unverified or failing:

- Android ART execution of candidate adapter.
- Android SAF import/export behaviour.
- R8-minified runtime execution of reachable pilot path.
- Correct R=5/R=6 Flipp-created single-password unlock.
- Rejection of user-only authentication when owner permission is needed to remove restrictions.
- No unintended permission broadening.
- JPX stream preservation for operations that should not decode pixels.
- Controlled failure at actual JPX decode boundary without decoder classes.
- Reliable cleanup and failure atomicity.
- No unexpected native/JNI dependency or permission expansion.

Host JVM tests, R8 compilation, external reachability tests, and debug APK builds are not substitutes for Android ART execution.

Even if all feasible host-side work passes, do not enable either pilot flag or migrate production routing in Phase 4B.6. If remaining blockers require a physical device, emulator, OEM provider, or signing credential, retain NO-GO and classify them as environment-blocked.

## 14. Execution order

1. Inspect repository and verify baseline.
2. Run baseline tests/builds.
3. Expand encryption/permission matrix.
4. Expand JPX preservation/decode-boundary tests.
5. Expand error and malformed-input tests.
6. Add Android instrumentation/SAF infrastructure.
7. Add minified validation harness where safe.
8. Add lifecycle/stress tests.
9. Run security/dependency/release audit.
10. Run focused tests, then full clean verification.
11. Write reports and update changelog.
12. Recheck production boundaries and both flags after all changes.

Continue through independent tasks when another task is blocked. Pause only for destructive/external actions, a product-policy ambiguity, or a change that would violate the boundaries.

## 15. Required final response

Provide an evidence-rich summary of:
1. Overall Phase 4B.6 outcome.
2. Workstreams completed and files changed.
3. Exact test/build/lint/R8 results.
4. Android device/emulator and SAF status.
5. Minified runtime status.
6. Encryption and owner-permission parity.
7. JPX preservation/decode-boundary status.
8. Stress/resource findings.
9. Security/dependency findings.
10. Remaining blockers and their classification.
11. Final migration gate decision.
12. Explicit confirmation both pilot flags remain false and all 17 production tools remain on their existing production paths.

Do not claim production readiness unless every critical gate has direct evidence. Be conservative, precise, and transparent.

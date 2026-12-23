# Flipp-App — Phase 4B.7 Master Prompt
## Android ART Runtime Validation, SAF Instrumentation & Device Compatibility Closure

## Mission

Execute a comprehensive Android runtime validation phase for the Flipp-App PdfBox pilot, building on Phase 4B.6. Move beyond host JVM tests, static R8 inspection, and APK packaging. Validate the candidate engine on Android ART, execute instrumentation tests, investigate SAF behaviour, measure runtime resources, and produce an evidence-backed migration decision.

Work autonomously across related workstreams. Inspect the repository and environment first, create an execution plan, then complete all safe work. If a device, emulator, API image, signing credential, or provider is unavailable, continue independent tasks and document the limitation precisely.

**This phase is validation, not production migration.** No result in this phase authorizes enabling either pilot flag or changing production routing.

---

## 1. Non-negotiable boundaries

1. Keep both pilot flags `false`:
   - `DEFAULT_PDFBOX_PILOT_ENABLED = false`
   - `DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED = false`
2. Do not migrate any of the 17 production tools from existing iTextG/PdfRenderer paths.
3. Do not change production routing, production UI, `PdfUtils.kt`, or `UnlockPdfScreen.kt`.
4. No user-facing experimental toggle, silent fallback, automatic engine switching, or hidden production activation path.
5. iTextG remains production and rollback baseline.
6. Do not add QPDF, JNI, NDK, native libraries, `jp2-android`, or another native dependency.
7. No broad R8 keep rules, blanket `-dontwarn`, or unrelated warning suppressions.
8. Preserve JPX policy:
   - Operations not requiring JPEG 2000 pixels preserve `/JPXDecode` streams without decoding.
   - Actual decode/encode boundaries fail in a controlled, documented manner when decoder is unavailable.
   - Do not claim JPEG 2000 pixel decoding or visual support.
   - Do not broadly catch or suppress `LinkageError`.
9. Preserve owner-permission enforcement:
   - Check owner authentication before `isAllSecurityToBeRemoved = true` or writing output.
   - User-only authentication must never silently remove owner restrictions.
   - Flipp-created single-password PDFs (user password == owner password) must continue to unlock in the pilot.
10. Do not weaken security checks to make tests pass.
11. Never log passwords, password-derived values, document contents, or sensitive paths.
12. Never claim ART, OEM SAF, memory, FD, or physical-device validation unless it actually ran and evidence was captured.
13. Do not create, guess, copy, or substitute signing credentials. Never expose private signing material.
14. No commits, pushes, releases, public uploads, or destructive repository operations.
15. Do not change permissions or bypass SAF to make tests easier.
16. Avoid unrelated refactors, dependency upgrades, UI redesigns, and broad formatting changes.
17. Preserve user changes and existing reports. Do not reset or overwrite uncommitted work.
18. If repository reality differs from this prompt or earlier reports, inspect and report the discrepancy.

---

## 2. Phase 4B.6 baseline to verify

Treat these as reported claims, not unquestionable facts. Verify current checkout and environment.

### Reported host-side results
- App unit tests: 46 suites / 279 tests, no failures/errors/skips.
- `:pdf-engine-prototype:testDebugUnitTest`: 1 suite / 7 tests, no failures/errors/skips.
- Debug APK: 21,224,406 bytes.
- Android test APK: 973,864 bytes.
- R8 validation APK: 5,046,788 bytes.
- Release `classes.dex`: 3,667,056 bytes.
- R8 validation `classes.dex`: 3,951,360 bytes.
- `lintDebug`: 0 errors / 62 warnings.
- `lintRelease`: 0 errors / 63 warnings.
- Debug, androidTest, r8Validation, and release R8 tasks reportedly passed.
- Release packaging stopped at `:app:packageRelease` because `/app/applet/my-upload-key.jks` was absent.

### Reported implementation
Modified:
- `app/src/main/java/com/example/pdfengine/PdfBoxProductionAdapter.kt`
- `app/build.gradle.kts`
- `CHANGELOG.md`

Added:
- `app/src/test/java/com/example/Phase4B6EncryptionAndErrorMatrixTest.kt`
- `app/src/test/java/com/example/Phase4B6JpxAndStressTest.kt`
- `app/src/androidTest/AndroidManifest.xml`
- `app/src/androidTest/java/com/example/pdfengine/InProcessSafDocumentsProvider.kt`
- `app/src/androidTest/java/com/example/pdfengine/PdfBoxPilotInstrumentedSafTest.kt`
- `app/src/r8Validation/AndroidManifest.xml`
- `app/src/r8Validation/java/com/example/pdfengine/validation/Phase4B6ValidationActivity.kt`

Reports:
- `PHASE_4B6_BASELINE_AND_SCOPE_REPORT.md`
- `PHASE_4B6_COMPATIBILITY_AND_SECURITY_REPORT.md`
- `PHASE_4B6_ANDROID_SAF_RUNTIME_REPORT.md`
- `PHASE_4B6_R8_MINIFIED_RUNTIME_REPORT.md`
- `PHASE_4B6_STRESS_AND_RESOURCE_REPORT.md`
- `PHASE_4B6_FINAL_MIGRATION_GATE_REPORT.md`

### Reported coverage
- Flipp-created R=5/R=6 single-password PDFs.
- External split user/owner-password PDFs across RC4-40, RC4-128, AES-128, R=5, and R=6.
- User-only, owner-only, empty-user, wrong-password, and unencrypted cases.
- Owner-permission enforcement and zero-byte failure output.
- JPX stream preservation through metadata, encryption inspection, text extraction, and unlock.
- Controlled JPX decode failure and unrelated `LinkageError` propagation.
- Host-JVM repeated operations, cancellation, concurrency, stream closure, and scratch cleanup.
- Non-production `r8Validation` variant with pilot code reachable and statically inspected.
- Instrumentation SAF provider/tests compiled and packaged, but not executed on Android.
- No connected device/emulator was available in Phase 4B.6.
- A pre-existing `ExampleInstrumentedTest.kt` application-ID mismatch was reported (`com.example` vs `com.aistudio.flipp.zkxqpv`).

Verify paths, names, task names, counts, and configuration. Do not assume previous environment state persists.

---

## 3. Workstream A — Environment discovery and device strategy

Inspect:
- `adb` availability/version and `adb devices -l`.
- Android SDK location and installed platforms.
- Emulator binary and installed system images.
- Available API levels and CPU architectures.
- Hardware acceleration/KVM availability where relevant.
- Gradle, Android Gradle Plugin, and JDK versions.
- Available disk space and memory.
- Connected physical devices and authorization state.

Use this priority:
1. Connected physical Android device, if authorized.
2. Existing compatible emulator.
3. Create/use an emulator from already available SDK components only if environment supports it.
4. If no target is viable, complete all build, instrumentation, packaging, test-harness, and documentation work that does not require runtime execution.

Do not spend excessive time attempting unsupported emulator installation or downloading large images where virtualization/network access is unavailable.

Desired API coverage:
- API 26 (minimum supported).
- API 34.
- API 35.
- API 36.

Test every available target. Do not generalize one API's result to all Android versions.

For each target record model/AVD, API/version, ABI, build fingerprint where useful, app/test APK identifiers, command, and result. Redact unnecessary serial identifiers.

**Deliverable:** `PHASE_4B7_ENVIRONMENT_AND_DEVICE_MATRIX_REPORT.md`.

---

## 4. Workstream B — Instrumentation configuration and test discovery

Investigate the reported `ExampleInstrumentedTest.kt` application-ID mismatch.

Inspect:
- `app/build.gradle.kts`
- `namespace`, `applicationId`, and `testApplicationId`
- `androidTest` manifest
- instrumentation runner
- package declarations and assertions
- runner arguments and test filters

Determine whether the issue is a stale assertion, package declaration, manifest value, test application ID, or variant-specific configuration.

Fix only the demonstrated defect. Do not change production application ID/namespace merely to satisfy a stale test.

Then:
1. Confirm test APK installs.
2. Confirm instrumentation runner starts.
3. Confirm intended tests are discovered and record names/count.
4. Run focused instrumentation tests, then the full suite.
5. Ensure failures are not hidden by filters, ignored annotations, assumptions, or broad catches.
6. If no device exists, verify compile/package/test metadata and mark execution unverified.

**Deliverable:** corrected configuration where justified, with discovery and execution evidence.

---

## 5. Workstream C — Install and execute minified R8 validation APK

### C1. Inspect signing

Inspect actual `r8Validation` signing configuration. Determine whether APK is debug-signed, signed with an existing non-production validation key, unsigned, or otherwise signed. Do not infer from filename.

Use `apksigner verify --print-certs` where available. Never print private keys.

### C2. Resolve installability without upload credentials

The absent upload keystore should not automatically block minified runtime tests if the validation APK can safely use the normal debug signing configuration.

If unsigned/uninstallable:
- Determine whether `r8Validation` can safely use existing debug signing.
- Make the smallest isolated Gradle change only if safe.
- Do not alter release signing.
- Do not change production routing or default flags.
- Do not create a custom release key or substitute for upload credentials.
- Document the exact arrangement.

A debug-signed minified validation APK is acceptable for internal ART testing, but is not a signed production release.

### C3. Install and execute on each available target

1. Install `app-r8Validation.apk`.
2. Confirm installation and validation activity launch.
3. Confirm validation activity exposes only the intended non-production test path.
4. Execute:
   - adapter construction,
   - metadata inspection,
   - encryption inspection,
   - ordinary text extraction,
   - R=5 and R=6 unlock,
   - correct/wrong/empty/missing password,
   - owner-password authentication,
   - user-only authentication rejection,
   - JPX stream preservation,
   - actual JPX decode-boundary failure,
   - error mapping,
   - stream/scratch cleanup.
5. Capture redacted logcat.
6. Check for `ClassNotFoundException`, `NoClassDefFoundError`, `VerifyError`, `NoSuchMethodError`, reflection failures, and R8-induced crashes.
7. Verify unrelated `LinkageError` is not swallowed.
8. Reopen outputs and verify encryption/permission state.

Do not make the pilot reachable from ordinary production UI.

Report separately:
- R8 task success.
- Minified APK creation.
- APK signing verification.
- APK installation.
- Activity launch.
- Each pilot operation executed on ART.
- Instrumentation suite executed on ART.

**Deliverable:** `PHASE_4B7_R8_ART_RUNTIME_REPORT.md`.

---

## 6. Workstream D — Android ART PDF compatibility matrix

Execute candidate adapter tests on Android ART using existing Phase 4B.6 fixtures where suitable. Host-JVM assertions are not substitutes.

### D1. Encryption matrix

Flipp-created:
- R=5 correct password.
- R=6 correct password.
- Wrong non-empty password.
- Empty password.
- Missing/null input where supported.
- Reopen successful output and verify it is no longer encrypted.

External split-password:
- Owner password.
- User password only.
- Wrong owner/user passwords.
- Empty user password with non-empty owner password.
- Empty/null input.
- Unencrypted PDF.
- Existing supported RC4/AES revisions represented by fixtures.

Expected:
- Flipp single-password R=5/R=6 files unlock.
- Owner-authenticated external files unlock only where supported.
- User-only authentication never removes restrictions.
- Wrong/empty/missing credentials map correctly.
- Failure leaves zero output bytes and no partial destination.
- No owner restriction is silently broadened.

### D2. Operations not requiring pixel decoding

Execute metadata inspection, encryption inspection, ordinary text extraction, unlock, and parse/reopen of JPX-containing PDFs. Verify `/JPXDecode` streams remain preserved without invoking unavailable decoder classes.

### D3. Actual JPX decode boundary

Exercise actual decode boundary on ART with decoder classes absent:
- controlled documented failure,
- correct error mapping,
- no app crash,
- no broad `LinkageError` catch,
- no partial output,
- all streams/temp files closed.

Do not claim JPEG 2000 rendering or pixel-decoding support.

### D4. Malformed and edge-case PDFs

Where fixtures exist, execute truncated PDF, invalid xref, missing catalog/page tree, malformed encryption dictionary, unsupported encryption, malformed JPX, empty PDF, and large bounded PDF cases. Confirm controlled errors and no crash/hang.

**Deliverable:** `PHASE_4B7_ANDROID_ART_COMPATIBILITY_REPORT.md` with case, device/API, expected/actual result, test name, and evidence.

---

## 7. Workstream E — SAF instrumentation and provider behaviour

Run Phase 4B.6 instrumentation tests on Android. Inspect the in-process `DocumentsProvider` before relying on its coverage.

### E1. Instrumentation execution

Execute:
- persisted URI permission,
- revoked URI permission,
- missing source,
- provider read failure/broken pipe,
- read-only destination,
- duplicate `_display_name` values with distinct URI identities,
- R=5/R=6 unlock through SAF input/output,
- JPX preservation,
- JPX decode failure,
- cancellation and cleanup.

Verify:
- URI identity is not confused with display name.
- Permission failures map to `PermissionDenied`.
- Missing files/provider I/O map to intended errors.
- Cancellation propagates cooperatively.
- Provider streams close on success/failure/cancellation.
- Failed writes leave no partial output.
- Persisted URI permission is used only when actually granted.

### E2. Provider test levels

Label coverage precisely:
1. Host fake/provider test.
2. Android instrumentation with in-process provider.
3. Android system picker interaction.
4. Third-party/OEM DocumentsProvider interaction.
5. Physical device with removable storage or vendor-specific provider.

An in-process test provider is not OEM-provider validation.

### E3. System picker

Where feasible, test actual Android SAF picker flows:
- open-document selection,
- create-document destination,
- persisted permission lifecycle,
- user cancellation,
- source disappearance after selection,
- destination write failure.

Avoid brittle UI automation if environment cannot support it. Never bypass SAF through arbitrary filesystem paths.

### E4. Device diversity

If multiple devices/providers exist, test more than one and record provider identity/model sufficiently for reproducibility.

**Deliverable:** `PHASE_4B7_SAF_INSTRUMENTATION_REPORT.md`.

---

## 8. Workstream F — Android memory, file descriptors, and lifecycle

Measure on ART rather than extrapolating from host JVM.

Where supported, capture:
- PSS/RSS,
- Java heap,
- native heap,
- open file-descriptor count,
- scratch directory contents/count,
- process state/crashes,
- operation duration,
- peak memory during bounded large-file operations.

Use `dumpsys meminfo`, `/proc/<pid>/fd`, and logcat where accessible. Do not require root or bypass Android security.

Run bounded repeat loops for:
- R=5 unlock,
- R=6 unlock,
- wrong-password rejection,
- metadata inspection,
- text extraction,
- JPX-preserving unlock,
- malformed-PDF failure,
- SAF import/export,
- cancellation.

Record iteration count and fixture size. Verify stream/document closure, scratch cleanup, no partial failure output, no monotonic FD growth, and memory returning toward a stable range where measurable.

Do not assert exact memory equality; OS caching/runtime variation is expected. Look for sustained growth, leaks, crashes, and resource exhaustion.

Where feasible, test large bounded PDFs, cancellation, provider interruption, background/foreground during long operation, and low-memory behaviour. Do not claim low-memory compatibility without an appropriately constrained target.

If PSS/RSS/FD metrics cannot be collected, mark them unverified.

**Deliverable:** `PHASE_4B7_ANDROID_RESOURCE_LIFECYCLE_REPORT.md`.

---

## 9. Workstream G — API-level and device compatibility

Use available targets to inspect:
- SAF permission persistence/revocation,
- `ContentResolver` stream behaviour,
- URI/FileProvider behaviour where relevant,
- AndroidX/test runner compatibility,
- PDFBox runtime compatibility,
- BouncyCastle provider availability/class loading,
- R8/minified class loading,
- cancellation/stream closure,
- API-specific exceptions and error mapping.

Do not modify `minSdk`, `targetSdk`, or `compileSdk` merely to make tests pass.

If API 26 is unavailable, explicitly mark minimum-SDK ART behaviour unverified. Do not generalize API 34+ results to older Android.

Create a device/API matrix with columns:
- app install,
- instrumentation runner,
- minified validation launch,
- R=5,
- R=6,
- owner-permission rejection,
- JPX preservation,
- JPX decode failure,
- SAF tests,
- resource tests,
- overall result.

Use only `NOT RUN`, `PASS`, `FAIL`, or `BLOCKED` for status cells.

**Deliverable:** `PHASE_4B7_DEVICE_API_COMPATIBILITY_MATRIX.md`.

---

## 10. Workstream H — Test harness reliability

Review instrumentation tests:
1. Every stream, descriptor, document, and provider resource is closed in setup/teardown.
2. Tests do not depend on execution order.
3. Fixtures are deterministic and reset between tests.
4. Cancellation tests do not pass merely because of timeout.
5. Expected failures assert exact error class/code and output state.
6. Instrumentation tests cannot accidentally invoke production routing.
7. Test package/application ID is correct across variants.
8. Resolve `ExampleInstrumentedTest.kt` mismatch if present.
9. Correct stale tests rather than deleting them; if deletion is justified, document why.
10. Run full instrumentation suite after focused tests.
11. Capture runner output and discovered/executed counts.

If device absence blocks execution, still verify APK package metadata, test classes, runner/target package, and test discovery using available tools. Clearly mark execution unverified.

**Deliverable:** test harness reliability findings in final report.

---

## 11. Workstream I — Production boundary and security re-audit

After changes, confirm:
- both pilot flags remain false,
- all 17 production tools remain on existing paths,
- no production UI/routing references pilot adapter,
- `PdfUtils.kt` and `UnlockPdfScreen.kt` unchanged,
- `PdfReader.unethicalreading` remains false,
- owner permission checked before security removal,
- no silent fallback,
- JPX handling remains narrowly scoped,
- no QPDF/JNI/NDK/native dependency,
- no unexpected `.so`/native payload,
- no `INTERNET` or `ACCESS_NETWORK_STATE`,
- no broad storage permission,
- camera permission remains optional and unchanged,
- no password/document/path leakage in logs,
- no broad R8 keep rules or blanket warning suppressions,
- `r8Validation` remains isolated from shipping production route,
- no signing credentials/secrets in source or reports.

Compare production-sensitive files to pre-phase baseline where reliable Git history/checksums exist. If not, state limitation.

**Deliverable:** final production-boundary audit with file/config evidence.

---

## 12. Workstream J — Build, signing, and artifact validation

Run applicable tasks:
- `:app:assembleDebug`
- `:app:assembleDebugAndroidTest`
- `:app:assembleR8Validation`
- `:app:minifyReleaseWithR8`
- `:app:minifyR8ValidationWithR8`
- `:app:lintDebug`
- `:app:lintRelease`
- full app unit tests,
- prototype unit tests,
- full Android instrumentation tests on available targets.

Discover actual task names if they differ.

For every APK record:
- exact path and size,
- package/application ID,
- version code/name,
- minified status,
- signing status and public certificate digest,
- permissions,
- ABI/native library contents,
- pilot code reachability,
- whether production UI/routing can reach pilot code.

Signing distinctions:
- Debug-signed minified validation APK: acceptable for internal ART testing.
- Upload-key-signed production release: only if configured keystore exists and build succeeds.
- Unsigned APK: static inspection only unless signed through an approved existing debug configuration.

Never generate or replace upload keystore.

**Deliverable:** build/artifact table in final gate report.

---

## 13. Execution order and autonomy

1. Inspect repository, working tree, environment, and prior reports.
2. Verify Phase 4B.6 baseline and pilot boundaries.
3. Discover devices/emulators and API images.
4. Inspect/repair instrumentation configuration.
5. Verify validation APK signing and installability.
6. Install/run minified validation APK.
7. Run ART encryption/permission matrix.
8. Run SAF instrumentation suite.
9. Run JPX preservation/decode-boundary tests.
10. Run Android resource/lifecycle tests.
11. Expand API/device coverage where targets exist.
12. Re-run focused tests after fixes.
13. Run complete host tests, instrumentation tests, lint, and builds.
14. Re-audit production boundaries, dependencies, permissions, and R8 rules.
15. Write reports and update changelog.
16. Perform final clean verification and confirm both flags remain false.

Continue independent tasks when another is blocked. Pause only for destructive/external actions, credentials/secrets, product-policy ambiguity, production-behaviour changes, or a boundary violation. Do not repeatedly retry a blocked task without new evidence.

---

## 14. Required reports and changelog

Create these reports, preserving all Phase 4B.0–4B.6 history:

1. `PHASE_4B7_ENVIRONMENT_AND_DEVICE_MATRIX_REPORT.md`
2. `PHASE_4B7_R8_ART_RUNTIME_REPORT.md`
3. `PHASE_4B7_ANDROID_ART_COMPATIBILITY_REPORT.md`
4. `PHASE_4B7_SAF_INSTRUMENTATION_REPORT.md`
5. `PHASE_4B7_ANDROID_RESOURCE_LIFECYCLE_REPORT.md`
6. `PHASE_4B7_DEVICE_API_COMPATIBILITY_MATRIX.md`
7. `PHASE_4B7_FINAL_MIGRATION_GATE_REPORT.md`

Update `CHANGELOG.md` with a concise Phase 4B.7 entry. Do not rewrite historical entries.

Every report must distinguish:
- implemented,
- built/packaged,
- installed,
- executed and passed,
- executed and failed,
- not executed,
- blocked by environment,
- inferred but not directly verified.

For every runtime claim identify device/API, test name, command, result, and evidence. Avoid vague claims such as “Android tests passed”.

---

## 15. Final migration gate

Production migration remains **NO-GO** if any critical requirement is not directly verified:

1. R=5 Flipp-created single-password unlock on ART.
2. R=6 Flipp-created single-password unlock on ART.
3. Correct wrong/empty/missing password handling on ART.
4. User-only authentication rejected before security removal.
5. Owner-authenticated unlock behaves as intended.
6. No unintended permission broadening.
7. JPX stream preservation works on ART without pixel decoding.
8. Actual JPX decode boundary fails controllably when decoder classes are absent.
9. R8-minified validation APK installs and executes reachable pilot paths.
10. SAF instrumentation suite executes on Android.
11. URI permission, cancellation, and provider failure handling work.
12. No partial output or leaked streams/temp files after failure.
13. No sustained FD or memory growth in measured repeat tests.
14. No unexpected native/JNI dependency or permission expansion.
15. All 17 production tools remain unchanged on production baseline.

Host JVM pass, instrumentation APK build, R8 compilation, static APK inspection, or debug build is not ART execution.

An in-process `DocumentsProvider` test is not OEM provider validation.

A debug-signed minified validation APK is not a signed production release.

If physical-device or OEM-provider coverage remains unavailable, retain NO-GO unless project migration policy explicitly permits a narrowly scoped conditional status. Do not enable either pilot flag in this phase.

Classify remaining blockers as:
- engineering defects,
- environment limitations,
- third-party/library limitations,
- product-policy decisions,
- remaining validation tasks.

---

## 16. Required final response

Provide an evidence-rich summary:
1. Overall Phase 4B.7 outcome.
2. Devices/emulators and API levels actually tested.
3. Instrumentation discovery count and execution results.
4. Minified APK signing, installation, launch, and runtime results.
5. R=5/R=6 encryption results on ART.
6. Owner-permission and split-password results on ART.
7. JPX preservation/decode-boundary results on ART.
8. SAF results and exact provider level tested.
9. Memory, FD, scratch-file, and lifecycle findings.
10. Build, lint, R8, and artifact results.
11. Files changed and reports created.
12. Remaining blockers and classification.
13. Final migration gate decision.
14. Explicit confirmation both pilot flags remain false and all 17 production tools remain on existing production paths.

Be conservative and precise. Do not call Phase 4B.7 production-ready merely because available tests pass. State exactly what did and did not execute.

---

## Success definition

Phase 4B.7 succeeds when it either:

- produces direct, repeatable Android ART and SAF runtime evidence on available supported targets, with remaining gaps clearly identified; or
- establishes a reproducible validation harness, proves why runtime execution is blocked in the current environment, completes all independent checks, and leaves a precise device-testing procedure for the next available Android target.

**Phase completion does not imply production migration approval. Both pilot flags stay false.**

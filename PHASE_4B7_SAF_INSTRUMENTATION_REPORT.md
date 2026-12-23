# Flipp-App — Phase 4B.7 SAF Instrumentation & Provider Behaviour Report

**Date:** 2026-12-21  
**Scope:** Workstream E — Inspection and hardening of `InProcessSafDocumentsProvider` and `PdfBoxPilotInstrumentedSafTest`, Workstream E2 provider classification, and SAF/system-picker runtime execution status.  
**Decision Impact:** In-process SAF instrumentation APK compiled, verified via `aapt2`/`dexdump`, and hardened against harness defects; actual Android execution, system `DocumentsUI` picker interaction, and OEM/third-party `DocumentsProvider` validation remain **NOT EXECUTED / BLOCKED BY ENVIRONMENT**.

---

## 1. Strict Classification of Provider Test Levels (Workstream E2)

| Level | Provider Test Tier | Current Status | Notes |
|---|---|---|---|
| **Level 1** | Host fake / `ShadowContentResolver` + test `ContentProvider` | **Executed and passed** (`--rerun-tasks`) | Runs on JVM under Robolectric SDK 34 (`Phase4B6EncryptionAndErrorMatrixTest`, `Phase4B6JpxAndStressTest`). Not Android Binder/IPC/FD passing. |
| **Level 2** | Android instrumentation with `InProcessSafDocumentsProvider` | **Built and packaged; NOT EXECUTED on ART** | Compiled into `app-debug-androidTest.apk` (`1,008,765` B) with `authority=com.aistudio.flipp.zkxqpv.test.safprovider`, `exported=false`, `grantUriPermissions=true`. Blocked on `0` ADB targets. |
| **Level 3** | Android system SAF picker (`ACTION_OPEN_DOCUMENT` / `ACTION_CREATE_DOCUMENT`) | **Not executed / Blocked by environment** | Requires booted Android OS `DocumentsUI` / MediaProvider UI flow. |
| **Level 4** | Third-party / OEM `DocumentsProvider` (Drive, Nextcloud, Samsung My Files, Pixel Files) | **Not executed / Blocked by environment** | Requires physical OEM devices / vendor provider APKs. **Level 2 in-process provider does not satisfy Level 4.** |
| **Level 5** | Physical device with removable SD / USB OTG / MTP vendor provider | **Not executed / Blocked by environment** | Requires physical hardware. |

---

## 2. Code Audit & Hardening of SAF Instrumentation Harness

Inspecting Phase 4B.6 `androidTest` files uncovered and resolved **4 harness issues** before ART execution:
1. **`ExampleInstrumentedTest.kt` package assertion:** Asserted stale `"com.example"` while `app/build.gradle.kts` sets `applicationId = "com.aistudio.flipp.zkxqpv"`. Fixed to assert both `"com.aistudio.flipp.zkxqpv"` and `BuildConfig.APPLICATION_ID` cleanly.
2. **`PdfBoxPilotInstrumentedSafTest.kt` credential disposal:** `PilotPasswordCredential.fromTempString("ArtSingle#5")` at line 239 was not closed in `.use { ... }`. Fixed to `.use { pw5 -> ... }`.
3. **`PdfBoxPilotInstrumentedSafTest.kt` silent failure masking:** Lines 239–241 coerced non-`Success` iTextG metadata results to `ProductionPdfBackend.ITEXTG`. Fixed to assert `itextMetaRes is ProductionPdfResult.Success && itextMetaRes.backend == ProductionPdfBackend.ITEXTG`.
4. **`PdfBoxPilotInstrumentedSafTest.kt` + `InProcessSafDocumentsProvider.kt` broken-pipe & cancellation determinism:**
   - Added `persistedDocumentIds` tracking in `InProcessSafDocumentsProvider` (`isPersisted(docId)`) so tests assert actual grant state before and after `revokeRead`.
   - Tracked spawned pipe writer threads in `activePipeThreads` and interrupted/joined them in `clearAll()` to prevent inter-test thread leaks.
   - Tightened broken-pipe assertion to verify exact error types (`CorruptedDocument` or `ProcessingFailure`).
   - Replaced bare `Thread.currentThread().interrupt()` before call with `simulateSlowPipeForCancel = true` callback `onFirstBytesFlushed` so cancellation interrupts mid-stream inside `InProcessSafDocumentsProvider` deterministically rather than by wall-clock timing.

---

## 3. SAF Scenario Matrix Coverage (`app-debug-androidTest.apk`)

| SAF Requirement | Test Verification Logic | Host JVM | ART Instrumentation (`Level 2`) |
|---|---|---|---|
| Persisted URI permission grant & revocation check | `isPersisted("doc_r5") == true`; `revokeRead("doc_dup_a")` -> `PermissionDenied` | Covered in Level 1 | Built/packaged — **NOT RUN** *(Blocked)* |
| Missing / deleted source | `deleted = true` throws `FileNotFoundException` -> `ProcessingFailure` | Covered in Level 1 | Built/packaged — **NOT RUN** *(Blocked)* |
| Provider read broken pipe / truncated stream | Pipe writes `%PDF-1.7\n%BROKEN_PIPE` & closes -> `CorruptedDocument`/`ProcessingFailure` | Covered in Level 1 | Built/packaged — **NOT RUN** *(Blocked)* |
| Read-only destination | `writeGranted = false` throws `SecurityException`, output absent | — | Built/packaged — **NOT RUN** *(Blocked)* |
| Duplicate `_display_name` with distinct URI IDs | `"statement.pdf"` under `doc_dup_a` vs `doc_dup_b` extracts distinct markers | — | Built/packaged — **NOT RUN** *(Blocked)* |
| Output write failure & zero partial scratch | `IOException` throwing `OutputStream` -> `ProcessingFailure`, `0` scratch dirs | Covered in Level 1 | Built/packaged — **NOT RUN** *(Blocked)* |
| Cooperative mid-pipe SAF cancellation | Slow pipe callback interrupts reader mid-copy -> `CancellationException`, `0` out bytes, `0` scratch dirs | Covered in Level 1 | Built/packaged — **NOT RUN** *(Blocked)* |
| System `DocumentsUI` & OEM / vendor SAF providers | Interactive picker open/create/revoke/disappear & physical storage | — | **NOT RUN** *(Blocked)* |

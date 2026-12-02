# Secure Temporary File Lifecycle Implementation Plan

> **For agentic workers:** Implement this plan directly in the current session; use the test-first steps and do not commit.

**Goal:** Ensure every document scratch file has a safe owner, is removed after its result is saved or discarded, and is swept after process interruption.

**Architecture:** Add an operation-based scratch manager under one Flipp-owned cache root. Operations own intermediate files; retained artifact handles own completed outputs until export/discard. Cleanup uses canonical containment, a process-local active-operation registry, and exact legacy-name matching.

**Tech Stack:** Kotlin, Android app-private cache, Java/Kotlin streams, JUnit 4, existing Robolectric test setup.

**Spec:** `docs/superpowers/specs/2026-11-28-temp-file-lifecycle-design.md`

## Global Constraints

- Keep all document selection and export on Android SAF.
- Keep `minSdk = 26`, `targetSdk = 36`, `compileSdk = 36.1`, and Java 11 bytecode compatibility.
- Add no dependencies, network permissions, analytics, broad storage permissions, or cloud processing.
- Never delete SAF-selected originals or user-selected export destinations.
- Do not alter unrelated PDF processing semantics; do not commit or push.

## Review Focus

- Cancellation at any point before result ownership transfers must close the operation and remove its files. Test `CancellationException` cleanup.
- A result awaiting SAF export must survive cleanup and active stream use. Test retained artifacts and open stream leases.
- Simultaneous operations must use unique directories and only close their own files. Test two concurrent operations and stale cleanup.
- Malicious or malformed paths and symlinks must not escape an operation directory. Test `..` paths and canonical containment.
- Existing unrelated cache files, selected source files, and exported files must survive cleanup. Test each outside the owned scratch scope.

---

### Task 1: Build the scratch lifecycle manager with tests

**Files:**
- Create: `app/src/main/java/com/example/ScratchFileManager.kt`
- Test: `app/src/test/java/com/example/ScratchFileManagerTest.kt`

**Interfaces:**
- `ScratchFileManager.beginOperation(cacheDir: File): ScratchOperation`
- `ScratchFileManager.createArtifact(cacheDir: File, prefix: String, suffix: String, writer: (ScratchOperation, File) -> Unit): ScratchArtifact`
- `ScratchFileManager.createArtifact(cacheDir: File, prefix: String, suffix: String, writer: (OutputStream) -> Unit): ScratchArtifact`
- `ScratchFileManager.clearStaleScratchFiles(cacheDir: File)`
- `ScratchOperation.createTempFile(prefix: String, suffix: String): File`
- `ScratchOperation.createSubdirectory(relativePath: String): File`
- `ScratchOperation.openInputStream(file: File): InputStream`
- `ScratchOperation.openOutputStream(file: File): OutputStream`
- `ScratchOperation.retain(file: File): ScratchArtifact`
- `ScratchArtifact.file: File`, `openInputStream()`, `length()`, and idempotent `close()`.
- `ScratchArtifactState.publish(artifact)` transfers a completed artifact to a live Compose owner or closes it after disposal/cancellation.

- [x] **Step 1: Write failing tests** for successful artifact lifetime, operation cleanup after success, writer exception cleanup, cancellation cleanup, restart sweep, active-operation preservation, concurrent-operation isolation, source/export preservation, unknown cache preservation, path traversal rejection, nested scratch cleanup, idempotent/missing-file cleanup, late Compose delivery, and symlink cleanup.
- [x] **Step 2: Run the focused lifecycle tests** and verify initial failures were due to missing lifecycle behavior.
- [x] **Step 3: Implement the manager** with a fixed `flipp_scratch_v1` root, UUID operation names, canonical path validation, active-operation tracking, stream leases, safe recursive deletion of owned trees only, and exact legacy filename allowlists.
- [x] **Step 4: Re-run the focused test classes**; applicable lifecycle and safety cases passed. Symlink setup was skipped on this Windows host because the required privilege is unavailable.

### Task 2: Migrate every production temporary output to owned artifacts

**Files:**
- Modify: `app/src/main/java/com/example/MainActivity.kt`
- Modify: `app/src/main/java/com/example/PdfUtils.kt`
- Modify: all output-producing files under `app/src/main/java/com/example/screens/` (15 tool screens identified in the inventory)

**Interfaces:**
- UI result state stores `ScratchArtifact?`, not a raw cache `File`.
- `PdfUtils.convertPdfToImages` returns a closeable `ConversionResult` that owns its `ScratchOperation`.

- [x] **Step 1: Migrate one screen per existing output shape** (random `createTempFile` PDF, fixed-name PDF/DOCX, and image/ZIP output) to `ScratchFileManager.createArtifact`; use operation streams for writes and artifact streams for SAF export.
- [x] **Step 2: Ensure result cleanup** after successful export, reset/discard, screen disposal, processing failure, and coroutine cancellation; preserve the artifact when the SAF picker is cancelled or export fails so the user can retry.
- [x] **Step 3: Migrate the remaining screens** using the established pattern and replace `clearStaleScratchFiles` with safe managed-root plus known-legacy cleanup.
- [x] **Step 4: Give `convertPdfToImages` explicit ownership** of its ZIP and page image files, close the operation on exceptions, and require the returned `ConversionResult` to be closed by its consumer.
- [x] **Step 5: Search production Android code again** for direct temporary creation in `cacheDir`/`filesDir`; direct creation remains only in the manager.

### Task 3: Correct retention disclosures and write the audit report

**Files:**
- Modify: `store-assets/privacy-policy.html`
- Modify: `store-assets/full-description.txt` if its retention wording needs a precise lifecycle qualifier.
- Modify: `app/src/main/java/com/example/MainActivity.kt` privacy/home copy if Better Design review tools allow the copy-only repair.
- Create: `release-audit/TEMP_FILE_CLEANUP_REMEDIATION.md`

- [x] **Step 1: Document the verified inventory**: eight patterns currently swept, mismatches, additional production temp paths, purpose, owner, cleanup edges, restart behavior, and sensitivity.
- [x] **Step 2: Update privacy copy** to state why app-private scratch is needed, how long a result remains available, cleanup on export/discard/restart, and third-party document-provider boundaries.
- [x] **Step 3: Record Better Design review availability** accurately; the required lookup failed with HTTP 402 quota exhaustion, so the copy-only screen update is not claimed as reviewed.

### Task 4: Full verification

**Files:** none.

- [x] **Step 1: Run `./gradlew.bat testDebugUnitTest`** — passed: 151 tests, 0 failures, 0 errors, 1 symlink test skipped due to host privilege.
- [x] **Step 2: Run `./gradlew.bat assembleRelease`** — source compilation, lint-vital, and R8 completed; packaging is blocked because configured `my-upload-key.jks` is absent.
- [x] **Step 3: Run `git diff --check` and inspect `git status`**; no whitespace errors, generated build outputs, commit, or push were added.
- [x] **Step 4: Complete `release-audit/TEMP_FILE_CLEANUP_REMEDIATION.md`** with files changed, test/build results, verified findings, and remaining risks.

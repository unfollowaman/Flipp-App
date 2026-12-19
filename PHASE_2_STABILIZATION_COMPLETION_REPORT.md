# Phase 2 Stabilization Completion Report

**Project:** Flipp (Offline PDF & Document Utility — `com.aistudio.flipp.zkxqpv`)  
**Phase:** Phase 2 — Existing Application Stabilization  
**Report Date:** 2026-12-18  
**Current Snapshot Status:** **Code Implemented on Disk — Current-Snapshot Verification Blocked by Post-Edit Regression in `MainActivity.kt`**

---

## 1. Executive Summary & Phase 2 Completion Status

Phase 2 stabilization work across security/sensitive state handling, Compose/ViewModel session persistence, coroutine offloading, Storage Access Framework (SAF) export and scratch-file lifecycle safety, bounded bitmap/PDF decoding, CameraX scanner lifecycle management, and regression testing across all 17 application tools is present across the repository on disk.

However, **on the current on-disk snapshot, Phase 2 cannot be marked cleanly verified or release-ready**:
- External modifications to `app/src/main/java/com/example/MainActivity.kt` and `app/src/main/java/com/example/scanner/PdfScannerViewModel.kt` left duplicate conflicting imports in `MainActivity.kt` (lines 47–57) and a redundant `CancellationException` catch clause in `PdfScannerViewModel.kt` (lines 289–292).
- Executing `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --no-daemon` against the current snapshot fails at `:app:compileDebugKotlin` on `MainActivity.kt:54:27` and `MainActivity.kt:56:27` (`Conflicting import: imported name 'Dispatchers' is ambiguous.`).
- Consequently, `app/build/outputs/apk/debug/app-debug.apk`, `app/build/reports/lint-results-debug.xml`, and `app/build/test-results/testDebugUnitTest/*.xml` do not exist on disk for the current snapshot.
- In an earlier pre-external-edit build prior to the `MainActivity.kt` / `PdfScannerViewModel.kt` conflict, `./gradlew :app:testDebugUnitTest --no-daemon` (`38` test suites, `244` tests, `0` failures, `0` errors, `0` skipped) and `./gradlew :app:assembleDebug :app:lintDebug --no-daemon` (`0` fatal/error issues, `60` warnings) succeeded; because the workspace has since changed and those build artifacts are absent, that historical run is **not** current-snapshot verification.

**Documentation-only constraint:** Per project instructions for this report, zero source, Gradle, manifest, or test files were modified while authoring this document.

---

## 2. Identified Defects, Root Causes, and Resolutions

| ID | Area | Defect & Root Cause | Resolution Implemented on Disk | Status on Current Snapshot |
|---|---|---|---|---|
| **P2-01** | Password & Sensitive State | Plaintext passwords (`password`, `confirmPassword`, `isPasswordVisible`, `validationError`) could survive process death/instance state bundles via `rememberSaveable`, and `PdfReader.unethicalreading = true` posed a static global security bypass risk across tools. | Switched `UnlockPdfScreen.kt` and `ProtectPdfScreen.kt` password/visibility fields to transient `remember`, cleared state on file pick/completion, validated blank confirmation in `validateProtectPasswords`, classified unlock failures via `classifyUnlockFailure`, logged only `e.javaClass.simpleName`, and removed all `PdfReader.unethicalreading = true` usage in `PdfUtils.kt`. | Implemented on disk; uncompiled on current snapshot due to `P2-10`. |
| **P2-02** | Session State & Configuration Changes | Large text buffers (`TextToPdfScreen`, `PdfToTextScreen`), drawn strokes/uploaded signatures (`SignPdfScreen`), and scratch artifact metadata risked loss or `TransactionTooLargeException` during configuration changes or tab remounts. | Added Activity-scoped `ToolSessionViewModel` (`artifactStates`, `textStates`, `bitmapStates`, `strokeStates`, `clearTool`, `onCleared`) with helpers (`rememberToolScratchArtifactState`, `rememberToolTextState`, `rememberToolBitmapState`, `rememberToolStrokesState`); wired `toolSessionViewModel.clearTool(current)` in `MainActivity.kt:129`; moved large text/signature/annotation state out of `SavedInstanceState` bundles. | Implemented on disk; `MainActivity.kt` currently blocked by `P2-10`. |
| **P2-03** | SAF Export & Scratch Lifecycle | Repeated Save/Share actions, SAF picker cancellation (`null` URI), or expired scratch files could fail silently, truncate outputs, or lose artifacts prematurely; external share/view intents lacked non-Activity task flags and `ClipData` permissions. | Isolated scratch artifacts under UUID-scoped `cacheDir/flipp_scratch_v1/operation-<uuid>/` (`ScratchFileManager.kt`, `ScratchArtifactState.kt`); hardened `ScratchArtifact.copyTo` (non-empty validation, null `OutputStream` check, flush, `copied > 0L`); centralized `saveScratchArtifactToUri` & `shareScratchArtifact` in `ToolChrome.kt` with `Dispatchers.IO`, `ClipData.newUri`, and `FLAG_ACTIVITY_NEW_TASK` when `context !is Activity`; cleared stale scratch dirs on startup via `MainActivity.kt:90–92`. | Implemented on disk; uncompiled on current snapshot due to `P2-10`. |
| **P2-04** | Bitmap & PDF Memory Bounds | Unbounded bitmap decoding, intermediate `Bitmap.createScaledBitmap` copies, unnormalized EXIF orientation, compressed PNG-in-ZIP overhead, unclosed streams/readers, and XML control characters in DOCX export risked OOMs and corrupt files. | Bounded decoding (`MAX_RENDER_EDGE = 4096`, `MAX_IMAGE_EMBED_EDGE = 2400`, `MAX_WATERMARK_OUTPUT_EDGE = 2400`, thumbnails `480px`/`256px`/`1600px`); normalized EXIF orientation via `ImageUtils.decodeNormalizedBitmap`; switched scaling to `Canvas` + `Matrix`; used `Deflater.NO_COMPRESSION` for PNG ZIP entries; enforced `.use {}` / `try-finally` + `copy.freeReader(reader)` + `.recycle()`; sanitized XML control chars in `PdfUtils.escapeAndSanitizeXml`; guarded `SessionFileCard` against recycled bitmaps (`!isRecycled && width > 0 && height > 0`). | Implemented on disk; uncompiled on current snapshot due to `P2-10`. |
| **P2-05** | Sign PDF & Watermark Reliability | Premature `DisposableEffect` bitmap recycling caused recycled-bitmap crashes; passing a recycled bitmap to `signPdf`/`stampOverlayOnPdfPage` or unscaled image watermarks corrupted output. | Stored uploaded signature bitmap in `ToolSessionViewModel`, removed premature `DisposableEffect` recycling, checked `!bitmap.isRecycled` in `PdfUtils.signPdf` and `stampOverlayOnPdfPage`, and normalized image watermark scaling in `AddWatermarkScreen.kt` with explicit `Bitmap.CompressFormat.JPEG`. | Implemented on disk; uncompiled on current snapshot due to `P2-10`. |
| **P2-06** | Edit PDF State & Gestures | Annotation state and transient drawing gestures needed scoped preservation across configuration changes and cleanup upon leaving the tool. | Bound `EditPdfAnnotationViewModel` and `rememberToolScratchArtifactState("edit_pdf")` in `EditPdfScreen.kt`, clearing `annotationState.clearAll()` and `clearTransientGesture()` in `onBack`. | Implemented on disk; uncompiled on current snapshot due to `P2-10`. |
| **P2-07** | CameraX Scanner Lifecycle & Capture Safety | Permission revocation while backgrounded, leaked `ProcessCameraProvider`/executors, zero-byte camera captures, racing thumbnail jobs, and unpreserved save path across SAF `CreateDocument` undermined scanner stability. | Refreshed `CAMERA` permission on `Lifecycle.Event.ON_RESUME` and disposed `ProcessCameraProvider` + `analysisExecutor` in `ScannerCameraView.kt`; deleted 0-byte capture files with user-readable errors in `PdfScannerViewModel.kt`; cancelled racing `thumbnailJobs`; recycled deleted/reset page bitmaps; preserved `pendingSaveFilePath` with `rememberSaveable` in `PdfScannerScreen.kt`. | Implemented on disk; uncompiled on current snapshot due to `P2-10`. |
| **P2-08** | Main-Thread Disk I/O | Scratch directory size inspection, stale cleanup, and file copies risked blocking the UI thread. | Offloaded scratch size measurement, stale cleanup, SAF writes, and PDF/image operations onto `Dispatchers.IO` / `Dispatchers.Default` (`MainActivity.kt`, `ToolChrome.kt`, `ToolsFilesSettingsScreens.kt`, `PdfScannerViewModel.kt`). | Implemented on disk; uncompiled on current snapshot due to `P2-10`. |
| **P2-09** | Redundant Catch Clause (Post-Edit Defect) | External edit to `app/src/main/java/com/example/scanner/PdfScannerViewModel.kt` (lines 289–292) left two identical consecutive `catch (ce: CancellationException) { throw ce }` blocks. | **Unresolved on disk** (documentation-only pass; minor compiler warning / dead code). | **Open (Minor)** |
| **P2-10** | Duplicate Imports Compile Blocker (Post-Edit Defect) | External edit to `app/src/main/java/com/example/MainActivity.kt` (lines 47–57) duplicated `androidx.lifecycle.lifecycleScope`, `androidx.lifecycle.viewmodel.compose.viewModel`, `kotlinx.coroutines.Dispatchers`, and `kotlinx.coroutines.launch` imports. | **Unresolved on disk** (documentation-only pass; breaks `:app:compileDebugKotlin`). | **Open (Build Blocker)** |

---

## 3. Modified and Newly Created Files

> **Git Attribution Note:** No `.git` directory exists in the workspace root (`git status --short` fails with exit code 128: `fatal: not a git repository`). Because Git history and `git diff` are unavailable, file attribution below reflects **directly observed on-disk files and Phase 2 symbols/tests**, rather than a diff against an immutable pre-Phase-2 commit.

### Newly Created Source & Test Files (Phase 2)
- `app/src/main/java/com/example/ToolSessionViewModel.kt` — Activity-scoped ViewModel retaining session scratch artifacts, large text buffers, uploaded bitmaps, and drawn signature strokes across configuration changes/tab switches, with per-tool cleanup.
- `app/src/test/java/com/example/Phase2StabilizationTest.kt` — 8 Robolectric/unit tests verifying session scoping, SAF export/missing-artifact handling, password non-persistence, text ViewModel preservation, encrypted PDF rejection without `unethicalreading`, DOCX sanitization, recycled bitmap rejection, EXIF/bounded image handling, and thumbnail helper safety.
- `app/src/test/java/com/example/scanner/ScannerPhase2StabilizationTest.kt` — 2 Robolectric tests verifying empty camera capture cleanup/error reporting and ViewModel scratch disposal across repeated saves.

### Core Utilities, Shell, and Scanner Files (Phase 2 Hardening Observed on Disk)
- `app/src/main/java/com/example/MainActivity.kt` *(contains external post-edit duplicate imports at lines 47–57)*
- `app/src/main/java/com/example/PdfUtils.kt`
- `app/src/main/java/com/example/ImageUtils.kt`
- `app/src/main/java/com/example/UiComponents.kt`
- `app/src/main/java/com/example/ScratchArtifactState.kt`
- `app/src/main/java/com/example/ScratchFileManager.kt`
- `app/src/main/java/com/example/AppLogger.kt`
- `app/src/main/java/com/example/EditPdfAnnotationViewModel.kt`
- `app/src/main/java/com/example/screens/ToolsFilesSettingsScreens.kt`
- `app/src/main/java/com/example/screens/HomeShellScreens.kt`
- `app/src/main/java/com/example/screens/FlippToolCatalog.kt`
- `app/src/main/java/com/example/scanner/PdfScannerViewModel.kt` *(contains redundant duplicate `CancellationException` catch block at lines 289–292)*
- `app/src/main/java/com/example/scanner/ScannerModels.kt`
- `app/src/main/java/com/example/scanner/ScannerPdfEngine.kt`
- `app/src/main/java/com/example/scanner/DocumentImageProcessor.kt`
- `app/src/main/java/com/example/scanner/DocumentEdgeDetector.kt`
- `app/src/main/java/com/example/scanner/PerspectiveTransformer.kt`
- `app/src/main/java/com/example/scanner/ScannerShareHelper.kt`
- `app/src/main/java/com/example/scanner/ui/ScannerCameraView.kt`
- `app/src/main/java/com/example/scanner/ui/PdfScannerScreen.kt`
- `app/src/main/java/com/example/ui/components/ToolChrome.kt`

### Tool Screen Files (All 17 Tools Verified on Disk)
- `app/src/main/java/com/example/screens/CompressPdfScreen.kt`
- `app/src/main/java/com/example/screens/PdfToPngScreen.kt`
- `app/src/main/java/com/example/screens/PdfToWordScreen.kt`
- `app/src/main/java/com/example/screens/MergePdfScreen.kt`
- `app/src/main/java/com/example/screens/PdfToTextScreen.kt`
- `app/src/main/java/com/example/screens/SplitPdfScreen.kt`
- `app/src/main/java/com/example/screens/ProtectPdfScreen.kt`
- `app/src/main/java/com/example/screens/AddWatermarkScreen.kt`
- `app/src/main/java/com/example/screens/RearrangePdfScreen.kt`
- `app/src/main/java/com/example/screens/DeletePdfPagesScreen.kt`
- `app/src/main/java/com/example/screens/EditPdfScreen.kt`
- `app/src/main/java/com/example/screens/SignPdfScreen.kt`
- `app/src/main/java/com/example/screens/ImagesToPdfScreen.kt`
- `app/src/main/java/com/example/scanner/ui/PdfScannerScreen.kt`
- `app/src/main/java/com/example/screens/UnlockPdfScreen.kt`
- `app/src/main/java/com/example/screens/AddPageNumScreen.kt`
- `app/src/main/java/com/example/screens/TextToPdfScreen.kt`

### Documentation Added/Updated After Phase 2 Code Changes
- `PHASE_2_STABILIZATION_COMPLETION_REPORT.md` (this report)
- `CHANGELOG.md` (added Phase 2 stabilization summary under `## [Unreleased]`)

---

## 4. Password Handling & Sensitive-State Improvements

- **No `SavedInstanceState` Persistence of Secrets:**
  - `UnlockPdfScreen.kt` stores `password` and `isPasswordVisible` in `remember` (never `rememberSaveable`), wiping them to `""` / `false` when selecting a new file or finishing an unlock pass. Verified by `protectPdfScreen_doesNotPersistPlaintextPasswordAcrossSavedInstanceStateRestore` in `Phase2StabilizationTest.kt` (also covering `ProtectPdfScreen.kt`).
  - `ProtectPdfScreen.kt` keeps `password`, `confirmPassword`, `isPasswordVisible`, and `validationError` in transient `remember`, wipes inputs after encryption completes, and enforces non-blank matching via `validateProtectPasswords`.
- **256-bit AES Encryption & Safe Failure Classification:**
  - `PdfUtils.kt` applies `PdfWriter.ENCRYPTION_AES_256` when protecting PDFs.
  - `UnlockPdfScreen.kt` uses `classifyUnlockFailure` to distinguish `BadPasswordException` / `SecurityException` (inline field error) from malformed/corrupted PDF errors (Stage 5 error card).
- **Removal of Static `unethicalreading` Bypass:**
  - Verified across `app/src/main/` that `PdfReader.unethicalreading = true` has zero occurrences. `compressPdf` and `addWatermarkToPdf` throw `BadPasswordException` on password-protected documents without mutating global iTextG state (tested by `pdfUtils_rejectsEncryptedPdfWithoutMutatingStaticUnethicalReadingFlag`).
- **Redacted Logging & Backup Exclusion:**
  - `AppLogger.kt` wraps `android.util.Log` (`0` `println(` calls in `app/src/main/`). Password flows log only exception class names (`${e.javaClass.simpleName}`), never passwords, file paths, or contents.
  - `AndroidManifest.xml` preserves `android:allowBackup="false"` alongside `data_extraction_rules.xml` and `backup_rules.xml`.

---

## 5. Compose Lifecycle, Coroutine & Configuration-Change Improvements

- **Activity-Scoped Session Retention (`ToolSessionViewModel.kt`):**
  - Retains `artifactStates`, `textStates`, `bitmapStates`, and `strokeStates` across configuration changes and composition remounts, avoiding `TransactionTooLargeException` from oversized `Bundle` entries (`PdfToTextScreen.kt`, `TextToPdfScreen.kt`, `SignPdfScreen.kt`, `EditPdfScreen.kt`).
  - `MainActivity.kt` invokes `toolSessionViewModel.clearTool(current)` when closing an active tool via `closeActiveTool`, isolating cleanup solely to the closed tool (`toolSessionViewModel_survivesRemountAndClearsOnlyTargetTool`).
  - `ToolSessionViewModel.onCleared()` recycles retained bitmaps and disposes session scratch state.
- **Edit & Sign State Hardening:**
  - `SignPdfScreen.kt` moves `persistedDrawPaths` (`rememberToolStrokesState`) and `uploadedSignatureBitmap` (`rememberToolBitmapState`) into `ToolSessionViewModel`, removes premature `DisposableEffect` bitmap recycling, and loads uploaded signature images via bounded EXIF-normalized `ImageUtils.decodeNormalizedBitmap(context, uri, 800)`.
  - `EditPdfScreen.kt` pairs `EditPdfAnnotationViewModel` with `rememberToolScratchArtifactState("edit_pdf")` and resets `annotationState.clearAll()` and `clearTransientGesture()` on exit.
- **Background Dispatcher Discipline:**
  - Startup scratch purge in `MainActivity.kt:90–92` executes on `lifecycleScope.launch(Dispatchers.IO)`.
  - Scratch inspection/cleanup in `ToolsFilesSettingsScreens.kt`, SAF export in `ToolChrome.kt`, and scanner imports/processing in `PdfScannerViewModel.kt` execute off the main thread.
  - Cancellation propagation (`CancellationException`) is respected in scanner coroutines.

---

## 6. SAF Export Reliability & Scratch-File Lifecycle Improvements

- **UUID-Isolated Scratch Directories (`ScratchFileManager.kt` & `ScratchArtifactState.kt`):**
  - Every processing run writes into an isolated `cacheDir/flipp_scratch_v1/operation-<uuid>/` directory with symlink-safe deletion.
- **Durable Multi-Export Behavior (`ScratchArtifact.copyTo` & `saveScratchArtifactToUri`):**
  - `ScratchArtifact.copyTo(context, destination)` checks that the underlying scratch file still exists and is non-empty, verifies a non-null `OutputStream`, flushes written bytes, and asserts `copied > 0L`.
  - `ToolChrome.kt`'s `saveScratchArtifactToUri` runs on `Dispatchers.IO`, leaves the scratch artifact intact so users can invoke Save/Share repeatedly without re-running the tool, gracefully ignores SAF cancellation (`destinationUri == null`), routes expired/missing files to `onMissingArtifact`, and surfaces I/O errors cleanly.
  - Verified by `saveScratchArtifactToUri_supportsRepeatedExportsAndHandlesMissingOrNullSaf`.
- **Hardened Sharing & View Intents (`ToolChrome.kt` & `ToolsFilesSettingsScreens.kt`):**
  - `shareScratchArtifact` uses `FileProvider` (`exported="false"`, `grantUriPermissions="true"`), attaches `ClipData.newUri`, grants `FLAG_GRANT_READ_URI_PERMISSION`, and conditionally adds `Intent.FLAG_ACTIVITY_NEW_TASK` when `context !is Activity`.

---

## 7. Bitmap/PDF Memory Bounds & Resource Management

- **Bounded Decoding & Matrix Scaling (`PdfUtils.kt`, `ImageUtils.kt`, `UiComponents.kt`):**
  - `PdfUtils.kt` caps PDF rendering at `MAX_RENDER_EDGE = 4096` and embedded image scaling at `MAX_IMAGE_EMBED_EDGE = 2400`, using `Canvas.drawBitmap` with `Matrix` rather than allocating intermediate `Bitmap.createScaledBitmap` copies.
  - `ImageUtils.kt` enforces `MAX_WATERMARK_OUTPUT_EDGE = 2400`, normalizes EXIF orientation via `decodeNormalizedBitmap`, uses `BitmapFactory.Options.inJustDecodeBounds = true` + `inSampleSize`, accepts explicit `outputFormat: Bitmap.CompressFormat?`, flushes buffered output, verifies encoding return value, and recycles transient bitmaps in `finally`.
  - `UiComponents.kt` bounds page previews and thumbnails (`loadPdfThumbnails` at `480px`, `loadPdfPageBitmap` at `1600px`, `loadImageThumbnail` at `256px`) and recycles already-decoded thumbnails if a batch fails midway (`uiComponents_thumbnailHelpersBoundImagesAndHandleInvalidInputsSafely`).
  - `ToolsFilesSettingsScreens.kt` guards `SessionFileCard` thumbnail rendering with `!isRecycled && width > 0 && height > 0`.
- **Resource Closure, Compression, and Sanitization (`PdfUtils.kt`):**
  - Uses `.use {}` / `try-finally` around `InputStream`, `OutputStream`, `ParcelFileDescriptor`, `PdfRenderer`, `PdfReader`, `PdfStamper`, and `PdfCopy` (calling `copy.freeReader(reader)`).
  - Sets `zipOut.setLevel(Deflater.NO_COMPRESSION)` when archiving pre-compressed PNG images.
  - Strips invalid XML control characters in `escapeAndSanitizeXml` for `.docx` export (`pdfUtils_convertPdfToWordDocxSanitizesXmlControlCharsAndSignPdfRejectsRecycledBitmap`).
  - Rejects recycled bitmaps cleanly in `signPdf` and `stampOverlayOnPdfPage`.

---

## 8. Scanner CameraX Lifecycle & Permission Handling

- **Permission & Camera Provider Lifecycle (`ScannerCameraView.kt`):**
  - Observes `Lifecycle.Event.ON_RESUME` to re-check `Manifest.permission.CAMERA` if settings changed while backgrounded.
  - Cleanly unbinds `ProcessCameraProvider`, marks `isDisposed`, and shuts down `analysisExecutor` on disposal.
- **ViewModel, Capture Validation, and Bounded Image Processing (`PdfScannerViewModel.kt`, `PdfScannerScreen.kt`, Scanner Engine):**
  - `createCameraCaptureFile` prepares scratch capture targets; `onCameraPhotoCaptured` deletes 0-byte/empty files and surfaces a readable error (`emptyCameraCaptureFileIsDeletedAndReportsReadableError`).
  - `thumbnailJobs` cancels superseded thumbnail generation jobs during rapid edits or page deletion; deleted/reset page bitmaps are recycled; `onCleared()` invokes `resetSession()` and disposes scratch directories (`viewModelClearDisposesScratchDirectoryAndExportSurvivesRepeatedSaves`).
  - `PdfScannerScreen.kt` preserves `pendingSaveFilePath` across SAF `CreateDocument` launches via `rememberSaveable`.
  - `DocumentImageProcessor.kt`, `DocumentEdgeDetector.kt`, and `PerspectiveTransformer.kt` enforce strict dimension ceilings (`PREVIEW_MAX_DIMENSION = 960`, `THUMBNAIL_MAX_DIMENSION = 320`, `EXPORT_MAX_DIMENSION = 2200`, `ANALYSIS_MAX_DIM = 144`), EXIF normalization, homography perspective correction, and `.recycle()` in `finally`.

---

## 9. Regression Coverage Across All 17 Application Tools

| # | Tool Name | Screen / Catalog Key | Stabilization & Test Coverage Mapped |
|---|---|---|---|
| 1 | Compress PDF | `compress_pdf` (`CompressPdfScreen.kt`) | Shared SAF/scratch (`ToolChrome`/`ToolSessionViewModel`), no `unethicalreading` bypass on encrypted PDFs (`Phase2StabilizationTest`), `FeatureScreensParityTest` |
| 2 | PDF to Images | `pdf_png` (`PdfToPngScreen.kt`) | Bounded `4096px` render + `Deflater.NO_COMPRESSION` ZIP (`PdfUtils.kt`), `PdfUtilsConvertPdfToPngZipTest`, `FeatureScreensParityTest` |
| 3 | PDF to Word | `pdf_word` (`PdfToWordScreen.kt`) | XML control-char stripping in `escapeAndSanitizeXml` (`Phase2StabilizationTest`), SAF scratch export, `FeatureScreensParityTest` |
| 4 | Merge PDFs | `merge_pdf` (`MergePdfScreen.kt`) | `PdfCopy.freeReader(reader)` resource cleanup (`PdfUtils.kt`), `PdfUtilsMergeTest`, `FeatureScreensParityTest` |
| 5 | PDF to Text | `pdf_text` (`PdfToTextScreen.kt`) | Large extracted text stored in `ToolSessionViewModel` (`rememberToolTextState`), `PdfUtilsExtractTextTest`, `FeatureScreensParityTest` |
| 6 | Split PDF | `split_pdf` (`SplitPdfScreen.kt`) | Range validation & stream cleanup (`PdfUtils.kt`), `PdfUtilsSplitTest`, `FeatureScreensParityTest` |
| 7 | Protect PDF | `protect_pdf` (`ProtectPdfScreen.kt`) | Transient `remember` passwords, `validateProtectPasswords`, AES-256 (`Phase2StabilizationTest`, `ProtectPdfValidationTest`, `PdfUtilsProtectTest`) |
| 8 | Add Watermark | `add_watermark` (`AddWatermarkScreen.kt`) | `2400px` bound, `ImageUtils` EXIF/JPEG watermark normalization, no `unethicalreading` (`Phase2StabilizationTest`, `ImageUtilsTest`, `PdfUtilsAnnotationsTest`) |
| 9 | Rearrange PDF | `rearrange_pdf` (`RearrangePdfScreen.kt`) | Bounded `480px` thumbnails (`UiComponents.kt`, `Phase2StabilizationTest`), SAF scratch lifecycle, `FeatureScreensParityTest` |
| 10 | Delete Pages | `delete_pdf` (`DeletePdfPagesScreen.kt`) | Bounded thumbnails + reader/stream cleanup, `FeatureScreensParityTest` |
| 11 | Edit PDF | `edit_pdf` (`EditPdfScreen.kt`) | `EditPdfAnnotationViewModel` + `rememberToolScratchArtifactState("edit_pdf")` + cleanup on exit, `EditPdfAnnotationGeometryTest`, `EditPdfDragRegressionTest` |
| 12 | Sign PDF | `sign_pdf` (`SignPdfScreen.kt`) | `ToolSessionViewModel` stroke/bitmap retention, bounded EXIF-normalized signature decode, recycled-bitmap rejection (`Phase2StabilizationTest`) |
| 13 | Images to PDF | `image_pdf` (`ImagesToPdfScreen.kt`) | `MAX_IMAGE_EMBED_EDGE = 2400` + EXIF normalization (`PdfUtils.kt`, `ImageUtils.kt`), `PdfUtilsCombineImagesTest`, `FeatureScreensParityTest` |
| 14 | PDF Scanner | `pdf_scanner` (`PdfScannerScreen.kt`, `PdfScannerViewModel.kt`) | CameraX lifecycle/resume permission refresh, 0-byte capture cleanup, bounded warp/export, `ScannerPhase2StabilizationTest`, `PdfScannerViewModelAndUiTest`, `DocumentEdgeAndPerspectiveTest`, `DocumentImageProcessorAndPdfEngineTest` |
| 15 | Unlock PDF | `unlock_pdf` (`UnlockPdfScreen.kt`) | Transient `remember` password, `classifyUnlockFailure`, redacted logging (`UnlockPdfValidationTest`, `PdfUtilsUnlockTest`, `FeatureScreensParityTest`) |
| 16 | Add Page Numbers | `add_page_num` (`AddPageNumScreen.kt`) | `PdfStamper` resource closure (`PdfUtils.kt`), `PdfUtilsAddPageNumbersTest`, `FeatureScreensParityTest` |
| 17 | Text to PDF | `text_pdf` (`TextToPdfScreen.kt`) | Large editor text held in `ToolSessionViewModel` (`Phase2StabilizationTest`), `PdfUtilsTextToPdfTest`, `FeatureScreensParityTest` |

---

## 10. Tests Added or Modified (Exact Test Names)

Total test files on disk: **38** (`244` `@Test` methods across `app/src/test/java/com/example/` and `app/src/test/java/com/example/scanner/`).

### New Phase 2 Stabilization Test Files (`@Config(sdk = [34])`, JUnit 4 + Robolectric)

1. **`app/src/test/java/com/example/Phase2StabilizationTest.kt`** (`8` `@Test` methods):
   - `toolSessionViewModel_survivesRemountAndClearsOnlyTargetTool`
   - `saveScratchArtifactToUri_supportsRepeatedExportsAndHandlesMissingOrNullSaf`
   - `protectPdfScreen_doesNotPersistPlaintextPasswordAcrossSavedInstanceStateRestore`
   - `textToPdfScreen_preservesTextViaViewModelWithoutSavedInstanceStateSerialization`
   - `pdfUtils_rejectsEncryptedPdfWithoutMutatingStaticUnethicalReadingFlag`
   - `pdfUtils_convertPdfToWordDocxSanitizesXmlControlCharsAndSignPdfRejectsRecycledBitmap`
   - `imageUtils_normalizesExifRotationBoundsLargeImagesAndRespectsOutputFormat`
   - `uiComponents_thumbnailHelpersBoundImagesAndHandleInvalidInputsSafely`

2. **`app/src/test/java/com/example/scanner/ScannerPhase2StabilizationTest.kt`** (`2` `@Test` methods):
   - `emptyCameraCaptureFileIsDeletedAndReportsReadableError`
   - `viewModelClearDisposesScratchDirectoryAndExportSurvivesRepeatedSaves`

> **Note:** Because `.git` history is unavailable, minor edits to pre-existing test files cannot be isolated via `git diff`; however, no pre-existing suite (`AndroidManifestTest`, `ImageUtilsTest`, `ProtectPdfValidationTest`, `UnlockPdfValidationTest`, `ScratchArtifactStateTest`, `ScratchFileManagerTest`, `PdfUtils*Test`, `PdfScannerViewModelAndUiTest`, `VisualRoborazziScreenshotTest`, etc.) was deleted or disabled.

---

## 11. Exact Verification Commands & Results

### Current On-Disk Snapshot Verification
- **Command:**
  ```bash
  ./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --no-daemon
  ```
- **Result:** **FAILED** at `:app:compileDebugKotlin`.
- **Exact Compiler Errors:**
  - `e: file:///app/applet/app/src/main/java/com/example/MainActivity.kt:54:27 Conflicting import: imported name 'Dispatchers' is ambiguous.`
  - `e: file:///app/applet/app/src/main/java/com/example/MainActivity.kt:56:27 Conflicting import: imported name 'Dispatchers' is ambiguous.`
- **Cause:** External post-edit merge left duplicated imports at `MainActivity.kt:47–57` (`androidx.lifecycle.lifecycleScope`, `androidx.lifecycle.viewmodel.compose.viewModel`, `kotlinx.coroutines.Dispatchers`, `kotlinx.coroutines.launch`).

### Manifest & Offline Verification Commands (Current Snapshot)
- **Command:**
  ```bash
  grep -rn "INTERNET\|ACCESS_NETWORK_STATE" app/src/main/AndroidManifest.xml app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml
  ```
- **Result:** Exit code `1` (zero matches).

### Historical Pre-External-Edit Run (Superseded — Not Current Snapshot)
- Prior to the external edits to `MainActivity.kt` and `PdfScannerViewModel.kt`, `./gradlew :app:testDebugUnitTest --no-daemon` (`38` test suites, `244` tests, `0` failures, `0` errors, `0` skipped) and `./gradlew :app:assembleDebug :app:lintDebug --no-daemon` (`BUILD SUCCESSFUL`; `lint-results-debug.xml`: `60` warnings, `0` Fatal, `0` Error) passed. Those outputs are no longer present on disk and must be re-executed after fixing `MainActivity.kt`.

---

## 12. Unit/Robolectric Test Count, Failures, Skipped Tests & Exclusions

- **Test Methods Indexed on Disk:** `244` `@Test` methods across `38` test files (`Phase2StabilizationTest` = `8`, `ScannerPhase2StabilizationTest` = `2`, plus `36` existing suites including `14` Roborazzi visual tests in `VisualRoborazziScreenshotTest.kt`).
- **Current Snapshot Execution Status:** **Not executed to completion** (`:app:compileDebugKotlin` failed before test execution; `app/build/test-results/testDebugUnitTest/TEST-com.example.Phase2StabilizationTest.xml` does not exist on disk).
- **Exclusions / Suppressions:** None. `app/build.gradle.kts` (`lines 143–149`) configures JVM worker stability (`maxHeapSize = "1536m"`, `forkEvery = 6`, `maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 2)`) without excluding any test class or method.

---

## 13. Debug Build & Android Lint Results

- **Debug APK (`:app:assembleDebug`):** **FAILED** on the current snapshot at `:app:compileDebugKotlin` (`app/build/outputs/apk/debug/app-debug.apk` is `MISSING` on disk).
- **Android Lint (`:app:lintDebug`):** **Not run** on the current snapshot because compilation failed (`app/build/reports/lint-results-debug.xml` is `MISSING` on disk).
- **Historical Context (Pre-External-Edit):** Earlier run prior to the `MainActivity.kt` conflict completed with `0` Fatal, `0` Error, and `60` warnings; cannot be claimed for the current snapshot until re-run.

---

## 14. Offline Architecture & Merged Manifest Permissions Confirmation

Verified directly in `app/src/main/AndroidManifest.xml` (43 lines) and the existing `app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml` (106 lines):
- **Package / SDK Metadata:** `com.aistudio.flipp.zkxqpv`, `minSdkVersion="26"`, `targetSdkVersion="36"`, `versionCode="1"`, `versionName="1.0.0-dev"`.
- **Network Permissions:** **Zero** (`android.permission.INTERNET` and `android.permission.ACCESS_NETWORK_STATE` are completely absent from both source and merged manifests; zero network libraries in `gradle/libs.versions.toml` / `app/build.gradle.kts`).
- **Declared Permissions in Merged Manifest:**
  - `android.permission.CAMERA` (paired with `<uses-feature android:name="android.hardware.camera" android:required="false" />`).
  - Auto-merged AndroidX dynamic-receiver protection permission: `com.aistudio.flipp.zkxqpv.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`.
- **Components & Storage Hygiene:**
  - `android:allowBackup="false"`, `android:extractNativeLibs="false"`, explicit `data_extraction_rules` and `full_backup_content`.
  - `androidx.core.content.FileProvider` (`android:exported="false"`, `android:grantUriPermissions="true"`).
  - Zero broad storage permissions (`READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `READ_MEDIA_*`); document selection and saving remain strictly SAF-based.

---

## 15. Remaining Limitations, Unresolved Defects & Risks

1. **Unresolved Compile Blocker (`MainActivity.kt:47–57`):** Duplicate `Dispatchers`, `launch`, `lifecycleScope`, and `viewModel` imports currently break Kotlin compilation and prevent generating debug APKs, running unit/Robolectric tests, or running Android Lint.
2. **Redundant Catch Clause (`PdfScannerViewModel.kt:289–292`):** Duplicate identical `catch (ce: CancellationException) { throw ce }` block remains in `importFromUris`.
3. **No Physical Hardware / Emulator Verification:** All tests are JVM/Robolectric (`@Config(sdk = [34])`); live CameraX hardware capture, system SAF picker IPC, and OEM file-manager `FileProvider` handoffs have not been exercised on a physical Android device or emulator in this environment.
4. **In-Memory Session Tradeoff:** Switching password fields to `remember` and moving large text/bitmap/stroke buffers into `ToolSessionViewModel` intentionally ensures secrets are never serialized to disk and avoids `TransactionTooLargeException`, at the cost that Android OS process kill clears active unsaved tool inputs and in-memory scratch references.
5. **Absent `.git` Metadata:** Without Git history in the workspace, exact line-by-line pre-Phase-2 vs Phase-2 diffs cannot be machine-audited here.

## Deferred to Phase 3 or Later

- **PDF Engine Licensing Migration (AGPLv3 → Permissive Hybrid Architecture):** Evaluating/migrating away from `com.itextpdf:itextg:5.5.10` and SpongyCastle `1.47.0.2` toward `PdfRenderer` + `PdfBox-Android` + Bouncy Castle + QPDF (or maintaining AGPL-3.0 open-source compliance per Phase 1).
- **Large-Scale Streaming / Native Raster Optimization:** Streaming multi-hundred-page PDF merge/split/OCR pipelines beyond Phase 2's bounded bitmap/canvas caps.
- **Physical Device & Instrumented Matrix Testing:** Running live CameraX, SAF provider, and low-RAM OEM device QA outside the Robolectric JVM container.
- **Lint Warning Cleanup (`60` historical non-fatal warnings):** Triage and resolution of non-blocking dependency version/icon/UI lint warnings outside Phase 2's stabilization scope.

---

## 16. Explicit Phase 2 Acceptance Checklist

- [x] Plaintext passwords removed from `rememberSaveable` across `ProtectPdfScreen.kt` and `UnlockPdfScreen.kt`, wiped after completion/file switch
- [x] `PdfReader.unethicalreading = true` completely absent from production sources
- [x] Sensitive data excluded from `AppLogger` output and backups (`android:allowBackup="false"`)
- [x] Activity-scoped `ToolSessionViewModel` implemented for session artifacts, large text buffers, bitmaps, and signature strokes
- [x] Heavy I/O and scratch directory cleanup offloaded to `Dispatchers.IO` / `Dispatchers.Default`
- [x] UUID-isolated scratch confinement, durable repeated SAF exports, null-URI cancellation safety, and `FileProvider` `ClipData` / `FLAG_ACTIVITY_NEW_TASK` hardening implemented
- [x] Bounded bitmap/PDF decoding (`4096px` / `2400px` / thumbnails), EXIF normalization, `Canvas` + `Matrix` scaling, XML DOCX sanitization, and `.use {}` / `.recycle()` resource cleanup implemented
- [x] CameraX `ON_RESUME` permission refresh, provider/executor disposal, 0-byte capture deletion, and ViewModel cleanup implemented
- [x] Offline architecture and zero-network manifest permissions verified (`INTERNET` and `ACCESS_NETWORK_STATE` absent)
- [x] Phase 2 Robolectric tests (`Phase2StabilizationTest` — 8 tests; `ScannerPhase2StabilizationTest` — 2 tests) present on disk covering all core invariants
- [ ] **BLOCKED:** Remove duplicate imports in `MainActivity.kt:47–57` (and redundant catch block in `PdfScannerViewModel.kt:289–292`) and re-run `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --no-daemon` cleanly on the current snapshot

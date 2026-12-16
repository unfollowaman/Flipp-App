# Flipp — Independent Validation & Finding Triage of `Play Store norms.md`

**Validation Date:** December 15, 2026  
**Audited Target:** Flipp Android (`applicationId = "com.aistudio.flipp.zkxqpv"`, namespace `com.example`, `minSdk = 26`, `targetSdk = 36`, `compileSdk = 36.1`, `versionCode = 1`, `versionName = "1.0.0-dev"`)  
**Source Audit Validated:** `release-audit/Play Store norms.md` (lines 1–490; `FND-001` through `FND-027` + unnumbered observations)  
**Mode:** Strictly Read-Only Validation & Planning (zero source, XML, Gradle, manifest, dependency, test, asset, or prior audit files modified)

---

## 1. Executive Summary

### 1.1 Overall Accuracy Assessment of `Play Store norms.md`

`Play Store norms.md` is **technically thorough on source-level bugs and privacy strengths**, accurately spotting real contradictions in `store-assets/` (`CAMERA` permission denied in `privacy-policy.html`, `"16 tools"` vs 17 tools in `full-description.txt`, zero Play preview screenshots), the AGPLv3 dependency (`itextg:5.5.10`), and legitimate runtime/state/accessibility defects (`UnlockPdfScreen` `rememberSaveable`, `TransactionTooLargeException` exposure on `PdfToText`/`TextToPdf`, IO-thread state updates, global `PdfReader.unethicalreading = true`, missing `try-finally` blocks, `SignPdfScreen` coordinate letterboxing + `inSampleSize = 8`, `ScannerCameraView` permission refresh gap, `PdfScannerViewModel` bitmap `.recycle()` race, and sub-48dp sliders/swatches).

However, `Play Store norms.md` suffers from **five systematic overstatements / classification errors** that distort release prioritization:

1. **Batch Test Timeout Misdiagnosed as App Regression (`FND-005`):** Running 6 heavy Robolectric Compose classes together in Batch 2 exhausted the constrained cloud container CPU/deadline (`5m 59.995s`), producing `AppNotIdleException`. Re-running `EditPdfDragRegressionTest`, **all 16 tests** in `FeatureScreensParityTest`, `StitchAccessibilityAuditTest`, `PdfUtilsAnnotationsTest`, `EditPdfAnnotationGeometryTest`, and `ScratchArtifactStateTest` directly today **PASSED 100%** (in 13–14s). There is **no** broken `AppNotIdleException` defect in those screens.
2. **R8 "Zero Keep Rules = Blocker" Overstated (`FND-005`):** While `app/proguard-rules.pro` lacks explicit `com.itextpdf.**` / `org.spongycastle.**` rules and R8-minified runtime execution on ART remains genuinely **unverified**, prior verification (`release-audit/POST_REMEDIATION_VERIFICATION.md:63,185,202`) already confirmed `:app:minifyReleaseWithR8` **passes with zero missing-class warnings**, zero `-dontwarn` suppressions hide missing classes, and `mapping.txt` retains `PdfEncryption`, 1,442 `org.spongycastle` entries, and 7,967 `com.itextpdf` entries.
3. **Legal/IP Risk Conflated With Automated Play Upload Gates (`FND-001`):** Google Play Console does **not** scan APK/AAB files for missing root `LICENSE` files or AGPLv3 compliance at upload time. `FND-001` is a **severe Legal / Intellectual Property / DMCA takedown risk** (and its `"Flipp is open source so you can verify every line of code"` string at `ToolsFilesSettingsScreens.kt:1018` triggers **Play Deceptive/Misleading Claims** policy), rather than an automated binary-upload rejection gate—and `CVE-2017-9096` / SpongyCastle CVE risk is materially reduced (though not zero) because Flipp has zero `INTERNET` permission.
4. **UI Accessibility Quality Issues Labeled as Play Store Blockers (`FND-019`):** `36.dp` sliders and `40.dp`/`44.dp` swatches violate Android Accessibility / WCAG 2.1 AA engineering guidelines and will be flagged by Accessibility Scanner, but Google Play's **Accessibility API Policy** governs `AccessibilityService` usage (`isAccessibilityTool`), not UI slider heights in a document converter.
5. **Minor Source Over-Broadness Caught During Line Inspection:** Page color swatches in `PageAnnotateView.kt:369` actually wrap circles inside a compliant `48.dp` `Box` (`EditPdfScreen.kt:1094` `40.dp` and `SignPdfScreen.kt:736` `44.dp` are the real sub-48dp chips); `ImagesToPdfScreen.kt:173` properly dispatches progress via `Dispatchers.Main` (only `PdfToPngScreen`, `MergePdfScreen`, and `PdfToTextScreen` mutate state on `Dispatchers.IO`).

### 1.2 Decision Summary

- **True Mandatory Google Play Submission Blockers (Category A):** `FND-002` (Privacy Policy denies `CAMERA` permission + no live HTTPS URL + no in-app link), `FND-003` (Store description omits **PDF Scanner** explaining `CAMERA`, miscounts 16 vs 17 tools, omits PDF watermarking), `FND-004` (0 Play phone screenshots exist), plus **in-app misleading claim sub-issue of `FND-001`** (`ToolsFilesSettingsScreens.kt:1018` unverified `"Flipp is open source"` claim) and **Play Console non-code prerequisites** (`UNN-007`: upload keystore / CI release tag, Data Safety, IARC Content Rating, Ads declaration, and 12-tester/14-day closed testing if personal developer account).
- **Legal / Licensing Blocker Requiring Owner Decision (Category C):** `FND-001` (`com.itextpdf:itextg:5.5.10` GNU AGPLv3 obligations & `scprov-jdk15on:1.47.0.2`).
- **Pre-Launch Stability / Security Fixes Strongly Recommended (Category D):** `FND-006`, `FND-009`, `FND-010`, `FND-011`, `FND-012`, `FND-014`, `FND-015`, `FND-016`, `FND-017`, `FND-018`, `FND-021`.
- **Final Release Verdict:** **`BLOCKED — Actual mandatory submission blockers remain.`**

---

## 2. Audit Scope & Validation Methodology

All checks below were executed strictly read-only on December 15, 2026:

1. **Audit & Prior Remediation Docs:** Inspected all lines of `release-audit/Play Store norms.md` (1–490), `release-audit/CRYPTO_REMEDIATION.md` (1–193), `release-audit/POST_REMEDIATION_VERIFICATION.md` (1–300), `release-audit/EDIT_PDF_REMEDIATION.md` (1–67), `release-audit/STORE_ASSETS_REMEDIATION.md` (1–106), and `release-audit/TEMP_FILE_CLEANUP_REMEDIATION.md` (1–85).
2. **Build, Manifest, CI, Store Assets & Resources:** Verified `.github/workflows/release.yml` (1–191), `gradle/libs.versions.toml` (1–65), `app/build.gradle.kts` (1–147), `app/proguard-rules.pro` (1–18), `app/src/main/AndroidManifest.xml` (1–43), `res/values/{themes,strings,colors}.xml`, `res/xml/{file_paths,backup_rules,data_extraction_rules}.xml`, `res/mipmap-anydpi-v26/ic_launcher*.xml`, `store-assets/{privacy-policy.html,full-description.txt,short-description.txt,play-store-icon-512.png,feature-graphic-1024x500.png}`, and `app/src/androidTest/java/com/example/ExampleInstrumentedTest.kt`.
3. **Production Kotlin Sources Verified Line-by-Line:** `MainActivity.kt`, `AppLogger.kt`, `ScratchFileManager.kt`, `ScratchArtifactState.kt`, `PdfUtils.kt`, `ImageUtils.kt`, `UiComponents.kt`, `FlippToolCatalog.kt`, `ToolsFilesSettingsScreens.kt`, `ToolChrome.kt`, `UnlockPdfScreen.kt`, `ProtectPdfScreen.kt`, `PdfToPngScreen.kt`, `ImagesToPdfScreen.kt`, `MergePdfScreen.kt`, `SplitPdfScreen.kt`, `RearrangePdfScreen.kt`, `DeletePdfPagesScreen.kt`, `AddWatermarkScreen.kt`, `AddPageNumScreen.kt`, `CompressPdfScreen.kt`, `PdfToWordScreen.kt`, `PdfToTextScreen.kt`, `TextToPdfScreen.kt`, `EditPdfScreen.kt`, `SignPdfScreen.kt`, and scanner sources (`PdfScannerScreen.kt`, `PdfScannerViewModel.kt`, `ScannerCameraView.kt`, `DocumentReviewView.kt`, `PageEditView.kt`, `PageAnnotateView.kt`, `ScannerExportView.kt`, `ScannerPdfEngine.kt`, `ScannerShareHelper.kt`).
4. **Cross-Codebase Static Searches (`grep`):** Searched all production Kotlin files for `unethicalreading`, `Class.forName`, `getResourceAsStream`, `rememberInfiniteTransition`, `animateFloat`, `EXTRA_IS_SENSITIVE`, `password.toByteArray`, `progressVal =`, `progressLabel =`, and `.sp`.
5. **Isolated Gradle Robolectric / Compose Verification (Read-Only):**
   - `./gradlew :app:testDebugUnitTest --tests "com.example.EditPdfDragRegressionTest"` — **BUILD SUCCESSFUL**
   - `./gradlew :app:testDebugUnitTest --tests "com.example.FeatureScreensParityTest"` — **BUILD SUCCESSFUL in 14s** (all 16 screen tests passed)
   - `./gradlew :app:testDebugUnitTest --tests "com.example.PdfUtilsAnnotationsTest" --tests "com.example.EditPdfAnnotationGeometryTest" --tests "com.example.ScratchArtifactStateTest" --tests "com.example.StitchAccessibilityAuditTest"` — **BUILD SUCCESSFUL in 13s**
6. **External Policy & Dependency Research:** Queried current official Google Play Developer Policy, Play Console Help, Android Target API / 16 KB guidance, `com.itextpdf:itextg` AGPLv3 rules, `com.tom-roush:pdfbox-android` (Apache 2.0), and `com.github.librepdf:openpdf` (LGPL 2.1 / MPL 2.0).

**Known Environment Constraints:** No emulator, `adb` device, upload keystore (`my-upload-key.jks`), or `.git` directory exists in this container.

---

## 3. Complete Validation Inventory (`FND-001` through `FND-027` + Unnumbered Observations)

**Priority Scales Used Throughout This Report:**
- **Play Store Priority:** `BLOCKER` (prevents submission or triggers near-certain review rejection) | `HIGH` (strong rejection/enforcement/policy risk) | `MEDIUM` (review query, quality warning, or listing friction) | `LOW` (cosmetic/minor Play Console quality note) | `NONE` (internal engineering/architecture only; not a Play Store gate)
- **Engineering Priority:** `P0` (release-halting legal/security/build issue) | `P1` (crash, data/security leak, or broken core UX) | `P2` (correctness edge case, accessibility defect, or medium-risk UX issue) | `P3` (code hygiene, lint cleanup, or minor polish)
- **Categories:** **A** = Actual Play Store Submission Blockers | **B** = Policy Rejection Risks | **C** = Legal & Licensing Risks | **D** = Production Stability & Security Defects | **E** = Compatibility & Accessibility Improvements | **F** = Store Listing & Release Preparation | **G** = Optional / Cosmetic Improvements

| ID | Original Claim (`Play Store norms.md`) | Exact File / Line Evidence | Validation Status | Verified Cause / Calibration Note | Play Priority | Eng Priority | Cat |
|---|---|---|---|---|---|---|---|
| `FND-001` | `itextg:5.5.10` AGPLv3 copyleft + `spongycastle:1.47.0.2`, absent `LICENSE`/notices, false `"Flipp is open source"` claim, `CVE-2017-9096` (rated Play P0 Blocker) | `gradle/libs.versions.toml:20-21,52-54`; `app/build.gradle.kts:117-119`; `ToolsFilesSettingsScreens.kt:1018` | **PARTIALLY CONFIRMED** | **Legal/IP & Deceptive claim CONFIRMED**; Play upload blocker framing **OVERSTATED** (Play Console doesn't inspect `LICENSE` at upload, though AGPLv3 §6 creates IP/DMCA takedown risk and line 1018 `"Flipp is open source"` with no source URL risks Deceptive Claims rejection); `CVE-2017-9096` offline SSRF inapplicable, local XFA/XXE parser risk remains. | `HIGH` (line 1018 claim) / `MEDIUM`–`HIGH` (AGPLv3 IP risk) | `P0` | **C** (plus **B** for line 1018) |
| `FND-002` | Privacy Policy falsely claims manifest requests `"no permissions"` (contradicts `CAMERA`), local-only HTML, no HTTPS URL, no Settings link | `store-assets/privacy-policy.html:29`; `AndroidManifest.xml:5-8`; `ToolsFilesSettingsScreens.kt:800-1022` | **CONFIRMED** | True Play Console submission & User Data Policy blocker: manifest declares `CAMERA`, policy denies any permissions, URL is not hosted, and Settings has no policy link. | `BLOCKER` | `P0` | **A** |
| `FND-003` | `full-description.txt` states `"16 tools"`, omits **PDF Scanner** (leaving `CAMERA` unexplained), understates watermarking (`"to images"`) | `store-assets/full-description.txt:1,11`; `FlippToolCatalog.kt:39,189-198,254-260`; `AddWatermarkScreen.kt:174-308` | **CONFIRMED** | Exact catalog count is **17 tools** (`FlippToolCatalog.allTools`), `AddWatermarkScreen` supports PDF & images, and omitting PDF Scanner leaves `CAMERA` unexplained during review. | `BLOCKER` | `P0` | **A** |
| `FND-004` | `store-assets/` has zero Android phone/tablet preview screenshots | `store-assets/` (6 files only: icon, feature graphic + svg, short/full desc, privacy html) | **CONFIRMED** | Play Console physically blocks publishing without >= 2 phone screenshots (9:16 or 16:9 PNG/JPEG). | `BLOCKER` | `P0` | **A** |
| `FND-005` | `EditPdfDragRegressionTest` + 4 `FeatureScreensParityTest` tests fail with `AppNotIdleException`; zero R8 keep rules for `itextg`/`spongycastle`; missing upload keystore | `app/proguard-rules.pro:1-18`; `app/build.gradle.kts:58-84`; `EditPdfDragRegressionTest.kt`; `FeatureScreensParityTest.kt` | **PARTIALLY CONFIRMED** (`AppNotIdleException` = **NOT REPRODUCIBLE**) | **Test failures NOT REPRODUCIBLE:** isolated runs today passed 100% (`EditPdfDragRegressionTest` PASS, `FeatureScreensParityTest` 16/16 PASS in 14s) — Batch 2 failed due to cloud CPU timeout. **R8 build passes** (`minifyReleaseWithR8` 0 warnings), but ART runtime + upload keystore remain `UNVERIFIED`. | `LOW` (store) / `HIGH` (release CI/QA gate) | `P1` | **F** (keystore) / **D** (ART R8 unverified) |
| `FND-006` | `UnlockPdfScreen` stores plaintext PDF password in `rememberSaveable` (`Bundle`), unlike `ProtectPdfScreen` | `UnlockPdfScreen.kt:111` vs `ProtectPdfScreen.kt:125` | **CONFIRMED** | Plaintext password is serialized into Android `savedInstanceState` Binder transaction `Bundle` on pause/rotation. | `NONE` | `P1` | **D** |
| `FND-007` | `AppLogger` calls `Log.d/i/w/e` unconditionally in release builds; exception messages (e.g., `mergePdfs` `"File not found: $uri"`) can log SAF URIs | `AppLogger.kt:8-32`; `PdfUtils.kt:213` | **CONFIRMED** | Zero `INTERNET` prevents network exfiltration, so Play impact is nil; still poor MASVS-STORAGE hygiene if `logcat` captured via USB/bugreport. | `NONE` | `P3` | **G** |
| `FND-008` | `PdfToTextScreen` copies text to clipboard without `ClipDescription.EXTRA_IS_SENSITIVE` (Android 13+ API 33) | `PdfToTextScreen.kt:299-302` (exact clip call in `PdfToTextScreen.kt`) | **CONFIRMED** | Confirmed (`grep` shows zero `EXTRA_IS_SENSITIVE` usage); UX/privacy polish for Android 13+ clipboard preview redaction, not a Play rule. | `NONE` | `P3` | **G** |
| `FND-009` | `PdfToTextScreen.extractedText` and `TextToPdfScreen.textInput` stored in `rememberSaveable`, risking `TransactionTooLargeException` | `PdfToTextScreen.kt:71`; `TextToPdfScreen.kt:81` | **CONFIRMED** | Strings >= ~500 KB crash Activity state saving on rotation, split-screen, or backgrounding (`TransactionTooLargeException`). | `NONE` | `P1` | **D** |
| `FND-010` | Compose `MutableState` (`progressVal`/`progressLabel`) mutated directly on `Dispatchers.IO` | `PdfToPngScreen.kt:201-202`; `MergePdfScreen.kt:200-201`; `PdfToTextScreen.kt:163` (Note: `ImagesToPdfScreen.kt:173` DOES dispatch on Main) | **CONFIRMED** | Confirmed in `PdfToPngScreen`, `MergePdfScreen`, `PdfToTextScreen` (plus `temp* = null` in catch blocks is safe because those already wrapped in `withContext(Dispatchers.Main)`). | `NONE` | `P1` | **D** |
| `FND-011` | `MergePdfScreen` uses `remember` (wipes queue on rotation); `rememberScratchArtifactState` clears completed Stage 4 outputs on rotation; silent no-op if `scratchArtifact` null / `openOutputStream` null | `MergePdfScreen.kt:80-81`; `ScratchArtifactState.kt:61-67`; `PdfToPngScreen.kt:166`; `MergePdfScreen.kt:162`; `SplitPdfScreen.kt:176`; `ProtectPdfScreen.kt:204`; `AddWatermarkScreen.kt:212,235`; `SignPdfScreen.kt:295`; `PdfToTextScreen.kt:136-141` | **CONFIRMED** | Exact behavior verified: rotation at Stage 4 disposes scratch artifact via `DisposableEffect` forcing user back to Stage 2/1; `PdfToTextScreen` `openOutputStream(uri)?.use` shows `"Text file saved!"` even on null stream; `PdfToPngScreen`/`MergePdfScreen`/etc. do nothing when `uri != null && scratchArtifact == null`. | `NONE` | `P1` | **D** |
| `FND-012` | `ScannerCameraView` initializes `hasCameraPermission` once; no `ON_RESUME` observer after App Settings redirect | `ScannerCameraView.kt:118-139,147,726` | **CONFIRMED** | Verified zero `LifecycleEventObserver` for `ON_RESUME` around permission state; user returning from Settings after granting `CAMERA` stays blocked. | `LOW` | `P1` | **D** |
| `FND-013` | `ScannerCameraView` allocates camera capture temp file before `takePicture`, does not delete `outputFile` inside `onError` | `ScannerCameraView.kt:352-377` | **CONFIRMED** | Empty JPEG capture file remains inside active session directory until session clear or next launch sweep (`ScratchFileManager`). | `NONE` | `P2` | **D** |
| `FND-014` | `PdfUtils.compressPdf` mutates global static `PdfReader.unethicalreading = true` without reset and omits `try-finally` | `PdfUtils.kt:799-806` | **CONFIRMED** | Verified `grep`: line 799 sets `PdfReader.unethicalreading = true` with zero reset anywhere, altering owner-password enforcement app-wide in that process. | `NONE` | `P1` | **D** |
| `FND-015` | `PdfUtils` methods & `ScannerPdfEngine` omit `try-finally` cleanup around `PdfReader`/`PdfStamper`/`PdfCopy`/`Document`/`ZipOutputStream` & ignore `bitmap.compress` boolean | `PdfUtils.kt:191-193,375-376,420-421,451,516,586-620,694-715,731-749,765-783,800-805,820-862,950-964`; `ScannerPdfEngine.kt:279` | **CONFIRMED** | Verified every cited line: only `mergePdfs`, `protectPdf`, `unlockPdf`, `getPdfPageGeometry`, `stampAnnotationsOnPdfPages` use proper `try-finally`. | `NONE` | `P1` | **D** |
| `FND-016` | `combineImagesToPdf` loads raw image files via `readBytes()` into RAM (`Image.getInstance(bytes)`), and `ImageUtils.addWatermark` decodes full-res `baseBitmap` without bounds/EXIF + fails PNG check on SAF URIs | `PdfUtils.kt:164-165,458-460`; `ImageUtils.kt:28-33,151-155` | **CONFIRMED** | Multi-megabyte camera JPEGs risk `OutOfMemoryError` and rotated EXIF output; `baseImageUri.toString().lowercase().endsWith("png")` fails for opaque SAF `content://.../document/1234` PNG URIs, losing alpha into JPEG. | `NONE` | `P1` | **D** |
| `FND-017` | `SignPdfScreen` signature overlay maps to `BoxWithConstraints` `300.dp` container ignoring `ContentScale.Fit` letterboxing; `loadImageThumbnail` hardcodes `inSampleSize = 8`; `bmp.asImageBitmap()` lacks `!bmp.isRecycled` | `SignPdfScreen.kt:280,858-928`; `UiComponents.kt:2338-2350` | **CONFIRMED** | Signature preview coordinates drift vs `PdfUtils.signPdf`; `inSampleSize = 8` reduces a 240×80 PNG signature to 30×10 px; lacks EXIF handling & recycle guard. (`pointerInput(boxWidthPx, boxHeightPx)` itself does NOT break drag.) | `NONE` | `P1` | **D** |
| `FND-018` | `PdfScannerViewModel` calls `.recycle()` synchronously inside `_uiState.update` while `DocumentReviewView` lacks `!thumbnail.isRecycled` check | `PdfScannerViewModel.kt:558,889-944`; `DocumentReviewView.kt:313-321` | **CONFIRMED** | Classic Compose-vs-recycle crash race (`Canvas: trying to use a recycled bitmap`) on fast rotate/delete/discard actions. | `NONE` | `P1` | **D** |
| `FND-019` | Touch targets `< 48.dp` (`PageEditView`/`PageAnnotateView` 36dp `Slider`, `EditPdfScreen` 40dp swatches, `SignPdfScreen` color chips) + drag-only controls lack TalkBack/Switch-Access alternatives | `PageEditView.kt:594`; `PageAnnotateView.kt:416` (`:369` IS 48dp); `EditPdfScreen.kt:1094`; `SignPdfScreen.kt:736,906` | **PARTIALLY CONFIRMED** (Engineering **CONFIRMED**; Play policy framing **OVERSTATED**) | `PageEditView:594` (36dp), `PageAnnotateView:416` (36dp), `EditPdfScreen:1094` (40dp), `SignPdfScreen:736` (44dp) + drag-only overlays are genuine WCAG/Accessibility Scanner bugs. However, `PageAnnotateView:369` IS 48dp, and UI touch-target size is **not** a Google Play policy rejection trigger. | `LOW` | `P2` | **E** |
| `FND-020` | `analyzeFrameForEdges` allocates `ByteArray(buffer.remaining())` on every CameraX preview frame (~30fps) | `ScannerCameraView.kt:703-712` | **CONFIRMED** | Causes avoidable ~30fps GC churn on low-end API 26–30 hardware (not a Play blocker). | `NONE` | `P2` | **D** |
| `FND-021` | `BaseFont.WINANSI` in `textToPdf`, `addWatermarkToPdf`, and `stampAnnotationsOnPdfPages` drops/corrupts non-Latin Unicode scripts (Arabic, CJK, Cyrillic, accents/emoji) | `PdfUtils.kt:405,890,1025` | **CONFIRMED** | Confirmed (`BaseFont.HELVETICA`, `BaseFont.WINANSI` across all three methods; `334` in `addPageNumbers` is numeric only). Silently strips international user text. | `NONE` | `P1` | **D** |
| `FND-022` | `DeletePdfPagesScreen` renders non-lazy `Column` of 2-column rows for `1..totalPages` inside `verticalScroll` | `DeletePdfPagesScreen.kt:351-358` | **CONFIRMED** | Will lag/jank on 100+ page documents (note `SplitPdf` caps chip rendering at 60 pages, whereas `DeletePdfPagesScreen` has no cap and is non-lazy). | `NONE` | `P2` | **E** |
| `FND-023` | Text-input tool screens inside `StitchToolScaffold` omit explicit `.imePadding()` on `bottomBar` / sticky CTA | `UnlockPdfScreen`, `ProtectPdfScreen`, `SplitPdfScreen`, `AddPageNumScreen`, `AddWatermarkScreen`, `TextToPdfScreen`, `EditPdfScreen` | **UNVERIFIED** (Static **CONFIRMED**, runtime IME overlap **UNVERIFIED**) | Static observation confirmed (`ScannerExportView.kt:92` has `.imePadding()`, `ToolChrome.kt` relies on `Scaffold` defaults). Requires physical API 35/36 small-screen keyboard check. | `LOW` | `P2` | **E** |
| `FND-024` | Lint `RedundantLabel` warning on `MainActivity` | `AndroidManifest.xml:15,22` | **CONFIRMED** | `android:label="@string/app_name"` duplicated on `<application>` and `<activity>`; Lint warning only. | `NONE` | `P3` | **G** |
| `FND-025` | `ExampleInstrumentedTest` asserts `assertEquals("com.example", appContext.packageName)` while `applicationId` is `"com.aistudio.flipp.zkxqpv"` | `app/src/androidTest/java/com/example/ExampleInstrumentedTest.kt:20`; `app/build.gradle.kts:49` | **CONFIRMED** | Fails if `connectedAndroidTest` runs on real device/Firebase Test Lab (does not affect Play AAB upload). | `NONE` | `P3` | **G** |
| `FND-026` | Legacy `UiComponents.kt` (2,351 lines) + 7 unused colors in `colors.xml` remain in source tree | `UiComponents.kt:1-2270`; `res/values/colors.xml:3-9` | **CONFIRMED** | R8 removes dead Kotlin composables, though `colors.xml` generates 7 Lint `UnusedResources` warnings (`UseKtx` warnings also cluster there). | `NONE` | `P3` | **G** |
| `FND-027` | Adaptive launcher icons lack `<monochrome>` layer | `res/mipmap-anydpi-v26/ic_launcher.xml`, `ic_launcher_round.xml` | **CONFIRMED** | Generates 2 Lint `MonochromeLauncherIcon` warnings; optional Android 13+ themed icon polish. | `NONE` | `P3` | **G** |

#### Unnumbered Observations in `Play Store norms.md` (Also Validated)

| ID | Observation (`Play Store norms.md` Section) | Exact File / Line Evidence | Validation Status | Verified Notes | Play Priority | Eng Priority | Cat |
|---|---|---|---|---|---|---|---|
| `UNN-001` | Non-light window launch theme (`Theme.DeviceDefault.NoActionBar`) causes dark cold-start flash in System Dark Mode (Sec 7.1 #3) | `res/values/themes.xml:4` vs `#FAF8F2` Compose theme | **CONFIRMED** | Visual polish fix (`Theme.Material.Light.NoActionBar` + cream `windowBackground`), not a Play blocker. | `NONE` | `P3` | **E** |
| `UNN-002` | Files Hub stores raw SAF `Uri` values and sends them directly to external `ACTION_VIEW` / `ACTION_SEND` without re-grant persistence or `FileProvider` fallback (Sec 7.1 #2) | `ToolsFilesSettingsScreens.kt:565-586`; `MainActivity.kt:110` | **CONFIRMED** | Session-scoped `Uri` permissions (`OpenDocument`) may fail in external viewers (`SecurityException` -> catches to Toast) if provider enforces caller-only grant or across apps. | `NONE` | `P2` | **D** |
| `UNN-003` | `PdfUtils.addPageNumbers` calls `reader.getPageSize(i)` ignoring PDF `/Rotate` (unlike `addWatermarkToPdf`) (Sec 9 #17) | `PdfUtils.kt:353` vs `907` | **CONFIRMED** | Page numbers stamp at wrong edge on 90°/180°/270° rotated PDFs. | `NONE` | `P2` | **D** |
| `UNN-004` | `protectPdf` / `unlockPdf` call `password.toByteArray()` without explicit `Charsets.UTF_8` (Sec 6.5 & Sec 9 #14) | `PdfUtils.kt:305-306,667` | **CONFIRMED** | Android's default charset is UTF-8, so runtime behavior matches on Android, though explicit `Charsets.UTF_8` is cleaner across JVM test hosts. | `NONE` | `P3` | **G** |
| `UNN-005` | `RearrangePdfScreen` caps/loads up to 50 thumbnails eagerly (`maxPages = 50`); `SplitPdfScreen` `FlowRow`; `PdfToWord` `zipOut` missing `try-finally` (Sec 9 #4, #9, #10) | `RearrangePdfScreen.kt:155`; `SplitPdfScreen.kt:456-501`; `PdfUtils.kt:820-862` | **CONFIRMED** | Note `SplitPdfScreen:456` actually caps chip rendering at 60 pages (`coerceAtMost(60)`), preventing 200+ chip layout blowup; `RearrangePdf` eager 50-bitmap decode adds RAM pressure. | `NONE` | `P2` | **D** |
| `UNN-006` | Manual build defaults `versionCode = 1`, `versionName = "1.0.0-dev"` (Sec 12 #2) | `app/build.gradle.kts:19,38,52-53` | **CONFIRMED** | `.github/workflows/release.yml` overrides via `vX.Y.Z`, so manual local AAB builds must pass `-PversionCode` / `-PversionName` to avoid shipping `"-dev"`. | `LOW` | `P2` | **F** |
| `UNN-007` | External Play Console requirements: Data Safety, IARC Content Rating, Ads declaration, App Access, Closed Testing 12 testers / 14 days (post-Nov 2023 personal accounts), Tablet screenshots if `NavigationRail` used, upload keystore (`Sec 4, Sec 15`) | Play Console external state; `.github/workflows/release.yml`; `MainActivity.kt:166` | **UNVERIFIED** (Outside repo) | Mandatory Play Console launch workflow items; cannot be verified from Git/code alone. | `BLOCKER` (Console gating) | `P0` | **F** |

---

## 4. Detailed Validation of Critical & High Findings

### `FND-001` — `itextg:5.5.10` (GNU AGPLv3), `spongycastle:1.47.0.2`, Missing Disclosures & In-App `"Open Source"` Claim
- **Verified Code Facts:** `app/build.gradle.kts:117-119` bundles `com.itextpdf:itextg:5.5.10`, `com.madgag:scprov-jdk15on:1.47.0.2`, and `com.madgag:scpkix-jdk15on:1.47.0.2`. There is no root `LICENSE` or `THIRD_PARTY_LICENSES` file, and `ToolsFilesSettingsScreens.kt:1018` displays *"No ads, no analytics SDKs, and no accounts. Flipp is open source so you can verify every line of code."*
- **Calibration Against `Play Store norms.md`:**
  1. **Play Console vs Legal Enforcement:** Google Play does **not** run an automated AGPL license check on AAB upload. However, distributing an app embedding AGPLv3 software without either (a) a commercial iText license or (b) compliant AGPLv3 §6 corresponding source-code distribution exposes the publisher to copyright infringement claims and Play removal under Google Play's **Intellectual Property Policy**.
  2. **Misleading In-App Statement:** Independently of AGPLv3, shipping `ToolsFilesSettingsScreens.kt:1018` (`"Flipp is open source so you can verify every line of code"`) with zero source URL and zero license violates **Deceptive Behavior / Misleading Claims** standards.
  3. **CVE Calibration:** `CVE-2017-9096` (iText < 5.5.12 XXE) and legacy BouncyCastle 1.47 ASN.1 issues are real, **but** Flipp has zero `INTERNET` permission—preventing network SSRF or remote TLS attacks. Remaining exposure is local parsing of a maliciously crafted PDF/XFA document on-device.

### `FND-002` & `FND-003` & `FND-004` — Store Assets & Policy Disclosures (True Mandatory Play Blockers)
- **`FND-002` (`CONFIRMED` Blocker):** `store-assets/privacy-policy.html:29` literally says *"The app's source manifest requests no permissions"*, directly contradicting `AndroidManifest.xml:8` (`android.permission.CAMERA`). It is also only a local HTML file, lacks an HTTPS URL, is unlinked in `SettingsScreen`, and makes no mention of PDF Scanner camera capture. Under Google Play User Data Policy, any app requesting a dangerous/runtime permission (`CAMERA`) must have an active, valid HTTPS privacy policy URL in **both** Play Console and in-app (`SettingsScreen`), accurately explaining how camera data is handled locally.
- **`FND-003` (`CONFIRMED` Blocker):** `store-assets/full-description.txt:1,11` still reflects the pre-scanner 16-tool catalog (`"16 tools"`, `"Add text or image watermarks to images"`). `FlippToolCatalog.kt:254-260` ships **17 tools** including `pdfScanner` (`"PDF Scanner"`, lines 189–198), and `AddWatermarkScreen.kt:174-308` handles both PDFs and images. Leaving PDF Scanner out of the Play listing leaves the `CAMERA` permission unexplained to Play App Review, risking immediate **Metadata / Permissions policy rejection**.
- **`FND-004` (`CONFIRMED` Blocker):** `store-assets/` contains only `play-store-icon-512.png`, `feature-graphic-1024x500.png` (+ `.svg`), `short-description.txt`, `full-description.txt`, and `privacy-policy.html`. Zero Play Console screenshots exist (`/Web Screenshots/` holds HTML parity assets, not genuine Android captures). Play Console requires at least **2 phone screenshots** before publishing.

### `FND-005` — Compose Regression Tests & Release R8 Minification
- **What `Play Store norms.md` Claimed:** Batch 2 hit *"5 deterministic failures with `androidx.test.espresso.AppNotIdleException`"*, plus zero `proguard-rules.pro` rules for iTextG/SpongyCastle + missing keystore.
- **What Independent Verification Found:**
  - `EditPdfDragRegressionTest` (`draggingTextNoteContinuesUninterruptedAcrossMultipleSteps`) **PASSED**.
  - `FeatureScreensParityTest` (all **16** tests, including `mergePdfScreenRendersIdleStateCorrectly`, `pdfToTextScreenRendersIdleStateCorrectly`, `rearrangePdfScreenRendersIdleStateCorrectly`, `editPdfScreenRendersIdleStateCorrectly`) **PASSED** in 14s.
  - `StitchAccessibilityAuditTest`, `PdfUtilsAnnotationsTest`, `EditPdfAnnotationGeometryTest`, and `ScratchArtifactStateTest` **PASSED** in 13s.
  - Therefore, the Batch 2 `AppNotIdleException` was **container CPU starvation / 6-minute runner timeout**, NOT an app or test bug (`NOT REPRODUCIBLE`). Note also `.github/workflows/release.yml` runs `testDebugUnitTest` cleanly in standard GitHub runners, though `roborazzi` is commented out in `app/build.gradle.kts:4`.
  - For R8 (`app/build.gradle.kts:80-81`, `app/proguard-rules.pro:1-18`): `POST_REMEDIATION_VERIFICATION.md:63,185,202` already confirmed `:app:minifyReleaseWithR8` builds cleanly with **0 missing-class warnings** and retains `PdfEncryption`, 1,442 `org.spongycastle`, and 7,967 `com.itextpdf` classes/members. Nevertheless, Android ART runtime behavior (`Cipher.getInstance` / `Provider` lookup / iText font resources under `isShrinkResources = true`) has **never been run on a device**, keeping runtime R8 validation `UNVERIFIED`.

### `FND-006`, `FND-009`, `FND-010`, `FND-011`, `FND-014`–`FND-018`, `FND-021` — Confirmed High-Impact Engineering Defects
- **`FND-006` (`UnlockPdfScreen.kt:111`):** Verified `var password by rememberSaveable { mutableStateOf("") }` (unlike `ProtectPdfScreen.kt:125` `remember`). Serializes plaintext unlock passwords into OS `Bundle`.
- **`FND-009` (`PdfToTextScreen.kt:71`, `TextToPdfScreen.kt:81`):** Both store arbitrarily large document strings inside `rememberSaveable`, guaranteed to trigger `TransactionTooLargeException` on rotation/split-screen with large documents.
- **`FND-010` (`PdfToPngScreen.kt:201-202`, `MergePdfScreen.kt:200-201`, `PdfToTextScreen.kt:163`):** Direct `MutableState` writes (`progressVal = ...`, `progressLabel = ...`) happen inside `coroutineScope.launch(Dispatchers.IO)` without `withContext(Dispatchers.Main)`. (Conversely, `ImagesToPdfScreen.kt:173` **does** switch to `Dispatchers.Main`—`Play Store norms.md` was accurate in NOT citing `ImagesToPdfScreen`.)
- **`FND-011` (`MergePdfScreen.kt:80-81`, `ScratchArtifactState.kt:61-67`, multi-screen savers):**
  1. `MergePdfScreen` uses `remember` for `selectedPdfUris`/`pdfPageCounts` (loses selection on rotation).
  2. All 15 file-output screens dispose `ScratchArtifact` on configuration change while `stage` stays on Stage 4 via `rememberSaveable` (causing `LaunchedEffect(stage, tempFile)` to kick user back to Stage 2/1 on rotation, or if `CreateDocument` finishes when `scratchArtifact` is null in `PdfToPngScreen`/`MergePdfScreen`/`SplitPdfScreen`/`ProtectPdfScreen`/`AddWatermarkScreen`/`DeletePdfPagesScreen`/`SignPdfScreen`, it leaves an empty SAF file silently—even `UnlockPdfScreen:188`, `ImagesToPdfScreen:150`, and `AddPageNumScreen:158` at least show a toast!).
  3. `PdfToTextScreen.kt:136-138` uses `openOutputStream(uri)?.use { ... }` without throwing or warning when `openOutputStream` returns `null`, displaying `"Text file saved!"` falsely.
- **`FND-012` (`ScannerCameraView.kt:118-139`):** Confirmed `hasCameraPermission` is never re-checked on `Lifecycle.Event.ON_RESUME`, trapping users after enabling Camera in App Settings.
- **`FND-013` (`ScannerCameraView.kt:352-377`):** Confirmed `outputFile.delete()` is missing in `OnImageSavedCallback.onError`.
- **`FND-014` (`PdfUtils.kt:799`):** Confirmed `PdfReader.unethicalreading = true` is set globally inside `compressPdf` and **never** reset.
- **`FND-015` (`PdfUtils.kt`, `ScannerPdfEngine.kt`):** Verified missing `try-finally` around `PdfReader`/`PdfStamper`/`PdfCopy`/`Document`/`ZipOutputStream` in `combineImagesToPdf`, `addPageNumbers`, `textToPdf`, `extractTextFromPdf`, `splitPdfEveryNPages`, `signPdf`, `deletePdfPages`, `reorderPdfPages`, `compressPdf`, `convertPdfToWordDocx`, and `stampOverlayOnPdfPage`, plus unchecked `bitmap.compress(...)` return booleans (`PdfUtils.kt:516`, `ScannerPdfEngine.kt:279`).
- **`FND-016` (`PdfUtils.kt:164-165`, `ImageUtils.kt:28-33,151`):** `combineImagesToPdf` reads full image files into `ByteArray`; `ImageUtils.addWatermark` decodes `baseBitmap` without `inJustDecodeBounds`/`inSampleSize` or EXIF orientation, and `baseImageUri.toString().lowercase().endsWith("png")` fails on SAF `content://` URIs without `.png` suffixes.
- **`FND-017` (`SignPdfScreen.kt:280,858-928`, `UiComponents.kt:2341`):** Confirmed signature placement overlay maps against the `300.dp` `BoxWithConstraints` bounds instead of `ContentScale.Fit` page bounds (unlike `EditPdfScreen`'s `PageViewport`); `loadImageThumbnail` uses `inSampleSize = 8`; line `874` lacks `!bmp.isRecycled`.
- **`FND-018` (`PdfScannerViewModel.kt:558,889-944`, `DocumentReviewView.kt:313`):** Confirmed synchronous `.recycle()` in `_uiState.update` while Compose renders without `!thumbnail.isRecycled`.
- **`FND-019` (Touch Targets & Accessibility):** Confirmed `PageEditView.kt:594` (`height(36.dp)`), `PageAnnotateView.kt:416` (`height(36.dp)`), `EditPdfScreen.kt:1094` (`size(40.dp)`), `SignPdfScreen.kt:736` (`minHeight = 44.dp`), plus drag-only signature/text/crop overlays lacking non-drag nudge actions. **Corrected precision:** `PageAnnotateView.kt:369` wraps color circles inside a compliant `size(48.dp)` touch box.
- **`FND-021` (`PdfUtils.kt:405,890,1025`):** Confirmed `BaseFont.WINANSI` in `textToPdf`, `addWatermarkToPdf`, and `stampAnnotationsOnPdfPages` silently drops/corrupts non-Latin Unicode characters.

---

## 5. Deep Dive: `FND-001` (`itextg:5.5.10` / AGPLv3 & `spongycastle:1.47.0.2`) Legal, Technical & Migration Evaluation

### 5.1 Current PDF/Crypto Footprint Inside Flipp

Code inspection of `PdfUtils.kt` (lines 1–1185) and `ScannerPdfEngine.kt` shows the **11 PDF capabilities** powered by `itextg:5.5.10` + `spongycastle:1.47.0.2`:

1. **Images -> PDF (`combineImagesToPdf`):** `Document`, `PdfWriter`, `Image.getInstance`, `PageSize`, `scaleToFit`.
2. **Merge / Split / SplitEveryN / Delete / Reorder:** `PdfReader`, `Document`, `PdfCopy`, `getImportedPage`, `freeReader`.
3. **Protect PDF (`protectPdf`):** `PdfReader`, `PdfStamper.setEncryption(..., ALLOW_PRINTING or ALLOW_COPY, ENCRYPTION_AES_256)` (requires SpongyCastle `scprov`/`scpkix` inside iTextG 5.5.10).
4. **Unlock PDF & Encryption Check (`unlockPdf`, `isPdfEncrypted`):** `PdfReader(s, password.toByteArray())`, `PdfReader.isEncrypted`, `BadPasswordException`, `PdfStamper`.
5. **Add Page Numbers (`addPageNumbers`):** `PdfReader`, `PdfStamper`, `getOverContent`, `BaseFont.HELVETICA_BOLD`, `showTextAligned`.
6. **Text -> PDF (`textToPdf`):** `Document`, `PdfWriter`, `Paragraph`, `Element.ALIGN_*`, `BaseFont.HELVETICA`.
7. **Extract Text / PDF -> Word (`extractTextFromPdf`, `convertPdfToWordDocx`):** `PdfReader`, `PdfTextExtractor.getTextFromPage` (OOXML `.docx` ZIP is pure `java.util.zip` Kotlin, zero iText dependency).
8. **Compress PDF (`compressPdf`):** `PdfReader`, `PdfStamper`, `setFullCompression()`, `compressionLevel = 9`.
9. **Watermark PDF (`addWatermarkToPdf`):** `PdfReader`, `PdfStamper`, `getOverContent`, `PdfGState` (`setFillOpacity`), `getPageSizeWithRotation`, `showTextAligned`.
10. **Sign PDF (`signPdf`):** `PdfReader`, `PdfStamper`, `Image.getInstance` (PNG bytes), `getOverContent`.
11. **Edit PDF Vector Export (`getPdfPageGeometry`, `stampAnnotationsOnPdfPages`):** `PdfReader`, `getCropBox`, `getPageRotation`, `PdfStamper` (`isRotateContents = false`), `PdfContentByte` (`moveTo`, `lineTo`, `rectangle`, `ellipse`, `circle`, `clip`, `PdfGState`, `setTextMatrix`, `showText`).

*(Note: PDF page counting `getPdfPageCount`, preview rendering `loadPdfThumbnails`/`loadPdfPageBitmap`, `convertPdfToImages`, and `ScannerPdfEngine` PDF creation ALREADY use Android native `android.graphics.pdf.PdfRenderer` and `android.graphics.pdf.PdfDocument`—no iText dependency for those.)*

### 5.2 Comparison of Strategic Options (A, B, and C)

| Dimension | **Option A: Retain `itextg:5.5.10` & Comply With AGPLv3** | **Option B: Purchase Commercial iText License** | **Option C: Migrate to Permissive Libraries (`pdfbox-android` Apache 2.0 + Android Native)** |
|---|---|---|---|
| **License Model** | **GNU AGPLv3** (whole Flipp app + all custom UI/scanner/PDF code must be licensed under AGPLv3) + **MIT** (SpongyCastle) + **Apache 2.0** (AndroidX/CameraX) | Proprietary commercial OEM/mobile license from **Apryse / iText Group**; **critical caveat:** `itextg 5.5.10` has been **EOL (~2016)**—Apryse typically licenses current **iText Core 7/8/9** rather than legacy 5.5.10 | **Apache License 2.0** (`com.tom-roush:pdfbox-android`, pure Java) + Android SDK (`PdfDocument`/`PdfRenderer`) + Android platform `javax.crypto` (removes SpongyCastle `1.47.0.2` too!) |
| **Permits Closed-Source Play Release?** | **NO.** All Play users must receive full corresponding source code under AGPLv3 §6. | **YES** (if commercial contract covers distributed Android binaries + modern iText Core). | **YES** (commercial or open-source permitted; requires standard `NOTICE`/Apache 2.0 attribution only). |
| **Mandatory Artifacts Needed** | Root `LICENSE` (AGPLv3), `THIRD_PARTY_LICENSES`, public source repo URL + AGPLv3 written offer, In-App Open Source Licenses viewer, truthful link in `SettingsScreen`. | Executed commercial agreement + potential code migration if Apryse requires iText 7/8/9 instead of EOL `itextg 5.5.10` + `THIRD_PARTY_LICENSES` (SpongyCastle MIT) + remove `"Flipp is open source"` (`ToolsFilesSettingsScreens.kt:1018`). | Add Apache 2.0 `NOTICE`/attributions in `THIRD_PARTY_LICENSES` & Settings; remove `"Flipp is open source"` unless repo is actually published; optionally publish under MIT/Apache 2.0 if desired. |
| **Feature Parity Across All 11 PDF Operations** | **100% immediate** (zero engine rewrite). | Requires API rewrite if forced from iText 5 (`com.itextpdf.text.*`) to iText 7/8/9 (`com.itextpdf.kernel.*`). | **100% achievable in `pdfbox-android` (`PDDocument`, `PDFMergerUtility`, `Splitter`, `PDFTextStripper`, `PDPageContentStream`, `StandardProtectionPolicy` 256-bit AES, `PDType0Font` TTF)**—except `setFullCompression()` lossless stream compression requires careful object/stream rewriting in PDFBox (`CompressPdf`). |
| **Unicode (`FND-021`) & Security (`CVE-2017-9096`, `scprov:1.47`)** | **Leaves EOL tech debt:** `scprov:1.47.0.2` (2012) & `CVE-2017-9096` remain unless manually hardened/bundled TTFs added. | Modern iText 8/9 fixes CVEs & font handling; legacy `itextg 5.5.10` does not. | **Solves BOTH:** Eliminates `itextg:5.5.10` AND `scprov:1.47.0.2` (uses maintained platform `javax.crypto` AES-256), and `PDType0Font.load` natively fixes `FND-021` Unicode! Pure Java -> **0 new `.so` 16 KB risks.** |
| **16 KB / APK Size Impact** | Neutral (no new `.so`); ~2–3 MB DEX footprint. | Larger if moving to modular iText Core. | Pure Java (0 native `.so`, 16 KB safe); bundles PDFBox font metrics (~2–4 MB APK size impact); higher RAM/GC on huge PDFs unless `MemoryUsageSetting.setupTempFileOnly()` is configured! |
| **Engineering Effort & Regression Risk** | **Very Low** (1–2 days docs/UI/hardening; high legal rigor needed if company wants closed source). | **High** cost + procurement delay + medium/high rewrite if forced off EOL 5.x. | **Medium–High** (1–2 weeks to rewrite `PdfUtils.kt` cleanly + re-verify `PdfUtils*Test` & `CompressPdf` parity). |

**Also Evaluated (`OpenPDF` `com.github.librepdf:openpdf`):** Dual **LGPL 2.1 / MPL 2.0** allows proprietary apps cleanly and mirrors iText 4 APIs, **however** OpenPDF targets desktop JDK and retains `java.awt.*` / `javax.imageio` dependencies that are absent/incompatible on Android ART without manual shading/stripping. **Not recommended** over `pdfbox-android` for Android.

**Also Evaluated (Android Native `PdfRenderer` + `PdfDocument` Only):** Already used for viewing/page count/scanner export, **but CANNOT** merge PDFs, extract embedded PDF text (`PDF to Text`/`PDF to Word`), vector-annotate while preserving selectable PDF text, compress object streams, or AES-256 encrypt/decrypt PDFs. **Cannot replace iTextG alone.**

### 5.3 Legal / Copyright Holder Dependency Note
Whether **Option A**, **Option B**, or **Option C** is right **cannot be decided purely technically**—it depends on the copyright holder / product owner's business intent:
- If Flipp is **intended to be genuinely open-source (FOSS)** with a public source repository under AGPLv3, **Option A** is fastest and legally coherent (plus mitigating XFA/XXE in `PdfReader` and testing R8 on ART), though Option C still removes EOL 2012 crypto/parser debt long-term.
- If Flipp is **intended to be proprietary / closed-source** (or permissive MIT/Apache 2.0) on Google Play, **Option C (`pdfbox-android` + Android `javax.crypto`)** is strongly preferred over Option B because `itextg 5.5.10` is EOL ~2016 and Option C simultaneously clears AGPLv3, legacy SpongyCastle `1.47.0.2`, `CVE-2017-9096`, and `FND-021` Unicode issues.

---

## 6. Validation of Key Technical Questions

1. **R8 & Release Minification (`FND-005`):**
   - `app/build.gradle.kts:80-81` sets `isMinifyEnabled = true` and `isShrinkResources = true`, and `app/proguard-rules.pro` contains only `-keepattributes SourceFile,LineNumberTable` with **no** keep rules for `com.itextpdf.**` or `org.spongycastle.**`.
   - Prior verification (`release-audit/POST_REMEDIATION_VERIFICATION.md:63,185,202`) proved `./gradlew :app:minifyReleaseWithR8` **PASSED** with zero missing-class warnings (`missing_rules.txt` absent; no `-dontwarn` suppressions), and `mapping.txt` retained `PdfEncryption`, 1,442 `org.spongycastle` symbols, and 7,967 `com.itextpdf` symbols.
   - **Verdict:** Calling missing ProGuard rules an immediate build failure is **overstated**, **but** R8 full-mode runtime risks (reflection on JCE `Cipher`/`Signature`/BouncyCastle algorithms or `res/raw`/classpath font CMAP files under `isShrinkResources = true`) remain **`UNVERIFIED`** until executed on Android ART.
2. **`AppNotIdleException` in `EditPdfDragRegressionTest` and `FeatureScreensParityTest` (`FND-005`):**
   - Direct isolated execution today proved `EditPdfDragRegressionTest` (**PASS**), all 16 tests in `FeatureScreensParityTest` (**PASS in 14s**), plus `StitchAccessibilityAuditTest`, `PdfUtilsAnnotationsTest`, `EditPdfAnnotationGeometryTest`, and `ScratchArtifactStateTest` (**PASS in 13s**).
   - `grep` confirmed only `CandyLoadingSpinner` uses `rememberInfiniteTransition` (`CandyComponents.kt:403`), which is not rendered in idle states.
   - **Verdict:** **`NOT REPRODUCIBLE`** as an application or Compose test bug; `Play Store norms.md`'s Batch 2 failure was caused by running 6 heavy Robolectric suites simultaneously inside an overloaded cloud container (`5m 59.995s` `DEADLINE_EXCEEDED`).
3. **`SignPdfScreen` vs `EditPdfScreen` Parity (`FND-017`):**
   - Verified `SignPdfScreen.kt:858-928`: overlay offsets `sigPosX`/`sigPosY` directly against full `BoxWithConstraints` dimensions (`maxWidth`/`maxHeight` inside `300.dp` card) while the page `Image` uses `ContentScale.Fit` (`line 879`). Whenever PDF aspect ratio != card aspect ratio, signature position shifts on export (`PdfUtils.signPdf`).
   - Verified `SignPdfScreen.kt:280` -> `UiComponents.kt:2341` (`inSampleSize = 8`), destroying small PNG signatures and ignoring EXIF rotation, plus `SignPdfScreen.kt:874` lacks `!bmp.isRecycled`. Unlike pre-fix `EditPdfScreen`, `SignPdfScreen.kt:908` (`pointerInput(boxWidthPx, boxHeightPx)`) does **not** restart mid-drag, and line `736` ink chips use `.defaultMinSize(minHeight = 44.dp)` (< 48dp).
4. **Offline `CVE-2017-9096` & `spongycastle:1.47.0.2` Impact (`FND-001`):**
   - Because `AndroidManifest.xml` declares zero `INTERNET` / `ACCESS_NETWORK_STATE`, remote SSRF or TLS MITM exploitation vectors are eliminated. However, if a user opens an adversarial PDF containing crafted XFA/XML external entities or malformed ASN.1 structures, iTextG's local parser could still attempt local file entity expansion (`file://` inside app sandbox) or crash. This is a real **`MEDIUM` security engineering risk**, not a Play Store malware blocker.

---

## 7. Google Play Policy Re-Validation (Current Requirements — Dec 2026)

| Requirement | Official Standard Verified | Flipp Validation Result |
|---|---|---|
| **App Bundle (`.aab`) Format** | Mandatory for all new Google Play apps since August 2021; built via `.github/workflows/release.yml` `:app:bundleRelease`. | **PASS** (in CI workflow; local `.aab` untested without keystore). |
| **Target API Level** | Starting **August 31, 2026**, new apps & updates must target **Android 16 (API 36)**. | **PASS** (`targetSdk = 36`, `compileSdk = 36.1`). |
| **Play App Signing & Versioning** | Play App Signing required for `.aab`; monotonic integer `versionCode`. | **CONDITIONAL PASS** (CI enforces monotonic `MAJOR*10000+MINOR*100+PATCH`, but local default `1` / `"1.0.0-dev"` must not be uploaded). |
| **Closed Testing (12 Testers / 14 Days)** | Personal developer accounts created after Nov 13, 2023 must run a closed test with **>= 12 testers continuously opted in for 14 consecutive days** before Production access. | **UNVERIFIED (External Console)** — `UNN-007`. |
| **Privacy Policy & Data Safety Consistency** | Public, active, non-geofenced `https://` URL mandatory for **all** apps (and in-app link required for apps with sensitive permissions like `CAMERA`). Must match Data Safety declarations cleanly. | **FAIL (`FND-002` Blocker)** — Local HTML denies `CAMERA`, no HTTPS host, no Settings link. |
| **Permissions & Media Selection** | Core functionality only; prefer SAF / Android Photo Picker instead of `READ_MEDIA_*` / `MANAGE_EXTERNAL_STORAGE`; `hardware.camera` `required="false"` permits camera-less devices. | **PASS** (Architecture) / **FAIL in Metadata (`FND-003`)** because store description omits PDF Scanner explaining `CAMERA`. |
| **Store Listing, Screenshots, IARC & Ads** | >= **2 phone screenshots** (max 8; 1:2 to 2:1, 320–3840px, 24-bit PNG/JPEG without alpha); tablet assets recommended for large-screen UIs (`NavigationRail`); accurate copy; IARC Content Rating & Ads declaration required. | **FAIL (`FND-003`, `FND-004` Blockers)** — 0 screenshots, 16-vs-17 tool mismatch, omits PDF Scanner & PDF watermark; Console forms external. |
| **16 KB Memory Page Size** | Required for `targetSdk = 35+` devices on 16 KB kernels. | **PASS** — All 6 native `.so` binaries (`arm64-v8a` & `x86_64`) verified `PT_LOAD p_align = 0x4000` (physical 16 KB device run `UNVERIFIED`). |
| **Edge-to-Edge (`API 35/36`)** | Enforced on `targetSdk = 35/36`; requires inset handling & readable bar icon contrast. | **PASS** (`SystemBarStyle.light`, `Scaffold`, `.statusBarsPadding()`/`navigationBarsPadding()`; physical small-screen IME check `UNVERIFIED` `FND-023`). |
| **Accessibility Policy vs UI Accessibility** | Play **Accessibility API Policy** strictly restricts `AccessibilityService` (`isAccessibilityTool`), which Flipp does **not** use. Sub-48dp targets (`FND-019`) are Play Accessibility Scanner **quality warnings**, not a Play submission ban. | **PASS (Policy)** / **NEEDS FIXES (`FND-019` Quality)**. |
| **Open-Source Licensing / IP / Deceptive Claims** | Distributing AGPLv3 binaries without source compliance breaches **Intellectual Property Policy**; claiming `"Flipp is open source"` with zero source/license breaches **Deceptive Behavior**. | **FAIL (`FND-001`)** — Must resolve license strategy & fix `ToolsFilesSettingsScreens.kt:1018`. |

---

## 8. Reclassification Matrix (Categories A through G)

| Category | Definition | Findings Assigned |
|---|---|---|
| **A — Actual Play Store Submission Blockers** | Prevent Console submission or guarantee automated/policy rejection | `FND-002` (Privacy policy contradicts `CAMERA` + no public HTTPS URL + no in-app link), `FND-003` (16-vs-17 tool mismatch, omits PDF Scanner explaining `CAMERA`, omits PDF watermark), `FND-004` (0 genuine phone screenshots) |
| **B — Policy Rejection Risks** | High risk of Play App Review rejection if flagged | `FND-001` sub-claim (`ToolsFilesSettingsScreens.kt:1018` unverified `"Flipp is open source"` claim without source/license -> Deceptive Behavior) |
| **C — Legal & Licensing Risks** | Copyright / copyleft / license attribution compliance | `FND-001` (`com.itextpdf:itextg:5.5.10` GNU AGPLv3 §6 source disclosure vs commercial license; `spongycastle:1.47.0.2` MIT attribution; absent `LICENSE` / `THIRD_PARTY_LICENSES`) |
| **D — Production Stability & Security Defects** | Crashes, state loss, OOMs, data leaks, broken core tool logic | `FND-006`, `FND-009`, `FND-010`, `FND-011`, `FND-012`, `FND-013`, `FND-014`, `FND-015`, `FND-016`, `FND-017`, `FND-018`, `FND-020`, `FND-021`, `FND-005` (R8 runtime verification on ART), `UNN-002`, `UNN-003`, `UNN-005` |
| **E — Compatibility & Accessibility Improvements** | TalkBack, touch targets, IME/cutout edges, startup flash, large-doc lag | `FND-019`, `FND-022`, `FND-023`, `UNN-001` |
| **F — Store Listing & Release Preparation** | Play Console external declarations, CI/keystore signing, version defaults | `UNN-006` (`1.0.0-dev` / `versionCode = 1` manual build guard), `UNN-007` (Upload Keystore, CI `vX.Y.Z`, Data Safety, IARC, Ads, 12-tester/14-day Closed Testing, Tablet screenshots) |
| **G — Optional / Cosmetic Improvements** | Code cleanliness, Lint noise, non-blocking diagnostics polish | `FND-007`, `FND-008`, `FND-024`, `FND-025`, `FND-026`, `FND-027`, `UNN-004` |

---

## 9. Prioritized Triage Matrix (Dual-Scale)

| Play Priority | Eng Priority | Findings | Rationale |
|---|---|---|---|
| `BLOCKER` | `P0` | `FND-002`, `FND-003`, `FND-004`, `UNN-007` | Mandatory Play Console submission artifacts (`privacy-policy.html` accuracy + HTTPS URL + in-app link, 17-tool + PDF Scanner description, >= 2 screenshots, Data Safety/IARC/Ads/Keystore/Closed Testing). |
| `HIGH` | `P0` | `FND-001` | `itextg:5.5.10` AGPLv3 §6 legal exposure + unsubstantiated `"Flipp is open source"` claim (`ToolsFilesSettingsScreens.kt:1018`) + `scprov:1.47.0.2` attribution/maintenance debt. |
| `LOW` | `P1` | `FND-005` (R8 ART runtime), `FND-012` | R8 minified PDF/crypto paths unverified on real ART hardware; Scanner camera permission stays stuck denied after App Settings return. |
| `LOW` | `P2` | `FND-019`, `FND-023`, `UNN-006` | Sub-48dp sliders/swatches (`36.dp`/`40.dp`/`44.dp`) + drag-only controls, unverified small-screen IME overlap, manual `1.0.0-dev` version defaults. |
| `NONE` | `P1` | `FND-006`, `FND-009`, `FND-010`, `FND-011`, `FND-014`, `FND-015`, `FND-016`, `FND-017`, `FND-018`, `FND-021` | Severe internal security/crash/correctness defects (`Bundle` password, `TransactionTooLargeException`, IO `MutableState` mutation, rotation data loss & silent null SAF exports, global `unethicalreading = true`, missing `try-finally`, raw OOM `readBytes()` / `ImageUtils`, `SignPdf` letterboxing & `inSampleSize = 8`, scanner `.recycle()` race, `WINANSI` Unicode loss). |
| `NONE` | `P2` | `FND-013`, `FND-020`, `FND-022`, `UNN-002`, `UNN-003`, `UNN-005` | Capture temp file leak on error, 30fps `ByteArray` churn, non-lazy `DeletePdfPages`, raw SAF URI external sharing expiry, rotated `AddPageNum`, eager 50-thumb `RearrangePdf`. |
| `NONE` | `P3` | `FND-007`, `FND-008`, `FND-024`–`FND-027`, `UNN-001`, `UNN-004` | Release `Log.d`/`i` gating, `EXTRA_IS_SENSITIVE`, Lint warnings (`RedundantLabel`, `UnusedResources`, `MonochromeLauncherIcon`), `ExampleInstrumentedTest` package ID, dead `UiComponents`, light launch `themes.xml`, explicit `Charsets.UTF_8`. |

---

## 10. False Positives, Overstated Severities, and Downgrades

1. **`FND-005` ("5 deterministic Compose test failures with `AppNotIdleException`") — `NOT REPRODUCIBLE`:** Isolated test runs proved `EditPdfDragRegressionTest` and all 16 tests in `FeatureScreensParityTest` pass cleanly in <= 14s. `Play Store norms.md` misattributed cloud container Batch 2 CPU starvation (`DEADLINE_EXCEEDED`) to an application defect.
2. **`FND-005` ("Zero keep rules in `proguard-rules.pro` = P0 Blocker") — Overstated:** Prior `minifyReleaseWithR8` passed with 0 missing-class warnings and zero `-dontwarn` suppressions, retaining `PdfEncryption`, 1,442 `org.spongycastle`, and 7,967 `com.itextpdf` symbols. Downgraded from Play `BLOCKER` to `LOW` (`P1` engineering verification on ART).
3. **`FND-001` ("Missing `LICENSE` / AGPLv3 = Automated Play P0 Upload Blocker" & CVE severity) — Overstated:** Play Console does not scan repositories for `LICENSE` files on AAB upload; `FND-001` is primarily **Legal / IP & Deceptive-Claim Risk** (`Category C/B`), not a Play binary upload blocker. Likewise, offline zero-`INTERNET` eliminates remote TLS/SSRF exploitation of `CVE-2017-9096` and BouncyCastle 1.47, leaving local untrusted-PDF parser exposure (`MEDIUM`/`HIGH` defense-in-depth, not critical remote RCE).
4. **`FND-019` (Touch Targets / Accessibility Rated High Play Blocker) — Overstated:** Google Play's Accessibility Policy applies to `AccessibilityService` apps, not 36dp `Slider`s or 40dp swatches. Also `PageAnnotateView.kt:369` **already** uses a `48.dp` touch wrapper (only `PageEditView.kt:594`, `PageAnnotateView.kt:416`, `EditPdfScreen.kt:1094`, and `SignPdfScreen.kt:736` fail 48dp).
5. **Dual-Scale Separation Downgrades:** Valid internal defects (`FND-007` logging in zero-`INTERNET` app, `FND-008` `EXTRA_IS_SENSITIVE`, `FND-014` global flag, `FND-024`–`FND-027` lint/dead code/test boilerplate) were cleanly downgraded to **`Play Priority: NONE`** because none block or fail Google Play review.

---

## 11. Unverified Items Requiring External or Device Testing

1. **R8-Minified Signed `.aab` / `.apk` On-Device Smoke Test:** Execute all 17 tools—especially `ProtectPdf` (AES-256), `UnlockPdf`, `SignPdf`, `EditPdf`, `CompressPdf`, `PdfToWord`, and `PDF Scanner`—inside a genuine `bundleRelease` build on physical Android ART hardware (APK/AAB runtime + `isShrinkResources = true`).
2. **Physical CameraX & 16 KB Memory Page-Size Device Test:** Live camera preview, flash, EXIF rotation, auto-capture, and native library loading (`camera-core`, `graphics-path`) on a physical Android 15/16 device/emulator with 16 KB kernel pages.
3. **Edge-to-Edge, Soft Keyboard (`.imePadding()`), Cutouts & `fontScale = 2.0x` Layout Verification:** Compact phones (3-button & gesture nav), foldables, and tablets (`NavigationRail` >= 600dp) across all 17 tool screens and 5 scanner views.
4. **Edit PDF Live Preview vs Exported PDF Visual Parity:** Visual comparison per `EDIT_PDF_REMEDIATION.md` manual procedure on rotated (`/Rotate` 90°/180°/270°) and multi-page PDFs (noted deferred since `EDIT_PDF_REMEDIATION.md`).
5. **Full Clean CI Suite & Roborazzi Run:** Execute all 33 test classes in GitHub Actions CI + Roborazzi verification once `roborazzi` plugin/flags are run cleanly.
6. **External Play Console Prerequisites:** Hosted HTTPS Privacy Policy reachability, Data Safety form, IARC Content Rating, Ads declaration, App Access, Upload Keystore provisioning, and 12-tester / 14-day closed test (if personal developer account).

---

## 12. Recommended Phased Remediation Strategy (Planning Only — Do Not Execute)

### Phase 1: Legal Strategy, Store Policy & Play Console Blockers (`P0` / `Category A, B, C, F`)
- **Tasks:**
  1. Owner resolves `FND-001` licensing choice (Option A AGPLv3 compliance + XFA XXE hardening vs Option C `pdfbox-android` Apache 2.0 migration); add `LICENSE`, `THIRD_PARTY_LICENSES`, in-app OSS notice viewer, and fix/ground `ToolsFilesSettingsScreens.kt:1018` (`"Flipp is open source..."`).
  2. Rewrite `store-assets/privacy-policy.html` to disclose optional `CAMERA` permission + local scanner capture (`FND-002`), host on public `https://`, and add clickable Policy URL in `SettingsScreen`.
  3. Update `store-assets/full-description.txt` to state **17 tools**, document **PDF Scanner**, and clarify **PDF + image** watermarking (`FND-003`).
  4. Provision upload keystore / CI `vX.Y.Z` release workflow (`UNN-006`) and build signed `bundleRelease` to capture genuine 4–8 phone + tablet screenshots (`FND-004`).

### Phase 2: Security, Crash, Data-Loss & Core Correctness (`P1` / `Category D`)
- **Tasks:**
  1. Security & state safety: change `UnlockPdfScreen.kt:111` to `remember` (`FND-006`); move `PdfToTextScreen.kt:71` and `TextToPdfScreen.kt:81` text off `rememberSaveable` (`FND-009`); preserve `MergePdfScreen` queue & improve Stage 4 artifact expiry handling + `openOutputStream` null check (`FND-011`).
  2. Concurrency & PDF engine safety: move `PdfToPng`/`MergePdf`/`PdfToText` progress writes to `Dispatchers.Main` (`FND-010`); remove global `PdfReader.unethicalreading = true` (`FND-014`); add `try-finally` and `compress` checks in `PdfUtils` & `ScannerPdfEngine` (`FND-015`); add explicit `Charsets.UTF_8` (`UNN-004`); fix `addPageNumbers` `/Rotate` geometry (`UNN-003`) and bundled TTF `Identity-H` Unicode support (`FND-021`).
  3. Imaging, Signing & Scanner reliability: downsample + EXIF-correct `combineImagesToPdf` & `ImageUtils.addWatermark` + MIME-based PNG detection (`FND-016`); align `SignPdfScreen` preview bounds via `PageViewport.fit` + replace `inSampleSize = 8` + `!bmp.isRecycled` (`FND-017`); add `ON_RESUME` permission refresh (`FND-012`), `outputFile.delete()` on capture error (`FND-013`), remove synchronous `.recycle()` race in `PdfScannerViewModel` + add `!thumbnail.isRecycled` (`FND-018`). *(If Option C chosen in Phase 1, execute `PdfUtils` migration in tandem here.)*

### Phase 3: Accessibility, Compatibility & UX Polish (`P2` / `Category D, E`)
- **Tasks:** Fix `< 48.dp` targets in `PageEditView:594`, `PageAnnotateView:416`, `EditPdfScreen:1094`, and `SignPdfScreen:736` + add non-drag positioning controls (`FND-019`); convert `DeletePdfPagesScreen` grid to `LazyVerticalGrid` (`FND-022`); reuse `ImageAnalysis` luminance buffer (`FND-020`); verify/add `.imePadding()` (`FND-023`); handle raw SAF URI external viewing cleanly (`UNN-002`); use `Theme.Material.Light.NoActionBar` (`#FAF8F2`) in `themes.xml` (`UNN-001`).

### Phase 4: Hygiene, CI & Device Pre-Launch Gate (`P1–P3` / `Category F, G`)
- **Tasks:** Gate `AppLogger.d`/`i` on `BuildConfig.DEBUG` (`FND-007`), add `EXTRA_IS_SENSITIVE` clipboard flag on API 33+ (`FND-008`), clean up `RedundantLabel` (`FND-024`), fix `ExampleInstrumentedTest` package ID (`FND-025`), remove dead `UiComponents` composables / `colors.xml` (`FND-026`), add `<monochrome>` icon (`FND-027`), execute signed R8 `bundleRelease` device smoke tests, complete Play Console forms & 12-tester/14-day closed test if required (`UNN-007`).

---

## 13. Open Decisions Required From Project Owner / User

1. **Licensing Strategy for `FND-001` (`itextg:5.5.10`):** Will Flipp be published as genuine **GNU AGPLv3 open-source** with a public source repository (Option A), pursue a **commercial iText OEM license** (Option B), or **migrate `PdfUtils` to Apache 2.0 `pdfbox-android`** so the app can stay proprietary/permissive and eliminate EOL SpongyCastle `1.47.0.2` (Option C)?
2. **Privacy Policy Hosting URL (`FND-002`):** What permanent public `https://` URL will host the updated `privacy-policy.html` (also needed for the in-app Settings link)?
3. **Upload Keystore & Release CI (`UNN-006`, `UNN-007`):** Are `my-upload-key.jks` (`KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`) ready in GitHub Actions secrets for a clean `v1.0.0` release tag build?
4. **Play Console Account Type & Track (`UNN-007`):** Is the publishing account an Organization account or a post-Nov-2023 Personal account requiring a **12-tester / 14-day Closed Testing** rollout before Production?
5. **Genuine Screenshot Capture Target (`FND-004`):** Confirm phone & tablet emulator/device configurations to capture the 4–8 genuine Candy Brutalism screenshots (after fixing `full-description.txt` and Settings privacy link).
6. **Product Scope on `EditPdfScreen` (`POST_REMEDIATION_VERIFICATION.md` `AUD-T2-005`):** Confirm whether Flipp's `Edit PDF` feature intentionally remains **draw/highlight/shapes/new-text overlay only** (matching Store listing wording) or whether existing-PDF text extraction/inline replacement is expected.

---

## 14. Final Release Recommendation

### **VERDICT: `BLOCKED` — Actual Mandatory Google Play Store Submission Blockers Remain**

Flipp is **not ready for Google Play submission today**. While its core zero-`INTERNET` / zero-tracking architecture is clean, `targetSdk = 36` and 16 KB ELF alignments pass, and the `AppNotIdleException` unit-test failures reported in `Play Store norms.md` were **not reproduced** (all tested Compose parity/drag/accessibility/annotation suites pass cleanly in isolated runs), publishing today is blocked by **three indisputable Play Store blockers** (`FND-002` inaccurate/unhosted Privacy Policy denying `CAMERA`, `FND-003` outdated 16-tool listing omitting PDF Scanner & PDF watermarking, `FND-004` zero screenshots), **one deceptive-claim / AGPLv3 legal decision** (`FND-001` + `ToolsFilesSettingsScreens.kt:1018`), external Play Console/keystore setup (`UNN-007`), and **several confirmed P1 runtime/security fixes** recommended prior to production (`FND-006`, `FND-009`–`FND-018`, `FND-021`).

**Validation Complete — Standing By for Explicit Approval Before Any Implementation.**

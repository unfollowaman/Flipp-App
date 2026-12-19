# Phase 4A — Production Preparation & PDF Engine Decoupling Report

**Project:** Flipp-App (offline-first, privacy-first Android PDF utility)  
**License:** GNU AGPL-3.0 (`LICENSE`)  
**Phase Status:** **Complete (Preparation Only — Zero Production Engine Migration)**

---

## A. Executive Summary

Phase 4A prepares Flipp-App's production codebase (`:app`) for a controlled Phase 4B `PdfBox-Android` pilot **without** migrating any of the 17 tools or introducing `PdfBox`/`BouncyCastle` into `:app`'s runtime dependencies.

| Objective | Status | Outcome |
|-----------|--------|---------|
| **A. Decouple UI from `BadPasswordException`** | **Done** | Introduced backend-independent `PdfOperationError` + `PdfErrorMapper`; removed `com.itextpdf.text.exceptions.BadPasswordException` from all 12 UI screens; eliminated raw backend `e.message` leaks to user-facing text. |
| **B. R8 / ProGuard rules & release verification** | **Done** | Audited `itextg-5.5.10.jar`, `scprov-jdk15on-1.47.0.2.jar`, consumer rules, `usage.txt`, `mapping.txt`, and `classes.dex`. Added narrow `-dontwarn com.itextpdf.license.LicenseKey`. Verified full `:app:minifyReleaseWithR8` and `:app:lintRelease`; `:app:assembleRelease` stopped strictly at missing release keystore (`my-upload-key.jks`). |
| **C. Remove obsolete `unethicalReadingLock`** | **Done** | Verified zero references across the entire repository; removed dead field at `PdfUtils.kt:63`; added concurrent multi-worker regression test. |
| **D. Prepare for Phase 4B `PdfBox` pilot** | **Done** | Documented engine boundaries, integration points, password/resource lifecycle, rollback strategy, and verified zero prototype dependency leakage into `:app`. |

**Outstanding work (intentionally out of scope for Phase 4A):** Physical-device/emulator execution of the minified release APK, signed release packaging (requires CI/upload keystore), and the actual Phase 4B `PdfBox-Android` pilot implementation.

---

## B. UI Decoupling (Objective A)

### New Files Created
- `app/src/main/java/com/example/PdfOperationError.kt` — **Zero PDF library imports.** Defines `sealed interface PdfOperationError` with:
  - `InvalidPassword` (rejected user-supplied password)
  - `MissingPassword` (encrypted document opened without a password)
  - `UnsupportedEncryption` (encryption scheme/revision unsupported by active backend, e.g. AES-256 `R=6` on iTextG `5.5.10`)
  - `CorruptedDocument` (empty/malformed/invalid PDF syntax or EOF)
  - `PermissionDenied` (platform/URI/storage permission denial)
  - `ProcessingFailure(val cause: Throwable? = null)` (unexpected I/O or runtime failure)
  - Plus `PdfOperationError.toUserMessage(...)`, which never exposes raw exception strings, file paths, or plaintext secrets.
- `app/src/main/java/com/example/PdfErrorMapper.kt` — Backend translator isolating iTextG (`BadPasswordException`, `InvalidPdfException`, `IllegalPdfSyntaxException`, `UnsupportedPdfException`) and platform (`SecurityException`, `EOFException`) exception mapping from UI code. Checks unsupported encryption (`"unknown encryption"`, `"unsupported encryption"`, `"unsupported security"`, `r = 6`/`r=6`) **before** generic corruption so `R=6` PDFs are never misclassified as corrupted. Always rethrows `CancellationException` (direct or wrapped).

### All 12 Decoupled UI Screens

| # | Screen File | Changes Applied |
|---|-------------|-----------------|
| 1 | `app/src/main/java/com/example/screens/AddPageNumScreen.kt` | Removed `BadPasswordException` import; mapped caught exception via `PdfErrorMapper.fromThrowable(e).toUserMessage(...)`. |
| 2 | `app/src/main/java/com/example/screens/AddWatermarkScreen.kt` | Removed `BadPasswordException` import and raw `${e.message}` interpolation; mapped via `PdfErrorMapper`/`toUserMessage`. |
| 3 | `app/src/main/java/com/example/screens/CompressPdfScreen.kt` | Removed `BadPasswordException` import and raw `${e.message}` interpolation at both open and compress catch sites. |
| 4 | `app/src/main/java/com/example/screens/DeletePdfPagesScreen.kt` | Removed `BadPasswordException` import and raw `${e.message}` interpolation. |
| 5 | `app/src/main/java/com/example/screens/EditPdfScreen.kt` | Removed `BadPasswordException` import and raw `${e.message}` interpolation at both open and export catch sites. |
| 6 | `app/src/main/java/com/example/screens/MergePdfScreen.kt` | Removed `BadPasswordException` import and raw `${e.message}` interpolation. |
| 7 | `app/src/main/java/com/example/screens/PdfToPngScreen.kt` | Removed `BadPasswordException` import and raw `${e.message}` interpolation. |
| 8 | `app/src/main/java/com/example/screens/PdfToWordScreen.kt` | Removed `BadPasswordException` import and raw `${e.message}` interpolation. |
| 9 | `app/src/main/java/com/example/screens/RearrangePdfScreen.kt` | Removed `BadPasswordException` import and raw `${e.message}` interpolation. |
| 10 | `app/src/main/java/com/example/screens/SignPdfScreen.kt` | Removed `BadPasswordException` import and raw `${e.message}` interpolation at both open and sign catch sites. |
| 11 | `app/src/main/java/com/example/screens/SplitPdfScreen.kt` | Removed `BadPasswordException` import at both range-split and extract-pages catch sites. |
| 12 | `app/src/main/java/com/example/screens/UnlockPdfScreen.kt` | Removed `BadPasswordException` import; delegated `classifyUnlockFailure` to `PdfErrorMapper.fromThrowable(throwable, passwordWasProvided = !passwordWasBlank)`, adding distinct messaging for `UnsupportedEncryption` and `PermissionDenied` while preserving existing `UnlockPdfValidationTest` behavior. |

**Verification:** `grep -rn "BadPasswordException" app/src/main/java/com/example/screens/` returned **0 hits**. The only remaining `com.itextpdf` string under `screens/` is the notice label `"com.itextpdf:itextg:5.5.10"` in `OpenSourceLicensesScreen.kt:123`.

**Backend files retaining iTextG exceptions (expected in Phase 4A):** `PdfUtils.kt:24,744`, `ScannerPdfEngine.kt:16,126`, and `PdfErrorMapper.kt`.

### Test Coverage Added
`app/src/test/java/com/example/Phase4APreparationTest.kt` (7 tests, Robolectric SDK 34):
- `errorMapper_mapsInvalidAndMissingPasswordsDistinguishably`
- `errorMapper_mapsUnsupportedEncryptionWithoutConfusingWithCorruption`
- `errorMapper_mapsCorruptedDocumentsAndPermissionDenied`
- `errorMapper_mapsUnexpectedErrorsAndNeverLeaksSensitiveDetailsToUserMessage`
- `errorMapper_alwaysRethrowsCancellationExceptions`
- `unlockClassifier_distinguishesUnsupportedEncryptionAndPermissionDenied`
- `concurrentPdfOperations_remainSafeAndRejectEncryptedPdfsWithoutGlobalMutation`

Existing `UnlockPdfValidationTest` (4 tests) passed unmodified.

---

## C. R8 / ProGuard Audit & Verification (Objective B)

### Existing Configuration & Dependency Audit
- `app/build.gradle.kts:80-82`: `isMinifyEnabled = true`, `isShrinkResources = true`, `proguard-android-optimize.txt` + `app/proguard-rules.pro`.
- **Consumer rules confirmed** in `app/build/outputs/mapping/release/configuration.txt`: `camera-camera2`, `camera-core`, `appcompat`, `core-ktx`, `graphics-path`, `vectordrawable-animated`, `core`, `savedstate`, `lifecycle-*`, `compose-ui`, `compose-runtime`, `coroutines`, `startup-runtime`, `versionedparcelable`, `androidx-annotations`, `core-viewtree`.
- **iTextG `5.5.10` bytecode inspection (`itextg-5.5.10.jar`):**
  - `META-INF/services` entries: **0**. Consumer ProGuard rules: **0**.
  - `forName`/`loadClass` sites: **2** — `com.itextpdf.text.Version` (optional `com.itextpdf.license.LicenseKey`) and `com.itextpdf.text.pdf.PdfEncodings` (`Charset.forName`, not class reflection).
  - Embedded Java resources (19 `.afm`/`.txt` font files, 3 `.lng` files, `AGPL.txt`/`LICENSE.txt`/`NOTICE.txt`): **all verified preserved** in `app/build/intermediates/merged_java_res/release/mergeReleaseJavaResource/base.jar`.
- **SpongyCastle `1.47.0.2` bytecode inspection (`scprov`, `scpkix`, `sc-light`):**
  - `META-INF/services` entries: **0**. Consumer ProGuard rules: **0**.
  - `forName`/`loadClass` sites: **2** in `scprov` (`BouncyCastleProvider`, `X509Util`); **0** in `scpkix` and `sc-light`.
  - Flipp **never** calls `Security.addProvider(BouncyCastleProvider())`; password AES-256 calls `org.spongycastle.crypto.*` statically.

### Rules Modified in `app/proguard-rules.pro`
- Retained: `-keepattributes SourceFile,LineNumberTable` and `-renamesourcefileattribute SourceFile` (stack-trace readability).
- Added: **`-dontwarn com.itextpdf.license.LicenseKey`** — justified directly by `Version.class` calling `Class.forName("com.itextpdf.license.LicenseKey")` inside a `try/catch` for optional commercial licenses intentionally absent in AGPL-3.0 builds (string literal confirmed in release `classes.dex`).
- Intentionally **omitted** blanket `-keep class com.itextpdf.**` / `-keep class org.spongycastle.**` and speculative `PdfBox`/`QPDF` rules so shrinking, resource shrinking, obfuscation, and optimization remain active.

### Release R8 Mapping & Build Inspection
- `:app:minifyReleaseWithR8 --no-daemon`: **PASS** (`classes.dex` = `3.5 MB`; `mapping.txt` = `51.5 MB`; `usage.txt` = `4.1 MB`; **no `missing_rules.txt` generated**).
- Key symbols confirmed in `app/build/outputs/mapping/release/mapping.txt`:
  - `com.example.PdfOperationError -> rf1` (kept, obfuscated)
  - `com.itextpdf.text.pdf.PdfReader -> hg1` (kept, obfuscated)
  - `com.itextpdf.text.pdf.PdfCopy -> he1` (kept, obfuscated)
  - `com.itextpdf.text.pdf.PdfEncryption -> te1` (kept, obfuscated)
  - `com.itextpdf.text.pdf.crypto.AESCipherCBCnoPad -> R8$$REMOVED$$CLASS$$515` (inlined/merged by R8 optimization)
  - `org.spongycastle.crypto.engines.AESFastEngine -> a` (kept, obfuscated)
  - `org.spongycastle.crypto.modes.CBCBlockCipher -> nj` (kept, obfuscated)
  - `org.spongycastle.jce.provider.BouncyCastleProvider` (stripped in `usage.txt`; unused)
- Resource literals confirmed in `classes.dex`: `com/itextpdf/text/pdf/fonts/`, `SHA-256`, `MD5`, `glyphlist.txt`, `Helvetica`, `Times-Roman`, `Courier`, `iText`, `unknown encryption`, `unsupported encryption`, `r = 6`, `password`.
- `:app:assembleRelease --no-daemon`: Completed compilation, R8 minification, `lintVitalRelease`, resource shrinking, optimization, Compose mapping merge, and ArtProfile compilation; stopped **exclusively** at `:app:packageRelease` because `/app/applet/my-upload-key.jks` does not exist in this local environment (no signing config weakened or modified).
- **Pending runtime verification:** Successful R8 compilation and mapping inspection do **not** prove runtime correctness on ART. Signed release APK execution of all 17 tools (including AES-256 protect/unlock, PDF opening, fonts, and CameraX scanner) must still be tested on a physical Android device or CI emulator.

---

## D. `unethicalReadingLock` Decision (Objective C)

- **Search scope:** Whole-repository grep for `unethicalReadingLock`, `unethicalreading`, and `synchronized`/`Lock` in `app/src/` and `PdfUtils.kt`.
- **Findings:** `private val unethicalReadingLock = Any()` existed solely at `app/src/main/java/com/example/PdfUtils.kt:63` with **zero** references anywhere in `app/src/main/` or `app/src/test/`. It protected no shared state and was unused after Phase 2 removed `PdfReader.unethicalreading = true`.
- **Decision:** **Removed** line 63 from `PdfUtils.kt`.
- **Concurrency & safety verification:** Added `concurrentPdfOperations_remainSafeAndRejectEncryptedPdfsWithoutGlobalMutation` running 8 concurrent `Dispatchers.Default` coroutines across `extractTextFromPdf`, `mergePdfs`, `protectPdf`, `unlockPdf`, and rejected `compressPdf` on encrypted input; verified zero corruption, proper `MissingPassword` errors, and `PdfReader.unethicalreading == false` throughout.

---

## E. Phase 4B `PdfBox` Pilot Preparation (Objective D)

Phase 3's `:pdf-engine-prototype` remains strictly isolated (verified by `:app:dependencies --configuration releaseRuntimeClasspath`).

### Current Production Boundaries & Minimum Phase 4B Integration Points
1. **Error contract ready:** All 12 UI screens now consume `PdfOperationError` instead of iTextG exceptions. In Phase 4B, add a `PdfBoxErrorTranslator` returning the same `PdfOperationError` values without editing any UI screen.
2. **Engine seam:** Keep `PdfUtils` as the facade (or introduce a thin `ProductionPdfEngineRouter` mirroring `:pdf-engine-prototype`'s `HybridPdfEngineRouter` with zero silent fallback).
3. **Recommended Phase 4B pilot scope (feature-flagged):**
   - `isPdfEncrypted` / page count metadata inspection (avoiding `PdfRenderer` limitations on encrypted PDFs)
   - `extractTextFromPdf` (feeding both `PDF to Text` and `PDF to Word (.docx)`)
   - `protectPdf` / `unlockPdf` (AES-256 `R=6` write + `R=5`/`R=6` read)
   - **Explicitly keep `iTextG` in production** for `compressPdf` (`ObjStm` — `PdfBox 2.0.x` regressed `+15.75%` on `already_objstm`), structural ops, stamping, and authoring.
4. **Password lifecycle:** Adopt `PasswordCredential` (`CharArray` + `close()` zeroing + redacted `toString()`) across `ProtectPdfScreen`/`UnlockPdfScreen` → router → adapter.
5. **Resource & SAF handling:** Preserve `ScratchFileManager` UUID-scoped scratch files on `Dispatchers.IO`, `MemoryUsageSetting.setupTempFileOnly(scratchDir)` for `PdfBox`, explicit `.use { }` stream/descriptor closing, and zero persistent document storage.
6. **Provider safety:** Never call global `Security.removeProvider("BC")` on Android; add narrow `PdfBox-Android` + `BouncyCastle 1.87` R8 rules and `THIRD_PARTY_NOTICES.md` / `OpenSourceLicensesScreen` updates in the same PR as Phase 4B.
7. **Rollback:** Single-flag switch in the explicit router mapping returns `inspect`, `extractText`, `protect`, and `unlock` immediately to `iTextG` without touching UI screens.

---

## F. Regression Verification

| Command | Result |
|---------|--------|
| `./gradlew :app:testDebugUnitTest :app:assembleDebug --no-daemon` | **PASS** — **`39` suites, `251` tests, `0` failures, `0` errors, `0` skipped** (baseline was `38` / `244`, `+7` Phase 4A tests). Debug APK: `15,494,299` bytes. |
| `./gradlew :app:lintDebug :app:lintRelease --no-daemon` | **PASS** — Debug: **`0` Fatal, `0` Error, `61` Warnings**. Release: **`0` Fatal, `0` Error, `62` Warnings**. |
| `./gradlew :app:minifyReleaseWithR8 --no-daemon` | **PASS** — Clean R8 shrink/obfuscate/optimize (`classes.dex` `3.5 MB`, no `missing_rules.txt`). |
| `./gradlew :app:assembleRelease --no-daemon` | **Blocked strictly at `:app:packageRelease`** — missing `/app/applet/my-upload-key.jks` (all compile, R8, `lintVitalRelease`, resource shrink/optimize, Compose mapping, and ArtProfile tasks passed). |
| `./gradlew :pdf-engine-prototype:testDebugUnitTest --no-daemon` | **PASS** — **`7/7` tests passed, `0` failed, `0` skipped** (Phase 3 isolation intact). |
| `:app:dependencies --configuration releaseRuntimeClasspath` grep | **CLEAN** — zero `pdfbox`, `bouncycastle`, `qpdf`, or `pdf-engine-prototype` dependencies. |

---

## G. Security & Offline Verification

- **Source & merged manifests (debug & release):** Only `android.permission.CAMERA` and `com.aistudio.flipp.zkxqpv.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. Zero `INTERNET`, `ACCESS_NETWORK_STATE`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, or `READ_MEDIA_*` permissions.
- **Password handling:** `UnlockPdfScreen` and `ProtectPdfScreen` keep passwords in volatile `remember` state; `PdfOperationError.toUserMessage` removes raw backend `e.message` exposure across the decoupled screens.
- **Global flag safety:** `PdfReader.unethicalreading` remains `false` and is never mutated anywhere in production code.
- **SAF & scratch lifecycle:** Unchanged; zero internal document database and zero network SDKs added.

---

## H. Remaining Risks

- **Verified in Phase 4A:** Compile-time decoupling of all 12 screens, error-mapping unit/Robolectric tests, concurrent PDF safety on JVM, R8 compilation/inlining/mapping inspection, resource preservation in `base.jar`, manifest permission audit, and prototype dependency isolation.
- **NOT verified (pending device/CI):**
  - Signed `:app:assembleRelease` packaging (requires upload keystore in CI/release environment).
  - Real-device/emulator ART execution of the R8-minified APK across all 17 tools (specifically `AESCipherCBCnoPad` inlining behavior on real `protectPdf`/`unlockPdf`, `CameraX`, and `PdfRenderer`).
  - Phase 4B `PdfBox-Android` + `BouncyCastle 1.87` R8 rules and APK size impact (deferred until Phase 4B).
  - QPDF JNI NDK build and 16 KB ELF page-size runtime verification (deferred to Phase 5).

---

## I. Phase 4B Readiness

**Verdict: GO (for a controlled, feature-flagged `PdfBox-Android` pilot of `inspect`, `extractText`, and `R=5`/`R=6` crypto).**

**Prerequisites satisfied in Phase 4A:**
- [x] All 12 UI screens decoupled from `BadPasswordException` via `PdfOperationError` / `PdfErrorMapper`.
- [x] Backend error semantics distinguish `MissingPassword`, `InvalidPassword`, `UnsupportedEncryption`, `CorruptedDocument`, `PermissionDenied`, and `ProcessingFailure` without leaking raw messages or swallowing `CancellationException`.
- [x] Dead `unethicalReadingLock` removed and concurrent safety verified.
- [x] Baseline R8 rules audited and verified via `:app:minifyReleaseWithR8` and `:app:lintRelease`.
- [x] `:app` regression suite green (`39` suites, `251` tests) with zero prototype leakage.

**Phase 4B entry conditions:**
- Keep `iTextG` for `compressLossless` (`ObjStm`), authoring, and stamping until QPDF/parity gates pass.
- Add narrow `PdfBox-Android` / `BouncyCastle 1.87` R8 rules, `THIRD_PARTY_NOTICES.md` / `OpenSourceLicensesScreen` updates, and a physical-device minified-release smoke test before merging the pilot flag on by default.

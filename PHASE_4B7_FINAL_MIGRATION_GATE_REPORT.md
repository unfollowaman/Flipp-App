# Flipp-App — Phase 4B.7 Final Migration Gate Report

**Date:** 2026-12-21  
**Gate Verdict:** **NO-GO FOR PRODUCTION MIGRATION**  
**Pilot Flags Status:**  
- `PdfEnginePilotFlags.DEFAULT_PDFBOX_PILOT_ENABLED` = **`false`**  
- `PdfEnginePilotFlags.DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED` = **`false`**  
- All **17 production tools** remain unchanged on `iTextG 5.5.10` / `PdfRenderer`.

---

## 1. Phase 4B.7 Migration Gate Criteria (Workstream / Section 15)

| # | Gate Criterion | Status | Evidence & Notes |
|---|---|---|---|
| 1 | R=5 Flipp-created single-password unlock on ART | **NOT EXECUTED / BLOCKED** | Implemented in `SafTest` & `Phase4B6ValidationActivity`; host Robolectric passed (`--rerun-tasks`); ART device absent. |
| 2 | R=6 Flipp-created single-password unlock on ART | **NOT EXECUTED / BLOCKED** | Implemented in `SafTest`, `MatrixTest`, `Phase4B6ValidationActivity`; host passed; ART device absent. |
| 3 | Wrong / empty / missing password handling on ART | **NOT EXECUTED / BLOCKED** | Implemented across `SafTest`, `MatrixTest`, `Phase4B6ValidationActivity`; host passed; ART device absent. |
| 4 | User-only authentication rejected before security removal on ART | **NOT EXECUTED / BLOCKED** | Covered across `RC4-40`, `RC4-128`, `AES-128`, `R=5`, `R=6` in `MatrixTest` & `Phase4B6ValidationActivity`; ART device absent. |
| 5 | Owner-authenticated unlock behaves as intended on ART | **NOT EXECUTED / BLOCKED** | Verified in host JVM; `MatrixTest` & `Phase4B6ValidationActivity` test split-owner unlock + reopen; ART device absent. |
| 6 | No unintended permission broadening | **PARTIAL (Host PASS / ART BLOCKED)** | Reopen checks verify owner perms only strip on owner auth; static `PdfReader.unethicalreading == false`; ART execution blocked. |
| 7 | JPX stream preservation works on ART without pixel decoding | **NOT EXECUTED / BLOCKED** | XObject & multi-filter `[/FlateDecode /JPXDecode]` tests packaged in `androidTest` + `r8Validation`; ART device absent. |
| 8 | Actual JPX decode boundary fails controllably when decoder classes absent | **NOT EXECUTED / BLOCKED** | Direct `FilterFactory`, `COSStream`, content-stream JPX & `LinkageError` propagation verified on host; packaged for ART; ART device absent. |
| 9 | R8-minified validation APK installs and executes reachable pilot paths | **BUILD & SIGNING PASS / ART LAUNCH BLOCKED** | `:app:assembleR8Validation` (`5,177,860` B, v2 debug-signed, `4,217,020` B DEX, obfuscated `ut1`/`h32`/`g21`) built & verified; `0` ADB targets. |
| 10 | SAF instrumentation suite executes on Android | **NOT EXECUTED / BLOCKED** | `app-debug-androidTest.apk` (`1,008,765` B, **6 `@Test` methods**, v2 debug-signed) built & verified via `dexdump`; `0` ADB targets. |
| 11 | URI permission, cancellation, and provider failure handling work on Android | **NOT EXECUTED / BLOCKED** | In-process provider hardened & packaged; Level 3 (`DocumentsUI`) & Level 4/5 (OEM/physical providers) remain untested on Android. |
| 12 | No partial output or leaked streams/temp files after failure on ART | **PARTIAL (Host PASS / ART BLOCKED)** | Host tests pass (`0` bytes on reject, `opens == closes`, `0` scratch dirs); ART verification blocked. |
| 13 | No sustained FD or memory growth in measured repeat tests on ART | **NOT EXECUTED / BLOCKED** | `MatrixTest#artF_boundedRepeatLoops...` captures `/proc/self/fd`, Java/native heap, PSS; ART execution blocked. |
| 14 | No unexpected native/JNI dependency or permission expansion | **PASS** *(Static & APK inspection)* | Exact `12` baseline `.so` files (CameraX + `androidx.graphics.path`), zero QPDF/JNI/`jp2-android`; `AndroidManifest` retains `CAMERA` only, `allowBackup=false`. |
| 15 | All 17 production tools remain unchanged on production baseline | **PASS** *(Audit & unit tests)* | Production UI/`PdfUtils.kt`/`UnlockPdfScreen.kt` hold zero references to `PdfBoxProductionAdapter`/`ProductionPdfEngineRouter`/`PdfEnginePilotFlags`. |

---

## 2. Workstream H — Test Harness Reliability Findings & Fixes

| # | Defect / Gap Found | Resolution Applied in Phase 4B.7 | Verification Status |
|---|---|---|---|
| H1 | `ExampleInstrumentedTest.kt` asserted stale `"com.example"` while `app/build.gradle.kts` sets `applicationId = "com.aistudio.flipp.zkxqpv"` | Fixed assertion in `ExampleInstrumentedTest.kt` to `"com.aistudio.flipp.zkxqpv"` and `BuildConfig.APPLICATION_ID`; left production IDs untouched | Compiled & verified in `app-debug-androidTest.apk` DEX (`com.example.ExampleInstrumentedTest#useAppContext`); ART execution blocked |
| H2 | `PdfBoxPilotInstrumentedSafTest.kt:239` leaked `PilotPasswordCredential.fromTempString("ArtSingle#5")` without `.use { ... }` | Wrapped credential cleanly in `.use { pw5 -> ... }` | Compiled into `app-debug-androidTest.apk`; ART execution blocked |
| H3 | `PdfBoxPilotInstrumentedSafTest.kt:239–241` silently masked non-`Success` iTextG results as `ITEXTG` pass | Replaced with explicit `assertTrue(itextMetaRes is ProductionPdfResult.Success && itextMetaRes.backend == ProductionPdfBackend.ITEXTG)` | Compiled into `app-debug-androidTest.apk`; ART execution blocked |
| H4 | `InProcessSafDocumentsProvider` + `PdfBoxPilotInstrumentedSafTest`: untracked pipe threads, no persisted-grant helper, loose `Failure` check on broken pipe, pre-call interrupt timing risk | Tracked `activePipeThreads` joined in `clearAll()`, added `persistedDocumentIds` (`isPersisted`), tightened broken-pipe error class check, added deterministic `simulateSlowPipeForCancel` callback mid-copy | Compiled into `app-debug-androidTest.apk`; ART execution blocked |
| H5 | `androidTest` lacked split-password matrix (`RC4`/`AES-128`/`R=5`/`R=6`), malformed/PubSec inputs, multi-filter JPX, `runWithJpxCodecGuard` propagation, and `/proc/self/fd`/heap repeat loops | Added `PdfBoxPilotInstrumentedMatrixAndResourceTest.kt` (`3` `@Test` methods; total `6` `@Test` methods in `app-debug-androidTest.apk`) | Compiled & confirmed via `dexdump`; ART execution blocked |
| H6 | `Phase4B6ValidationActivity` lacked R8-minified runtime checks for `inspectMetadata`, `inspectEncryption`, `extractText`, empty/null pw, owner-pw unlock, reopen verification, content-stream JPX failure, and non-JPX `LinkageError` propagation | Expanded `Phase4B6ValidationActivity.runSelfCheck(context)` to cover all C3 items (`exported="false"` preserved) | Compiled into `app-r8Validation.apk` (`5,177,860` B); ART execution blocked |

---

## 3. Workstream I — Production Boundary & Security Re-Audit

- **Pilot flags:** `PdfEnginePilotFlags.DEFAULT_PDFBOX_PILOT_ENABLED = false` and `DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED = false` (`PdfEnginePilotConfig.kt:17–18`).
- **Zero production coupling:** Static scan across all `app/src/main/java/com/example/*.kt` (excluding `pdfengine/`) confirms **0 matches** for `PdfBoxProductionAdapter`, `ProductionPdfEngineRouter`, `ItextGProductionAdapter`, `PdfEnginePilotFlags`, `Phase4B6ValidationActivity`, or `unethicalreading`.
- **`PdfReader.unethicalreading`:** Remains `false` (no assignment in source; only a comment at `PdfBoxProductionAdapter.kt:469`).
- **Sensitive logging check:** Static scan across all `app/src/main/java/com/example/pdfengine/*.kt` confirms **0 matches** for `Log.`, `AppLogger.`, or `println(`.
- **R8 & ProGuard hygiene:** `app/proguard-rules.pro` contains strictly `-keepattributes SourceFile,LineNumberTable`, `-renamesourcefileattribute SourceFile`, `-dontwarn com.itextpdf.license.LicenseKey`, `-dontwarn com.gemalto.jp2.JP2Decoder`, and `-dontwarn com.gemalto.jp2.JP2Encoder`. `minifyReleaseWithR8/mapping.txt` & `classes.dex` confirm `PdfBoxProductionAdapter`, `PDDocument`, `ProductionPdfEngineRouter`, and `Phase4B6ValidationActivity` are completely stripped from shipping `release` output.
- **Permissions & manifest isolation:** `app/src/main/AndroidManifest.xml` declares only `android.permission.CAMERA` with `android:allowBackup="false"`. `Phase4B6ValidationActivity` is present **only** in `r8Validation` merged manifest (`android:exported="false"`) and absent from `debug` and `release` merged manifests.
- **Git baseline limitation:** `.git` is absent (`NO_GIT_HISTORY`); production-file stability was verified directly against the current repository contents and Phase 4B.6 baseline records rather than `git diff`.

---

## 4. Workstream J — Build, Signing & Artifact Summary Table

| Artifact / Command | Result | Exact Path & Byte Size | Package / Version | Minified / Signing & Cert Digest (SHA-256) | Permissions / `.so` Native Payloads / Reachability |
|---|---|---|---|---|---|
| **`app-debug.apk`** (`:app:assembleDebug`) | **PASS** | `app/build/outputs/apk/debug/app-debug.apk` (`21,184,997` B) | `com.aistudio.flipp.zkxqpv` (`vCode=1`, `vName=1.0.0-dev`) | Unminified; **v2 debug-signed** (`f89f058f...2f5bd`, `CN=Android Debug`) | `CAMERA` + `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`; `12` `.so` files (CameraX + `graphics.path`); `112` PdfBox assets; production UI cannot reach pilot |
| **`app-debug-androidTest.apk`** (`:app:assembleDebugAndroidTest`) | **PASS** | `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` (`1,008,765` B) | `com.aistudio.flipp.zkxqpv.test` targeting `com.aistudio.flipp.zkxqpv` | Unminified; **v2 debug-signed** (`f89f058f...2f5bd`, `CN=Android Debug`) | `REORDER_TASKS`; `0` `.so` files; `0` PdfBox assets (uses target context); **6 `@Test` methods** verified via `dexdump` |
| **`app-r8Validation.apk`** (`:app:assembleR8Validation`) | **PASS** | `app/build/outputs/apk/r8Validation/app-r8Validation.apk` (`5,177,860` B); `classes.dex` = `4,217,020` B | `com.aistudio.flipp.zkxqpv` (`vCode=1`, `vName=1.0.0-dev`) | **R8-minified** (`isMinifyEnabled=true`, `isShrinkResources=true`, `isDebuggable=false`); **v2 debug-signed** (`f89f058f...2f5bd`) | `CAMERA` + `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`; `12` `.so` files; `112` PdfBox assets; `0` `com.gemalto.jp2.*` classes; pilot reachable ONLY via `exported=false` `Phase4B6ValidationActivity` (production UI unreachable) |
| **`release` R8 DEX** (`:app:minifyReleaseWithR8`) | **PASS** | `app/build/intermediates/dex/release/minifyReleaseWithR8/classes.dex` (`3,667,056` B) | `com.aistudio.flipp.zkxqpv` (`vCode=1`, `vName=1.0.0-dev`) | **R8-minified**; unsigned intermediate | `PdfBoxProductionAdapter`, `PDDocument`, `ProductionPdfEngineRouter`, and `Phase4B6ValidationActivity` completely stripped |
| **`app-release.apk`** (`:app:assembleRelease`) | **BLOCKED** at `:app:packageRelease` | Not created | `com.aistudio.flipp.zkxqpv` | Blocked strictly by missing `/app/applet/my-upload-key.jks` (`49/50` tasks succeeded including `lintVitalRelease`) | — |
| **Lint Debug & Release** | **PASS** | `app/build/reports/lint-results-{debug,release}.xml` | — | `:app:lintDebug`: `0` errors / `62` warnings; `:app:lintRelease`: `0` errors / `63` warnings | Zero new lint errors or warnings introduced |
| **Host Unit Tests (`--rerun-tasks`)** | **PASS** | `:app:testDebugUnitTest` + `:pdf-engine-prototype:testDebugUnitTest` | — | App: **`46` suites / `279` tests / `0` fail / `0` err / `0` skip**; Prototype: **`1` suite / `7` tests / `0` fail / `0` err / `0` skip** | Robolectric SDK 34 JVM only — NOT Android ART |

---

## 5. Blocker Classification (Section 15)

- **Engineering defects:** **`0` open blocking code defects** in pilot scope (4 harness/assertion defects in `ExampleInstrumentedTest`, `PdfBoxPilotInstrumentedSafTest`, `InProcessSafDocumentsProvider`, plus missing C3 coverage in `Phase4B6ValidationActivity` were resolved in Phase 4B.7).
- **Environment limitations (Primary Blocker):**
  1. Zero connected Android physical devices or emulators (`adb devices -l` empty; no `emulator`, no `system-images`, no `/dev/kvm`; no API 26/34/35 platforms).
  2. Absent release upload keystore (`/app/applet/my-upload-key.jks`) blocking `:app:packageRelease`.
  3. Absence of `.git` history limiting automated line-by-line git commit diffing.
- **Third-party / library limitations:** `com.tom-roush:pdfbox-android:2.0.27.0` omits `com.gemalto.jp2.JP2Decoder`/`JP2Encoder` (`MissingImageReaderException` on actual JPX pixel decoding — documented as unsupported by design); immutable `String` password parameter required by `PDDocument.load`.
- **Product-policy decisions:** Enabling `DEFAULT_PDFBOX_PILOT_ENABLED` / `DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED` stays forbidden until full ART + OEM SAF validation clears and product leadership approves migration.
- **Remaining validation tasks (Required before moving off NO-GO):**
  1. Execute `:app:connectedDebugAndroidTest` (all **6 `@Test` methods**) across physical/emulator targets targeting **API 26 (`minSdk`)**, **API 34**, **API 35**, and **API 36 (`targetSdk`)**.
  2. Execute `Phase4B6ValidationActivity.runSelfCheck` inside `app-r8Validation.apk` under **ART** to verify R8-shrunk BouncyCastle/PdfBox asset loading, class/method retention, and absence of `VerifyError`/`NoClassDefFoundError`.
  3. Run Level 3 (`DocumentsUI` picker) and Level 4/5 (OEM & removable storage) SAF tests on physical Android hardware.
  4. Capture ART PSS/RSS, `/proc/<pid>/fd`, Java/native heap metrics, and signed release APK (`my-upload-key.jks` in CI) verification.

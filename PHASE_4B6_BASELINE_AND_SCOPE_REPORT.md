# Flipp-App — Phase 4B.6 Baseline and Scope Report

**Date:** 2026-12-21  
**Scope:** Workstream A (baseline verification, architecture & production isolation audit, pre-existing discrepancies, and clean Phase 4B.6 verification ledger).

---

## 1. Status Classification Key

- **Implemented:** Code, configuration, or harness exists in the workspace.
- **Tested and passed:** Executed directly via Gradle in this environment and passed cleanly.
- **Tested and failed:** Executed directly and failed (expected blocker or regression).
- **Not tested:** Test exists/compiles but was intentionally not run without target hardware.
- **Not testable in current environment:** Blocked by missing Android emulator/device (`adb devices` empty, `/opt/android/sdk/emulator` absent), missing OEM SAF provider runtime, or missing release signing keystore (`my-upload-key.jks`).
- **Inferred but not directly verified:** Reasoning supported by static inspection/host JVM tests without ART runtime execution.

---

## 2. Phase 4B.5 Baseline Verification Summary

Before making any Phase 4B.6 changes, the current checkout was inspected and the Phase 4B.5 claims were checked directly:

| Baseline Claim | Verification Result | Status |
|---|---|---|
| Both pilot flags `false` (`DEFAULT_PDFBOX_PILOT_ENABLED`, `DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED`) | Confirmed `false` in `PdfEnginePilotConfig.kt` lines 17–18 | **Tested and passed** |
| All 17 production tools on `iTextG` / `PdfRenderer` (`PdfUtils.kt`, `UnlockPdfScreen.kt` unchanged) | `grep` confirmed zero references to `com.example.pdfengine` outside `app/src/main/java/com/example/pdfengine/`, tests, and new `r8Validation` harness | **Implemented** (Static audit) |
| Existing Phase 4B.5 reports present (`COMPATIBILITY`, `ANDROID_RUNTIME`, `R8_RUNTIME`, `FINAL_MIGRATION_GATE`) | Verified all four files present and untouched | **Implemented** |
| Baseline tests: `:app` 44 suites / 274 tests, `:pdf-engine-prototype` 7/7 | `./gradlew test ... --no-daemon` passed (`0` fail, `0` err, `0` skip) | **Tested and passed** |
| Baseline debug APK: `21,224,257` bytes | Verified `app/build/outputs/apk/debug/app-debug.apk` = `21,224,257` B prior to Phase 4B.6 changes | **Tested and passed** |
| Baseline lint: `0` errors (`62` debug warnings, `63` release warnings) | Verified via `:app:lintDebug` and `:app:lintRelease` XML reports | **Tested and passed** |
| Baseline R8 compilation & narrow JP2 `-dontwarn` rules | Verified `:app:minifyReleaseWithR8` (`3,667,056` B DEX) and only `JP2Decoder`/`JP2Encoder` `-dontwarn` lines | **Tested and passed** |
| Android ART, real OEM SAF, signed release (`my-upload-key.jks`), minified execution unverified | Confirmed `adb devices` empty, no emulator directory, no `.jks` upload keystore | **Not testable in current environment** |

### Pre-Existing Repository Discrepancies Recorded (Boundary Rule #15)
1. **No `.git` history (`NO_GIT_HISTORY`):** This workspace does not contain a `.git` repository directory, so automated multi-phase git diff comparisons are unavailable; all comparisons were grounded in direct file inspection and Phase 4B.5 reports on disk.
2. **Pre-existing `ExampleInstrumentedTest.kt` `applicationId` mismatch:** `app/src/androidTest/java/com/example/ExampleInstrumentedTest.kt` (line 20) asserts `assertEquals("com.example", appContext.packageName)`, whereas `app/build.gradle.kts` (line 49) defines `applicationId = "com.aistudio.flipp.zkxqpv"`. On real Android ART, `InstrumentationRegistry.getInstrumentation().targetContext.packageName` returns `"com.aistudio.flipp.zkxqpv"`. Left pre-existing file untouched and documented; new Phase 4B.6 instrumentation tests live in `app/src/androidTest/java/com/example/pdfengine/`.

---

## 3. Architecture & Production Boundary Audit

- **Pilot Flags:**
  - `PdfEnginePilotFlags.DEFAULT_PDFBOX_PILOT_ENABLED = false`
  - `PdfEnginePilotFlags.DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED = false`
  - `PdfEnginePilotFlags.PRODUCTION_DEFAULT` routes all operations strictly to `ProductionPdfBackend.ITEXTG`.
- **Prohibited Dependencies:** Zero QPDF, JNI wrapper, NDK, or `jp2-android` dependencies added (`settings.gradle.kts`, `gradle/libs.versions.toml`, `app/build.gradle.kts`, `:app:dependencies --configuration releaseRuntimeClasspath`).
- **Offline & Permission Posture:** Merged `debug`, `release`, and `r8Validation` manifests declare only `android.permission.CAMERA` (optional hardware feature) and AndroidX `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. Zero `INTERNET`, `ACCESS_NETWORK_STATE`, or broad storage permissions.
- **Unethical-Reading Policy:** `PdfReader.unethicalreading` remains strictly `false`.
- **Files Modified / Added in Phase 4B.6:**
  - Modified (narrow error & build harness): `app/src/main/java/com/example/pdfengine/PdfBoxProductionAdapter.kt`, `app/build.gradle.kts`, `CHANGELOG.md`.
  - Added (tests, SAF instrumentation, non-production R8 harness, reports):
    - `app/src/test/java/com/example/Phase4B6EncryptionAndErrorMatrixTest.kt`
    - `app/src/test/java/com/example/Phase4B6JpxAndStressTest.kt`
    - `app/src/androidTest/AndroidManifest.xml`
    - `app/src/androidTest/java/com/example/pdfengine/InProcessSafDocumentsProvider.kt`
    - `app/src/androidTest/java/com/example/pdfengine/PdfBoxPilotInstrumentedSafTest.kt`
    - `app/src/r8Validation/AndroidManifest.xml`
    - `app/src/r8Validation/java/com/example/pdfengine/validation/Phase4B6ValidationActivity.kt`
    - `PHASE_4B6_*.md` (6 reports).

---

## 4. Clean Final Verification Ledger (Non-Cached Test Execution)

| Command | Exit Code | Outcome & Counts | Notes |
|---|---|---|---|
| `./gradlew :app:testDebugUnitTest :pdf-engine-prototype:testDebugUnitTest --rerun-tasks --no-daemon` | `0` | `:app` **46 suites / 279 tests** (`0` fail/err/skip); `:pdf-engine-prototype` **1 suite / 7 tests** (`0` fail/err/skip) | Clean full re-execution (`59 executed`, zero cached skips) |
| `./gradlew :app:compileDebugAndroidTestKotlin :app:assembleDebugAndroidTest --no-daemon` | `0` | Built `app-debug-androidTest.apk` (`973,864` B) | Instrumentation compiled/packaged; ART execution **Not testable in current environment** |
| `./gradlew :app:assembleR8Validation --no-daemon` | `0` | Built `app-r8Validation.apk` (`5,046,788` B, single `classes.dex = 3,951,360` B) | Non-production minified APK; ART execution **Not testable in current environment** |
| `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleR8Validation :app:lintDebug :app:lintRelease :app:minifyReleaseWithR8 --no-daemon` | `0` | `app-debug.apk` = `21,224,406` B; `lintDebug` = `0` err / `62` warn; `lintRelease` = `0` err / `63` warn; `minifyReleaseWithR8/classes.dex` = `3,667,056` B | Verified after all code edits |
| `./gradlew :app:assembleRelease --no-daemon` | `1` | Compiled/linted/minified; stopped cleanly at `:app:packageRelease` | Missing `/app/applet/my-upload-key.jks` |
| `./gradlew :app:dependencies --configuration releaseRuntimeClasspath --no-daemon` | `0` | `itextg:5.5.10`, `pdfbox-android:2.0.27.0`, `bouncycastle 1.87`, `spongycastle 1.47.0.2`, `camerax 1.4.2`, `exifinterface 1.3.7` | Zero QPDF / `jp2-android` |

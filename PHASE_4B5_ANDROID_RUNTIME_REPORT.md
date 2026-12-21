# Flipp-App — Phase 4B.5 Android Runtime & Verification Report

**Date:** 2026-12-21  
**Phase Scope:** Compatibility verification, regression/SAF stress testing, build/lint checks, and Android ART capability audit. Production pilot flags remain strictly `false`; zero production routing changed.

---

## 1. Environment & Runtime Availability Audit

| Property | Inspected State |
|---|---|
| **Attached Devices (`adb devices -l`)** | **None** (`List of devices attached` empty) |
| **Android Emulator (`/opt/android/sdk/emulator`)** | **Absent** (`No such file or directory`) |
| **Release Signing Keystore (`/app/applet/my-upload-key.jks`)** | **Absent** |
| **Installed Android SDK Platforms** | `android-36`, `android-36.1`, `android-37.0` |
| **Host Environment** | `Linux localhost 4.19.0-gvisor x86_64`, `12,288 MB` RAM, OpenJDK `21.0.13.1`, Gradle `9.3.1`, AGP `9.1.1`, Kotlin `2.4.21` |
| **Robolectric Execution Environment** | `org.robolectric:robolectric:4.16.1` (`@Config(sdk = [34])`) |

> **Honest ART Disclosure:** No physical Android device or Android emulator is available in this execution container. Per Phase 4B.5 requirements, **Robolectric host JVM tests are NOT reported as Android ART execution**. All physical-device / ART runtime gates (`R=5`/`R=6` on ART, OEM SAF `DocumentProvider` providers, Android `/proc/self/fd`, process PSS/RSS, and signed release APK execution on device) remain **NOT VERIFIED**.

---

## 2. Full Gradle Verification Results

| Command | Outcome | Exact Output Summary |
|---|---|---|
| `./gradlew :app:testDebugUnitTest --tests ...Phase4B3... --tests ...Phase4B4... --tests ...Phase4B5... --no-daemon` | **PASS** (32s) | `12/12` targeted encryption, permission-parity, JPX, and SAF tests passed |
| `./gradlew test --no-daemon` | **PASS** | `:app` = **44 suites / 274 tests** (`0` failures, `0` errors, `0` skipped); `:pdf-engine-prototype` = **1 suite / 7 tests** (`0` failures, `0` errors, `0` skipped) |
| `./gradlew :app:assembleDebug --no-daemon` | **PASS** | `app-debug.apk` = **`21,224,257` B** |
| `./gradlew :app:lintDebug --no-daemon` | **PASS** | `0` Fatal, `0` Error, **`62` Warnings** |
| `./gradlew :app:lintRelease --no-daemon` | **PASS** | `0` Fatal, `0` Error, **`63` Warnings** |
| `./gradlew :app:minifyReleaseWithR8 --no-daemon` | **PASS** | `classes.dex` = **`3,667,056` B** (baseline; pilot tree-shaken while defaults `false`) |
| `./gradlew :app:assembleRelease --no-daemon` | **49/50 PASS** | Failed strictly at `:app:packageRelease` because `/app/applet/my-upload-key.jks` does not exist |

*Test count progression:* Phase 4B.4 had **43 suites / 271 tests** (+ prototype `7/7`). Phase 4B.5 added `Phase4B5CompatibilityTest` (`+1` suite / `+3` multi-case tests), bringing total verified tests to **44 suites / 274 tests** (+ prototype `7/7`). Existing Phase 4B.3/4B.4 tests were updated strictly where pre-fix divergent user-only unlock assertions conflicted with the newly implemented Phase 4B.5 owner-permission parity rule.

---

## 3. Workstream C & E Coverage Breakdown

| Check | Android ART Status | Host JVM / Robolectric Status | Details |
|---|---|---|---|
| **AES-256 `R=5` & `R=6` Flipp Single-Password Unlock** | **NOT VERIFIED** | **PASS** | Verified via `Phase4B3`, `Phase4B4`, and `Phase4B5CompatibilityTest` |
| **Split-Password User-Only & Empty-User Rejection Parity** | **NOT VERIFIED** | **PASS** | Both `iTextG` & `PdfBox` reject with `InvalidPassword` / `MissingPassword`, `0` output bytes |
| **JPX Preservation (`R=5`/`R=6`/multi-filter/mixed) & Decode Guard** | **NOT VERIFIED** | **PASS** | JPX XObjects preserved untouched; JPX content-stream decode returns `ProcessingFailure(MissingImageReaderException)` |
| **SAF Provider `openFile`, Revoked Grant (`SecurityException`), Missing URI** | **NOT VERIFIED** *(real OEM provider)* | **PASS** *(Robolectric `ContentProvider` + `ProviderInfo`)* | `/ok` succeeds via `openFile`; `/revoked` → `PermissionDenied`; `/missing` & missing file URI → `ProcessingFailure` |
| **SAF Output `IOException` & Cooperative Cancellation** | **NOT VERIFIED** | **PASS** | `OutputStream` failure → `ProcessingFailure`; mid-copy/mid-write interrupts propagate `CancellationException` |
| **40-Page Large PDF + JPX Repeated Lifecycle Cleanup** | **NOT VERIFIED** *(PSS/RSS/`/proc/self/fd` pending)* | **PASS** | `opens=5, closes=5`, zero leftover directories in `cacheDir/pdfbox_pilot/` |
| **Offline & Manifest Permissions Audit** | **PASS** *(static merged manifests)* | **PASS** | Debug & Release merged manifests contain **only** `CAMERA` and `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` |
| **Production Isolation (`PdfUtils`, `UnlockPdfScreen`, flags)** | **PASS** *(static + runtime verification)* | **PASS** | Zero references to `com.example.pdfengine` outside `pdfengine/`; `unethicalreading` untouched (`false`) |

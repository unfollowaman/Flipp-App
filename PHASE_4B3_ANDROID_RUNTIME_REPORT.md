# Flipp-App — Phase 4B.3 Android Runtime, Build & R8 Report

**Date:** 2026-12-20  
**Environment:** OpenJDK `21.0.13.1`, Gradle `9.3.1`, AGP `9.1.1`, Kotlin `2.4.21` (container host JVM only).

---

## 1. Honest Runtime Availability Statement

| Target | Status | Evidence |
|---|---|---|
| **Host JVM / Robolectric SDK 34** | **VERIFIED** | `42` suites, `267` tests PASS (`0` failures, `0` errors, `0` skipped); prototype `7/7` PASS. |
| **Physical Android Device / ADB** | **NOT VERIFIED** | `adb devices -l` empty; no device attached to build container. |
| **Android Emulator / ART Runtime** | **NOT VERIFIED** | `/opt/android/sdk/emulator` does not exist in container. |
| **Signed Release APK Packaging** | **BLOCKED (Keystore Absent)** | `:app:assembleRelease` passed 49/50 tasks and stopped strictly at `:app:packageRelease` because `/app/applet/my-upload-key.jks` does not exist locally. |

No claims are made regarding Android ART performance, real Binder/SAF `ContentResolver` behavior under memory pressure, hardware-backed keystore/provider interactions, or visual Devanagari GSUB glyph shaping on Android devices.

---

## 2. Exact Verification Commands & Results

| Command | Result | Key Metrics |
|---|---|---|
| `./gradlew :app:testDebugUnitTest --no-daemon` | **PASS** (2m 45s) | `42` suites, `267` tests, `0` failures, `0` errors, `0` skipped |
| `./gradlew :app:assembleDebug --no-daemon` | **PASS** (35s) | `app-debug.apk` = **`21,206,386` B** (`+11,728` B vs Phase 4B.2's `21,194,658` B) |
| `./gradlew :app:lintDebug --no-daemon` | **PASS** (2m 6s) | `0` Fatal, `0` Error, `62` Warnings |
| `./gradlew :app:lintRelease --no-daemon` | **PASS** (2m 35s) | `0` Fatal, `0` Error, `63` Warnings |
| `./gradlew :app:assembleRelease --no-daemon` | **49/50 PASS** (3m 27s) | Stopped strictly at `:app:packageRelease` (missing `/app/applet/my-upload-key.jks`). `:app:minifyReleaseWithR8`, `:app:lintVitalRelease`, `:app:optimizeReleaseResources`, `:app:compileReleaseArtProfile` all **PASS**. |
| `./gradlew :pdf-engine-prototype:testDebugUnitTest --no-daemon` | **PASS** (49s) | `HybridPrototypeComparisonTest`: `7/7` PASS |

Pre-existing unrelated compiler warning retained (not introduced in Phase 4B.3): `ScannerShareHelper.kt:58` unnecessary safe call on `ClipData`.

---

## 3. R8 Minification & Consumer Rule Audit

No blanket package-wide `-keep` rules (`com.tom_roush.pdfbox.**` or `org.bouncycastle.**`) were added to `app/proguard-rules.pro`.

| Artifact / Check | Observed Result |
|---|---|
| `app/build/outputs/mapping/release/missing_rules.txt` | **Absent (`False`)** — zero missing R8 rules detected |
| `app/build/intermediates/dex/release/minifyReleaseWithR8/classes.dex` | **`3,667,056` B** (unchanged from Phase 4B.2 — zero dead PdfBox bloat shipped while flags are `false`) |
| Consumer rule in `configuration.txt:496` | `-keep,allowobfuscation class * extends com.tom_roush.pdfbox.pdmodel.encryption.SecurityHandler {` (preserved from `pdfbox-android` AAR consumer `proguard.txt`) |
| `StandardSecurityHandler` (`mapping.txt`) | **Kept & obfuscated** → `z52` |
| `PublicKeySecurityHandler` (`mapping.txt`) | **Kept & obfuscated** → `fp1` |
| `ItextGProductionAdapter` (`usage.txt`) | **Tree-shaken** (unreferenced in `src/main/` while flags default `false`) |
| `PdfBoxProductionAdapter` (`usage.txt`) | **Tree-shaken** (unreferenced in `src/main/` while flags default `false`) |
| `ProductionPdfEngineRouter` (`usage.txt`) | **Tree-shaken** (unreferenced in `src/main/` while flags default `false`) |
| `PDFBoxResourceLoader` (`usage.txt`) | **Tree-shaken** (unreferenced in `src/main/` while flags default `false`) |

**Important R8 Caveat:** Because `ProductionPdfEngineRouter` is not yet wired into any screen/Activity, `PdfBoxProductionAdapter.unlockPdf` itself was not exercised as a minified R8 bytecode path in this phase. When a future phase wires `ProductionPdfEngineRouter` into production behind a live runtime flag, R8 retention for `PDDocument`, `PDEncryption`, `PDCryptFilterDictionary`, `AccessPermission`, and `StandardSecurityHandler` (already kept via consumer rules) MUST be re-verified on an actual R8-minified APK running on ART.

---

## 4. Merged Manifest & Dependency Graph Verification

- **Debug Merged Manifest Permissions:** `['android.permission.CAMERA', 'com.aistudio.flipp.zkxqpv.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION']`
- **Release Merged Manifest Permissions:** `['android.permission.CAMERA', 'com.aistudio.flipp.zkxqpv.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION']`
- **Zero** `INTERNET`, `ACCESS_NETWORK_STATE`, or broad storage permissions.
- **Release Runtime Classpath (`:app:dependencies --configuration releaseRuntimeClasspath`):**
  - `com.tom-roush:pdfbox-android:2.0.27.0`
  - `org.bouncycastle:bcpkix-jdk15to18:1.72 -> 1.87`
  - `org.bouncycastle:bcprov-jdk15to18:1.72 -> 1.87`
  - `org.bouncycastle:bcutil-jdk15to18:1.72 -> 1.87`
  - Zero `:pdf-engine-prototype` dependency leakage; zero `qpdf` / native PDF libraries.

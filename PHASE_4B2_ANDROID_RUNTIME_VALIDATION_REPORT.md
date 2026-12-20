# Phase 4B.2 — Android Runtime Validation Report

**Status:** **PARTIALLY COMPLETE / CONDITIONAL** — Full JVM/Robolectric SDK 34 validation, debug APK build, lint, and R8 release compilation completed; **physical-device and Android emulator ART runtime execution were NOT possible in this build environment.**  
**Build Variant Scope:** Debug APK built & inspected; release R8/shrink/lintVital/ArtProfile verified (unsigned locally due to absent `my-upload-key.jks`).

---

## 1. Test Environment Details

Verified directly in this execution container:

| Property | Actual Value |
| :--- | :--- |
| **Physical Android Devices (`adb devices -l`)** | **None attached** (`List of devices attached` empty) |
| **Android Emulator Binary (`/opt/android/sdk/emulator`)** | **Not installed** (`No such file or directory`) |
| **Installed SDK Platforms (`/opt/android/sdk/platforms`)** | `android-36`, `android-36.1`, `android-37.0` |
| **Available CLI Tools** | `/opt/android/sdk/platform-tools/adb`, `/opt/android/sdk/cmdline-tools/latest/bin/avdmanager` |
| **Host JDK** | OpenJDK `21.0.13.1` LTS (`Temurin-21.0.13.1+2`) |
| **Gradle / AGP / Kotlin** | Gradle `9.3.1`, AGP `9.1.1`, Kotlin `2.4.21` |
| **Robolectric Runtime** | `org.robolectric:robolectric:4.16.1` (`@Config(sdk = [34])`) |
| **Target SDK Matrix** | `minSdk = 26`, `targetSdk = 36`, `compileSdk = 36.1` |

> **Honest Scope Statement:** No Android emulator, ART runtime, or physical Android device (API 26, 34, 35, or 36) is available in this container. In accordance with Phase 4B.2 rules, **JVM/Robolectric results are NOT claimed as physical-device or ART verification.**

---

## 2. Build, APK, Lint & R8 Results

| Check | Exact Command | Result |
| :--- | :--- | :--- |
| **App Unit & Robolectric Suite** | `./gradlew :app:testDebugUnitTest --no-daemon` | **PASS** — `41` suites, **`262` tests**, `0` failures, `0` errors, `0` skipped (`+1` suite / `+5` tests vs Phase 4B.1) |
| **Prototype Isolation Suite** | `./gradlew :pdf-engine-prototype:testDebugUnitTest --no-daemon` | **PASS** — **`7/7`** tests passing (`HybridPrototypeComparisonTest`) |
| **Debug APK Build** | `./gradlew :app:assembleDebug --no-daemon` | **PASS** — `app/build/outputs/apk/debug/app-debug.apk` (**`21,194,658` bytes**, `+23,400` B vs Phase 4B.1) |
| **Lint Debug** | `./gradlew :app:lintDebug --no-daemon` | **PASS** — `0` Fatal, `0` Error, **`62` Warnings** |
| **Lint Release** | `./gradlew :app:lintRelease --no-daemon` | **PASS** — `0` Fatal, `0` Error, **`63` Warnings** |
| **Release Build / R8** | `./gradlew :app:assembleRelease --no-daemon` | **49/50 tasks PASS** (compile, `:app:checkReleaseDuplicateClasses`, `:app:mergeReleaseJavaResource`, `:app:minifyReleaseWithR8`, `:app:lintVitalRelease`, `:app:convertShrunkResourcesToBinaryRelease`, `:app:optimizeReleaseResources`, `:app:mergeReleaseComposeMapping`, `:app:compileReleaseArtProfile`). Failed **strictly** at `:app:packageRelease` because `/app/applet/my-upload-key.jks` does not exist locally. |

### Release R8 & Minification Findings (Important!)
- `app/build/outputs/mapping/release/missing_rules.txt`: **Not generated** (zero missing R8 rules).
- `app/build/intermediates/dex/release/minifyReleaseWithR8/classes.dex`: **`3,667,056` bytes (`3.50 MiB`)**.
- **`usage.txt` / `mapping.txt` inspection:**
  - `com.tom_roush.pdfbox.pdmodel.encryption.StandardSecurityHandler -> z52` is **kept and obfuscated** via PdfBox-Android's consumer `proguard.txt`.
  - **`com.example.pdfengine.PdfBoxProductionAdapter` and `com.tom_roush.pdfbox.android.PDFBoxResourceLoader` appear in `usage.txt` (tree-shaken)** because `ProductionPdfEngineRouter` is not yet wired into any live UI screen or `MainActivity` path.
  - **Implication:** Passing R8 today does **not** verify runtime survival of `PdfBoxProductionAdapter`, `PDFBoxResourceLoader`, or `PDFTextStripper` once actually called from a production screen; R8 reflection/resource retention must be re-verified when wired to a live caller (Phase 4B.3 / future pilot).

### Manifest & Offline Privacy Verification
- `app/src/main/AndroidManifest.xml`, merged debug manifest, and merged release manifest declare **only**:
  - `android.permission.CAMERA` (optional PDF Scanner)
  - `com.aistudio.flipp.zkxqpv.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (AndroidX internal)
- **Zero** `INTERNET`, `ACCESS_NETWORK_STATE`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, or `READ_MEDIA_*` permissions.

---

## 3. Runtime Check Status Matrix

| # | Runtime Check | Status in This Container | Evidence / Remaining Requirement |
| ---: | :--- | :--- | :--- |
| 1 | PdfBox classes load successfully | **JVM PASS / ART PENDING** | Verified on OpenJDK 21 / Robolectric SDK 34; physical-device ART classloading pending |
| 2 | `PDFBoxResourceLoader.init()` works | **JVM PASS / ART PENDING** | Loads cleanly in Robolectric SDK 34 (asset bundling verified in debug APK in Phase 4B.1); real APK asset decompression on Android storage pending |
| 3 | Fonts & resources accessible | **JVM PASS / ART PENDING** | `DejaVuSans.ttf`, `NotoSansDevanagari-VF.ttf`, and bundled PdfBox AFM/glyphlist/BidiMirroring resources verified |
| 4 | SAF PDF opening (`content://` URIs) | **JVM PASS / OEM SAF PENDING** | Verified with `ShadowContentResolver` (`valid`, `empty_stream`, `denied`, `midRead IO`, `interrupt`) and `file://` `FileNotFoundException`; real OEM DocumentProvider testing pending |
| 5 | Metadata reading | **PASS (JVM) / ART PENDING** | `title`, `author`, `subject`, `creator`, `producer`, `pdfVersion`, `pageCount`, dimensions, rotation, encryption verified |
| 6 | Text extraction | **PASS WITH CAVEAT (JVM) / ART PENDING** | Exact normalized match on 20p & image-only; rotated 90°/270° line-split quirk discovered on default `PDFTextStripper()` (`sortByPosition = true` fixes it) |
| 7 | Large files (50p & 100p) | **PASS (JVM) / ART PENDING** | 50p (10×) and 100p (`33,145 B`) passed cleanly on JVM with `MemoryUsageSetting.setupTempFileOnly()`; real low-RAM device (2–3 GB) testing pending |
| 8 | Resource & stream closure | **PASS (JVM) / ART PENDING** | `openCount == streamCloseCount` verified on success, mid-read `IOException`, and cooperative interruption; zero leftover scratch dirs |
| 9 | Repeated operations / memory stability | **PASS (JVM) / ART PENDING** | 10 consecutive cycles × 4 fixtures passed cleanly with bounded host-JVM heap delta; real Android PSS/RSS/FD (`/proc/self/fd`) profiling pending |
| 10 | Zero unexpected network access | **PASS (Static)** | Zero network permissions and zero HTTP/telemetry dependencies in manifest/classpath |

---

## 4. Physical-Device & API Matrix Verification Status

| Target Environment | Status |
| :--- | :--- |
| Android 8.0 (API 26) — device/emulator | **NOT VERIFIED** (no device/emulator in container) |
| Android 14 (API 34) — device/emulator | **NOT VERIFIED** (Robolectric SDK 34 only; `ShadowPdfRenderer` is a no-op) |
| Android 15 (API 35) — device/emulator | **NOT VERIFIED** (no device/emulator in container) |
| Android 16 (API 36) — device/emulator | **NOT VERIFIED** (Robolectric SDK 36 also fails on `PdfRenderer` `FileDescriptor.getOwnerId$()`) |
| Signed Release APK runtime | **NOT VERIFIED** (`my-upload-key.jks` unavailable locally; signing must run in CI or authorized device environment) |

---

## 5. Runtime Failures & Defects Discovered in Phase 4B.2

1. **Fixed in Phase 4B.2 (`PdfBoxProductionAdapter.kt`):** `ContentResolver.openInputStream` failures were previously routed through `translatePdfBoxThrowable` / `PdfErrorMapper`, causing `FileNotFoundException` to be misclassified as `CorruptedDocument` and `SecurityException` (without keywords like `"permission"`/`"denied"`/`"uri"`) to be misclassified as `MissingPassword`. SAF URI open is now isolated so `SecurityException` always maps to `PermissionDenied` and `FileNotFoundException` always maps to `ProcessingFailure`.
2. **Documented (NOT silently altered):** `PDFTextStripper()` with default `sortByPosition = false` breaks 90°/270° rotated horizontal text lines into vertical single-character lines (`rotated_line_exact_match=false`). Setting `sortByPosition = true` fixes rotated line reconstruction (`rotated_sortByPosition_matches=true`) but introduces multi-column reading-order trade-offs.
3. **Documented (`PdfBox-Android` release R8 note):** `PdfBoxProductionAdapter` and `PDFBoxResourceLoader` are currently tree-shaken in release R8 because no UI screen references them yet.
4. **Known pre-existing warning (unchanged):** `ScannerShareHelper.kt:58` compiler warning (`Unnecessary safe call on a non-null receiver of type 'ClipData'`); `bcpkix-jdk15to18:1.87` lint warning (`TrustAllX509TrustManager`).

---

## 6. Remaining Limitations & Required Follow-Up

Before enabling PdfBox-Android for any production user traffic:
1. Run an instrumented/device smoke suite on physical hardware or CI emulators covering **API 26, API 34, API 35, and API 36** (both debug and signed release minified APKs).
2. Measure Android **PSS/RSS**, GC pauses, `/proc/self/fd` count, and cold-start `PDFBoxResourceLoader.init()` latency on low-RAM hardware (2–3 GB RAM).
3. Test real OEM SAF providers (Google Drive, Downloads, SD card, OneDrive/local providers) including revoked URI permissions and multi-megabyte scanned PDFs.
4. Re-verify R8 `mapping.txt` and runtime decryption once `ProductionPdfEngineRouter` is reachable from a live build flavor / integration harness.

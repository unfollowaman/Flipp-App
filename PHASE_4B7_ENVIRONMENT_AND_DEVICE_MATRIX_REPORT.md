# Flipp-App — Phase 4B.7 Environment & Device Matrix Report

**Date:** 2026-12-21  
**Scope:** Workstream A — Container/SDK/device discovery, emulator feasibility evaluation, and Android ART target strategy.  
**Decision Impact:** Confirms physical Android hardware, Android emulator, and API system images are **unavailable** in the execution container; runtime ART execution is **BLOCKED BY ENVIRONMENT**.

---

## 1. Evidence Classification Summary

| Category | Item | Status |
|---|---|---|
| Environment inspection | `adb`, Android SDK, platforms, build-tools, KVM, system images, JDK, Gradle, RAM, disk | **Executed and passed** |
| Device & emulator discovery | Connected physical devices (`adb devices -l`), local AVDs | **Executed — 0 targets present** |
| Emulator provisioning | Downloading/booting API 26/34/35/36 system images | **Blocked by environment** *(no `emulator` binary, no `system-images`, no `/dev/kvm`, offline sandbox)* |
| Host & APK verification | Debug, `androidTest`, `r8Validation`, Release R8, lint, Robolectric unit tests | **Executed and passed** |
| On-device Android ART execution | API 26, API 34, API 35, API 36 runtime execution | **Not executed / Blocked by environment** |

---

## 2. Discovered Container & Toolchain Inventory

| Component | Measured / Verified Value | Source / Evidence |
|---|---|---|
| **Host OS & Kernel** | `Linux 4.19.0-gvisor x86_64` (gVisor container sandbox) | Kernel / runtime environment |
| **Hardware Virtualization (`/dev/kvm`)** | **Absent** | `/dev/kvm` not present in sandbox |
| **RAM / Disk** | `12,288` MiB total (`8,859` MiB free); `756G` free disk | Container host check |
| **Java Runtime** | OpenJDK `21.0.13.1` | Build JVM runtime |
| **Gradle / Kotlin / AGP** | Gradle `9.3.1` / Kotlin `2.2.21` / `compileSdk = 36.1`, `minSdk = 26`, `targetSdk = 36` | `app/build.gradle.kts`, Gradle build logs |
| **ANDROID_SDK_ROOT** | `/opt/android/sdk` | Environment configuration |
| **ADB (`platform-tools`)** | `/opt/android/sdk/platform-tools/adb` (`Android Debug Bridge version 1.0.41 / Version 37.0.3-16887417`) | Direct binary check |
| **`adb devices -l`** | `List of devices attached` (**empty — 0 physical devices, 0 emulators**) | Direct `adb devices -l` execution |
| **Installed SDK Platforms** | `android-36`, `android-36.1`, `android-37.0` (**no `android-26`, `android-34`, or `android-35` platforms**) | `/opt/android/sdk/platforms` |
| **Installed Build-Tools** | `36.0.0`, `37.0.0` (`apksigner`, `aapt2`, `dexdump` verified in `36.0.0`) | `/opt/android/sdk/build-tools` |
| **Emulator Binary & System Images** | **`emulator/` absent; `system-images/` absent** | `/opt/android/sdk` inspection |
| **Upload Keystore (`my-upload-key.jks`)** | **Absent** (`debug.keystore` = `2,650` B present) | Root workspace check |
| **Git Metadata (`.git`)** | **Absent** (`NO_GIT_HISTORY`) | Root workspace check |

---

## 3. Target Acquisition Priority Evaluation

1. **Connected physical Android device (authorized):** Checked via `adb devices -l`; returned empty list (`0` devices attached). **Blocked by environment.**
2. **Existing compatible emulator:** Checked SDK for running emulators and AVD images; zero emulators running and `emulator` directory absent. **Blocked by environment.**
3. **Create/boot emulator from installed SDK components:** Both `/opt/android/sdk/emulator` and `/opt/android/sdk/system-images` are absent, `/dev/kvm` is unavailable inside gVisor `4.19.0`, and SDK image downloads are unsupported/infeasible without virtualization. **Blocked by environment.**
4. **Independent Phase 4B.7 engineering work:** Completed instrumentation repairs, test-harness reliability audit, expanded ART & resource test suite, enhanced `r8Validation` harness, `apksigner` / `aapt2` / `dexdump` verification, clean `--rerun-tasks` host unit suites, debug/androidTest/`r8Validation`/release R8 builds, lint, and production boundary re-audit.

---

## 4. Desired API Coverage Plan (For External Target Execution)

| Target API | Purpose in Phase 4B.7 | Container Status | Required External Evidence |
|---|---|---|---|
| **API 26 (minSdk)** | Lowest supported Android (`ParcelFileDescriptor`, older `ContentResolver`, early BouncyCastle/ART DEX verification) | **Blocked by environment** | Physical device or emulator API 26 (`adb` logcat + connectedTest XML + `Phase4B6ValidationActivity`) |
| **API 34** | Modern ART behavior parity with Robolectric SDK 34 baseline + scoped SAF behavior | **Blocked by environment** | Physical device or emulator API 34 connectedTest + `r8Validation` |
| **API 35** | Modern strict background/storage/edge behavior + 16KB page / ART compatibility | **Blocked by environment** | Physical device or emulator API 35 connectedTest + `r8Validation` |
| **API 36 (targetSdk)** | `targetSdk = 36` platform parity + modern SAF picker/provider behavior | **Blocked by environment** | Physical/OEM API 36 device (`app-debug-androidTest.apk`, `app-r8Validation.apk`, OEM DocumentsProvider, system picker) |

**Exact Reproducible Runbook Once an Authorized Android Device/Emulator Is Attached:**
```bash
# 1. Verify target authorization & metadata
adb devices -l
adb shell getprop ro.build.version.sdk
adb shell getprop ro.product.cpu.abilist

# 2. Install & execute minified R8 validation APK (debug-signed for ART validation)
adb install -r app/build/outputs/apk/r8Validation/app-r8Validation.apk
# (Or run instrumentation test harness / validation activity invocation as debug/test setup permits)

# 3. Install & run full Phase 4B.7 Android instrumentation suite (6 @Test methods)
./gradlew :app:connectedDebugAndroidTest --no-daemon

# 4. Capture runtime telemetry & crash check
adb logcat -d -s FlippArtResource AndroidRuntime PdfBoxProductionAdapter | head -n 200
```
*(Remember: `Phase4B6ValidationActivity` intentionally remains `android:exported="false"` in shipping/non-exported manifests so external callers cannot launch it arbitrarily; invoke `Phase4B6ValidationActivity.runSelfCheck(context)` via instrumentation or a local temporary adb debug wrapper only inside an isolated validation run, without committing `exported="true"`.)*

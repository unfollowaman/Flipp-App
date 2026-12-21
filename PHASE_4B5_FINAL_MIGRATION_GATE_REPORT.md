# Flipp-App — Phase 4B.5 Final Migration Gate Report

**Date:** 2026-12-21  
**Scope:** Compatibility resolution (`JPXFilter` + password/permission parity) and Android runtime / R8 verification of the isolated `PdfBox-Android` pilot (`DEFAULT_PDFBOX_PILOT_ENABLED = false`, `DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED = false`).

---

## 1. Final Phase 4B.5 Gate Table

| Gate | Required Result | Phase 4B.5 Verdict | Evidence / Blocker |
|---|---|---|---|
| **R8 `JPXFilter` rule & compile compatibility** | Pass / Fail | **PASS** | Narrow `-dontwarn com.gemalto.jp2.JP2Decoder` & `JP2Encoder` in `app/proguard-rules.pro` (no blanket keeps, no JNI `jp2-android`). Reachable full-app R8 `8.10.9-dev` exits `0` (`4,489,816` B DEX). |
| **JPX preservation & codec boundary guard** | Pass / Fail | **PASS** *(Host JVM)* | `Phase4B5CompatibilityTest`: single/multi-filter/malformed/mixed/R=5/R=6 JPX streams preserved on unlock/inspect/extract; genuine JPX decode fails cleanly (`ProcessingFailure(MissingImageReaderException)`); unrelated `NoClassDefFoundError` / `LinkageError` not swallowed. **ART execution NOT VERIFIED.** |
| **Password & permission semantics parity** | Pass / Fail | **PASS** *(Host JVM)* | `PdfBoxProductionAdapter.unlockPdf` enforces `isOwnerAuthenticated == true` before `isAllSecurityToBeRemoved = true`: Flipp single-pw R=5 & R=6 unlock cleanly; user-only & empty-user unlocks rejected (`InvalidPassword`/`MissingPassword`, `0` bytes), matching `iTextG`. **ART execution NOT VERIFIED.** |
| **R=5 Android ART unlocking** | Verified / Not verified | **NOT VERIFIED** | No physical Android device (`adb devices` empty) or emulator (`/opt/android/sdk/emulator` absent). Host JVM PASS. |
| **R=6 Android ART unlocking** | Verified / Not verified | **NOT VERIFIED** | Same container limitation. Host JVM PASS across all single-pw, owner-pw, Unicode, and JPX R=6 fixtures. |
| **Output integrity** | Verified / Not verified | **NOT VERIFIED** *(ART)* | Host JVM PASS (`iTextG` + `PdfBox` reopen, JPX raw stream equality, text/metadata/page preservation). |
| **SAF behaviour & cancellation/cleanup** | Verified / Not verified | **NOT VERIFIED** *(real OEM ART)* | Host JVM PASS (`openFile` ok/revoked/missing, failing `OutputStream`, mid-copy/mid-write `CancellationException`, 40p/JPX 5× & 25× lifecycles with `0` scratch dirs). Real OEM `DocumentProvider` testing pending. |
| **R8-minified runtime execution** | Verified / Not verified | **NOT VERIFIED** | R8 compilation/retention **VERIFIED** (`R8_EXIT=0`, `mapping.txt` & `usage.txt` checked); **signed APK packaging blocked on missing `my-upload-key.jks`**, and ART runtime execution unavailable. |
| **Full Gradle regression & lint suite** | Pass / Fail | **PASS** | `./gradlew test` (`:app` **44 suites / 274 tests**, `:pdf-engine-prototype` **7/7**, `0` fail/err/skip); `:app:assembleDebug` (`21,224,257` B); lint Debug `0/0/62` & Release `0/0/63`; `:app:minifyReleaseWithR8` PASS. |
| **Security & offline posture review** | Pass / Conditional | **PASS (Host JVM / Static)** | Zero network/broad-storage permissions (`CAMERA` + `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` only); zero production leakage (`com.example.pdfengine` isolated; `unethicalreading = false`); single-open-password policy preserved. *(Remaining inherent limit: `PDDocument.load` takes immutable `java.lang.String`.)* |
| **Production migration readiness** | Go / Conditional Go / No-Go | **NO-GO** | Code-level compatibility blockers (`JPXFilter` & permission-semantics divergence) are **resolved**, **but production migration MUST NOT start** until a signed R8-minified APK is executed and verified on real Android hardware / ART emulator (`API 26` + modern `API 34–36`) covering R=5, R=6, JPX streams, OEM SAF providers, and PSS/RSS/FD telemetry. |

---

## 2. Summary of Resolved vs Remaining Blockers

- **Resolved in Phase 4B.5:**
  1. `JPXFilter` / JPEG 2000 compatibility without violating the zero-JNI/NDK constraint (`runWithJpxCodecGuard`, `MissingImageReaderException`, stream preservation during unlock, narrow `-dontwarn com.gemalto.jp2.JP2Decoder`/`JP2Encoder` R8 rules).
  2. Owner-permission unlocking parity (`isOwnerAuthenticated` enforcement in `PdfBoxProductionAdapter.unlockPdf`, matching `iTextG` `unethicalreading = false` while keeping Flipp single-password R=5/R=6 unlocking working cleanly).
- **Remaining Mandatory Gate Before Future Migration:**
  1. Execute a **signed R8-minified release build** on **real Android ART hardware / CI emulator (`API 26` + `API 34–36`)** using a temporary internal validation harness, verifying `R=5`, `R=6`, JPX-bearing PDFs, OEM SAF URIs, `/proc/self/fd`, and PSS/RSS telemetry before enabling any pilot flag or touching `UnlockPdfScreen`.

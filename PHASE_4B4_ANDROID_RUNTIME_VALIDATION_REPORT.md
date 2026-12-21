# Flipp-App — Phase 4B.4 Android Runtime Validation Report

**Date:** 2026-12-20  
**Phase Scope:** Verification-focused validation of the isolated, disabled-by-default Phase 4B.3 AES-256 (`R=5` / `R=6`) unlocking pilot. Zero production functionality migrated; `DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED` remains `false`; `PdfUtils.kt` and all 17 production tools remain unchanged.

---

## 1. Environment & Device Details

Probed directly in this execution container:

| Property | Verified Value |
|---|---|
| **Physical Android Devices (`adb devices -l`)** | **None** (`List of devices attached` empty) |
| **Android Emulator (`/opt/android/sdk/emulator`)** | **Not installed** (`No such file or directory`) |
| **Android SDK Platforms** | `android-36`, `android-36.1`, `android-37.0` |
| **Host OS / Kernel / Arch** | `Linux localhost 4.19.0-gvisor x86_64 GNU/Linux` |
| **Host Memory** | `12,288 MB` total (`8,292 MB` available, `0 MB` swap) |
| **Host JDK** | OpenJDK `21.0.13.1` LTS (`Temurin-21.0.13.1+2`) |
| **Gradle / AGP / Kotlin** | Gradle `9.3.1`, AGP `9.1.1`, Kotlin `2.4.21` |
| **App SDK Targets** | `minSdk = 26`, `targetSdk = 36`, `compileSdk = 36.1` |
| **Robolectric Runtime** | `org.robolectric:robolectric:4.16.1` (`@Config(sdk = [34])`) |
| **Release Signing Keystore (`my-upload-key.jks`)** | **Absent** (no keystore generated or invented) |

> **Strict Honesty Statement:** Neither a physical Android device nor an Android emulator/ART runtime is available in this container. **No host JVM / Robolectric result is claimed as Android ART verification.** All Android ART, real OEM SAF `DocumentProvider`, process PSS/RSS, and R8-minified runtime execution gates remain **NOT VERIFIED**.

---

## 2. Test & Build Execution Results

| Command | Status | Exact Verified Result |
|---|---|---|
| `./gradlew test --no-daemon` | **PASS** (2m 10s) | `:app` = **43 suites / 271 tests** (`0` fail, `0` err, `0` skip); `:pdf-engine-prototype` = **1 suite / 7 tests** (`UP-TO-DATE`, `0` fail) |
| `./gradlew :app:testDebugUnitTest --tests com.example.Phase4B4GapValidationTest --no-daemon` | **PASS** (29s) | `4/4` tests PASS (`userPasswordUnlockSemanticsDifferBetweenItextGAndPdfBox`, `emptyUserPasswordAndUnicodePasswordsOnR5AndR6`, `malformedEncryptDictAndPreAuthNonDisclosureAndErrorSanitization`, `midWriteCancellationAndRepeated25xLifecycleCleanup`) |
| `./gradlew :app:assembleDebug --no-daemon` | **PASS** (11s) | `app-debug.apk` = **`21,206,386` B** |
| `./gradlew :app:lintDebug --no-daemon` | **PASS** (48s) | `0` Fatal, `0` Error, **`62` Warnings** |
| `./gradlew :app:lintRelease --no-daemon` | **PASS** (9s) | `0` Fatal, `0` Error, **`63` Warnings** |
| `./gradlew :app:minifyReleaseWithR8 --no-daemon` | **PASS** (17s) | `UP-TO-DATE`; baseline `classes.dex` = `3,667,056` B (pilot tree-shaken) |
| `./gradlew :app:assembleRelease --no-daemon` | **49/50 PASS** (11s) | Failed strictly at `:app:packageRelease`: `signingConfigData.storeFile` `/app/applet/my-upload-key.jks` does not exist |

*Note on test-count delta:* Phase 4B.3 baseline was **42 suites / 267 tests** (+ prototype `7/7`). Phase 4B.4 added `Phase4B4GapValidationTest` (`+1` suite / `+4` tests) to close uncovered gaps, bringing the total to **43 suites / 271 tests** (+ prototype `7/7`). Zero existing tests were modified, weakened, or removed.

---

## 3. R=5 and R=6 Unlocking & Edge-Case Results

| Scenario | Android ART | Host JVM / Robolectric SDK 34 |
|---|---|---|
| AES-256 `R=5` owner-password unlock | **NOT VERIFIED** | **PASS** (`iTextG` & `PdfBox`, `Phase4B3` + `Phase4B4`) |
| AES-256 `R=5` restricted **user-password** unlock | **NOT VERIFIED** | **DIVERGENCE FOUND** (`iTextG` → `InvalidPassword`; `PdfBox` → `Success`, strips restrictions) |
| AES-256 `R=6` user-password unlock | **NOT VERIFIED** | **PASS** (`PdfBox` → `Success`, `authenticatedAsOwner=false`; `iTextG` → `UnsupportedEncryption`) |
| AES-256 `R=6` owner-password unlock | **NOT VERIFIED** | **PASS** (`PdfBox` → `Success`, `authenticatedAsOwner=true`) |
| Empty user password (`""`) on owner-locked `R=5` | **NOT VERIFIED** | `iTextG` → `MissingPassword`; `PdfBox` → `Success` (`authenticatedAsOwner=false`) |
| Empty user password (`""`) on owner-locked `R=6` | **NOT VERIFIED** | `PdfBox` → `Success` (`authenticatedAsOwner=false`) |
| Unicode UTF-8 password (`"caféपास्वर्ड#4B4"`) | **NOT VERIFIED** | **PASS** (`iTextG` R=5, `PdfBox` R=5, `PdfBox` R=6) |
| Wrong password & missing password | **NOT VERIFIED** | **PASS** (`InvalidPassword` / `MissingPassword`) |
| Unsupported encryption (`/V 5 /R 7`, `/Adobe.PubSec`) | **NOT VERIFIED** | **PASS** (`UnsupportedEncryption` on `PdfBox`) |
| Malformed `/Encrypt` dicts (`/V (bad)`, missing `/O`/`/U`, missing `/CF`) | **NOT VERIFIED** | **PASS (safe failure)** — `PdfBox` → `UnsupportedEncryption`, `iTextG` → `CorruptedDocument` |
| Corrupted PDF (`%PDF-1.7\nBAD_DATA`) | **NOT VERIFIED** | **PASS** (`CorruptedDocument`) |

Revision detection continues to derive strictly from parsed `/Encrypt` dictionary metadata (`classifyEncryptionScheme`: `/Filter`, `/V`, `/R`, `/Length`, `StmF`/`StrF` CFM), with `iTextG`'s `reader.cryptoMode` fallback used exclusively when iTextG `5.5.10` removes `/Encrypt` from `trailer` post-decryption.

---

## 4. CRITICAL Finding: Password & Permission Semantics Divergence

Measured directly in `Phase4B4GapValidationTest.userPasswordUnlockSemanticsDifferBetweenItextGAndPdfBox` and `emptyUserPasswordAndUnicodePasswordsOnR5AndR6`:

- **`iTextG 5.5.10` (`PdfReader.unethicalreading == false`):**
  - Refuses to unlock an `R=5` PDF with a restricted **user-only** password (`Failure(InvalidPassword)`).
  - Refuses to unlock an owner-locked `R=5` PDF with an **empty/missing** user password (`Failure(MissingPassword)`).
  - Succeeds only when opened with the **owner** password (`authenticatedAsOwner == true`).
- **`PdfBox-Android 2.0.27.0` (`doc.isAllSecurityToBeRemoved = true`):**
  - **Allows** unlocking `R=5` and `R=6` PDFs with a **user-only** password OR an **empty** user password (`password = null`).
  - Captures `sourcePermissions` (`authenticatedAsOwner == false`, `canPrint=false`, `canExtractContent=false`, `canModify=false`, `canExtractForAccessibility=true`) before stripping security, **but the resulting unencrypted PDF loses all owner permission restrictions** (`isEncrypted == false`, `permissions == null`).
- **Implication for future UX:** Silently routing `UnlockPdfScreen` through `PdfBox` would change Flipp's established ethical-unlocking contract relative to `iTextG`. A future production phase MUST explicitly decide whether to enforce owner-password-only unlocking on `PdfBox` (matching `iTextG`) or clearly surface that unlocking strips document restrictions.

*Note on `r6EmptyUser` fixture:* The test omitted `setCanModifyAnnotations(false)` on PdfBox's `AccessPermission()`, leaving PdfBox's default `canModifyAnnotations = true` accurately reflected in the snapshot.

---

## 5. Output Integrity, SAF Behaviour, Cancellation & Resources

- **Output Integrity (Host JVM):** Phase 4B.3 verified all **9/9** R=6 fixtures (`single_1p`, `multi_20p`, `large_50p`, `huge_100p`, `rotated_4p`, `image_8p`, `mixed_sizes`, `objstm_compressed`, `hindi_mixed`) reopened cleanly on **both** `iTextG` and `PdfBox` (`isEncrypted == false`, exact page counts, dimensions, rotations, metadata, text). Android ART integrity remains **NOT VERIFIED**.
- **SAF Behaviour (Host JVM / `ShadowContentResolver`):** `SecurityException` maps to `PermissionDenied` (never `MissingPassword`), `FileNotFoundException` maps to `ProcessingFailure` (never `CorruptedDocument`), failing `OutputStream` maps to `ProcessingFailure`. Real OEM `ContentResolver` / `DocumentProvider` testing (Drive, Downloads, SD card, revoked grants, destination picker cancel) remains **NOT VERIFIED**.
- **Cancellation & Cleanup (Host JVM):** Mid-copy and mid-write thread interrupts propagate `CancellationException` and never return `Success`. **Caveat:** If cancellation occurs mid-copy into a caller-supplied SAF `OutputStream`, partial bytes may already be written; the caller (future UI layer) must delete/abandon the SAF destination URI on failure or cancellation.
- **Repeated Lifecycle (Host JVM):** `Phase4B4GapValidationTest` executed **25 consecutive R=6 unlocks**: `opens=25, closes=25, lastBytes=1069, uniqueSizes=1`, zero leftover directories in `cacheDir/pdfbox_pilot/`.
- **Memory & Performance:** Host JVM measurements from Phase 4B.3 (`R=5`: `iTextG` 1–6 ms vs `PdfBox` 2–8 ms; `R=6`: `PdfBox` 8–16 ms; output delta +0.4–1.2 KB on `PdfBox`). **Android PSS/RSS, `/proc/self/fd`, flash I/O latency, and low-RAM GC behavior remain NOT VERIFIED.** Note also: `ItextGProductionAdapter.unlockPdf` stages output in an in-memory `ByteArrayOutputStream` (heap pressure risk on very large PDFs), whereas `PdfBoxProductionAdapter.unlockPdf` stages to a UUID-isolated temp file on disk.

---

## 6. Security Review Summary

| Check | Status | Notes |
|---|---|---|
| Immutable Java `String` password lifetime | **KNOWN LIMITATION** | `PDDocument.load` requires `java.lang.String`; complete memory zeroisation cannot be claimed. `PilotPasswordCredential` zeros its own buffers on `close()` and redacts `toString()`. |
| Pre-auth metadata non-disclosure | **PASS (Host JVM)** | Unauthenticated `inspectMetadata` / `inspectEncryption` on `PdfBox` return `MissingPassword` with zero title/metadata leakage. |
| Error / exception message sanitization | **PASS (Host JVM)** | Verified wrong password, secret password, and body text never appear in `ProductionPdfResult.toString()` or `toUserMessage(...)`. |
| Malformed `/Encrypt` dicts | **PASS (Host JVM)** | No crashes or false successes (`PdfBox` → `UnsupportedEncryption`; `iTextG` → `CorruptedDocument`). |
| Offline posture & manifest permissions | **PASS** | Debug & Release merged manifests declare **only** `CAMERA` and `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. Zero network/storage permissions. |
| Production isolation | **PASS** | `grep` confirmed zero references to `com.example.pdfengine` outside that package and zero `unethicalreading` occurrences in `app/src/main/`. |
| Optional `JPXFilter` (`jp2-android`) dependency | **OPEN FINDING** | See `PHASE_4B4_R8_RUNTIME_REPORT.md` — unbundled `com.gemalto.jp2.JP2Decoder`/`JP2Encoder` breaks R8 when `PdfBoxProductionAdapter` is reachable; JPEG2000-compressed streams would fail with `NoClassDefFoundError` at runtime if decoded without it. |

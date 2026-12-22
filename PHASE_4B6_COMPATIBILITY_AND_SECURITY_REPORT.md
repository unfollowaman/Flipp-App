# Flipp-App — Phase 4B.6 Compatibility, Error Parity, Security & Dependency Report

**Date:** 2026-12-21  
**Scope:** Workstreams B (Encryption & Owner-Permission Matrix), C (JPX Preservation & Decode Boundary), G (Error Mapping & Malformed Robustness), and H (Security, Dependencies & Release Audit).

---

## 1. Workstream B — Encryption & Owner-Permission Matrix (Host JVM / Robolectric SDK 34)

**Status:** **Tested and passed** *(Host JVM / Robolectric only; Android ART execution **Not testable in current environment**)*  
**Primary Suite:** `app/src/test/java/com/example/Phase4B6EncryptionAndErrorMatrixTest.kt` (`workstreamB_flippSinglePasswordR5AndR6Matrix`, `workstreamB_externalSplitPasswordAndLegacySchemesMatrix`) + `Phase4B5CompatibilityTest.workstreamB_flippSinglePasswordUnlocksAndSplitPasswordParityMatchesItextG`.

| Case | Scheme | Credential | Expected | Actual `PdfBoxProductionAdapter` | Actual `ItextGProductionAdapter` | Output Atomicity & Reopen Check |
|---|---|---|---|---|---|---|
| Flipp single-pw `PdfUtils.protectPdf` | AES-256 `R=5` | Correct | Unlock `Success`, `authenticatedAsOwner=true` | **PASS** (`Success`, owner `true`) | **PASS** (`Success`, owner `true`) | Reopened unencrypted on both; text intact |
| Flipp single-pw `R=6` | AES-256 `R=6` | Correct | PdfBox `Success` (`owner=true`); iTextG `UnsupportedEncryption` | **PASS** (`Success`, owner `true`) | **PASS** (`UnsupportedEncryption`) | Reopened unencrypted on both; text intact |
| Flipp single-pw `R=5` & `R=6` | `R=5`, `R=6` | Wrong / `""` / `null` | `InvalidPassword` (wrong) / `MissingPassword` (`""` or `null`) | **PASS** (`InvalidPassword` / `MissingPassword`) | **PASS** (`R=5` matches; `R=6` `UnsupportedEncryption`) | `destFile.length() == 0L`, `0` scratch dirs |
| External split-pw (`RC4-40`, `RC4-128`, `AES-128`, `R=5`) | `V=1/2/4/5` | User-only | Restricted perms (`print/copy/modify=false`), **REJECT** unlock (`InvalidPassword`) | **PASS** (`InvalidPassword`) | **PASS** (`InvalidPassword`, `unethicalreading=false`) | `0` output bytes written |
| External split-pw (`R=6`) | `AES_256_R6` | User-only | PdfBox **REJECT** (`InvalidPassword`), iTextG `UnsupportedEncryption` | **PASS** (`InvalidPassword`) | **PASS** (`UnsupportedEncryption`) | `0` output bytes written; restrictions never stripped |
| External split-pw (all 5 schemes) | `RC4` / `AES-128` / `R=5` / `R=6` | Owner-only | Unlock `Success`, `authenticatedAsOwner=true` | **PASS** (`Success` on all 5) | **PASS** (`Success` on RC4/AES-128/R=5; R=6 `UnsupportedEncryption`) | Reopened unencrypted on both engines |
| External split-pw (all 5 schemes) | `RC4` / `AES-128` / `R=5` / `R=6` | Wrong / `null` | `InvalidPassword` / `MissingPassword` | **PASS** | **PASS** (`UnsupportedEncryption` on R=6) | `destFile.length() == 0L` |
| Empty user (`""`) + non-empty owner (`AES-128`, `R=5`, `R=6`) | `AES-128`, `R=5`, `R=6` | `null` or `""` | Reject `MissingPassword` (never unlock without owner proof) | **PASS** (`MissingPassword`) | **PASS** (`MissingPassword` AES-128/R=5) | `0` output bytes; owner pw unlocks cleanly |
| Unencrypted PDF | `UNENCRYPTED` | `null` or unused pw | Unlock `Success` (`UNENCRYPTED`, `owner=null`) | **PASS** | **PASS** | Reopened unencrypted; marker text intact |

---

## 2. Workstream C — JPX / JPEG 2000 Preservation & Decode Boundary

**Status:** **Tested and passed** *(Host JVM)*; decode/preserve on ART device **Not testable in current environment**.  
**Primary Suite:** `Phase4B6JpxAndStressTest.workstreamC_jpxPreservationAcrossEncryptionAndDecodeBoundaries` + `Phase4B5CompatibilityTest.workstreamA_jpxPreservedOnUnlockAndGuardedOnDecode`.

- **Call-Path & Preservation Audit:**
  - `inspectMetadata`, `inspectEncryption`, ordinary `extractText`, and `unlockPdf` read/copy/rewrite `/JPXDecode` image XObject streams at the COS stream layer (`PDDocument.load` / `PDDocument.save`) without rasterizing or invoking `JPXFilter.readJPX`.
  - Tested preserved fixtures: plain `/JPXDecode` image XObject, malformed image payload inside `/JPXDecode` XObject, multi-filter `[/FlateDecode /JPXDecode]` image XObject, `AES-128` JPX, `AES-256 R=5` JPX, and `AES-256 R=6` JPX. Raw `COSName.JPX_DECODE` filter and raw stream bytes matched `sampleJpxBytes()` byte-for-byte after unlocking (**Note:** visual pixel fidelity is explicitly **Not tested** because no JPEG 2000 raster decoder is bundled).
- **Real Decode & Encode Boundary Verification:**
  - Direct `FilterFactory.INSTANCE.getFilter(COSName.JPX_DECODE).decode(...)` in `pdfbox-android:2.0.27.0` throws `MissingImageReaderException: Cannot read JPX image: JP2Android is not installed.` natively.
  - Content-stream `/Filter /JPXDecode` text extraction (valid header + malformed payload) maps cleanly to `ProductionPdfResult.Failure(PdfOperationError.ProcessingFailure(cause = MissingImageReaderException))` with safe user message fallback.
  - `COSStream().createOutputStream(COSName.JPX_DECODE)` write-encode path fails cleanly with `IOException` rather than crashing with an uncaught `LinkageError`.
  - `PdfBoxProductionAdapter.runWithJpxCodecGuard` catches `NoClassDefFoundError` strictly when matching `com.gemalto.jp2.JP2Decoder`, `com.gemalto.jp2.JP2Encoder`, or `com.tom_roush.pdfbox.filter.JPXFilter` frames, wrapping it into `MissingImageReaderException`. Unrelated `NoClassDefFoundError`, `UnsatisfiedLinkError`, and `ExceptionInInitializerError` propagate unhandled.
- **`proguard-rules.pro` Audit:** Verified exact `-dontwarn` directives are limited to `-dontwarn com.itextpdf.license.LicenseKey`, `-dontwarn com.gemalto.jp2.JP2Decoder`, and `-dontwarn com.gemalto.jp2.JP2Encoder` (compilation-only warning suppression; **zero JPEG 2000 runtime support**).

---

## 3. Workstream G — Error Mapping & Malformed-Input Parity Table

**Code Refinement Applied:**
1. Source SAF/stream read `IOException`s (`e !is EOFException`) during `copyUriToTempFile` in `PdfBoxProductionAdapter.kt` (lines 213–215, 432–434) now return `ProcessingFailure(cause = e)` directly, preventing provider error messages containing `"stream"`, `"missing"`, or `"pdf"` from being misclassified as `CorruptedDocument`.
2. Added structural PDF keywords (`"page tree"`, `"dictionary"`, `"catalog"`) to `PdfBoxProductionAdapter.translatePdfBoxThrowable` (lines 176–178) so PdfBox's `IOException: Page tree root must be a dictionary` on truncated/trailerless PDFs maps accurately to `CorruptedDocument`.

| Failure Class | PdfBox Pilot Mapping | iTextG Adapter Mapping | Preserved Difference / Notes |
|---|---|---|---|
| Missing password (`null` / `""` on encrypted PDF) | `MissingPassword` | `MissingPassword` (R=1..5); `UnsupportedEncryption` (R=6) | iTextG 5.5.10 throws `"Unknown encryption type R = 6"` before password verification |
| Invalid password (or user-only password on unlock) | `InvalidPassword` | `InvalidPassword` (R=1..5); `UnsupportedEncryption` (R=6) | Parity enforced via `isOwnerAuthenticated` check |
| Unsupported encryption (`V=5/R=7`, `Adobe.PubSec`) | `UnsupportedEncryption` | `UnsupportedEncryption` | Both engines reject deterministically |
| Corrupted PDF (`0`-byte, garbage, no trailer, invalid `/Root`) | `CorruptedDocument` | `CorruptedDocument` | Tested cleanly |
| Truncated header (`"%PDF-"`) | `CorruptedDocument` | `ProcessingFailure` (`StringIndexOutOfBoundsException`) | Meaningful real difference preserved; iTextG indexes version offset blindly (`length 5`) |
| SAF Permission denied (`SecurityException`) | `PermissionDenied` | `PermissionDenied` | Zero misclassification as password prompt |
| Missing source (`FileNotFoundException`) | `ProcessingFailure` | `ProcessingFailure` | Maps to I/O/processing failure |
| Provider I/O failure (`IOException`) | `ProcessingFailure` | Maps via `PdfErrorMapper` (`ProcessingFailure` or `CorruptedDocument` if wrapped in `InvalidPdfException`) | Fixed in `PdfBoxProductionAdapter` source copy boundary |
| Unsupported JPX decode | `ProcessingFailure(MissingImageReaderException)` | N/A | Safe user fallback string |
| Unexpected internal exception (`IllegalStateException`) | `ProcessingFailure` | `ProcessingFailure` | Verified secret strings / raw causes never appear in `toUserMessage(...)` or `toString()` |

---

## 4. Workstream H — Security, Dependency & Release Readiness Audit

- **Runtime Dependencies (`:app:dependencies --configuration releaseRuntimeClasspath`):**
  - Preserved: `com.itextpdf:itextg:5.5.10`, `com.madgag:scprov-jdk15on:1.47.0.2`, `scpkix-jdk15on:1.47.0.2`.
  - Pilot (gated off): `com.tom-roush:pdfbox-android:2.0.27.0` + pinned `org.bouncycastle:{bcprov,bcpkix,bcutil}-jdk15to18:1.87`.
  - Absent: **Zero** QPDF, `jp2-android`, Retrofit/OkHttp/Ktor, or custom JNI native libraries.
- **Native `.so` APK Audit (`unzip -l app-debug.apk` & `unzip -l app-r8Validation.apk`):**
  - Identical 3 pre-existing `.so` payloads across 4 ABIs (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`): `libandroidx.graphics.path.so`, `libimage_processing_util_jni.so` (CameraX), `libsurface_util_jni.so` (CameraX). Zero new `.so` binaries introduced.
- **Permission Audit:** Merged manifests across `debug`, `release`, and `r8Validation` declare strictly `CAMERA` and `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`.
- **Credential & Log Hygiene:** `grep` confirmed zero `Log.` / `AppLogger` calls inside `pdfengine/`, `PdfErrorMapper.kt`, and `PdfOperationError.kt`. `PilotPasswordCredential.toString()` returns `"PilotPasswordCredential(***)"` and zeroes internal char/UTF-8 arrays on `close()`. Inherent JVM/PdfBox limitation unchanged: `PDDocument.load` accepts an immutable `java.lang.String`, whose heap copy cannot be overwritten by app code.
- **Release Packaging Audit:** `./gradlew :app:assembleRelease --no-daemon` passed compilation, lintVital, and `:app:minifyReleaseWithR8`, stopping cleanly at `:app:packageRelease` because `/app/applet/my-upload-key.jks` does not exist (**Not testable in current environment**).

# Flipp-App — Phase 4B.5 Compatibility Resolution Report

**Date:** 2026-12-21  
**Phase Scope:** Compatibility resolution & verification for the isolated, disabled-by-default `PdfBoxProductionAdapter` pilot (`DEFAULT_PDFBOX_PILOT_ENABLED = false`, `DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED = false`).  
**Non-Migration Guarantee:** Zero production tools modified; `PdfUtils.kt`, `UnlockPdfScreen.kt`, `ProtectPdfScreen.kt`, and `AndroidManifest.xml` remain completely untouched; zero JNI/NDK/QPDF dependencies introduced.

---

## 1. Workstream A — JPEG 2000 (`JPXFilter` / `/JPXDecode`) Compatibility

### 1.1 Bytecode & Dependency Audit (`pdfbox-android:2.0.27.0`)
Inspecting `com.tom_roush.pdfbox` bytecode inside `pdfbox-android-2.0.27.0.aar` confirmed:
- `FilterFactory.<clinit>` instantiates `new JPXFilter()`, whose constructor only calls `Filter.<init>()` (zero eager loading of `com.gemalto.jp2.*`).
- `com.gemalto.jp2.JP2Decoder` is referenced solely inside `JPXFilter.readJPX(...)` (guarded at runtime via `Class.forName("com.gemalto.jp2.JP2Decoder")`, throwing `MissingImageReaderException("Cannot read JPX image: JP2Android is not installed.")` before parsing codestream bytes).
- `com.gemalto.jp2.JP2Encoder` is referenced directly inside `JPXFilter.encode(...)` without a `Class.forName` pre-check.
- `COSWriter.visitFromStream(COSStream)` used by `PDDocument.save(...)` copies stream payloads via `COSStream.createRawInputStream()`. Therefore, `unlockPdf`, `inspectMetadata`, `inspectEncryption`, and `extractText` on PDFs containing `/JPXDecode` image XObjects **do not invoke `JPXFilter.decode(...)` or `encode(...)`** and preserve raw JPX streams intact.

### 1.2 Option Evaluation
| Option | Decision | Rationale |
|---|---|---|
| **Approach 1:** Add `com.gemalto.jp2:jp2-android` / `io.github.michaldvorak-gemalto:jp2-android:1.1.0` | **REJECTED** | Bundles native C/C++ OpenJPEG JNI `.so` libraries, violating Phase 4B.5's strict ban on JNI/NDK dependencies and introducing multi-ABI bloat plus 16 KB ELF page-alignment requirements. |
| **Approach 2:** Distinguish PDF unlocking/inspection from JPX decoding & narrowly guard the JPX codec boundary | **SELECTED** | Preserves `/JPXDecode` image streams during unlock/metadata/text, avoids JNI dependencies, and safely handles actual JPX decode failures without uncaught errors. |

### 1.3 Minimal Implementation (`PdfBoxProductionAdapter.kt`)
1. Added narrow `runWithJpxCodecGuard` around `PDDocument.load(...)`, `block(loaded)` (`inspectMetadata`, `extractText`, `inspectEncryption`), and `loaded.save(outFile)`:
   - Catches **only** `NoClassDefFoundError` matching `JP2Decoder`, `JP2Encoder`, or `JPXFilter` frames (`isJpxMissingClassError`), converting it into `MissingImageReaderException` (which translates to controlled `PdfOperationError.ProcessingFailure`).
   - Any unrelated `NoClassDefFoundError` or other `LinkageError` (e.g., `UnsatisfiedLinkError`) is **not** caught or suppressed and propagates directly.
2. Updated `translatePdfBoxThrowable` to classify `MissingImageReaderException` as `PdfOperationError.ProcessingFailure(cause)` **before** `CorruptedDocument` keyword matching (`"missing"`).
3. Does **not** reject entire PDFs solely because an image XObject declares `/Filter /JPXDecode`.

### 1.4 Verification Matrix (`Phase4B5CompatibilityTest.workstreamA_jpxPreservedOnUnlockAndGuardedOnDecode`)
| Case | Tested Operation(s) | Result (Host JVM / Robolectric) |
|---|---|---|
| Ordinary PDF (no JPX) | `inspectMetadata`, `extractText`, `unlockPdf` | **PASS** |
| Single-filter `/JPXDecode` image XObject | `inspectMetadata`, `extractText`, `unlockPdf` | **PASS** (stream & text preserved) |
| Malformed `/JPXDecode` image payload (non-decoded) | `inspectMetadata`, `extractText`, `unlockPdf` | **PASS** (text/structure preserved) |
| Multi-filter `[/FlateDecode /JPXDecode]` image XObject | `inspectMetadata`, `extractText`, `unlockPdf` | **PASS** (`[/FlateDecode /JPXDecode]` array preserved) |
| Mixed `/JPXDecode` + raw RGB image + text | `inspectMetadata`, `extractText`, `unlockPdf` | **PASS** |
| AES-256 `R=5` with `/JPXDecode` image (before & after unlock) | `inspectEncryption`, `extractText`, `unlockPdf`, `iTextG`+`PdfBox` reopen | **PASS** (raw JPX bytes identical before & after unlock) |
| AES-256 `R=6` with `/JPXDecode` image (before & after unlock) | `inspectEncryption`, `extractText`, `unlockPdf`, `iTextG`+`PdfBox` reopen | **PASS** (raw JPX bytes identical before & after unlock) |
| Genuine JPX decode path (`/JPXDecode` page content stream via `PDFTextStripper`) | `extractText` | **PASS** — returns `Failure(ProcessingFailure(MissingImageReaderException))`, `toUserMessage` returns safe fallback |
| Narrow guard proof (`JP2Decoder`/`JP2Encoder` vs unrelated `NoClassDefFoundError` & `UnsatisfiedLinkError`) | `runWithJpxCodecGuard` | **PASS** — JPX errors translated cleanly; unrelated `NoClassDefFoundError` and `UnsatisfiedLinkError` rethrown untouched |

---

## 2. Workstream B — Password & Permission Semantics Alignment

### 2.1 Root Cause & Policy Check
- Flipp's `ProtectPdfScreen` and `PdfUtils.protectPdf` use a single open-password policy (`userPassword == ownerPassword`).
- Bytecode inspection of `iTextG 5.5.10` (`PdfReader.isOpenedWithFullPermissions()` + `PdfStamperImp.<init>`) confirms that with `PdfReader.unethicalreading == false`, `iTextG` refuses to write an unlocked PDF unless authenticated with owner privileges (`InvalidPassword` when a user-only password is supplied; `MissingPassword` when null/empty).
- Bytecode inspection of `PdfBox-Android` (`StandardSecurityHandler.prepareForDecryption`) confirms `isOwnerPassword(...)` runs first—so single-password PDFs (`user == owner`) authenticate with `AccessPermission.isOwnerPermission() == true`—whereas split-password PDFs opened with only a user password or empty user password yield `isOwnerPermission == false`.
- Previously, `PdfBoxProductionAdapter.unlockPdf` unconditionally set `loaded.isAllSecurityToBeRemoved = true`, stripping owner restrictions on split-password PDFs.

### 2.2 Minimal Implementation (`PdfBoxProductionAdapter.kt`)
Inside `unlockPdf`, immediately after reading `readEncryptionInfo(loaded)` and **before** `loaded.isAllSecurityToBeRemoved = true` or saving:
- If `loaded.isEncrypted && info.permissions?.isOwnerAuthenticated != true`, abort cleanly and return `ProductionPdfResult.Failure` (`PdfOperationError.InvalidPassword` if a non-empty password was supplied, else `PdfOperationError.MissingPassword`) with `0` bytes written to caller `OutputStream`.
- Unencrypted PDFs, Flipp-created single-password PDFs (`user == owner`), and owner-authenticated split-password PDFs continue unlocking with `authenticatedAsOwner == true`.
- Zero UI changes, zero owner-password UI controls, and `PdfReader.unethicalreading` remains `false`.

### 2.3 Verification Matrix (`Phase4B5CompatibilityTest`, `Phase4B4GapValidationTest`, `Phase4B3EncryptionPilotTest`)
| Scenario | `iTextG` | `PdfBox` (Phase 4B.5) | Notes |
|---|---|---|---|
| Flipp `PdfUtils.protectPdf` single-pw `R=5` | **Success** | **Success** (`authenticatedAsOwner=true`) | Parity verified |
| Single-password `R=6` (`user == owner`) | `UnsupportedEncryption` *(expected legacy)* | **Success** (`authenticatedAsOwner=true`) | Reopens unencrypted on `iTextG` & `PdfBox` |
| Split-password `R=5` with **user-only** password | `Failure(InvalidPassword)` | `Failure(InvalidPassword)` (`0` bytes written) | **Parity restored** |
| Split-password `R=6` with **user-only** password | `UnsupportedEncryption` | `Failure(InvalidPassword)` (`0` bytes written) | Owner restrictions preserved |
| Split-password `R=5` with **empty-user** (`null` / `""`) | `Failure(MissingPassword)` | `Failure(MissingPassword)` (`0` bytes written) | **Parity restored** |
| Split-password `R=6` with **empty-user** (`null` / `""`) | `UnsupportedEncryption` | `Failure(MissingPassword)` (`0` bytes written) | Owner restrictions preserved |
| Split-password `R=5` / `R=6` with **owner** password | **Success** (`R=5`) / `UnsupportedEncryption` (`R=6`) | **Success** (`authenticatedAsOwner=true`) | Output unencrypted on reopen |
| Unicode UTF-8 password (`"caféपास्वर्ड#4B4"`) | **Success** (`R=5`) | **Success** (`R=5` & `R=6`) | Verified |
| Both pilot flags `false` + default routing untouched | `ITEXTG` active | Lazy `isInitialized == false` | Verified |

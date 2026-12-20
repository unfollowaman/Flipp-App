# Flipp-App — Phase 4B.3 Controlled AES-256 Encryption & Unlocking Pilot Report

**Status:** Complete (Disabled-by-Default Isolated Pilot)  
**Date:** 2026-12-20  
**Scope:** Isolated, default-off `PdfBox-Android 2.0.27.0` AES-256 (`R=5` / `R=6`) unlocking pilot alongside `iTextG 5.5.10`. Zero changes to `PdfUtils.kt`, `UnlockPdfScreen.kt`, `ProtectPdfScreen.kt`, or any of Flipp's 17 production tools.

---

## 1. Executive Summary

Phase 4B.3 implemented and verified dictionary-driven PDF encryption classification, permission-snapshot inspection, and controlled AES-256 (`R=5` / `R=6`) unlocking inside `com.example.pdfengine` behind a **separate, disabled-by-default** feature flag:

- `PdfEnginePilotFlags.DEFAULT_PDFBOX_PILOT_ENABLED = false` (Phase 4B.1/4B.2 read-only metadata/text pilot)
- `PdfEnginePilotFlags.DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED = false` (Phase 4B.3 unlocking pilot — strictly independent of read-only flags)

No UI toggles were added, no existing production screen was migrated, `PdfUtils.kt` was left untouched (`PdfReader.unethicalreading` remains `false`), and zero silent fallback exists between backends.

**Headline findings (host JVM / Robolectric SDK 34 only — physical Android device / ART NOT VERIFIED):**
- `PdfBox-Android 2.0.27.0` reads and unlocks both AES-256 **R=5** (`V=5, R=5, AESV3`) and **R=6** (`V=5, R=6, AESV3`) with separate user and owner passwords, matching `iTextG 5.5.10` permission snapshots field-for-field on R=5.
- `iTextG 5.5.10` continues to reject AES-256 **R=6** with `PdfOperationError.UnsupportedEncryption` (`InvalidPdfException("Unknown encryption type R = 6")`).
- All **9/9** R=6 structural/content integrity fixtures (`single_1p`, `multi_20p`, `large_50p`, `huge_100p`, `rotated_4p`, `image_8p`, `mixed_sizes`, `objstm_compressed`, `hindi_mixed`) unlocked cleanly and reopened cleanly on **both** `iTextG` and `PdfBox` with `isEncrypted == false`, exact page counts, dimensions, rotations, metadata, and text.
- Unsupported encryption dictionaries (`/V 5 /R 7` and `/Filter /Adobe.PubSec`) initially fell through to `ProcessingFailure` in `PdfBoxProductionAdapter`; fixed by mapping both PdfBox error messages directly to `PdfOperationError.UnsupportedEncryption`.
- Full test suite: **42 suites, 267 tests PASS, 0 failures, 0 errors, 0 skipped** (up from 41 suites / 262 tests). Prototype module: **7/7 PASS**.

---

## 2. Files Modified & Created

| Path | Change |
|---|---|
| `app/src/main/java/com/example/pdfengine/PdfEnginePilotConfig.kt` | Added `DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED = false`, `pdfBoxR6UnlockPilotEnabled`, and independent `PdfEnginePilotSelector.selectUnlockBackend(flags)`. |
| `app/src/main/java/com/example/pdfengine/ProductionPdfContracts.kt` | Added `PdfEncryptionScheme`, `PdfPermissionSnapshot`, `PdfEncryptionInfo`, `PdfUnlockReport`, pure dictionary helper `classifyEncryptionScheme(...)`, and default `inspectEncryption`/`unlockPdf` methods on `PilotPdfEngineAdapter`. |
| `app/src/main/java/com/example/pdfengine/ProductionPdfEngineRouter.kt` | Added `resolveUnlockBackend()`, `inspectEncryption(...)` (gated by read-only flag), and `unlockPdf(...)` (gated exclusively by `pdfBoxR6UnlockPilotEnabled`, zero silent fallback). |
| `app/src/main/java/com/example/pdfengine/ItextGProductionAdapter.kt` | Added `readEncryptionInfo(...)` (dictionary-first with `reader.cryptoMode` fallback only when iTextG strips `/Encrypt` from trailer post-decryption), `inspectEncryption(...)`, `unlockPdf(...)` (memory-staged before writing caller `OutputStream`), SAF open error isolation, and cooperative interrupt checks. |
| `app/src/main/java/com/example/pdfengine/PdfBoxProductionAdapter.kt` | Added `readEncryptionInfo(...)` via `PDEncryption` + `PDCryptFilterDictionary` + `AccessPermission`, `inspectEncryption(...)`, `unlockPdf(...)` (temp-file staging in UUID-isolated cache dir, non-empty validation before writing caller `OutputStream`, `outputStream` write `IOException` → `ProcessingFailure`, unconditional `opDir.deleteRecursively()`), and mapped `Adobe.PubSec` / unsupported revision handler failures to `UnsupportedEncryption`. |
| `app/src/test/java/com/example/Phase4B3EncryptionPilotTest.kt` | Added 5-test Robolectric SDK 34 suite covering classification, R=5/R=6 user/owner auth, permissions, error matrix, 9-fixture integrity matrix, performance/memory comparison, and feature-flag isolation. |

**Confirmed untouched:** `PdfUtils.kt`, `UnlockPdfScreen.kt`, `ProtectPdfScreen.kt`, `AndroidManifest.xml`, `app/build.gradle.kts`, `gradle/libs.versions.toml`, `app/proguard-rules.pro`, and all 17 production tools.

---

## 3. Dictionary-Driven Encryption Classification

`classifyEncryptionScheme(...)` inspects parsed `/Encrypt` dictionary fields strictly (never raw byte scans and never equating AES-256 alone with `R=6`):

| Condition | Classification |
|---|---|
| `isEncrypted == false` | `UNENCRYPTED` |
| `filter != null && filter != "Standard"` (e.g., `Adobe.PubSec`) | `UNSUPPORTED` |
| `V = 1` or `V = 2` | `RC4_40_OR_128` |
| `V = 4` with `StmF`/`StrF` CFM = `V2` | `RC4_40_OR_128` |
| `V = 4` with `StmF`/`StrF` CFM = `AESV2` (or null CFM with 128-bit length) | `AES_128` |
| `V = 5, R = 5` | `AES_256_R5` |
| `V = 5, R = 6` | `AES_256_R6` |
| Any other `V`/`R` (e.g., `V=5, R=7`, `V=5, R=4`, `V=9`) | `UNSUPPORTED` |

### Adapter-Specific Caveats
1. **iTextG trailer stripping:** iTextG `5.5.10` removes `/Encrypt` from `reader.trailer` after decrypting during `PdfReader` construction. `ItextGProductionAdapter.readEncryptionInfo` falls back to `reader.cryptoMode` **only** when `encryptDict == null && isEncrypted`. Because iTextG `5.5.10` rejects `R=6` during construction, `cryptoMode == PdfWriter.ENCRYPTION_AES_256` on an opened reader corresponds strictly to `V=5/R=5`.
2. **PdfBox unauthenticated inspection:** `PDDocument.load` rejects encrypted PDFs without a valid password by throwing `InvalidPasswordException`. Consequently, unauthenticated `inspectEncryption` on `PdfBoxProductionAdapter` returns `PdfOperationError.MissingPassword` rather than inspecting `/Encrypt` prior to authentication.
3. **Password zeroisation limit:** All 16 `PDDocument.load(...)` overloads and `StandardDecryptionMaterial` accept/return immutable `java.lang.String`. `PilotPasswordCredential` zeros its own `CharArray` and UTF-8 buffers on `close()` and redacts `toString()` to `PilotPasswordCredential(***)`, and `PdfBoxProductionAdapter` creates the temporary `String(pwChars)` only inside `useChars { ... }`, **but complete JVM memory zeroisation cannot be claimed.**

---

## 4. Defect Found & Resolved During Phase 4B.3

| Defect | Root Cause | Resolution |
|---|---|---|
| `ItextGProductionAdapter.readEncryptionInfo` returned `UNSUPPORTED` for valid R=5 PDFs | `PdfReader` removes `/Encrypt` from `trailer` after decryption in iTextG `5.5.10`, leaving `encryptDict == null`. | Added `reader.cryptoMode` fallback strictly when `encryptDict == null && isEncrypted` (verified against `itextg-5.5.10.jar` bytecode). |
| `PdfBoxProductionAdapter.unlockPdf` mapped `/V 5 /R 7` and `/Filter /Adobe.PubSec` to `ProcessingFailure` | PdfBox throws `IOException("Error (ArrayIndexOutOfBoundsException) while creating security handler for decryption")` and `IOException("Provided decryption material is not compatible with the document - did you pass a null keyStore?")`, neither of which matched the prior substring checks. | Extended `translatePdfBoxThrowable` to classify those specific phrases (plus `unknown revision` / `unsupported revision`) as `PdfOperationError.UnsupportedEncryption`, and strengthened `Phase4B3EncryptionPilotTest` assertions accordingly. |

---

## 5. Permission Semantics Comparison (`iTextG` vs `PdfBox`)

Tested with distinct user (`UserR5#1` / `UserR6#1`) and owner (`OwnerR5#9` / `OwnerR6#9`) passwords and restricted permissions (`canPrint=false`, `canExtractContent=false`, `canModify=false`, `canModifyAnnotations=false`, `canExtractForAccessibility=true`):

| Case | `iTextG 5.5.10` | `PdfBox-Android 2.0.27.0` |
|---|---|---|
| R=5 user password | `owner=false, print=false, extract=false, a11y=true, modify=false, annot=false` | `owner=false, print=false, extract=false, a11y=true, modify=false, annot=false` |
| R=5 owner password | `owner=true, print=true, extract=true, a11y=true, modify=true, annot=true` | `owner=true, print=true, extract=true, a11y=true, modify=true, annot=true` |
| R=6 user password | `UnsupportedEncryption` (cannot open) | `owner=false, print=false, extract=false, a11y=true, modify=false, annot=false` |
| R=6 owner password | `UnsupportedEncryption` (cannot open) | `owner=true, print=true, extract=true, a11y=true, modify=true, annot=true` |

Note: Removing encryption (`setAllSecurityToBeRemoved = true` / `PdfStamper` decryption) necessarily produces an unencrypted PDF in which document-level permission restrictions are no longer enforced. `PdfUnlockReport.sourcePermissions` captures the source restrictions prior to removal.

---

## 6. Test Matrix Summary (`Phase4B3EncryptionPilotTest`)

All **5/5** tests passed on Robolectric SDK 34 (`time="5.088s"`):

1. `encryptionSchemeClassificationCoversAllDictionaryVariants` — 12 dictionary variants (`UNENCRYPTED`, `RC4_40_OR_128`, `AES_128`, `AES_256_R5`, `AES_256_R6`, `UNSUPPORTED`).
2. `unlockPilotHandlesR5R6UserOwnerPasswordsAndAllErrorCases` — R=5 via `PdfUtils.protectPdf`, R=5 split user/owner, R=6 split user/owner, wrong password (`InvalidPassword`), missing password (`MissingPassword`), `/V 5 /R 7` (`UnsupportedEncryption`), `/Adobe.PubSec` (`UnsupportedEncryption`), corrupted PDF (`CorruptedDocument`), failing `OutputStream` (`ProcessingFailure`), missing SAF source (`ProcessingFailure`), SAF `SecurityException` (`PermissionDenied`), mid-copy cooperative interrupt (`CancellationException` propagated + input stream closed), and zero leftover scratch dirs.
3. `unlockContentAndStructureIntegrityMatrixAcrossAllFixtureTypes` — All 9 R=6 fixtures unlocked by PdfBox and reopened cleanly by **both iTextG and PdfBox** with `isEncrypted == false`, exact page count, dimensions, rotations, metadata, and text:
   - `single_1p` (1p: `2,084` → `1,044` B)
   - `multi_20p` (20p: `8,544` → `7,260` B)
   - `large_50p` (50p: `19,231` → `17,245` B)
   - `huge_100p` (100p: `37,351` → `33,666` B)
   - `rotated_4p` (`0/90/180/270°`: `3,025` → `2,196` B)
   - `image_8p` (8p JPEG: `86,172` → `85,043` B)
   - `mixed_sizes` (narrow receipt + wide tabloid: `2,127` → `1,299` B)
   - `objstm_compressed` (12p `setFullCompression()`: `5,398` → `4,226` B)
   - `hindi_mixed` (`DejaVuSans.ttf + NotoSansDevanagari-VF.ttf`: `12,766` → `11,501` B; visual GSUB shaping remains NOT VERIFIED on-device)
4. `performanceAndMemoryComparisonItextGVsPdfBoxOnR5` — 10 iterations after 1 warmup (`HOST_JVM_ONLY`, **not** Android ART):

| Fixture | Input R=5 | iTextG R=5 (avg / out / heap) | PdfBox R=5 (avg / out / heap) | PdfBox R=6 (avg / out) |
|---|---:|---|---|---|
| `small_1p` | 1,463 B | 1 ms / 964 B (`78,782→78,267 KB`) | 2 ms / 1,124 B (`78,267→78,321 KB`) | 8 ms / 982 B |
| `multi_20p` | 8,146 B | 2 ms / 7,140 B (`79,154→78,318 KB`) | 7 ms / 7,720 B (`78,318→78,614 KB`) | 12 ms / 7,578 B |
| `large_50p` | 18,688 B | 2 ms / 17,256 B (`79,452→78,325 KB`) | 8 ms / 18,484 B (`78,325→78,959 KB`) | 13 ms / 18,342 B |
| `image_8p` | 117,442 B | 6 ms / 116,608 B (`79,714→78,325 KB`) | 8 ms / 117,034 B (`78,325→78,515 KB`) | 16 ms / 116,892 B |

5. `featureFlagIndependenceAndProductionIsolationVerified` — Verified both flags default `false`, default router keeps all ops on `ITEXTG` with `PdfBoxProductionAdapter.isInitialized == false`, read-only flag ON keeps unlock on `ITEXTG`, unlock flag ON keeps metadata/text on `ITEXTG`, zero silent fallback on errors, legacy `PdfUtils.protectPdf`/`unlockPdf` unchanged with `PdfReader.unethicalreading == false`, and `PilotPasswordCredential` redaction/close behavior.

---

## 7. Security & Privacy Verification

- **Merged Manifests (Debug & Release):** Only `android.permission.CAMERA` and `com.aistudio.flipp.zkxqpv.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. Zero network permissions, zero broad storage permissions.
- **Dependencies (`releaseRuntimeClasspath`):** `com.tom-roush:pdfbox-android:2.0.27.0` with `org.bouncycastle:{bcpkix,bcprov,bcutil}-jdk15to18` pinned `1.72 -> 1.87`. Zero `:pdf-engine-prototype` or `qpdf` leakage.
- **Scratch Storage:** All PdfBox input copies, paging scratch, and staged outputs reside inside UUID-isolated subdirs of `cacheDir/pdfbox_pilot` and are deleted unconditionally in `finally`; verified zero leftover directories across all tests.

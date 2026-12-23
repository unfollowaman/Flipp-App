# Flipp-App — Phase 4B.7 Android ART PDF Compatibility Report

**Date:** 2026-12-21  
**Scope:** Workstream D — Encryption matrix (D1), non-decode JPX stream preservation (D2), JPX decode boundary (D3), and malformed/edge-case PDFs (D4) on Android ART vs verified host baseline.  
**Decision Impact:** Full D1–D4 test coverage is **implemented and packaged** inside `app-debug-androidTest.apk`, while **execution on Android ART is BLOCKED BY ENVIRONMENT**. Host JVM / Robolectric SDK 34 parity remains verified (`--rerun-tasks`), not substituted for ART.

---

## 1. Evidence & Execution Boundary Notice

- **Implemented & packaged into `app-debug-androidTest.apk`:** Yes (`PdfBoxPilotInstrumentedSafTest`, `PdfBoxPilotInstrumentedMatrixAndResourceTest`).
- **Executed on host JVM (Robolectric SDK 34, `--rerun-tasks`):** Yes (`Phase4B6EncryptionAndErrorMatrixTest`, `Phase4B6JpxAndStressTest`, `Phase4B5CompatibilityTest`, `Phase4B3EncryptionPilotTest`, `Phase4B4GapValidationTest`, `Phase4B2ReadOnlyPilotTest`, `Phase4BBaselineAndPilotTest` — all `279` `:app` tests + `7` prototype tests green).
- **Executed on Android ART:** **NOT EXECUTED — BLOCKED BY ENVIRONMENT (`adb devices -l` empty; no Android hardware/emulator).**

---

## 2. Workstream D1–D4 ART Instrumentation Matrix

| Group | Case | Expected Behavior | Instrumentation Test Method | Host JVM Status | Android ART Status |
|---|---|---|---|---|---|
| **D1 Flipp Single-PW** | Flipp R=5 (`PdfUtils.protectPdf`) correct pw | Unlocks, reopens `!isEncrypted`, text readable | `SafTest#safR5AndR6UnlockJpx...`, `Phase4B6ValidationActivity` | **PASS** (Robolectric 34) | **NOT RUN** *(Blocked)* |
| **D1 Flipp Single-PW** | Flipp R=6 (`AES-256 R=6`) correct pw | Unlocks (`AES_256_R6`), reopens `!isEncrypted` | `SafTest#safR5AndR6UnlockJpx...` | **PASS** (Robolectric 34) | **NOT RUN** *(Blocked)* |
| **D1 Flipp Single-PW** | Wrong, empty `""`, and `null` pw on R=5/R=6 | `InvalidPassword` / `MissingPassword`, `0` output bytes | `SafTest#safR5AndR6UnlockJpx...`, `MatrixTest#artD1_...` | **PASS** (Robolectric 34) | **NOT RUN** *(Blocked)* |
| **D1 Split-PW** | External `RC4-40`, `RC4-128`, `AES-128`, `R=5`, `R=6` user-only auth | Rejected (`InvalidPassword`, `0` bytes), restrictions preserved (`isOwnerAuthenticated=false`) | `MatrixTest#artD1_splitPasswordEmptyUserUnencryptedAndReopenMatrix` | **PASS** (Robolectric 34) | **NOT RUN** *(Blocked)* |
| **D1 Split-PW** | External `RC4-40`, `RC4-128`, `AES-128`, `R=5`, `R=6` owner pw | Unlocks (`authenticatedAsOwner=true`), reopens unencrypted + text intact | `MatrixTest#artD1_splitPasswordEmptyUserUnencryptedAndReopenMatrix` | **PASS** (Robolectric 34) | **NOT RUN** *(Blocked)* |
| **D1 Split-PW** | Empty user pw + non-empty owner pw (`R=6`) | Empty/null rejected (`MissingPassword`); owner pw succeeds | `MatrixTest#artD1_splitPasswordEmptyUserUnencryptedAndReopenMatrix` | **PASS** (Robolectric 34) | **NOT RUN** *(Blocked)* |
| **D1 Unencrypted** | Plain PDF with `null` pw | `UNENCRYPTED` unlock pass + `PdfReader.unethicalreading == false` | `MatrixTest#artD1_splitPasswordEmptyUserUnencryptedAndReopenMatrix` | **PASS** (Robolectric 34) | **NOT RUN** *(Blocked)* |
| **D2 JPX Non-Decode** | Plain, `[/FlateDecode /JPXDecode]`, `AES-128`, `R=5`, `R=6` XObject `/JPXDecode` | Metadata/text/encryption inspect & unlock preserve exact `/JPXDecode` & raw payload | `SafTest#safR5AndR6Unlock...`, `MatrixTest#artD2ToD4_...` | **PASS** (Robolectric 34) | **NOT RUN** *(Blocked)* |
| **D3 JPX Decode Boundary** | `FilterFactory` JPX decode, `COSStream` JPX encode, `/Filter /JPXDecode` content stream | `MissingImageReaderException` -> `ProcessingFailure`, 0 crash, scratch clean | `SafTest#safRevokedPermission...`, `MatrixTest#artD2ToD4_...` | **PASS** (Robolectric 34) | **NOT RUN** *(Blocked)* |
| **D3 LinkageError Guard** | Unrelated `UnsatisfiedLinkError` / non-JPX `NoClassDefFoundError` | Propagates untouched without broad suppression | `MatrixTest#artD2ToD4_...`, `Phase4B6ValidationActivity` | **PASS** (Robolectric 34) | **NOT RUN** *(Blocked)* |
| **D4 Malformed / Large** | 0-byte empty, `%PDF-` truncated, bad `/Root 42`, `/Adobe.PubSec`, 40-page R=6 PDF | `CorruptedDocument` / `UnsupportedEncryption` cleanly; 40p R=6 unlocks & reopens (`pageCount=40`) | `MatrixTest#artD2ToD4_jpxMultiFilterBoundariesMalformedAndLargePdf` | **PASS** (Robolectric 34) | **NOT RUN** *(Blocked)* |

*Abbreviations above: `SafTest = PdfBoxPilotInstrumentedSafTest`, `MatrixTest = PdfBoxPilotInstrumentedMatrixAndResourceTest`.*

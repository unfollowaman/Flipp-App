# Flipp-App — Phase 4B.3 Migration Gate Report

**Date:** 2026-12-20  
**Decision Scope:** Controlled AES-256 (`R=5` and `R=6`) PDF unlocking via `PdfBox-Android 2.0.27.0` behind `PdfEnginePilotFlags.pdfBoxR6UnlockPilotEnabled` (currently `false`).

---

## 1. Gate Decisions

| Capability | Gate Rating | Summary Rationale |
|---|---|---|
| **AES-256 `R=5` Unlocking (`PdfBox-Android`)** | **CONDITIONAL PASS** | Functional, permission-exact parity with `iTextG 5.5.10` verified on host JVM/Robolectric (`267/267`). Slightly slower and ~0.4–1.2 KB larger output than `iTextG` on host JVM. **No immediate reason to replace `iTextG` for `R=5`**; keep `iTextG` default until on-device ART validation completes. |
| **AES-256 `R=6` Unlocking (`PdfBox-Android`)** | **CONDITIONAL PASS** | Fills a real gap (`iTextG 5.5.10` throws `UnsupportedEncryption` on `R=6`). All 9 integrity fixtures, split user/owner passwords, permission snapshots, error mappings, stream cleanup, and flag isolation pass on Robolectric SDK 34. **Cannot advance to `PASS` / production enablement** until physical-device/emulator ART testing and R8-minified runtime execution succeed. |
| **Physical Android Device / ART Runtime** | **NOT VERIFIED** | No ADB device or Android emulator exists in the build container. |
| **Signed Release APK Packaging** | **NOT VERIFIED** | Local keystore `/app/applet/my-upload-key.jks` absent; R8 compilation/shrinking succeeded (49/50 tasks). |

---

## 2. Gate Criteria Evaluation

| Criterion | Status | Evidence |
|---|---|---|
| Dictionary-driven encryption classification (never byte-scan / never equate AES-256 with R=6) | **PASS** | `classifyEncryptionScheme(...)` + 12 unit cases passing. |
| Separate feature flag, disabled by default, zero UI toggle | **PASS** | `DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED = false`, independent of `DEFAULT_PDFBOX_PILOT_ENABLED = false`. |
| Zero silent fallback between backends | **PASS** | `ProductionPdfEngineRouter.unlockPdf` returns originating backend ID on both success and failure. |
| R=5 & R=6 unlock with user & owner passwords | **PASS** | Verified on real fixtures; permission snapshots match `iTextG` field-for-field on R=5. |
| Error classification (`InvalidPassword`, `MissingPassword`, `UnsupportedEncryption`, `CorruptedDocument`, `PermissionDenied`, `ProcessingFailure`) | **PASS** | Fixed `/V 5 /R 7` and `/Adobe.PubSec` classification in `PdfBoxProductionAdapter`. |
| Structural & content integrity across 9 fixture classes | **PASS** | Reopened cleanly by **both** `iTextG` and `PdfBox` with `isEncrypted == false`. |
| SAF error isolation, cooperative cancellation, unconditional scratch cleanup | **PASS** | Verified mid-copy interrupt closes stream, rethrows `CancellationException`, zero leftover scratch dirs. |
| Existing 17 tools & `PdfUtils.kt` untouched; offline posture preserved | **PASS** | `PdfUtils.kt` unchanged, `unethicalreading == false`, merged manifests contain zero network/storage permissions. |
| Debug/Release lint & R8 shrink (no blanket keeps) | **PASS** | Lint Debug `0/0/62`, Lint Release `0/0/63`, `missing_rules.txt` absent, consumer `SecurityHandler` rule preserved. |
| On-device Android ART runtime validation (including R8-minified APK) | **NOT VERIFIED** | Blocked by absent device/emulator in container. |
| Pre-auth encryption scheme detection for `PdfBox` | **KNOWN LIMITATION** | `PDDocument.load` requires the password before exposing `PDEncryption`; unauthenticated calls return `MissingPassword`. |
| Complete JVM password zeroisation | **KNOWN LIMITATION** | `PDDocument.load` requires immutable `java.lang.String`; `PilotPasswordCredential` zeros its own buffers only. |

---

## 3. Recommended Next Step (Phase 4B.4 / Pre-Enablement Checklist)

Do **not** enable `pdfBoxR6UnlockPilotEnabled` in production yet. Before migrating `UnlockPdfScreen`:
1. Execute `Phase4B3EncryptionPilotTest` equivalents on a **real Android device or ART emulator** (covering low-RAM large encrypted PDFs, real `ContentResolver` SAF URIs, and memory pressure).
2. Re-run `:app:assembleRelease` with an R8-minified APK that exercises `PdfBoxProductionAdapter.unlockPdf` end-to-end on ART to verify consumer rules leave zero runtime reflection/decryption failures.
3. Decide whether `UnlockPdfScreen` should route **only** `R=6` (or `UnsupportedEncryption` fallback via explicit user-visible engine choice) or all unlock requests behind a verified flag, noting `PdfBox`'s pre-auth `MissingPassword` limitation and JVM `String` password lifetime caveat.
4. Keep `DEFAULT_PDFBOX_PILOT_ENABLED = false` and `DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED = false` until items 1–2 pass.

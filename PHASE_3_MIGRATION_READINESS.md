# Phase 3 — Migration Readiness & Phase 4 Entry Criteria

**Status:** **CONDITIONAL GO** for Phase 4 **architecture decoupling + `PdfBox-Android` text/crypto/metadata pilot**; **NO-GO** for immediate QPDF native shipping or removing `iTextG` compression until native NDK and real-device gates pass.

---

## 1. Candidate Production Suitability Summary

| Candidate | Readiness | Role | Key Blocker / Condition |
|-----------|-----------|------|-------------------------|
| **`Android PdfRenderer`** | **Ready (already in `:app`)** | Primary rasterization & thumbnails | Physical-device instrumentation test suite needed (Robolectric cannot execute PDFium) |
| **`PdfBox-Android 2.0.27.0` + `BC 1.87`** | **Conditionally Ready** | Text extraction, metadata, `/Sig` detection, AES-256 `R=5/R=6` protect/unlock, later stamping/authoring | Add R8 keep rules; evaluate Apache PDFBox `2.0.37` cherry-picks; verify `PDFBoxResourceLoader` + APK size + `BC` provider coexistence on device; **do NOT use for `ObjStm` compression** |
| **`iTextG 5.5.10` + `SpongyCastle 1.47.0.2`** | **Interim Retain** | Current production engine across 17 tools; interim `ObjStm` compression | Maintain AGPL-3.0 UI notices + producer line; retire only after QPDF + PdfBox pass full parity gates |
| **`QPDF 12.4.3` (JNI)** | **Not Ready (Blocked on NDK/CI)** | Target lossless `ObjStm`, merge, split, delete, reorder, repair | Requires NDK r27/r28+ build pipeline, 16 KB ELF alignment verification, ABI matrix testing, JNI fuzzing/hardening, and real-device testing |

---

## 2. Operation-by-Operation Migration Mapping

| Production Tool(s) | Phase 4A (Decouple + Interim) | Phase 4B (PdfBox Pilot) | Phase 5+ (Post-QPDF JNI) |
|--------------------|-------------------------------|-------------------------|--------------------------|
| **All 17 tools — error handling** | Replace `BadPasswordException` imports in 12 UI screens with engine-agnostic `PdfEngineResult` / domain exception | — | — |
| **PDF to Images** | Keep `PdfRenderer`; remove `BadPasswordException` import in `PdfToPngScreen.kt` | Use `PdfBox` for encrypted-PDF detection & page count metadata | Optional QPDF preflight/repair for corrupt inputs |
| **PDF to Text / PDF to Word (`.docx`)** | Wrap in `PdfEngineAdapter` | Migrate `extractText` to `PdfBox` (`39ms` vs `64ms` on 20p in JVM prototype; verify CJK/Indic parity) | Keep `PdfBox` |
| **Protect PDF / Unlock PDF** | Wrap in `PdfEngineAdapter` + `PasswordCredential` (`CharArray` zeroing) | Migrate to `PdfBox` + `BC 1.87` for **AES-256 `R=6` read/write** and `R=5` read | Keep `PdfBox` (or QPDF for decrypt-to-stream) |
| **Compress PDF (`ObjStm`)** | **Keep `iTextG`** (`INTERIM_NO_NDK_POLICY`) | **DO NOT migrate to `PdfBox 2.0.x`** (`+15.75%` bloat regression) | Migrate to **`QPDF 12.4.3` JNI** |
| **Merge / Split / Delete / Rearrange** | Wrap in `PdfEngineAdapter`; keep `iTextG` | Optional fallback only if QPDF slips | Migrate to **`QPDF 12.4.3` JNI** (low-RSS structural ops) |
| **Sign / Edit / Watermark / Page #** | Wrap in `PdfEngineAdapter`; add `/Sig` invalidation warning | Migrate stamping incrementally after visual snapshot parity tests | Keep `PdfBox` |
| **Scanner / Images→PDF / Text→PDF** | Wrap in `PdfEngineAdapter`; keep `iTextG` | Migrate authoring with bundled Unicode fonts (note Indic `GSUB` limit) | Keep `PdfBox` |

---

## 3. Mandatory Fixes Before Any Production Migration

1. **Decouple 12 UI screens from `com.itextpdf.text.exceptions.BadPasswordException`:**
   `AddPageNumScreen.kt`, `AddWatermarkScreen.kt`, `CompressPdfScreen.kt`, `DeletePdfPagesScreen.kt`, `EditPdfScreen.kt`, `MergePdfScreen.kt`, `PdfToPngScreen.kt`, `PdfToWordScreen.kt`, `RearrangePdfScreen.kt`, `SignPdfScreen.kt`, `SplitPdfScreen.kt`, `UnlockPdfScreen.kt`, plus `PdfUtils.kt:24,745` and `ScannerPdfEngine.kt:16,126`.
2. **Add R8 / ProGuard keep rules in `app/proguard-rules.pro`:**
   Currently 17 lines with zero keep rules for `pdfbox`, `fontbox`, `bouncycastle`, `itextg`, or `spongycastle`, despite `isMinifyEnabled = true` and `isShrinkResources = true` (`app/build.gradle.kts:80-81`). Test a full **release minified APK** before merging any dependency swap.
3. **Eliminate dead / legacy production artifacts during decoupling:**
   - Remove unused `private val unethicalReadingLock = Any()` at `PdfUtils.kt:63`.
   - Audit callers and consolidate or retire legacy `convertPdfToPngZip` (`80`), `splitPdfEveryNPages` (`665`), and `stampOverlayOnPdfPage` (`1102`).
4. **Update `OpenSourceLicensesScreen.kt` & `THIRD_PARTY_NOTICES.md` in lockstep with dependency changes:**
   - Keep `iTextG` notices while `iTextG` remains in `:app` (and update `OpenSourceLicensesTest.kt:129` only when `iTextG` is fully removed).
   - Add Apache-2.0 `NOTICE`/license text for `PdfBox-Android` (and `QPDF` when added) and MIT notice for `BouncyCastle 1.87`.
5. **Preserve BouncyCastle Provider Safety:**
   Never call global `Security.removeProvider("BC")` on Android. Verify `PublicKeySecurityHandler` and `BC 1.87` classloading under ART & R8.
6. **Add Digital Signature (`/Sig`) Warning UX:**
   Before rewriting any PDF where `hasExistingSignatures() == true`, explicitly warn the user that saving invalidates existing cryptographic signatures.
7. **Evaluate Apache PDFBox `2.0.37` Security/Bugfix Delta:**
   `PdfBox-Android 2.0.27.0` tracks upstream `2.0.27` (Jan 2023). Before long-term production commitment, audit relevant `2.0.28..2.0.37` parser/OOM/security fixes (noting `CVE-2026-23907`/`CVE-2026-33929` affect `pdfbox-examples` only) and monitor upstream maintenance risk.
8. **Defer `QPDF` JNI until NDK Security & Compatibility Gates Pass:**
   - Reproducible CMake/NDK `r27+`/`r28+` build in CI (zero checked-in prebuilt `.so` blobs without provenance).
   - `-Wl,-z,max-page-size=16384` verified via `llvm-readelf -l` (`PT_LOAD` align `0x4000`) on `arm64-v8a` and `x86_64`.
   - Dynamic link allowlist (`libz`, `libm`, `libdl`, `libc` — no unintended `libc++_shared.so` bloat).
   - Strict JNI bounds checking, exception translation, and fuzzing on malformed PDFs.

---

## 4. Required Real-Device & Instrumentation Verification Gates

Because Robolectric 4.16.1 cannot execute Android PDFium (`SDK 34` no-op; `SDK 36` `NoSuchMethodError: FileDescriptor.getOwnerId$()`) and this container has no emulator/NDK, the following **must** pass on real Android hardware or CI emulators before shipping any production migration:

1. **API Matrix:** Android 8.0 (API 26), Android 12 (API 31), Android 14 (API 34), Android 15/16 (API 35/36 with **16 KB page-size kernel**).
2. **`PdfRenderer` Golden Tests:** Page counts, rotations (`0/90/180/270`), CropBox rendering, encrypted PDF `SecurityException`, corrupted PDF handling.
3. **`PdfBox-Android` Release/R8 Smoke Tests:** `PDFBoxResourceLoader.init()`, AES-256 `R=5` and `R=6` round-trip, `MemoryUsageSetting.setupTempFileOnly` under low-RAM (2–3 GB) constraints on 50–100+ page and 20+ MB scanned PDFs.
4. **Visual Parity (Roborazzi / Device Captures):** Edit PDF, Sign PDF, Watermark, Page Numbers, Images→PDF, Scanner A4 outputs compared pixel-for-pixel before/after engine swap.
5. **APK Size & Cold-Start Budget:** Measure `assembleRelease` APK/AAB delta per ABI before removing `iTextG` (especially during any dual-engine transition where both `iTextG` and `PdfBox-Android` coexist).

---

## 5. Phased Migration Sequence & Rollback Strategy

1. **Phase 4A (Low Risk):** Introduce engine-agnostic `PdfEngineAdapter` / `PdfEngineResult` / `PasswordCredential` in `:app`; remove `BadPasswordException` from all 12 UI screens; add `proguard-rules.pro` baseline; remove dead `unethicalReadingLock`. **Keep iTextG executing underneath.**
2. **Phase 4B (Pilot, Feature-Flagged):** Add `PdfBox-Android` + `BC 1.87` behind a reversible router flag for `inspect`, `extractText`, `protectAes256` (`R=6`), and `unlock` (`R=5/R=6`). Keep `iTextG` for `compressLossless` and authoring. Add `/Sig` warning dialog. Run full release-minified + device matrix verification.
3. **Phase 5 (NDK / QPDF Track):** Build `QPDF 12.4.3` JNI in reproducible CI, verify 16 KB ELF alignment, benchmark on real Android ARM64 hardware, and swap `COMPRESS_LOSSLESS`, `MERGE`, `SPLIT`, `DELETE_PAGES`, and `REORDER_PAGES`.
4. **Phase 6 (Retirement):** Only after stamping/authoring migrate to `PdfBox` with Indic/Unicode validation and all 17 tools pass device parity, remove `iTextG 5.5.10` + `SpongyCastle 1.47.0.2` and update `THIRD_PARTY_NOTICES.md` + `OpenSourceLicensesScreen`.

**Rollback Strategy:** Because every migrated operation sits behind `HybridPdfEngineRouter` with explicit per-operation policy mapping (no silent runtime fallback), rolling back any Phase 4B/5 regression is a **single-line policy switch** back to the previous verified engine for that operation without reverting UI screens or contracts.

---

## 6. Explicit Phase 4 Entry Criteria

Phase 4 may begin once all of the following hold (all currently **MET** for Phase 4A/4B scoping):
- [x] Isolated `:pdf-engine-prototype` compiles cleanly (`assembleDebug`) and passes **7/7** JVM/Robolectric tests.
- [x] `:app` remains unmodified and green (**38 suites, 244/244 tests**, APK `15,494,299 B`, lint `0` Fatal / `0` Error / `61` Warnings, zero network/broad storage permissions).
- [x] Zero prototype dependency leakage into `:app` `releaseRuntimeClasspath`.
- [x] AGPL-3.0 + Apache-2.0 + MIT licensing compatibility documented accurately (superseding closed-source Phase 0.5/0.6 assumptions).
- [x] Real-device/16 KB/NDK gaps explicitly flagged as blocking gates before shipping QPDF or removing iTextG.

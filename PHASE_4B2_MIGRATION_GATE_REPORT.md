# Phase 4B.2 — Read-Only Migration Gate Report

**Overall Phase 4B.2 Verdict:** **PARTIALLY COMPLETE / CONDITIONAL**  
*(JVM/Robolectric evaluation, lifecycle hardening, and R8 compilation passed; physical-device / emulator ART verification and signed release APK execution remain NOT VERIFIED due to container constraints.)*

---

## 1. Per-Operation Migration Gate Assessment

| Operation | Gate Rating | Summary Evidence | Key Outstanding Blockers |
| :--- | :--- | :--- | :--- |
| **`INSPECT_METADATA`** (`title`, `author`, `subject`, `creator`, `producer`, `pdfVersion`, `pageCount`, dimensions, crop, rotation, encryption, `/Sig`) | **CONDITIONAL PASS** | Exact parity with iTextG on valid/missing/rotated/cropped/unusual fixtures; zero crashes on malformed COS `/Info` types; reads both AES-256 `V5/R5` and `V5/R6`; clean SAF error separation (`PermissionDenied`, `ProcessingFailure`, `CorruptedDocument`); zero stream/scratch leaks. | 1. **Physical-device / emulator ART smoke test** (`API 26`, `34`, `35`, `36`) not yet executed.<br>2. **R8 retention check** once wired to a live caller (`PdfBoxProductionAdapter` & `PDFBoxResourceLoader` are currently tree-shaken in `usage.txt`).<br>3. Real Android PSS/RSS/FD profiling on low-RAM devices.<br>4. Minor speed overhead vs direct-stream iTextG (`12 ms` vs `1 ms` on 1p in host JVM due to temp-file copy + `setupTempFileOnly()`). |
| **`EXTRACT_TEXT`** (Latin, multi-page, image-only, unusual sizes, rotated pages, Hindi/Devanagari) | **CONDITIONAL PASS** *(do NOT default-on yet)* | Exact normalized parity on 20p (`710` chars), clean empty extraction on image-only PDFs, exact **52/52 Devanagari** & **8/8 virama** code-point parity and mixed-script ordering with iTextG, 100p stress test clean, zero leaks. | 1. **Rotated 90°/270° line-splitting quirk:** default `PDFTextStripper()` (`sortByPosition = false`) splits rotated text into 1-char lines (`sortByPosition = true` fixes rotated lines, but requires multi-column reading-order testing before enabling globally).<br>2. **Performance gap:** repeated warm reads ran `1.8×–12×` slower than iTextG in host JVM testing (temp-file copy + disk paging overhead).<br>3. **Hindi visual shaping NOT verified:** extraction confirms Unicode code points only (`FontBox 2.0.27` lacks OpenType `GSUB` shaping).<br>4. **Physical-device ART, real OEM SAF, and live-caller R8 verification** remain pending. |
| **Android Runtime / Signed Release Compatibility** | **NOT VERIFIED** | Debug APK built (`21,194,658` B); R8 compiled cleanly (0 missing rules); `lintDebug`/`lintRelease` 0 errors. | No emulator/physical device attached (`adb devices` empty); no `/opt/android/sdk/emulator`; no `my-upload-key.jks` locally. |
| **Password Zeroisation (Encrypted Read Pilot)** | **PARTIAL / KNOWN LIMIT** | `PilotPasswordCredential` zeros its own `CharArray`/UTF-8 buffers and redacts `toString()`. | Verified via `javap`: all 16 `PDDocument.load` overloads and `StandardDecryptionMaterial` require immutable `java.lang.String`. |

---

## 2. Go / No-Go Criteria for Moving Either Operation to Default-On

**Do NOT flip `DEFAULT_PDFBOX_PILOT_ENABLED = true` yet.** Move an operation to default-on only after all of the following pass:

- [ ] **Device Matrix Execution:** Run smoke tests on physical devices or CI emulators for **API 26**, **API 34**, **API 35**, and **API 36** (confirming `PDFBoxResourceLoader.init()`, real OEM SAF providers, low-RAM 2–3 GB behavior, and `/proc/self/fd` stability).
- [ ] **Signed Minified Release Execution:** Wire a test/pilot entry point or instrumented build and verify R8 retains `PdfBoxProductionAdapter`, `PDFBoxResourceLoader`, `PDFTextStripper`, and `SecurityHandler` subclasses cleanly on ART without `ClassNotFoundException` or missing resource errors.
- [ ] **Rotated + Multi-Column Text Strategy:** Validate `sortByPosition = true` vs `false` on a corpus containing both rotated pages (90°/270°) and multi-column layouts (newsletters/academic papers) before migrating `PDF to Text` or `PDF to Word`.
- [ ] **Latency Check on Device:** Benchmark actual Android flash I/O + ART timing for `copyUriToTempFile` + `MemoryUsageSetting.setupTempFileOnly()` on 1–50 MB PDFs to ensure acceptable UX latency.
- [ ] **Devanagari / Complex Script Scope:** Keep expectations explicitly scoped to Unicode text extraction (do not claim shaping/authoring parity with HarfBuzz/platform text layout).

---

## 3. Recommendation for Phase 4B.3

**Proceed cautiously with Phase 4B.3 (scoped crypto/unlocking pilot design & tests — STILL disabled by default) while scheduling CI emulator / physical-device validation in parallel.**

Specifically:
1. Keep `PdfEnginePilotFlags.DEFAULT_PDFBOX_PILOT_ENABLED = false` and keep all 17 production tools on `iTextG 5.5.10` + `PdfRenderer`.
2. In Phase 4B.3, target the **single highest-value functional gap** where `iTextG` provably fails (`AES-256 V5/R6` unlocking, returning `UnsupportedEncryption` today) behind its own separate opt-in/feature flag (`pdfBoxR6UnlockEnabled = false`), while preserving honest disclosure of `PDDocument.load`'s `String` password API.
3. Do **not** migrate `Compress PDF` (`ObjStm`) to PdfBox-Android `2.0.x` (re-confirmed `+15.75%` bloat in Phase 3's prototype suite run today).
4. Set up a GitHub Actions emulator / device test step (or run on physical Android hardware) to close the **NOT VERIFIED** ART and signed-release gates before flipping any pilot flag on by default.

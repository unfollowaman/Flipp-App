# Changelog

All notable changes to **Flipp** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and release tags follow Semantic Versioning (`vX.Y.Z`, mapped in CI to `versionCode = MAJOR * 10000 + MINOR * 100 + PATCH`).

---

## [Unreleased]

### Added
- **GNU AGPL-3.0 Project Licensing:** Added verbatim official GNU Affero General Public License v3.0 text in root `LICENSE` and `app/src/main/res/raw/agpl_3_0.txt`.
- **Third-Party Notices & Audit:** Added `THIRD_PARTY_NOTICES.md` and `app/src/main/res/raw/third_party_notices.txt` covering all 108 resolved release runtime artifacts, native JNI `.so` libraries (`camera-core`, `graphics-path`), bundled `Bricolage Grotesque` and `Red Hat Mono` fonts (SIL OFL 1.1), embedded iTextG `NOTICE.txt` attributions (Adobe XMP, Sun/JAI, LIBTIFF, Unicode, Deutsche Bahn), SpongyCastle MIT/Bouncy Castle notice, and test/build dependencies.
- **GitHub Community Foundation:** Added `CONTRIBUTING.md`, `CODE_OF_CONDUCT.md`, `SECURITY.md`, `.github/ISSUE_TEMPLATE/bug_report.yml`, `.github/ISSUE_TEMPLATE/feature_request.yml`, `.github/ISSUE_TEMPLATE/config.yml`, `.github/PULL_REQUEST_TEMPLATE.md`, and `CHANGELOG.md`.
- **Pull Request & Main Branch CI:** Added `.github/workflows/ci.yml` to verify license/notice presence, zero network permissions in `AndroidManifest.xml`, `:app:assembleDebug`, `:app:testDebugUnitTest`, and `:app:lintDebug`.
- **In-App Open-Source Experience:** Added an **Open Source & Licensing** card on `SettingsScreen` (displaying `GNU AGPL-3.0`, source repository action/copy controls, and navigation trigger) plus `OpenSourceLicensesScreen` with accessible `Overview`, `AGPL-3.0`, and `Notices` tabs and Robolectric UI/resource tests (`OpenSourceLicensesTest`).
- **Phase 2 Session & Stabilization Tests:** Added `ToolSessionViewModel` for Activity-scoped non-sensitive session state (scratch artifacts, large text buffers, uploaded bitmaps, signature strokes) alongside `Phase2StabilizationTest` (8 tests) and `ScannerPhase2StabilizationTest` (2 tests).
- **Phase 3 Isolated PDF Engine Prototype (`:pdf-engine-prototype` only — NOT wired into `:app`):** Added standalone library module `:pdf-engine-prototype` implementing `PdfEngineAdapter`, `PasswordCredential`, `HybridPdfEngineRouter` (zero silent fallback), `PdfRendererAdapter`, `ItextGPrototypeAdapter`, `PdfBoxPrototypeAdapter` (`PdfBox-Android 2.0.27.0` + `BouncyCastle 1.87`), honest unavailable `QpdfPrototypeAdapter` JNI contract, 15 representative fixtures (`PdfFixtureFactory`), and 7 comparison/benchmark tests (`HybridPrototypeComparisonTest`, 7/7 passing on Robolectric SDK 34). Added `PHASE_3_PDF_ENGINE_ARCHITECTURE_REPORT.md`, `PHASE_3_PROTOTYPE_IMPLEMENTATION_REPORT.md`, and `PHASE_3_MIGRATION_READINESS.md`. Production `:app` remains unchanged on `iTextG 5.5.10` + `PdfRenderer` with zero prototype dependency leakage.
- **Phase 4A Error Abstraction & Regression Tests:** Added backend-independent `PdfOperationError` and `PdfErrorMapper` (preserving `CancellationException` propagation and distinct `MissingPassword`, `InvalidPassword`, `UnsupportedEncryption`, `CorruptedDocument`, `PermissionDenied`, and `ProcessingFailure` semantics), `Phase4APreparationTest` (7 tests), and `PHASE_4A_PRODUCTION_PREPARATION_REPORT.md`.

### Changed
- **Documentation & Hygiene:** Updated `README.md` to reflect Kotlin `2.4.21`, PDF + image watermarking in `Add Watermark`, `Red Hat Mono` font attribution, current Edit PDF/Sign PDF/system-bar capabilities, CI workflows, and GNU AGPL-3.0 governance. Hardened `.gitignore` against build binaries, keystores, certificates, and local env files.
- **Phase 2 Application Stabilization:** Switched `UnlockPdfScreen` and `ProtectPdfScreen` passwords to transient `remember` state, removed `PdfReader.unethicalreading = true` across PDF tools, hardened SAF repeated exports and UUID-scoped scratch-file cleanup on `Dispatchers.IO`, enforced bounded EXIF-normalized bitmap/PDF decoding (`4096px`/`2400px` caps) and DOCX XML control-character sanitization, hardened `SignPdfScreen`/`EditPdfScreen` bitmap and annotation lifecycles, stabilized CameraX resume/disposal and 0-byte capture cleanup, and removed duplicate imports in `MainActivity.kt` and a redundant `CancellationException` catch block in `PdfScannerViewModel.kt` (`PHASE_2_STABILIZATION_COMPLETION_REPORT.md`; 244/244 tests, debug APK, and lint passing).
- **Phase 4A Production Preparation & UI Decoupling:** Removed direct `com.itextpdf.text.exceptions.BadPasswordException` imports from all 12 UI screens and replaced raw backend error-message interpolation with safe `PdfOperationError.toUserMessage(...)` output; removed dead `unethicalReadingLock` from `PdfUtils.kt`; added bytecode-justified `-dontwarn com.itextpdf.license.LicenseKey` to `app/proguard-rules.pro` (`:app` remains on `iTextG 5.5.10` + `PdfRenderer`, 251/251 tests passing, debug/release R8/lint verified).

---

## [1.0.0-dev] — Baseline & Pre-Open-Source Milestones

*(Recorded from repository documentation, audit records, and current source implementation prior to tagged public releases.)*

### Added
- **17 Offline PDF & Image Tools:** PDF Scanner (CameraX viewfinder, Sobel edge detection, 4-corner perspective unwarp, enhancement presets/sliders, multi-page review, freehand annotation, A4 PDF/JPG/PNG/ZIP export, `FileProvider` Share Sheet), PDF to Images, Images to PDF, PDF to Word (`.docx`), PDF to Text, Text to PDF, Compress PDF, Merge PDFs, Split PDF, Rearrange PDF, Delete Pages, Protect PDF (AES-256), Unlock PDF, Sign PDF (draw/type/image + session-saved signatures), Edit PDF (draw, highlight, rectangle/circle/arrow shapes, floating text notes, undo/redo), Add Page Numbers, and Add Watermark (PDF + image).
- **Candy Brutalism Design System & Adaptive Shell:** 4-tab shell (`Home`, `Tools`, `Files`, `Settings`) with phone bottom bar and `>= 600dp` navigation rail, bundled static `Bricolage Grotesque` + `Red Hat Mono` typography, light-only `SystemBarStyle.light` system bars, and WCAG 2.1 AA touch targets/semantics.
- **Security & Lifecycle Remediations:** SpongyCastle JCE/PKIX integration (`1.47.0.2`), `ScratchFileManager` UUID-isolated scratch confinement & symlink-safe cleanup, rotation-safe `ScratchArtifact` recovery, password confirmation & unlock failure classification, rotation-aware PDF text export & continuous text-note dragging, and Play Store graphic/copy/static privacy policy assets (`store-assets/`).
- **Release Automation:** Tag-triggered `.github/workflows/release.yml` enforcing strict monotonic `versionCode` ordering and publishing signed APK/AAB artifacts.

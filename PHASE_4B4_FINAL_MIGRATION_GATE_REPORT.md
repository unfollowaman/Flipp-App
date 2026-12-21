# Flipp-App — Phase 4B.4 Final Migration Gate Report

**Date:** 2026-12-20  
**Scope:** Isolated Phase 4B.3 AES-256 (`R=5` / `R=6`) unlocking pilot (`DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED = false`).

---

## 1. Final Gate Table

| Gate | Required Result | Phase 4B.4 Verdict | Primary Evidence / Blocker |
|---|---|---|---|
| **R=5 Android ART unlocking** | Verified / Not verified | **Not verified** | No physical device or emulator in container (`adb devices` empty, no `/opt/android/sdk/emulator`). Host JVM PASS. |
| **R=6 Android ART unlocking** | Verified / Not verified | **Not verified** | Same container constraint. Host JVM PASS across 9 fixture classes. |
| **Password semantics** | Verified / Not verified | **Not verified** *(ART)* | Host JVM gaps closed (empty `""`, Unicode UTF-8, user/owner, wrong/missing). **Divergence vs `iTextG` documented** on user-only / empty-user unlock. |
| **Permission semantics** | Verified / Not verified | **Not verified** *(ART)* | **CRITICAL divergence found on Host JVM:** `PdfBox` (`isAllSecurityToBeRemoved=true`) strips owner restrictions using a user-only or empty-user password; `iTextG` (`unethicalreading=false`) rejects both. Policy decision required. |
| **Output integrity** | Verified / Not verified | **Not verified** *(ART)* | Host JVM PASS (`9/9` R=6 fixtures reopened cleanly on both `iTextG` & `PdfBox`). |
| **SAF behaviour** | Verified / Not verified | **Not verified** *(ART / OEM)* | Host JVM PASS (`SecurityException` → `PermissionDenied`, `FileNotFoundException` → `ProcessingFailure`). Real OEM DocumentProvider testing pending. |
| **Cancellation and cleanup** | Verified / Not verified | **Not verified** *(ART)* | Host JVM PASS (mid-copy/mid-write interrupts propagate `CancellationException`, 25/25 stream closes, 0 leftover scratch dirs). |
| **R8 class retention** | Verified / Not verified | **Verified *(with blocker noted)*** | Real R8 `8.10.9-dev` run with reachable caller: **FAILS without `-dontwarn com.gemalto.jp2.JP2Decoder/JP2Encoder`** (`JPXFilter`); **PASS (`R8_EXIT=0`, `4,486,628 B`, `+819,572 B`)** with those two narrow rules. `SecurityHandler` subclasses + 215 BC classes kept. |
| **R8-minified runtime** | Verified / Not verified | **Not verified** | No ART device/emulator and no local `my-upload-key.jks` signing keystore. |
| **Regression suite** | Pass / Fail | **Pass** | `:app` **43 suites / 271 tests** (`0` fail/err/skip); `:pdf-engine-prototype` **7/7** (`UP-TO-DATE`); lint Debug `0/0/62`, Release `0/0/63`. |
| **Security review** | Pass / Conditional / Fail | **Conditional** | Offline/no-network/no-leakage verified. Open: JVM `String` password zeroisation limit, `PdfBox` user-only restriction stripping vs `iTextG`, optional `jp2-android` gap, `ItextGProductionAdapter` heap staging. |
| **Production migration readiness** | Go / Conditional Go / No-Go | **NO-GO** | Do **not** migrate `UnlockPdfScreen` or enable `pdfBoxR6UnlockPilotEnabled` yet. All critical ART, R8-minified runtime, `JPXFilter` R8 rule, and permission-policy gates remain unresolved. |

---

## 2. Explicit Blockers Requiring Resolution Before Production Migration

1. **Android ART & R8-Minified Runtime Execution (CRITICAL):** Run an instrumented/device test harness exercising `ProductionPdfEngineRouter` (R=5, R=6, wrong/missing/empty/Unicode passwords, SAF URIs, low-RAM large PDFs, `/proc/self/fd`, PSS/RSS) on **physical Android hardware or CI emulators** (at minimum `API 26` and a modern API `34–36`) using a **signed R8-minified release APK**.
2. **`JPXFilter` / `jp2-android` R8 Rule & Runtime Decision (CRITICAL):** Before wiring `ProductionPdfEngineRouter` into `src/main/`, either add narrowly scoped `-dontwarn com.gemalto.jp2.JP2Decoder` / `JP2Encoder` (and explicitly guard/reject `/JPXDecode` streams if `jp2-android` is omitted) or evaluate adding `jp2-android` with license/size audit.
3. **Permission-Semantics Policy Decision (CRITICAL):** Decide explicitly whether Flipp's `Unlock PDF` flow should enforce owner-password-only unlocking on `PdfBox` (matching current `iTextG` `unethicalreading = false` behavior) or allow user-password unlocking with clear user-facing disclosure that document restrictions will be removed.
4. **Known Non-Critical Limitations (Documented):**
   - `PDDocument.load` requires immutable `java.lang.String` (complete memory zeroisation impossible).
   - `PdfBox` pre-auth `inspectEncryption` returns `MissingPassword` (no metadata leakage).
   - `ItextGProductionAdapter.unlockPdf` stages output in a heap `ByteArrayOutputStream` (consider temp-file staging if comparing huge PDFs).
   - Callers must delete/abandon partially written SAF destination documents on cancellation or `ProcessingFailure`.

---

## 3. Recommended Next Phase (`Phase 4B.5 — Device-Backed ART & R8 Integration Harness`)

Keep `DEFAULT_PDFBOX_PILOT_ENABLED = false` and `DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED = false`, and keep all 17 production tools on `iTextG 5.5.10` + `PdfRenderer`.
Execute Phase 4B.5 in an environment with **real Android hardware or CI emulators + release signing** (e.g., GitHub Actions with Android emulator + CI secret keystore):
1. Resolve the `JPXFilter` (`jp2-android`) rule/handling decision.
2. Confirm the owner-vs-user permission policy for `Unlock PDF`.
3. Run the R8-minified APK end-to-end on Android ART against R=5, R=6, SAF providers, and large PDFs while capturing real PSS/RSS/FD metrics.
4. Re-score this gate table before authorizing any scoped production-routing phase.

# Flipp-App — Phase 4B.7 Android Resource, File Descriptor & Lifecycle Report

**Date:** 2026-12-21  
**Scope:** Workstream F — Android ART memory (PSS/RSS, Java heap, native heap), open file-descriptor (`/proc/self/fd`) count, scratch-directory lifecycle cleanup, and low-memory/cancellation behavior.  
**Decision Impact:** ART resource telemetry harness (`PdfBoxPilotInstrumentedMatrixAndResourceTest#artF_boundedRepeatLoopsFdCountNativeAndJavaHeapStability`) is **implemented and packaged** into `app-debug-androidTest.apk`; on-device **PSS/RSS/FD/heap collection on Android ART is UNVERIFIED / BLOCKED BY ENVIRONMENT**.

---

## 1. Status Separation (Host JVM vs Android ART)

| Metric / Lifecycle Check | Host JVM (Robolectric SDK 34 — Baseline) | Android ART (`artF_boundedRepeatLoops...`) | Status |
|---|---|---|---|
| **R=5 10×–15× unlock repeat loop** | **Executed and passed** (`Phase4B6JpxAndStressTest`, `15×`) | **Implemented & packaged** (`10×`) | Host PASS / ART **BLOCKED** |
| **R=6 10×–15× unlock repeat loop** | **Executed and passed** (`15×`) | **Implemented & packaged** (`10×`) | Host PASS / ART **BLOCKED** |
| **Wrong-password 10×–15× rejection** | **Executed and passed** (`15×`, `0` output bytes) | **Implemented & packaged** (`10×`, `0` output bytes) | Host PASS / ART **BLOCKED** |
| **Metadata inspection & text extraction loops** | **Executed and passed** (`20×` each incl. 80p PDF) | **Implemented & packaged** (`10×` each + 40p PDF) | Host PASS / ART **BLOCKED** |
| **JPX-preserving unlock & malformed-PDF fail loops** | **Executed and passed** (`10×` JPX, `5` malformed specs) | **Implemented & packaged** (`SafTest` + `MatrixTest`) | Host PASS / ART **BLOCKED** |
| **SAF import/export & cooperative cancellation loops** | **Executed and passed** (`opens == closes`, `CancellationException`) | **Implemented & packaged** (`5×` interrupt + slow SAF pipe) | Host PASS / ART **BLOCKED** |
| **Open file-descriptor tracking (`/proc/self/fd`)** | *Not ART (`ShadowContentResolver` stream counter used)* | Measures `/proc/self/fd` delta (`<= 4`) + `ParcelFileDescriptor` closure | ART **UNVERIFIED (Blocked)** |
| **Android PSS, native heap, Java heap & OOM headroom** | *Host JVM only — NOT Android ART* | Collects `Debug.getPss()`, `Debug.getNativeHeapAllocatedSize()`, `Runtime` heap | ART **UNVERIFIED (Blocked)** |
| **PdfBox UUID scratch directory cleanup (`cacheDir/pdfbox_pilot`)** | **Executed and passed** (`0` leftovers across all tests) | Asserts `0` leftovers after repeat loops & cancel | Host PASS / ART **BLOCKED** |
| **Low-memory / background-foreground lifecycle during long unlock** | *Not testable on Robolectric* | Requires physical/emulator low-RAM target (`<= 2–4 GB`) + `am` / `dumpsys meminfo` | ART **UNVERIFIED (Blocked)** |

---

## 2. Implemented ART Telemetry Design (Ready for First Device Execution)

When `PdfBoxPilotInstrumentedMatrixAndResourceTest#artF_boundedRepeatLoopsFdCountNativeAndJavaHeapStability` runs on Android ART:
- Records baseline `File("/proc/self/fd").listFiles()?.size`, `Runtime` Java heap (`(totalMemory - freeMemory) / 1024`), and `Debug.getNativeHeapAllocatedSize() / 1024` after `System.gc()`.
- Executes `10×` R=5 unlocks, `10×` R=6 SAF unlocks, `10×` SAF metadata inspections, `10×` SAF text extractions, `10×` wrong-password rejections (`0` bytes asserted each time), and `5×` cooperative interruption cancellations.
- Records post-loop `fdAfter`, Java heap, native heap, `Debug.getPss()`, and total elapsed ms under logcat tag `FlippArtResource` (`[4B7_ART_RESOURCE]`) containing strictly numeric metrics (zero filenames, zero passwords, zero document content).
- Fails if `(fdAfter - fdBefore) > 4` or if any `cacheDir/pdfbox_pilot` scratch subdirectory remains.
- **Collection command once target attached:**
  `adb shell dumpsys meminfo com.aistudio.flipp.zkxqpv` and `adb logcat -d -s FlippArtResource`.

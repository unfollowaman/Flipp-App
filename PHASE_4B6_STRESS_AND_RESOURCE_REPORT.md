# Flipp-App — Phase 4B.6 Lifecycle, Stress & Resource Report

**Date:** 2026-12-21  
**Scope:** Workstream F — Repeatable stress loops, cancellation during I/O, large document processing, stream/scratch accounting, and bounded concurrent execution.

---

## 1. Test Coverage & Environment Caveat

- **Status:** **Tested and passed** *(Host JVM / Robolectric SDK 34 only)*.
- **Suites:**
  - `Phase4B6JpxAndStressTest.workstreamF_repeatedLifecycleLargePdfAndConcurrentStress`
  - `Phase4B4GapValidationTest.midWriteCancellationAndRepeated25xLifecycleCleanup`
  - `Phase4B5CompatibilityTest.workstreamE_safEdgeCasesAndLargeJpxResourceCleanup`
  - `Phase4B6EncryptionAndErrorMatrixTest.workstreamG_errorParityAndMalformedRobustnessMatrix`
- **Important Limitation:** Host JVM execution times and heap behavior **do not** prove Android ART PSS/RSS memory usage, file-descriptor (`/proc/self/fd`) behavior, Dalvik/ART GC pauses, or low-memory device stability. Those metrics remain **Not testable in current environment**.

---

## 2. Measured Host-JVM Stress Telemetry (`Phase4B6JpxAndStressTest`)

Observed directly in clean `--rerun-tasks` execution (`app/src/test/java/com/example/Phase4B6JpxAndStressTest.kt`):

| Workload | Fixture Size | Iterations / Concurrency | Host JVM Elapsed Time | Outcome & Resource Checks |
|---|---|---|---|---|
| AES-256 `R=5` JPX unlock (`pdfbox_pilot` staged) | `1,692` B | `15x` sequential | `116` ms | `15/15` `Success`, non-empty output, streams closed |
| AES-256 `R=6` JPX unlock | `2,171` B | `15x` sequential | `264` ms | `15/15` `Success`, non-empty output, streams closed |
| Metadata inspection (alternating `80p` plain & `80p R=6`) | `34,233` B / `37,277` B | `20x` sequential | `502` ms | `20/20` `Success` (`pageCount == 80`) |
| Text extraction (alternating `80p` plain & JPX `R=6`) | `34,233` B / `2,171` B | `20x` sequential | `691` ms | `20/20` `Success`, non-empty extracted text |
| JPX-preserving unlock | `2,171` B | `10x` sequential | `119` ms | `10/10` `Success`, raw JPX preserved |
| Wrong-password unlock loop | `2,171` B | `15x` sequential | `130` ms | `15/15` `InvalidPassword`, `0` output bytes |
| Mixed concurrent router execution (`inspectMetadata`, `extractText`, `unlockPdf`) | `37,277` B / `2,171` B | `12` tasks across `4` fixed threads | `124` ms | `12/12` `Success`, UUID `opDir` isolation prevented races; thread-safe initialization verified |
| Large 80-page `R=6` unlock & reopen | `37,277` B | `1` full unlock + strip check | *(Included in suite)* | Reopened unencrypted, `80` pages, marker `"Stress 80p marker page 80"` intact |

---

## 3. Resource Closure, Cancellation & Scratch Accounting

- **InputStream Open/Close Parity:** Tracked `FilterInputStream` counters asserted `opens == closes` across all `96` tracked stream reads in `Phase4B6JpxAndStressTest` (`15 + 15 + 20 + 20 + 10 + 15 + 1 = 96` closes matching `96` opens), plus all `5` malformed stream opens in `Phase4B6EncryptionAndErrorMatrixTest` (`opens == closes`).
- **Scratch Directory Cleanup:** Every test verified `File(context.cacheDir, "pdfbox_pilot").listFiles()` was completely empty (`0` leftover `op_<UUID>` directories or staged `input.pdf`/`unlocked.pdf` files) across successes, rejections, `IOException`s, and thread interrupts.
- **Cancellation & Stream Failure Atomicity:** Mid-read and mid-write thread interruptions propagated `CancellationException` cleanly without reporting partial `Success`; output `IOException`s left `0` scratch dirs behind and failed with `ProcessingFailure`.
- **Thread Safety Observation:** `PdfBoxProductionAdapter.ensureInitialized` uses double-checked `@Volatile` + `synchronized(this)`, and every call allocates an isolated `op_${UUID.randomUUID()}` workspace; all 12 concurrent tasks across 4 threads succeeded under host JVM, though Android ART concurrency/memory pressure remains **Not testable in current environment**.

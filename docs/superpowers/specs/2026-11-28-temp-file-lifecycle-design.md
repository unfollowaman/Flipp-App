# Secure Temporary File Lifecycle — Design

## Intent

Resolve `FLIPP-P1-003` by giving every document temporary file a Flipp-owned, operation-scoped location and an explicit cleanup owner. Inputs remain SAF URIs, generated results remain available for the existing save step, and only the destination selected by the user survives after export.

## Goals

- Keep new scratch data under `cacheDir/flipp_scratch_v1/operation-<uuid>/`.
- Clean intermediates on success, exception, cancellation, reset, screen disposal, and next process start.
- Keep a completed result alive only while the user can still save it; delete it after successful SAF export or discard.
- Prevent startup cleanup and concurrent operations from deleting active files.
- Remove verified legacy scratch files from the cache root without touching unrelated cache files, SAF inputs, or exported destinations.
- Add automated coverage for the twelve lifecycle and safety cases in the task.
- Update the privacy policy to explain the actual cache purpose and retention window; correct the app disclosure if the requested review can be completed.

## Non-goals and constraints

- Do not change PDF conversion semantics, screen navigation, SAF selection/export, dependencies, or storage permissions.
- Do not delete user-selected source documents or user-selected export destinations.
- Do not add broad storage access, network access, analytics, or cloud processing.
- Do not clean arbitrary cache paths or recursively delete outside a validated operation directory.
- Do not commit or push.

## Approaches considered

1. **Operation-owned scratch directories and artifact handles (selected by the task requirements).** Each processing run gets a unique private directory, processing owns it until completion, and a retained artifact owns the finished output until export/discard. A process-local active registry protects live operations from cleanup; startup removes abandoned operation directories. This touches each output producer but provides ownership, concurrency isolation, and safe cleanup.
2. **Expand the existing filename sweep and add more `delete()` calls.** This is smaller, but shared names still collide, cleanup cannot distinguish active results from abandoned files, and the cache root remains the cleanup boundary. It does not meet the ownership and concurrency requirements.
3. **Remove all temporary files and stream or buffer every result.** This would require changing when the SAF save picker opens and could hold large document output in memory. It expands the PDF flow and does not fit the existing staged result UI.

The implementation uses approach 1 because it is the only one that directly meets the specified ownership, concurrency, process-restart, and path-safety requirements while preserving the existing save-later flow.

## Lifecycle design

- `ScratchFileManager.beginOperation(cacheDir)` creates a UUID-named directory under a fixed Flipp scratch root and registers the operation as active.
- An operation creates validated filenames and opens streams only for canonical paths within its directory. Cleanup is idempotent and does not follow symlinks outside the owned tree.
- A successful processing result is returned as a `ScratchArtifact`. The processing owner closes in `finally`; a retained artifact keeps only its operation directory alive until the user saves successfully or discards/leaves the screen. Stream leases delay physical deletion until active reads/writes close.
- Failed or cancelled artifact creation closes the operation in `finally` and removes all files. A failed SAF save leaves the artifact available for retry; a cancelled save picker leaves it available while the result screen remains open.
- `clearStaleScratchFiles` sweeps only the dedicated scratch root and exact verified legacy cache-root filename patterns. It skips operation directories registered as active in this process. On a process restart, no old process operation remains active, so abandoned operation directories are removed.
- `PdfUtils.convertPdfToImages`, currently without in-repository callers, returns an explicitly closeable result that owns its ZIP and page-image scratch files.

## Privacy disclosure

Temporary output is kept in app-private cache while the result is awaiting export. After the user saves successfully or discards/leaves the result, Flipp deletes it. On interruption, the next app start sweeps the isolated scratch root. The policy will say cleanup is attempted on those lifecycle edges and that OS/provider retention outside Flipp is separate. User-selected export destinations remain untouched.

## Validation

Use JUnit/Robolectric-compatible file tests for success, failure, cancellation, abandoned restart cleanup, active preservation, concurrency, SAF input/export preservation, unknown cache preservation, traversal, nested owned paths, idempotence, and active stream leases. Run `testDebugUnitTest` and `assembleRelease`; record any signing-environment limitation without substituting credentials.

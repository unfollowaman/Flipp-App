# Temporary File Cleanup Remediation

**Task:** `FLIPP-P1-003`
**Audit date:** November 29, 2026
**Branch:** `codex/secure-temp-file-lifecycle`
**Status:** Implemented; release packaging awaits the configured signing key.

## Summary

All production document scratch output now lives under `cacheDir/flipp_scratch_v1/operation-<uuid>/` and is owned by a `ScratchOperation` or a retained `ScratchArtifact`. In-progress output is removed when its writer exits or fails. A completed result stays available while its screen is active, is deleted after a successful SAF export or discard/screen disposal, and is swept on the next app launch if the process ended before cleanup.

Each operation has a unique directory, so simultaneous conversions do not collide. Cleanup validates canonical paths, skips operations active in the current process, only traverses the managed root, and deletes known old cache-root names using exact patterns. Stream leases delay deletion until an open artifact read is closed. SAF inputs and exports are outside the scratch root and are not removed by this cleanup.

## Verified legacy cleanup gaps

At the start of the work, `MainActivity.clearStaleScratchFiles` swept eight prefixes and one exact name:

| Old cleanup pattern | Audit result |
| --- | --- |
| `converted_zip_` | Matched the PDF-to-PNG ZIP producer. |
| `combined_pdf_` | Matched the images-to-PDF producer. |
| `merged_pdf_` | Matched the PDF merge producer. |
| `split_` | Matched the split-PDF producer. |
| `protected_pdf_` | Matched the protect-PDF producer. |
| `numbered_` | Matched the page-numbering producer. |
| `watermarked_` | Matched the image watermark producer. |
| `text_generated_` | Did not match the current text-to-PDF producer, which writes `text_gen_`. |
| exact `text_generated.pdf` | No current producer was found for this exact name. |

The original cleanup did not cover these additional files found in production code: `converted_images_*.zip`; `page-###.png` and `page-###.jpg`; fixed-name `compressed_document.pdf`, `pruned_document.pdf`, `edited_document.pdf`, `reordered_document.pdf`, and `converted_document.docx`; and `text_gen_*.pdf`, `unlocked_*.pdf`, and `signed_*.pdf`. The new exact legacy allowlist covers these old forms, including the two text-to-PDF naming variants.

## Production output inventory

The following producers now use unique operation-owned artifacts. `File.createTempFile` adds a unique suffix inside each operation directory, including the former fixed-name outputs.

| Producer | Previous cache-root output | Current owner |
| --- | --- | --- |
| Add page numbers | `numbered_*.pdf` | `ScratchArtifact` in the screen state. |
| Add watermark | `watermarked_*.jpg` | `ScratchArtifact` in the screen state. |
| Compress PDF | `compressed_document.pdf` | Unique `compressed_document_*.pdf` artifact. |
| Delete PDF pages | `pruned_document.pdf` | Unique `pruned_document_*.pdf` artifact. |
| Edit PDF | `edited_document.pdf` | Unique `edited_document_*.pdf` artifact. |
| Images to PDF | `combined_pdf_*.pdf` | `ScratchArtifact` in the screen state. |
| Merge PDF | `merged_pdf_*.pdf` | `ScratchArtifact` in the screen state. |
| PDF to PNG | `converted_zip_*.zip` | `ScratchArtifact` in the screen state. |
| PDF to Word | `converted_document.docx` | Unique `converted_document_*.docx` artifact. |
| Protect PDF | `protected_pdf_*.pdf` | `ScratchArtifact` in the screen state. |
| Rearrange PDF | `reordered_document.pdf` | Unique `reordered_document_*.pdf` artifact. |
| Sign PDF | `signed_*.pdf` | `ScratchArtifact` in the screen state. |
| Split PDF | `split_*.pdf` | `ScratchArtifact` in the screen state. |
| Text to PDF | `text_gen_*.pdf` | `ScratchArtifact` in the screen state. |
| Unlock PDF | `unlocked_*.pdf` | `ScratchArtifact` in the screen state. |
| `PdfUtils.convertPdfToImages` | `converted_images_*.zip` and page image files in `cacheDir` | Returns a closeable `ConversionResult` owning the ZIP and page artifacts. There are no in-repository callers today. |

`PdfUtils.convertPdfToPngZip` streams directly into the screen-owned artifact and creates no separate scratch files. The PDF-to-text screen writes to the SAF destination and creates no intermediate file. The production source search found no other direct `cacheDir`/`filesDir` temporary-file creation outside `ScratchFileManager`.

Scratch files can contain the full generated document, selected PDF page content, rendered page images, or a signature/watermark embedded in the result. Password-protected and unlocked PDF outputs are also sensitive. They remain in Android's app-private cache, are never added to an app document history, and are removed at the lifecycle edges above when filesystem deletion succeeds.

## Lifecycle and privacy boundaries

- `MainActivity.onCreate` invokes `clearStaleScratchFiles`; it now delegates to the manager, which removes abandoned operation directories and exact verified legacy names.
- Failed processing and cancellation close the operation. Completed artifacts are adopted by a Compose-owned state; a result arriving after screen disposal is closed immediately.
- Saving copies the artifact to the selected SAF URI. The artifact closes only after that copy succeeds. If the picker is cancelled or copying fails, the artifact remains available for retry while its screen remains active.
- Discard/reset and leaving the tool screen close the artifact. Open reads hold a lease until the stream closes.
- Deletion is best-effort if the operating system refuses it. An abandoned file is retried on the next app launch; until then it may remain in private cache or be removed by Android cache eviction or by clearing app storage.
- SAF-selected originals and user-selected export destinations are not cleanup targets. If a document provider is cloud-backed, provider transfers and retention follow that provider's policy.
- `AndroidManifest.xml` contains no `uses-permission` declarations. The existing FileProvider registration/path configuration was not changed; the production source search found no FileProvider-based export caller.

The in-app privacy wording, Play description, and privacy policy now describe private-cache retention and the selected-provider boundary. The copy-only screen repair was not visually reviewed: the required Better Design lookup returned HTTP 402 (quota exhausted), so this report does not claim that the UI passed Better Design review.

## Tests and build verification

- Focused: `testDebugUnitTest --tests com.example.ScratchArtifactStateTest --tests com.example.ScratchFileManagerTest --offline` — **passed**.
- Full: `testDebugUnitTest --offline` — **passed: 151 tests, 0 failures, 0 errors, 1 skipped**. The symlink safety test was skipped because this Windows host denied symlink creation (`A required privilege is not held by the client`).
- Release: `assembleRelease --offline` compiled the release source, completed lint-vital analysis and R8, then failed at `:app:packageRelease`: configured signing input `E:\Antigravity\Projects\Flipp-App\my-upload-key.jks` does not exist. No signing key was created or substituted.
- `git diff --check` — **passed** with no whitespace errors.
- No commit or push was made. Generated Gradle build outputs are ignored by Git.

## Changed files

- Scratch ownership and Compose lifecycle: `ScratchFileManager.kt`, `ScratchArtifactState.kt`.
- Migrated producers: all 15 document-output screens, `PdfUtils.kt`, and `MainActivity.kt` startup cleanup.
- Privacy copy: `MainActivity.kt`, `store-assets/full-description.txt`, and `store-assets/privacy-policy.html`.
- Tests: `ScratchFileManagerTest.kt` and `ScratchArtifactStateTest.kt`.

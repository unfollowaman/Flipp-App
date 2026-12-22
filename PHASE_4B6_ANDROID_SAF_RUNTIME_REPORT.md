# Flipp-App — Phase 4B.6 Android Runtime & SAF Validation Report

**Date:** 2026-12-21  
**Scope:** Workstream D — Android ART runtime execution readiness, Storage Access Framework (`ContentResolver` / provider) instrumentation infrastructure, and environment limitations.

---

## 1. Execution Tier Distinction (Strict Non-Conflation)

| Verification Layer | Status | Scope Covered |
|---|---|---|
| **Host JVM / Robolectric (`SDK 34`) unit tests** | **Tested and passed** | `Phase4B2ReadOnlyPilotTest`, `Phase4B3EncryptionPilotTest`, `Phase4B4GapValidationTest`, `Phase4B5CompatibilityTest`, `Phase4B6EncryptionAndErrorMatrixTest`, `Phase4B6JpxAndStressTest` |
| **Android instrumentation APK build (`debugAndroidTest`)** | **Tested and passed** *(Compilation & APK packaging only)* | `:app:compileDebugAndroidTestKotlin` & `:app:assembleDebugAndroidTest` produced `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` (`973,864` B) |
| **Android ART instrumentation execution (`connectedDebugAndroidTest`)** | **Not testable in current environment** | Blocked: `adb devices -l` empty, `/opt/android/sdk/emulator` missing |
| **Real OEM SAF `DocumentsProvider` execution** | **Not testable in current environment** | Requires real Android OS DocumentsUI + external OEM/cloud `DocumentsProvider` on device/emulator |

Host JVM / Robolectric tests **do not** establish Android ART behavior, Binder `ParcelFileDescriptor` IPC latency/descriptor limits, `DocumentsUI` URI grant lifecycles, or OEM SAF provider quirks.

---

## 2. Added Android Instrumentation & SAF Infrastructure

- `app/src/androidTest/AndroidManifest.xml`
  - Declares an unexported test-only `android.content.ContentProvider` (`com.example.pdfengine.InProcessSafDocumentsProvider`, `android:authorities="com.aistudio.flipp.zkxqpv.test.safprovider"`, `android:exported="false"`, `android:grantUriPermissions="true"`).
  - Zero production manifest changes; zero `MANAGE_DOCUMENTS` or broad storage permissions.
- `app/src/androidTest/java/com/example/pdfengine/InProcessSafDocumentsProvider.kt`
  - Implements `DocumentsContract.Document` projection columns (`COLUMN_DOCUMENT_ID`, `COLUMN_DISPLAY_NAME`, `COLUMN_MIME_TYPE`, `COLUMN_FLAGS`, `COLUMN_SIZE`), `openFile(uri, mode, cancellationSignal)`, broken-pipe `ParcelFileDescriptor.createPipe()` I/O failure simulation, revoked read permissions (`SecurityException`), missing/deleted sources (`FileNotFoundException`), read-only destination denials (`SecurityException`), writable destination file descriptors, and duplicate `_display_name` entries mapped to distinct `documentId` URIs.
- `app/src/androidTest/java/com/example/pdfengine/PdfBoxPilotInstrumentedSafTest.kt`
  - `safR5AndR6UnlockJpxPreservationAndPilotFlagDefaults`: verifies `DEFAULT_PDFBOX_PILOT_ENABLED == false`, `DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED == false`, R=5 & R=6 unlock exported to writable SAF destination URI, `/JPXDecode` raw payload & filter preservation, wrong-password & user-only owner-permission rejection (`InvalidPassword`, `0` output bytes), and default `ProductionPdfEngineRouter` staying on `ITEXTG`.
  - `safRevokedPermissionMissingSourceIoFailureReadOnlyDestDuplicateNamesAndCancel`: verifies duplicate display names (`"statement.pdf"`) remain uniquely addressed by URI, revoked SAF grant -> `PermissionDenied`, deleted SAF doc -> `ProcessingFailure`, broken read pipe -> controlled failure, read-only destination `SecurityException`, `OutputStream` failure atomicity, `MissingImageReaderException` at `/JPXDecode` decode boundary, thread-interrupt `CancellationException`, and `0` scratch dirs remaining.

### Pre-Existing Instrumentation Discrepancy
- `app/src/androidTest/java/com/example/ExampleInstrumentedTest.kt` (line 20) still asserts `"com.example"` instead of `applicationId` (`"com.aistudio.flipp.zkxqpv"`). It will fail on ART until aligned or run selectively via `-Pandroid.testInstrumentationRunnerArguments.class=com.example.pdfengine.PdfBoxPilotInstrumentedSafTest`.

---

## 3. Prerequisites & Commands to Execute on Real Android Device / Emulator

1. Connect a physical Android device (`API 26` and modern `API 34–36` recommended) with USB debugging enabled, or boot an x86_64/arm64 AVD (`adb devices` non-empty).
2. Run the Phase 4B.6 SAF instrumentation class directly:
   ```bash
   ./gradlew :app:connectedDebugAndroidTest \
     -Pandroid.testInstrumentationRunnerArguments.class=com.example.pdfengine.PdfBoxPilotInstrumentedSafTest
   ```
3. Inspect redacted logcat (confirm zero passwords, URIs, or content leaks) and `/proc/self/fd` + PSS/RSS telemetry during repeated 80-page / JPX unlock runs.
4. Manually exercise real Android `DocumentsUI` + third-party/OEM `DocumentsProvider` sources (Google Drive / Nextcloud / local vendor Downloads) for persisted grants across app restart and revoked grants.

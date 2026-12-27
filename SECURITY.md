# Security Policy

## Flipp's Threat Model & Offline Architecture

Flipp is designed as a **100% offline Android document utility**:
- Declares **zero `INTERNET` or `ACCESS_NETWORK_STATE` permissions** (`app/src/main/AndroidManifest.xml`).
- Includes **no networking, telemetry, analytics, or advertising SDKs**.
- Reads and saves user files exclusively through Android's Storage Access Framework (`OpenDocument`, `OpenMultipleDocuments`, `CreateDocument`).
- Isolates temporary working artifacts inside `cacheDir/flipp_scratch_v1/operation-<uuid>/` with canonical path validation and symlink-safe cleanup (`ScratchFileManager`).
- Disables Android cloud backups and device-transfer extraction (`android:allowBackup="false"`, `backup_rules.xml`, `data_extraction_rules.xml`).

Because Flipp executes offline on local files, the primary security boundary is **safe parsing and processing of potentially malformed or untrusted PDFs, images, and filenames**.

---

## Supported Versions

Security fixes are targeted to the latest development branch and the most recent tagged release (`vX.Y.Z`):

| Version | Supported |
| :--- | :--- |
| Latest `main` / current `vX.Y.Z` release | Yes |
| Older tags & unmaintained forks | No |

---

## Reporting a Vulnerability

**Please do NOT open a public GitHub issue for security vulnerabilities.**

To report a security issue privately:
1. Use GitHub's **Private Vulnerability Reporting** feature on the repository's **Security** tab (*Report a vulnerability*).
2. If Private Vulnerability Reporting is not enabled on the mirror you are viewing, contact the maintainer using the Developer Contact listed on Flipp's release listing and include `[SECURITY]` in the subject line.

*(Maintainer setup note: Enable GitHub Private Vulnerability Reporting in repository settings and add a dedicated security email address here before public launch.)*

### What to Include
- Affected Flipp version (`BuildConfig.VERSION_NAME` / tag) and Android API level
- Affected component or tool (e.g., `PdfUtils`, `ScratchFileManager`, `PdfScannerViewModel`, `EditPdfScreen`)
- Minimal, redacted proof-of-concept steps or synthetic test file (**do not send real sensitive personal documents**)
- Expected vs. actual impact (crash, path traversal, plaintext leakage, encryption bypass, etc.)

### Response Expectations
- Maintainers aim to acknowledge private reports within **5 business days**, assess severity and reproducibility, prepare a fix, and coordinate disclosure once a patched release is ready.
- Maintainers retain final responsibility for severity triage and release timing.

---

## Parser & Cryptography Architecture

Flipp processes all PDF documents and cryptographic operations locally on-device using:
- `com.tom-roush:pdfbox-android:2.0.27.0` (Apache License, Version 2.0) backed by disk-staged `MemoryUsageSetting.setupTempFileOnly()` scratch paging
- `org.bouncycastle:bcprov-jdk15to18:1.87`, `bcpkix-jdk15to18:1.87`, and `bcutil-jdk15to18:1.87` (MIT / Bouncy Castle License)

Protection uses standard AES-256 Revision 6 (`StandardProtectionPolicy`, `encryptionKeyLength = 256`), and decryption/inspection supports RC4-40/128, AES-128, and AES-256 (R=5/R=6) while strictly enforcing owner-password privileges and zeroing temporary credential buffers after use. Legacy `iTextG` and `SpongyCastle` dependencies have been completely removed.


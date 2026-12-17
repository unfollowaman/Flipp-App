# Contributing to Flipp

Thank you for your interest in contributing to **Flipp**, a 100% offline, privacy-first Android PDF and document utility.

Before opening an issue or pull request, please read this guide alongside [`AGENTS.md`](AGENTS.md), [`DESIGN.md`](DESIGN.md), and [`CODE_OF_CONDUCT.md`](CODE_OF_CONDUCT.md).

---

## Governance & Maintainer Authority

Flipp is developed as an open-source project under **GNU AGPL-3.0**. Community contributions are welcome, and **the project maintainers retain final authority** over architecture, feature scope, dependency choices, issue triage, pull request approvals, merges, and official releases.

---

## Core Non-Negotiable Principles

Every contribution must preserve these three architectural invariants:

1. **Absolute Offline Privacy:**
   - Zero `android.permission.INTERNET` or `android.permission.ACCESS_NETWORK_STATE` declarations in `app/src/main/AndroidManifest.xml`.
   - Zero networking libraries (`Retrofit`, `OkHttp`, `Ktor`), analytics, crash reporters, remote font downloads, or telemetry SDKs.
2. **Scoped Storage via Android SAF:**
   - Access user documents exclusively through Storage Access Framework contracts (`OpenDocument`, `OpenMultipleDocuments`, `CreateDocument`). Never request `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, or `MANAGE_EXTERNAL_STORAGE`.
   - Route all intermediate/temporary artifacts through `ScratchFileManager` and `ScratchArtifactState`.
3. **AGPL-3.0 & Dependency Compatibility:**
   - Flipp is licensed under **GNU AGPL-3.0** (`LICENSE`). Any contribution you submit is accepted under the same **GNU AGPL-3.0** terms.
   - Any new dependency must be license-compatible with GNU AGPL-3.0, declared strictly in `gradle/libs.versions.toml` (never hardcoded versions in `app/build.gradle.kts`), and documented in `THIRD_PARTY_NOTICES.md` and `app/src/main/res/raw/third_party_notices.txt`.

---

## Local Development Setup

### Prerequisites
- **JDK:** JDK 17 or newer (CI uses Eclipse Temurin JDK 17)
- **Android SDK:** Platform API `36` (`compileSdk = 36.1`, `targetSdk = 36`, `minSdk = 26`)
- **Gradle:** Use the checked-in `./gradlew` wrapper (`Gradle 9.3.1`)

### Verify Locally
```bash
# Build debug APK
./gradlew assembleDebug

# Run unit, Robolectric, Compose UI, and accessibility tests
./gradlew testDebugUnitTest

# Run Android Lint
./gradlew lintDebug
```

---

## Coding, Design & Accessibility Standards

1. **Kotlin & Resource Management:**
   - Follow `kotlin.code.style=official` (`gradle.properties`).
   - Offload file I/O, PDF processing, and bitmap rendering to `Dispatchers.IO` or `Dispatchers.Default`; switch back to `Dispatchers.Main` before mutating Compose state.
   - Wrap streams, `ParcelFileDescriptor`, `PdfRenderer`, `PdfReader`, and `PdfStamper` in `.use { ... }` or `try`/`finally` blocks.
   - Use `AppLogger` instead of raw `println` or `android.util.Log`, and never log passwords, file paths, or user document contents.
2. **UI & Navigation:**
   - Preserve single-activity screen-state navigation (`rememberSaveable` state + `BackHandler`) in `MainActivity.kt` and Candy Brutalism tokens in `com.example.ui.theme` and `com.example.ui.components`.
   - Keep light-only system bar contrast (`SystemBarStyle.light`) intact.
3. **WCAG 2.1 AA Accessibility:**
   - Enforce a minimum **48dp × 48dp** interactive touch target on every button, icon action, and selectable tile.
   - Provide meaningful, state-aware `contentDescription` strings (`"Show password"` / `"Hide password"`, `"Go back"`).
   - Use `Modifier.selectable(..., role = Role.RadioButton)` or `Role.Tab` rather than bare `.clickable` for option pickers and tabs.
4. **Testing Expectations:**
   - Add or update unit/Robolectric/Compose UI tests under `app/src/test/java/com/example/` covering normal behavior, edge cases (empty/corrupt/encrypted inputs, invalid ranges, rotation/cancellation), and accessibility semantics.
   - Do not modify `debug.keystore` or `debug.keystore.base64`, and never commit local keystores, `.env`, `local.properties`, or build outputs.

---

## Pull Request Process

1. Fork the repository and create a topic branch from `main` (for example, `fix/split-pdf-range-error` or `docs/update-notices`).
2. Follow [Conventional Commits](https://www.conventionalcommits.org/) (`feat:`, `fix:`, `docs:`, `test:`, `refactor:`, `chore:`, `ci:`).
3. Ensure `./gradlew assembleDebug`, `./gradlew testDebugUnitTest`, and `./gradlew lintDebug` pass locally.
4. Open a pull request using `.github/PULL_REQUEST_TEMPLATE.md` and complete every checklist item.
5. Address maintainer review feedback promptly. Maintainers make the final decision on whether and when a PR is merged.

---

## Recommended GitHub Repository & Branch Protection Settings

Because repository hosting rules are configured in the GitHub repository UI rather than in source files, maintainers should enable:
- **Branch Protection (`main`):** Require pull requests before merging, require at least 1 maintainer approval, dismiss stale approvals on new pushes, and require passing status checks from the `Android CI` (`verify`) workflow.
- **Private Vulnerability Reporting:** Enable GitHub Private Vulnerability Reporting under *Settings → Code security and analysis* to match `SECURITY.md`.
- **Signed Releases:** Protect `v*` release tags and store `KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD` strictly as protected GitHub Actions environment/repository secrets used by `.github/workflows/release.yml`.

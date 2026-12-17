## Summary

<!-- Describe what this PR changes and why. Link any relevant issue (e.g., Fixes #123). -->

## Type of Change

- [ ] Bug fix
- [ ] New feature / enhancement
- [ ] UI / accessibility improvement
- [ ] Documentation / licensing / CI update
- [ ] Refactor / test improvement

## Offline Privacy, Licensing & Quality Checklist

- [ ] **Zero Network Infiltration:** No `INTERNET` or `ACCESS_NETWORK_STATE` permission, telemetry, analytics, or network libraries added.
- [ ] **Scoped Storage & Scratch Hygiene:** Uses SAF contracts (`OpenDocument`/`CreateDocument`) and `ScratchFileManager`/`ScratchArtifactState`; streams and descriptors closed via `.use` / `try-finally`.
- [ ] **AGPL-3.0 Licensing & Notices:** Contribution complies with root `LICENSE` (`GNU AGPL-3.0`); any dependency changes use `gradle/libs.versions.toml` and update `THIRD_PARTY_NOTICES.md` + `app/src/main/res/raw/third_party_notices.txt`.
- [ ] **WCAG 2.1 AA Accessibility:** Interactive controls preserve `>= 48.dp` touch targets, meaningful `contentDescription` strings, and `Role.RadioButton` / `Role.Tab` semantics where applicable.
- [ ] **Verification:** `./gradlew assembleDebug`, `./gradlew testDebugUnitTest`, and `./gradlew lintDebug` pass locally; unit/Robolectric tests added or updated for behavior changes.
- [ ] **Maintainer Authority:** I understand repository maintainers retain final merge and release authority.

## Testing Performed

<!-- List commands executed and test classes/results observed. -->

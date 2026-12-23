# Flipp-App — Phase 4B.7 Device & API Compatibility Matrix

**Date:** 2026-12-21  
**Scope:** Workstream G — Target device/API-level compatibility matrix across required Android API levels (`26`, `34`, `35`, `36`).  
**Allowed Cell Status Values:** `NOT RUN`, `PASS`, `FAIL`, `BLOCKED`.

---

## 1. Android ART Device / API Compatibility Matrix

| Target API / Device | App Install | Instrumentation Runner | Minified Validation Launch | R=5 | R=6 | Owner-Permission Rejection | JPX Preservation | JPX Decode Failure | SAF Tests | Resource Tests | Overall Result |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **API 26 (`minSdk`, physical/emulator)** | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` |
| **API 34 (physical/emulator)** | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` |
| **API 35 (physical/emulator)** | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` |
| **API 36 (`targetSdk`, physical/emulator)** | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` | `BLOCKED` |

### Why Every ART Target Is `BLOCKED`
- `adb devices -l` returned `0` attached physical devices or running emulators.
- `/opt/android/sdk/emulator` and `/opt/android/sdk/system-images` are absent; `/opt/android/sdk/platforms` has only `android-36`, `android-36.1`, and `android-37.0` (no `android-26`, `android-34`, or `android-35` platforms); `/dev/kvm` is absent (`Linux 4.19.0-gvisor x86_64`).
- Therefore, **no single Android API level — including `minSdk = 26` — could be executed or generalized**.

---

## 2. API-Specific Risks Pending Direct ART Verification (Unverified)

- **API 26 (`minSdk = 26`) risk:** Legacy Binder `ParcelFileDescriptor` pipe closing behavior, older `ContentResolver` strict-mode / `FileProvider` grants, older BouncyCastle security-provider interaction on Oreo ART, and DEX loading of R8-minified `r8Validation` bytecode on Android 8.0 ART remain **unverified**.
- **API 34 / 35 / 36 risk:** Scoped SAF picker (`DocumentsUI`) URI grant persistence across app process restarts, predictive memory/PSS pressure under 64-bit ART, and third-party/OEM `DocumentsProvider` streaming I/O behavior remain **unverified**.

*(Note: Host Robolectric SDK 34 unit suites — `46` `:app` suites / `279` tests and `1` `:pdf-engine-prototype` suite / `7` tests — passed cleanly with `--rerun-tasks`, but host JVM runs do not populate ART compatibility cells above.)*

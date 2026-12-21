# Flipp-App — Phase 4B.4 R8-Minified Reachability & Runtime Report

**Date:** 2026-12-20  
**R8 Engine Used:** `com.android.tools.r8.R8` `8.10.9-dev` (from `/opt/android/sdk/build-tools/36.0.0/lib/d8.jar`), invoked externally into `/tmp/r8_4b4_check` (subsequently deleted) with **zero** modifications to `app/proguard-rules.pro`, `app/build.gradle.kts`, `signingConfigs`, `buildTypes`, or `src/main/`.

---

## 1. CRITICAL DISCOVERY: R8 Build Blocker When Pilot Is Reachable

Prior phases (4B.1–4B.3) observed a clean `:app:minifyReleaseWithR8` build (`missing_rules.txt` absent) **only because `ProductionPdfEngineRouter` had zero callers in `src/main/`**, causing R8 to tree-shake `PdfBoxProductionAdapter` and `PDFBoxResourceLoader`.

In Phase 4B.4, an external synthetic reachable caller (`Phase4B4ReachableCaller.exercise(Context, Uri, char[], OutputStream, boolean)`) invoking `ProductionPdfEngineRouter`, `inspectEncryption`, `unlockPdf`, `inspectMetadata`, and `extractText` was compiled against Flipp's actual release bytecode and all 85 unique deduplicated `releaseRuntimeClasspath` jars, using the exact merged `configuration.txt` (plus `aapt_rules.txt` for the full-app test).

### Result WITHOUT extra rules — **R8 FAILED**
```
Error:
Missing class com.gemalto.jp2.JP2Decoder (referenced from: android.graphics.Bitmap com.tom_roush.pdfbox.filter.JPXFilter.readJPX(java.io.InputStream, com.tom_roush.pdfbox.filter.DecodeOptions, com.tom_roush.pdfbox.filter.DecodeResult))
Missing class com.gemalto.jp2.JP2Encoder (referenced from: void com.tom_roush.pdfbox.filter.JPXFilter.encode(java.io.InputStream, java.io.OutputStream, com.tom_roush.pdfbox.cos.COSDictionary))
```
`pdfbox-android:2.0.27.0` references optional JPEG2000 codec classes (`jp2-android`) inside `JPXFilter`, which are **not** bundled transitively.

---

## 2. Narrowly Scoped Test Result (Zero Blanket Keeps)

Adding **only** these two narrowly scoped rules to the **temporary** `/tmp/r8_4b4_check/` config (NOT added to `app/proguard-rules.pro` yet because production remains disabled-by-default):
```proguard
-dontwarn com.gemalto.jp2.JP2Decoder
-dontwarn com.gemalto.jp2.JP2Encoder
```
No blanket `com.tom_roush.pdfbox.**` or `org.bouncycastle.**` `-keep` rules were used.

| Run | Result | `classes.dex` Size | Warnings (excl. duplicate `META-INF`) |
|---|---|---:|---|
| Baseline `:app:minifyReleaseWithR8` (pilot unreachable) | **PASS** | **`3,667,056` B** (`3.50 MiB`) | 0 errors |
| Isolated reachable caller (no `aapt_rules.txt`) | **R8_EXIT=0** | `1,082,888` B (`1.03 MiB`) | 0 errors, 0 missing classes |
| Full-app reachable caller (`aapt_rules.txt` + `configuration.txt`) | **R8_EXIT=0** | **`4,486,628` B** (`4.28 MiB`, **`+819,572` B / `+0.78 MiB`**) | 0 errors, 0 missing classes |

---

## 3. Class Retention & Mapping Verification (Reachable Dynamic Caller)

Dynamic `boolean usePdfBox` prevented R8 from constant-folding either backend away.

| Class | Status in Reachable `mapping.txt` |
|---|---|
| `com.example.pdfengine.ProductionPdfEngineRouter` | **Kept** → `t.n` |
| `com.example.pdfengine.PdfBoxProductionAdapter` | **Kept** → `t.b` |
| `com.example.pdfengine.PilotPasswordCredential` | **Kept** → `t.j` |
| `com.example.pdfengine.ItextGProductionAdapter` | **Inlined** (`<init>` present in mapping) |
| `com.tom_roush.pdfbox.android.PDFBoxResourceLoader` | **Inlined** (`ASSET_MANAGER` field present in mapping) |
| `com.tom_roush.pdfbox.pdmodel.PDDocument` | **Kept** → `n0.a` |
| `com.tom_roush.pdfbox.pdmodel.encryption.SecurityHandler` | **Kept** → `q0.g` |
| `com.tom_roush.pdfbox.pdmodel.encryption.StandardSecurityHandler` | **Kept** → `q0.k` (full-app: `o3.k`) via consumer rule `configuration.txt:496` |
| `com.tom_roush.pdfbox.pdmodel.encryption.PublicKeySecurityHandler` | **Kept** → `q0.f` via consumer rule `configuration.txt:496` |
| `com.tom_roush.pdfbox.pdmodel.encryption.PDEncryption` | **Kept** → `q0.c` |
| `com.tom_roush.pdfbox.pdmodel.encryption.PDCryptFilterDictionary` | **Inlined** (`getCryptFilterMethod()` present in mapping) |
| `com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission` | **Kept** → `q0.a` |
| `com.tom_roush.pdfbox.io.MemoryUsageSetting` | **Kept** → `k0.a` |
| `com.tom_roush.pdfbox.text.PDFTextStripper` | **Kept** → `E0.e` |
| `org.bouncycastle.*` | **`215` reachable classes kept** (AES-256 R=5/R=6 crypto) |

No missing-rule errors occurred after adding the two `-dontwarn com.gemalto.jp2.*` lines.

---

## 4. Remaining Limitations (CRITICAL)

1. **R8-minified runtime execution = `NOT VERIFIED`:** Executing the minified `classes.dex` on Android ART was impossible because no physical device, Android emulator, or release signing keystore (`my-upload-key.jks`) exists in this container. **Successful R8 compilation does NOT prove reflective `SecurityHandler` instantiation or `PDFBoxResourceLoader` asset loading works on ART.**
2. **JPEG2000 (`/JPXDecode`) risk:** Suppressing `com.gemalto.jp2.JP2Decoder`/`JP2Encoder` allows R8 to succeed, **but decoding a JPEG2000-compressed image stream via `PdfBox` at runtime would fail with `NoClassDefFoundError`** unless `jp2-android` is explicitly evaluated and added, or `JPXDecode` PDFs are explicitly rejected/handled.
3. **Rule not yet added to `app/proguard-rules.pro`:** Deliberately withheld until the phase that actually wires `ProductionPdfEngineRouter` into a live caller and decides how to handle `JPXFilter` / `jp2-android`.
4. **Full-app DEX delta (`+0.78 MiB`):** Measured via standalone `R8 8.10.9-dev` + `aapt_rules.txt` + `configuration.txt` (release APK packaging itself stopped at missing `my-upload-key.jks`).

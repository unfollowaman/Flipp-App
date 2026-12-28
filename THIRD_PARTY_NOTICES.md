# Third-Party Notices and License Attributions

This document provides the complete license inventory, compatibility analysis, copyright attributions, and required third-party license texts for **Flipp** (`com.aistudio.flipp.zkxqpv`, namespace `com.example`).

Flipp itself is licensed under the **GNU Affero General Public License, Version 3.0 (GNU AGPL-3.0)** — see the root [`LICENSE`](LICENSE) file.

---

## 1. Compatibility & Compliance Summary

| Component / Category | License | AGPL-3.0 Compatibility & Obligations |
| :--- | :--- | :--- |
| **Flipp Application Source** | GNU AGPL-3.0 | Project license. Distribution of binaries/APKs/AABs requires providing complete corresponding source code under AGPL-3.0, preserving copyright & Appropriate Legal Notices in UI (§5(d)), and honoring §13 if ever modified for network interaction (Flipp is 100% offline with zero `INTERNET` permission). |
| **PdfBox-Android (`com.tom-roush:pdfbox-android:2.0.27.0`)** | Apache License, Version 2.0 | Permissive, one-way AGPL-3.0 compatible per FSF. Must retain Apache-2.0 license text, copyright, and attribution notices. Based on Apache PDFBox `2.0.27`. |
| **Tesseract4Android (`cz.adaptech.tesseract4android:tesseract4android:4.9.0`), Tesseract OCR (`5.5.0`), & `tessdata_fast` (`eng.traineddata`)** | Apache License, Version 2.0 | Permissive, one-way AGPL-3.0 compatible per FSF. 100% offline on-device OCR engine and bundled English LSTM model (`4,113,088` bytes in `assets/tessdata/eng.traineddata`). Must retain Apache-2.0 license text and attributions. |
| **Leptonica (`1.85.0`, bundled via Tesseract4Android)** | BSD 2-Clause (Leptonica License) | Permissive, AGPL-3.0 compatible. Compiled into `libleptonica.so` (plus underlying `libjpeg.so` / `libpngx.so`). Must retain copyright and BSD-2-Clause conditions below. |
| **Bouncy Castle (`bcprov-jdk15to18`, `bcpkix-jdk15to18`, `bcutil-jdk15to18` `1.87`)** | MIT / Bouncy Castle License | Permissive, AGPL-3.0 compatible. Must retain copyright and permission notice. |
| **AndroidX, Jetpack Compose, Material 3, CameraX, ExifInterface, Graphics-Path, Kotlin Stdlib, Kotlinx Coroutines, JetBrains Annotations, JSpecify, AutoValue, Guava ListenableFuture** | Apache License, Version 2.0 | Permissive, AGPL-3.0 compatible per FSF. Must retain copyright notices, `LICENSE`, and `NOTICE` files (where provided) and mark modified files if redistributed. |
| **Native JNI Libraries (`libimage_processing_util_jni.so`, `libsurface_util_jni.so`, `libandroidx.graphics.path.so`, `libtesseract.so`, `libleptonica.so`, `libjpeg.so`, `libpngx.so`)** | Apache-2.0, BSD-2-Clause (Leptonica), IJG / libpng | Compiled across `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64` ABIs (16 KB page-size aligned). |
| **Bricolage Grotesque & Red Hat Mono Fonts (`app/src/main/res/font/*.ttf`)** | SIL Open Font License 1.1 (SIL OFL-1.1) | Free font license applying to the bundled `.ttf` font files. Fonts may be bundled and redistributed with software provided they are not sold by themselves and their copyright/OFL-1.1 license text is retained. |
| **Test & Build-Time Dependencies (`debugUnitTest` / `androidTest` only)** | Apache-2.0, MIT, BSD-3-Clause, EPL-1.0, Unicode-3.0, CDDL+GPLv2-CE | **Not packaged in release APKs/AABs.** Used strictly for local/CI compilation and Robolectric/JUnit/Roborazzi verification. |

---

## 2. Complete Dependency Inventory

### 2.1 Direct & Transitive Release Runtime Dependencies (`releaseRuntimeClasspath` — 108 Artifacts)

#### PDF, OCR & Cryptography Engines
- `com.tom-roush:pdfbox-android:2.0.27.0` — **Apache License, Version 2.0**
- `cz.adaptech.tesseract4android:tesseract4android:4.9.0` *(wraps Tesseract `5.5.0`, Leptonica `1.85.0`, libjpeg, libpng)* — **Apache License, Version 2.0** & **BSD 2-Clause (Leptonica)**
- `org.bouncycastle:bcprov-jdk15to18:1.87` *(pinned override from transitive 1.72)* — **MIT / Bouncy Castle License**
- `org.bouncycastle:bcpkix-jdk15to18:1.87` *(pinned override from transitive 1.72)* — **MIT / Bouncy Castle License**
- `org.bouncycastle:bcutil-jdk15to18:1.87` *(pinned override from transitive 1.72)* — **MIT / Bouncy Castle License**

#### Kotlin & JetBrains Runtime (`Apache-2.0`)
- `org.jetbrains.kotlin:kotlin-stdlib:2.4.21`, `kotlin-stdlib-common:2.4.21`
- `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2`, `kotlinx-coroutines-bom:1.10.2`, `kotlinx-coroutines-core:1.10.2`, `kotlinx-coroutines-core-jvm:1.10.2`
- `org.jetbrains:annotations:23.0.0`
- `org.jspecify:jspecify:1.0.0`

#### AndroidX, Jetpack Compose, Material 3, CameraX & Support (`Apache-2.0`)
- **Activity & Core:** `androidx.activity:activity`, `activity-compose`, `activity-ktx` (`1.10.1`); `androidx.core:core`, `core-ktx` (`1.18.0`); `androidx.core:core-viewtree` (`1.0.0`); `androidx.annotation:annotation`, `annotation-jvm` (`1.8.1`), `annotation-experimental` (`1.4.1`)
- **Jetpack Compose (`androidx.compose:compose-bom:2024.09.00`):** `animation`, `animation-android`, `animation-core`, `animation-core-android`, `foundation`, `foundation-android`, `foundation-layout`, `foundation-layout-android`, `material3:1.3.0`, `material3-android:1.3.0`, `material:material-icons-core`, `material-icons-core-android`, `material-ripple`, `material-ripple-android` (`1.7.0`), `runtime`, `runtime-android`, `runtime-saveable`, `runtime-saveable-android` (`1.7.1`), `ui`, `ui-android`, `ui-geometry`, `ui-geometry-android`, `ui-graphics`, `ui-graphics-android`, `ui-text`, `ui-text-android`, `ui-unit`, `ui-unit-android`, `ui-util`, `ui-util-android` (`1.7.0`)
- **Lifecycle & SavedState:** `androidx.lifecycle:lifecycle-common`, `lifecycle-common-java8`, `lifecycle-common-jvm`, `lifecycle-livedata`, `lifecycle-livedata-core`, `lifecycle-livedata-core-ktx`, `lifecycle-process`, `lifecycle-runtime`, `lifecycle-runtime-android`, `lifecycle-runtime-compose`, `lifecycle-runtime-compose-android`, `lifecycle-runtime-ktx`, `lifecycle-runtime-ktx-android`, `lifecycle-viewmodel`, `lifecycle-viewmodel-android`, `lifecycle-viewmodel-compose`, `lifecycle-viewmodel-compose-android`, `lifecycle-viewmodel-ktx`, `lifecycle-viewmodel-savedstate` (`2.8.7`); `androidx.savedstate:savedstate`, `savedstate-ktx` (`1.2.1`)
- **CameraX & Media:** `androidx.camera:camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-video`, `camera-view` (`1.4.2`); `androidx.exifinterface:exifinterface` (`1.3.7`)
- **Graphics & UI Support:** `androidx.graphics:graphics-path:1.0.1`, `androidx.appcompat:appcompat:1.1.0`, `appcompat-resources:1.1.0`, `androidx.collection:collection`, `collection-jvm`, `collection-ktx` (`1.4.2`), `androidx.concurrent:concurrent-futures`, `concurrent-futures-ktx` (`1.1.0`), `androidx.arch.core:core-common`, `core-runtime` (`2.2.0`), `androidx.autofill:autofill:1.0.0`, `androidx.cursoradapter:cursoradapter:1.0.0`, `androidx.customview:customview:1.0.0`, `customview-poolingcontainer:1.0.0`, `androidx.drawerlayout:drawerlayout:1.0.0`, `androidx.emoji2:emoji2:1.3.0`, `androidx.fragment:fragment:1.1.0`, `androidx.interpolator:interpolator:1.0.0`, `androidx.loader:loader:1.0.0`, `androidx.profileinstaller:profileinstaller:1.4.0`, `androidx.startup:startup-runtime:1.1.1`, `androidx.tracing:tracing`, `tracing-ktx` (`1.2.0`), `androidx.vectordrawable:vectordrawable`, `vectordrawable-animated` (`1.1.0`), `androidx.versionedparcelable:versionedparcelable:1.1.1`, `androidx.viewpager:viewpager:1.0.0`
- **Google Support Annotations / Futures *(transitive)*:** `com.google.auto.value:auto-value-annotations:1.6.3`, `com.google.guava:listenablefuture:1.0`

### 2.2 Native Binaries Inside Release AARs
Verified by inspecting every JAR/AAR on `releaseRuntimeClasspath`:
- `androidx.camera:camera-core:1.4.2` (**Apache-2.0**): `libimage_processing_util_jni.so`, `libsurface_util_jni.so` (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`)
- `androidx.graphics:graphics-path:1.0.1` (**Apache-2.0**): `libandroidx.graphics.path.so` (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`)
- `cz.adaptech.tesseract4android:tesseract4android:4.9.0` (**Apache-2.0** / **BSD-2-Clause** / **libpng** / **IJG**): `libtesseract.so`, `libleptonica.so`, `libpngx.so`, `libjpeg.so` (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`)

### 2.3 Bundled Typography, OCR Models & Static Assets (`app/src/main/res/` & `assets/`)
- **Tesseract `tessdata_fast` English Model (`app/src/main/assets/tessdata/eng.traineddata`):**
  - Source: `https://github.com/tesseract-ocr/tessdata_fast`
  - License: **Apache License, Version 2.0**
- **Bricolage Grotesque** (`bricolage_grotesque_light.ttf`, `regular.ttf`, `medium.ttf`, `semibold.ttf`, `bold.ttf`, `extrabold.ttf`):
  - Copyright 2022 The Bricolage Grotesque Project Authors (`https://github.com/ateliertriay/bricolage`)
  - License: **SIL Open Font License 1.1** (`https://scripts.sil.org/OFL`)
- **Red Hat Mono** (`red_hat_mono.ttf`):
  - Copyright 2024 The Red Hat Project Authors (`https://github.com/RedHatOfficial/RedHatFont`)
  - License: **SIL Open Font License 1.1** (`https://openfontlicense.org`)
- **Brand & Store Artwork** (`res/drawable-nodpi/flipp_logo*.png`, `res/mipmap-*`, `store-assets/*`): Original Flipp project artwork.

### 2.4 Development, Build & Test-Only Dependencies (Not Shipped in Release APK/AAB)
- **Testing Frameworks:** `junit:junit:4.13.2` (**EPL-1.0**); `org.robolectric:*:4.16.1` (**MIT**); `org.robolectric:nativeruntime-dist-compat:1.0.18` (**Apache-2.0**); `io.github.takahirom.roborazzi:*:1.59.0` (**Apache-2.0**); `com.dropbox.differ:differ*:0.3.0` (**Apache-2.0**); `androidx.compose.ui:ui-test*`, `androidx.test.*`, `androidx.test.espresso:*` (**Apache-2.0**); `org.jetbrains.kotlinx:kotlinx-coroutines-test*:1.10.2` (**Apache-2.0**)
- **Transitive Test Utilities:** `org.ow2.asm:asm*:9.8` (**BSD-3-Clause**); `org.hamcrest:hamcrest*:1.3` (**BSD-3-Clause**); `org.bouncycastle:bcprov-jdk18on:1.81` (**Bouncy Castle License / MIT**); `org.conscrypt:conscrypt-openjdk-uber:2.5.2` (**Apache-2.0**); `com.ibm.icu:icu4j:77.1` (**Unicode-3.0**); `org.yaml:snakeyaml:2.4`, `com.almworks.sqlite4java:sqlite4java:1.0.392`, `org.jetbrains.kotlinx:kotlinx-io-*`, `kotlinx-serialization-*`, `com.google.guava:guava:33.4.8-jre`, `failureaccess:1.0.3`, `error_prone_annotation*:2.36.0/2.41.0`, `j2objc-annotations:3.0.0`, `jsr305:2.0.2`, `test-parameter-injector:1.18`, `com.squareup:javawriter:2.1.1`, `javax.inject:javax.inject:1` (**Apache-2.0**); `javax.annotation:javax.annotation-api:1.3.2` (**CDDL + GPLv2 with Classpath Exception**)
- **Gradle / Build Plugins:** Android Gradle Plugin `9.1.1` (**Apache-2.0**), Kotlin Gradle Plugin `2.4.21` (**Apache-2.0**), Foojay Resolver Convention `1.0.0` (**Apache-2.0**), Gradle Wrapper `9.3.1` (**Apache-2.0**).

---

### 3. Verbatim Third-Party License & Notice Texts

### 3.1 Bouncy Castle (`org.bouncycastle:bcprov-jdk15to18`, `bcpkix-jdk15to18`, `bcutil-jdk15to18` `1.87`)

```text
Copyright (c) 2000 - 2026 The Legion of the Bouncy Castle Inc. (https://www.bouncycastle.org)

Permission is hereby granted, free of charge, to any person obtaining a copy of this software
and associated documentation files (the "Software"), to deal in the Software without restriction,
including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense,
and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so,
subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial
portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED,
INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR
PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE
LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR
OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER
DEALINGS IN THE SOFTWARE.
```

---

### 3.2 Apache License, Version 2.0

Applies to PdfBox-Android (`com.tom-roush:pdfbox-android:2.0.27.0`, Copyright Tom Roush and The Apache Software Foundation / Apache PDFBox contributors), AndroidX, Jetpack Compose, Material 3, CameraX, ExifInterface, Graphics-Path, Kotlin stdlib, Kotlinx Coroutines, JetBrains Annotations, JSpecify, AutoValue Annotations, Guava ListenableFuture, and Apache-2.0 test/build dependencies.

```text
Apache License
                           Version 2.0, January 2004
                        http://www.apache.org/licenses/

   TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION

   1. Definitions.

      "License" shall mean the terms and conditions for use, reproduction,
      and distribution as defined by Sections 1 through 9 of this document.

      "Licensor" shall mean the copyright owner or entity authorized by
      the copyright owner that is granting the License.

      "Legal Entity" shall mean the union of the acting entity and all
      other entities that control, are controlled by, or are under common
      control with that entity. For the purposes of this definition,
      "control" means (i) the power, direct or indirect, to cause the
      direction or management of such entity, whether by contract or
      otherwise, or (ii) ownership of fifty percent (50%) or more of the
      outstanding shares, or (iii) beneficial ownership of such entity.

      "You" (or "Your") shall mean an individual or Legal Entity
      exercising permissions granted by this License.

      "Source" form shall mean the preferred form for making modifications,
      including but not limited to software source code, documentation
      source, and configuration files.

      "Object" form shall mean any form resulting from mechanical
      transformation or translation of a Source form, including but
      not limited to compiled object code, generated documentation,
      and conversions to other media types.

      "Work" shall mean the work of authorship, whether in Source or
      Object form, made available under the License, as indicated by a
      copyright notice that is included in or attached to the work
      (an example is provided in the Appendix below).

      "Derivative Works" shall mean any work, whether in Source or Object
      form, that is based on (or derived from) the Work and for which the
      editorial revisions, annotations, elaborations, or other modifications
      represent, as a whole, an original work of authorship. For the purposes
      of this License, Derivative Works shall not include works that remain
      separable from, or merely link (or bind by name) to the interfaces of,
      the Work and Derivative Works thereof.

      "Contribution" shall mean any work of authorship, including
      the original version of the Work and any modifications or additions
      to that Work or Derivative Works thereof, that is intentionally
      submitted to Licensor for inclusion in the Work by the copyright owner
      or by an individual or Legal Entity authorized to submit on behalf of
      the copyright owner. For the purposes of this definition, "submitted"
      means any form of electronic, verbal, or written communication sent
      to the Licensor or its representatives, including but not limited to
      communication on electronic mailing lists, source code control systems,
      and issue tracking systems that are managed by, or on behalf of, the
      Licensor for the purpose of discussing and improving the Work, but
      excluding communication that is conspicuously marked or otherwise
      designated in writing by the copyright owner as "Not a Contribution."

      "Contributor" shall mean Licensor and any individual or Legal Entity
      on behalf of whom a Contribution has been received by Licensor and
      subsequently incorporated within the Work.

   2. Grant of Copyright License. Subject to the terms and conditions of
      this License, each Contributor hereby grants to You a perpetual,
      worldwide, non-exclusive, no-charge, royalty-free, irrevocable
      copyright license to reproduce, prepare Derivative Works of,
      publicly display, publicly perform, sublicense, and distribute the
      Work and such Derivative Works in Source or Object form.

   3. Grant of Patent License. Subject to the terms and conditions of
      this License, each Contributor hereby grants to You a perpetual,
      worldwide, non-exclusive, no-charge, royalty-free, irrevocable
      (except as stated in this section) patent license to make, have made,
      use, offer to sell, sell, import, and otherwise transfer the Work,
      where such license applies only to those patent claims licensable
      by such Contributor that are necessarily infringed by their
      Contribution(s) alone or by combination of their Contribution(s)
      with the Work to which such Contribution(s) was submitted. If You
      institute patent litigation against any entity (including a
      cross-claim or counterclaim in a lawsuit) alleging that the Work
      or a Contribution incorporated within the Work constitutes direct
      or contributory patent infringement, then any patent licenses
      granted to You under this License for that Work shall terminate
      as of the date such litigation is filed.

   4. Redistribution. You may reproduce and distribute copies of the
      Work or Derivative Works thereof in any medium, with or without
      modifications, and in Source or Object form, provided that You
      meet the following conditions:

      (a) You must give any other recipients of the Work or
          Derivative Works a copy of this License; and

      (b) You must cause any modified files to carry prominent notices
          stating that You changed the files; and

      (c) You must retain, in the Source form of any Derivative Works
          that You distribute, all copyright, patent, trademark, and
          attribution notices from the Source form of the Work,
          excluding those notices that do not pertain to any part of
          the Derivative Works; and

      (d) If the Work includes a "NOTICE" text file as part of its
          distribution, then any Derivative Works that You distribute must
          include a readable copy of the attribution notices contained
          within such NOTICE file, excluding those notices that do not
          pertain to any part of the Derivative Works, in at least one
          of the following places: within a NOTICE text file distributed
          as part of the Derivative Works; within the Source form or
          documentation, if provided along with the Derivative Works; or,
          within a display generated by the Derivative Works, if and
          wherever such third-party notices normally appear. The contents
          of the NOTICE file are for informational purposes only and
          do not modify the License. You may add Your own attribution
          notices within Derivative Works that You distribute, alongside
          or as an addendum to the NOTICE text from the Work, provided
          that such additional attribution notices cannot be construed
          as modifying the License.

      You may add Your own copyright statement to Your modifications and
      may provide additional or different license terms and conditions
      for use, reproduction, or distribution of Your modifications, or
      for any such Derivative Works as a whole, provided Your use,
      reproduction, and distribution of the Work otherwise complies with
      the conditions stated in this License.

   5. Submission of Contributions. Unless You explicitly state otherwise,
      any Contribution intentionally submitted for inclusion in the Work
      by You to the Licensor shall be under the terms and conditions of
      this License, without any additional terms or conditions.
      Notwithstanding the above, nothing herein shall supersede or modify
      the terms of any separate license agreement you may have executed
      with Licensor regarding such Contributions.

   6. Trademarks. This License does not grant permission to use the trade
      names, trademarks, service marks, or product names of the Licensor,
      except as required for reasonable and customary use in describing the
      origin of the Work and reproducing the content of the NOTICE file.

   7. Disclaimer of Warranty. Unless required by applicable law or
      agreed to in writing, Licensor provides the Work (and each
      Contributor provides its Contributions) on an "AS IS" BASIS,
      WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or
      implied, including, without limitation, any warranties or conditions
      of TITLE, NON-INFRINGEMENT, MERCHANTABILITY, or FITNESS FOR A
      PARTICULAR PURPOSE. You are solely responsible for determining the
      appropriateness of using or redistributing the Work and assume any
      risks associated with Your exercise of permissions under this License.

   8. Limitation of Liability. In no event and under no legal theory,
      whether in tort (including negligence), contract, or otherwise,
      unless required by applicable law (such as deliberate and grossly
      negligent acts) or agreed to in writing, shall any Contributor be
      liable to You for damages, including any direct, indirect, special,
      incidental, or consequential damages of any character arising as a
      result of this License or out of the use or inability to use the
      Work (including but not limited to damages for loss of goodwill,
      work stoppage, computer failure or malfunction, or any and all
      other commercial damages or losses), even if such Contributor
      has been advised of the possibility of such damages.

   9. Accepting Warranty or Additional Liability. While redistributing
      the Work or Derivative Works thereof, You may choose to offer,
      and charge a fee for, acceptance of support, warranty, indemnity,
      or other liability obligations and/or rights consistent with this
      License. However, in accepting such obligations, You may act only
      on Your own behalf and on Your sole responsibility, not on behalf
      of any other Contributor, and only if You agree to indemnify,
      defend, and hold each Contributor harmless for any liability
      incurred by, or claims asserted against, such Contributor by reason
      of your accepting any such warranty or additional liability.

   END OF TERMS AND CONDITIONS

   APPENDIX: How to apply the Apache License to your work.

      To apply the Apache License to your work, attach the following
      boilerplate notice, with the fields enclosed by brackets "[]"
      replaced with your own identifying information. (Don't include
      the brackets!)  The text should be enclosed in the appropriate
      comment syntax for the file format. We also recommend that a
      file or class name and description of purpose be included on the
      same "printed page" as the copyright notice for easier
      identification within third-party archives.

   Copyright [yyyy] [name of copyright owner]

   Licensed under the Apache License, Version 2.0 (the "License");
   you may not use this file except in compliance with the License.
   You may obtain a copy of the License at

       http://www.apache.org/licenses/LICENSE-2.0

   Unless required by applicable law or agreed to in writing, software
   distributed under the License is distributed on an "AS IS" BASIS,
   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
   See the License for the specific language governing permissions and
   limitations under the License.
```

---

### 3.3 SIL Open Font License, Version 1.1 (SIL OFL-1.1)

Applies to **Bricolage Grotesque** (Copyright 2022 The Bricolage Grotesque Project Authors) and **Red Hat Mono** (Copyright 2024 The Red Hat Project Authors) bundled under `app/src/main/res/font/`.

```text
SIL OPEN FONT LICENSE

Version 1.1 - 26 February 2007

PREAMBLE

The goals of the Open Font License (OFL) are to stimulate worldwide development of collaborative font projects, to support the font creation efforts of academic and linguistic communities, and to provide a free and open framework in which fonts may be shared and improved in partnership with others.

The OFL allows the licensed fonts to be used, studied, modified and redistributed freely as long as they are not sold by themselves. The fonts, including any derivative works, can be bundled, embedded, redistributed and/or sold with any software provided that any reserved names are not used by derivative works. The fonts and derivatives, however, cannot be released under any other type of license. The requirement for fonts to remain under this license does not apply to any document created using the fonts or their derivatives.

DEFINITIONS

"Font Software" refers to the set of files released by the Copyright Holder(s) under this license and clearly marked as such. This may include source files, build scripts and documentation.

"Reserved Font Name" refers to any names specified as such after the copyright statement(s).

"Original Version" refers to the collection of Font Software components as distributed by the Copyright Holder(s).

"Modified Version" refers to any derivative made by adding to, deleting, or substituting — in part or in whole — any of the components of the Original Version, by changing formats or by porting the Font Software to a new environment.

"Author" refers to any designer, engineer, programmer, technical writer or other person who contributed to the Font Software.

PERMISSION & CONDITIONS

Permission is hereby granted, free of charge, to any person obtaining a copy of the Font Software, to use, study, copy, merge, embed, modify, redistribute, and sell modified and unmodified copies of the Font Software, subject to the following conditions:

1) Neither the Font Software nor any of its individual components, in Original or Modified Versions, may be sold by itself.

2) Original or Modified Versions of the Font Software may be bundled, redistributed and/or sold with any software, provided that each copy contains the above copyright notice and this license. These can be included either as stand-alone text files, human-readable headers or in the appropriate machine-readable metadata fields within text or binary files as long as those fields can be easily viewed by the user.

3) No Modified Version of the Font Software may use the Reserved Font Name(s) unless explicit written permission is granted by the corresponding Copyright Holder. This restriction only applies to the primary font name as presented to the users.

4) The name(s) of the Copyright Holder(s) or the Author(s) of the Font Software shall not be used to promote, endorse or advertise any Modified Version, except to acknowledge the contribution(s) of the Copyright Holder(s) and the Author(s) or with their explicit written permission.

5) The Font Software, modified or unmodified, in part or in whole, must be distributed entirely under this license, and must not be distributed under any other license. The requirement for fonts to remain under this license does not apply to any document created using the Font Software.

TERMINATION

This license becomes null and void if any of the above conditions are not met.

DISCLAIMER

THE FONT SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO ANY WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT OF COPYRIGHT, PATENT, TRADEMARK, OR OTHER RIGHT. IN NO EVENT SHALL THE COPYRIGHT HOLDER BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, INCLUDING ANY GENERAL, SPECIAL, INDIRECT, INCIDENTAL, OR CONSEQUENTIAL DAMAGES, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF THE USE OR INABILITY TO USE THE FONT SOFTWARE OR FROM OTHER DEALINGS IN THE FONT SOFTWARE.
```

---

### 3.4 BSD 2-Clause License — Leptonica (`1.85.0`) & Tesseract4Android Native Image Libraries

Applies to **Leptonica** (packaged via `cz.adaptech.tesseract4android:tesseract4android:4.9.0`, compiled into `libleptonica.so`). Note: `tesseract4android` (`Copyright 2019 Adaptech s.r.o., Robert Theis`), **Tesseract OCR `5.5.0`** (`Copyright 2006–2025 Google LLC and Tesseract Contributors`), and `tesseract-ocr/tessdata_fast` are licensed under **Apache License, Version 2.0** (Section 3.2 above).

```text
Copyright (C) 2001 Leptonica. All rights reserved.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions
are met:
1. Redistributions of source code must retain the above copyright
   notice, this list of conditions and the following disclaimer.
2. Redistributions in binary form must reproduce the above
   copyright notice, this list of conditions and the following
   disclaimer in the documentation and/or other materials
   provided with the distribution.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
"AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL ANY
CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
```

# Third-Party Notices and License Attributions

This document provides the complete license inventory, compatibility analysis, copyright attributions, and required third-party license texts for **Flipp** (`com.aistudio.flipp.zkxqpv`, namespace `com.example`).

Flipp itself is licensed under the **GNU Affero General Public License, Version 3.0 (GNU AGPL-3.0)** — see the root [`LICENSE`](LICENSE) file.

---

## 1. Compatibility & Compliance Summary

| Component / Category | License | AGPL-3.0 Compatibility & Obligations |
| :--- | :--- | :--- |
| **Flipp Application Source** | GNU AGPL-3.0 | Project license. Distribution of binaries/APKs/AABs requires providing complete corresponding source code under AGPL-3.0, preserving copyright & Appropriate Legal Notices in UI (§5(d)), and honoring §13 if ever modified for network interaction (Flipp is 100% offline with zero `INTERNET` permission). |
| **iTextG (`com.itextpdf:itextg:5.5.10`)** | GNU AGPL-3.0 + §7(a)/(b) | Aligns with Flipp's AGPL-3.0 project license. Must preserve `com/itextpdf/text/LICENSE.txt` and `NOTICE.txt` attributions, retain Appropriate Legal Notices in interactive UIs (§5(d)), and retain the iText producer line in generated/manipulated PDFs (§7(b)). Note: `itextg:5.5.10` is legacy/unmaintained upstream. |
| **SpongyCastle (`scprov-jdk15on`, `scpkix-jdk15on`, `sc-light-jdk15on` `1.47.0.2`)** | MIT / Bouncy Castle License | Permissive, AGPL-3.0 compatible. Must retain copyright and permission notice in distributions and documentation. Note: `1.47.0.2` is legacy/unmaintained upstream. |
| **PdfBox-Android (`com.tom-roush:pdfbox-android:2.0.27.0`)** *(Phase 4B.1 pilot, disabled by default)* | Apache License, Version 2.0 | Permissive, one-way AGPL-3.0 compatible per FSF. Must retain Apache-2.0 license text, copyright, and attribution notices. Based on Apache PDFBox `2.0.27`. |
| **Bouncy Castle (`bcprov-jdk15to18`, `bcpkix-jdk15to18`, `bcutil-jdk15to18` `1.87`)** *(Phase 4B.1 pilot, pinned override)* | MIT / Bouncy Castle License | Permissive, AGPL-3.0 compatible. Separate `org.bouncycastle.*` namespace from SpongyCastle (`org.spongycastle.*`); zero class collisions. Must retain copyright and permission notice. |
| **AndroidX, Jetpack Compose, Material 3, CameraX, ExifInterface, Graphics-Path, Kotlin Stdlib, Kotlinx Coroutines, JetBrains Annotations, JSpecify, AutoValue, Guava ListenableFuture** | Apache License, Version 2.0 | Permissive, AGPL-3.0 compatible per FSF. Must retain copyright notices, `LICENSE`, and `NOTICE` files (where provided) and mark modified files if redistributed. |
| **Native JNI Libraries (`libimage_processing_util_jni.so`, `libsurface_util_jni.so`, `libandroidx.graphics.path.so`)** | Apache License, Version 2.0 | Compiled from AndroidX CameraX (`1.4.2`) and AndroidX Graphics-Path (`1.0.1`) across `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64` ABIs. |
| **Bricolage Grotesque & Red Hat Mono Fonts (`app/src/main/res/font/*.ttf`)** | SIL Open Font License 1.1 (SIL OFL-1.1) | Free font license applying to the bundled `.ttf` font files. Fonts may be bundled and redistributed with software provided they are not sold by themselves and their copyright/OFL-1.1 license text is retained. |
| **Test & Build-Time Dependencies (`debugUnitTest` / `androidTest` only)** | Apache-2.0, MIT, BSD-3-Clause, EPL-1.0, Unicode-3.0, CDDL+GPLv2-CE | **Not packaged in release APKs/AABs.** Used strictly for local/CI compilation and Robolectric/JUnit/Roborazzi verification. |

> **Transparent Disclosure on Embedded iTextG `NOTICE.txt`:** `com.itextpdf:itextg:5.5.10` internally includes notices for Adobe XMP (`com.itextpdf.xmp`, 3-clause BSD with Clause 3 acknowledgement requirement in advertising materials), Sun Microsystems JAI/codec classes (BSD 3-Clause, nuclear clause explicitly superseded per Sun email recorded in `NOTICE.txt`), LIBTIFF (Sam Leffler / Silicon Graphics), Unicode Data Files, Deutsche Bahn (MIT-style), and Java Specialists / JavaWorld examples. All notices from `com/itextpdf/text/NOTICE.txt` are preserved verbatim below.

---

## 2. Complete Dependency Inventory

### 2.1 Direct & Transitive Release Runtime Dependencies (`releaseRuntimeClasspath` — 111 Artifacts)

#### PDF & Cryptography Engines
- `com.itextpdf:itextg:5.5.10` — **GNU AGPL-3.0** (with Section 7(a) & 7(b) additions)
- `com.madgag:scprov-jdk15on:1.47.0.2` — **MIT / Bouncy Castle License**
- `com.madgag:scpkix-jdk15on:1.47.0.2` — **MIT / Bouncy Castle License**
- `com.madgag:sc-light-jdk15on:1.47.0.2` *(transitive)* — **MIT / Bouncy Castle License**
- `com.tom-roush:pdfbox-android:2.0.27.0` *(Phase 4B.1 pilot, disabled by default)* — **Apache License, Version 2.0**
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

### 2.3 Bundled Typography & Static Assets (`app/src/main/res/`)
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

## 3. Verbatim Third-Party License & Notice Texts

### 3.1 iTextG (`com.itextpdf:itextg:5.5.10`) — License Notice & Embedded `NOTICE.txt`

```text
This program is free software; you can redistribute it and/or modify it under the terms of the GNU Affero General Public License version 3 as published by the Free Software Foundation with the addition of the following permission added to Section 15 as permitted in Section 7(a): FOR ANY PART OF THE COVERED WORK IN WHICH THE COPYRIGHT IS OWNED BY iText Group NV, iText Group NV DISCLAIMS THE WARRANTY OF NON INFRINGEMENT OF THIRD PARTY RIGHTS.

This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License for more details.
You should have received a copy of the GNU Affero General Public License along with this program; if not, see http://www.gnu.org/licenses or write to the Free Software Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA, 02110-1301 USA, or download the license from the following URL:

http://itextpdf.com/terms-of-use/

The interactive user interfaces in modified source and object code versions of this program must display Appropriate Legal Notices, as required under Section 5 of the GNU Affero General Public License.

In accordance with Section 7(b) of the GNU Affero General Public License, a covered work must retain the producer line in every PDF that is created or manipulated using iText.

You can be released from the requirements of the license by purchasing a commercial license. Buying such a license is mandatory as soon as you develop commercial activities involving the iText software without disclosing the source code of your own applications.
These activities include: offering paid services to customers as an ASP, serving PDFs on the fly in a web application, shipping iText with a closed source product.

For more information, please contact iText Software Corp. at this address: sales@itextpdf.com
```

#### Embedded `com/itextpdf/text/NOTICE.txt`

```text
(1)

ExceptionConverter:
The original version of this class was published in an article by Heinz Kabutz.
Read http://www.javaspecialists.eu/archive/Issue033.html
"This material from The Java(tm) Specialists' Newsletter by Maximum Solutions
(South Africa). Please contact Maximum Solutions  for more information.
Heinz Kabutz granted permission to use the example we've built on.

(2)

SimpleXMLParser:
The original version of this class was published in a JavaWorld article by Steven Brandt:
http://www.javaworld.com/javaworld/javatips/jw-javatip128.html
Jennifer Orr (JavaWorld) wrote: "You have permission to use the code appearing in
Steven Brandt's JavaWorld article, 'Java Tip 128: Create a quick-and-dirty XML parser.'
We ask that you reference the author as the creator and JavaWorld as the original publisher
of the code." Steven Brandt also agreed with the use of this class.

(3)

The following files contain material that was copyrighted by SUN:

com/itextpdf/text/pdf/LZWDecoder.java (first appearance in iText: 2002-02-08)
com/itextpdf/text/pdf/codec/BmpImage.java (first appearance in iText: 2003-06-20)
com/itextpdf/text/pdf/codec/PngImage.java (first appearance in iText: 2003-04-25)
com/itextpdf/text/pdf/codec/TIFFDirectory.java (first appearance in iText: 2003-04-09)
com/itextpdf/text/pdf/codec/TIFFFaxDecoder.java (first appearance in iText: 2003-04-09)
com/itextpdf/text/pdf/codec/TIFFField.java (first appearance in iText: 2003-04-09)
com/itextpdf/text/pdf/codec/TIFFLZWDecoder.java (first appearance in iText: 2003-04-09)

The original code was released under the BSD license, and contained the following
extra restriction: "You acknowledge that Software is not designed, licensed or intended
for use in the design, construction, operation or maintenance of any nuclear facility."

In a mail sent to Bruno Lowagie on January 23, 2008, Brian Burkhalter (@sun.com)
writes: "This code is under a BSD license and supersedes the older codec packages
on which your code is based. It also includes numerous fixes among them being the
ability to handle a lot of 'broken' TIFFs."

Note that numerous fixes were applied to the code used in iText by Paulo Soares,
but apart from the fixes there were no essential changes between the code that
was originally adapted and the code that is now available under the following
license:

 Copyright (c) 2005 Sun Microsystems, Inc. All  Rights Reserved.
 
 Redistribution and use in source and binary forms, with or without
 modification, are permitted provided that the following conditions
 are met: 
 
 - Redistribution of source code must retain the above copyright 
   notice, this  list of conditions and the following disclaimer.
 
 - Redistribution in binary form must reproduce the above copyright
   notice, this list of conditions and the following disclaimer in 
   the documentation and/or other materials provided with the
   distribution.
 
 Neither the name of Sun Microsystems, Inc. or the names of 
 contributors may be used to endorse or promote products derived 
 from this software without specific prior written permission.
 
 This software is provided "AS IS," without a warranty of any 
 kind. ALL EXPRESS OR IMPLIED CONDITIONS, REPRESENTATIONS AND 
 WARRANTIES, INCLUDING ANY IMPLIED WARRANTY OF MERCHANTABILITY, 
 FITNESS FOR A PARTICULAR PURPOSE OR NON-INFRINGEMENT, ARE HEREBY
 EXCLUDED. SUN MIDROSYSTEMS, INC. ("SUN") AND ITS LICENSORS SHALL 
 NOT BE LIABLE FOR ANY DAMAGES SUFFERED BY LICENSEE AS A RESULT OF 
 USING, MODIFYING OR DISTRIBUTING THIS SOFTWARE OR ITS
 DERIVATIVES. IN NO EVENT WILL SUN OR ITS LICENSORS BE LIABLE FOR 
 ANY LOST REVENUE, PROFIT OR DATA, OR FOR DIRECT, INDIRECT, SPECIAL,
 CONSEQUENTIAL, INCIDENTAL OR PUNITIVE DAMAGES, HOWEVER CAUSED AND
 REGARDLESS OF THE THEORY OF LIABILITY, ARISING OUT OF THE USE OF OR
 INABILITY TO USE THIS SOFTWARE, EVEN IF SUN HAS BEEN ADVISED OF THE
 POSSIBILITY OF SUCH DAMAGES. 
 
 You acknowledge that this software is not designed or intended for 
 use in the design, construction, operation or maintenance of any 
 nuclear facility.

The main difference can be found in the final paragraph: the restriction
that the source code is not "licensed" in this particular situation has
been removed.

FYI: Brian also added: "A bit of history might be in order.
The codec classes that you used originally were based on some
classes included with JAI but not strictly part of JAI.
As of Java SE 1.4 an official Image I/O framework was
added in javax.imageio.... This frameork supports these formats:

Java 1.4: GIF (read only), JPEG, PNG
Java 1.5: Added support for BMP and WBMP
Java 1.6: Added support for writing GIF

The JAI Image I/O Tools packages (jai-imageio-core) were created
to support formats handled by JAI but not included in Java SE
as well as some new things like JPEG2000."

(4) the file com/itextpdf/text/pdf/codec/TIFFConstants
and some other TIFF related code is derived from LIBTIFF:

 Copyright (c) 1988-1997 Sam Leffler
 Copyright (c) 1991-1997 Silicon Graphics, Inc.

 Permission to use, copy, modify, distribute, and sell this software and 
 its documentation for any purpose is hereby granted without fee, provided
 that (i) the above copyright notices and this permission notice appear in
 all copies of the software and related documentation, and (ii) the names of
 Sam Leffler and Silicon Graphics may not be used in any advertising or
 publicity relating to the software without the specific, prior written
 permission of Sam Leffler and Silicon Graphics.
 
 THE SOFTWARE IS PROVIDED "AS-IS" AND WITHOUT WARRANTY OF ANY KIND, 
 EXPRESS, IMPLIED OR OTHERWISE, INCLUDING WITHOUT LIMITATION, ANY 
 WARRANTY OF MERCHANTABILITY OR FITNESS FOR A PARTICULAR PURPOSE.  
 
 IN NO EVENT SHALL SAM LEFFLER OR SILICON GRAPHICS BE LIABLE FOR
 ANY SPECIAL, INCIDENTAL, INDIRECT OR CONSEQUENTIAL DAMAGES OF ANY KIND,
 OR ANY DAMAGES WHATSOEVER RESULTING FROM LOSS OF USE, DATA OR PROFITS,
 WHETHER OR NOT ADVISED OF THE POSSIBILITY OF DAMAGE, AND ON ANY THEORY OF 
 LIABILITY, ARISING OUT OF OR IN CONNECTION WITH THE USE OR PERFORMANCE 
 OF THIS SOFTWARE.

(5)

BidiOrder:
As stated in the Javadoc comments, materials from Unicode.org
are used in the class com/itextpdf/text/pdf/BidiOrder.java
The following license applies to these materials:
 http://www.unicode.org/copyright.html#Exhibit1
  
 EXHIBIT 1
 UNICODE, INC. LICENSE AGREEMENT - DATA FILES AND SOFTWARE
 
 Unicode Data Files include all data files under the directories
 http://www.unicode.org/Public/, http://www.unicode.org/reports/,
 and http://www.unicode.org/cldr/data/ .
 Unicode Software includes any source code published in the Unicode Standard
 or under the directories http://www.unicode.org/Public/, http://www.unicode.org/reports/,
 and http://www.unicode.org/cldr/data/.
 
 NOTICE TO USER: Carefully read the following legal agreement. BY DOWNLOADING,
 INSTALLING, COPYING OR OTHERWISE USING UNICODE INC.'S DATA FILES ("DATA FILES"),
 AND/OR SOFTWARE ("SOFTWARE"), YOU UNEQUIVOCALLY ACCEPT, AND AGREE TO BE BOUND BY,
 ALL OF THE TERMS AND CONDITIONS OF THIS AGREEMENT. IF YOU DO NOT AGREE, DO NOT
 DOWNLOAD, INSTALL, COPY, DISTRIBUTE OR USE THE DATA FILES OR SOFTWARE.
 
 COPYRIGHT AND PERMISSION NOTICE
 Copyright (C) 1991-2007 Unicode, Inc. All rights reserved. Distributed under
 the Terms of Use in http://www.unicode.org/copyright.html.
 
 Permission is hereby granted, free of charge, to any person obtaining a copy
 of the Unicode data files and any associated documentation (the "Data Files")
 or Unicode software and any associated documentation (the "Software") to deal
 in the Data Files or Software without restriction, including without limitation
 the rights to use, copy, modify, merge, publish, distribute, and/or sell copies
 of the Data Files or Software, and to permit persons to whom the Data Files
 or Software are furnished to do so, provided that (a) the above copyright
 notice(s) and this permission notice appear with all copies of the Data Files
 or Software, (b) both the above copyright notice(s) and this permission notice
 appear in associated documentation, and (c) there is clear notice in each
 modified Data File or in the Software as well as in the documentation associated
 with the Data File(s) or Software that the data or software has been modified.
 
 THE DATA FILES AND SOFTWARE ARE PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT OF THIRD PARTY RIGHTS.
 IN NO EVENT SHALL THE COPYRIGHT HOLDER OR HOLDERS INCLUDED IN THIS NOTICE BE
 LIABLE FOR ANY CLAIM, OR ANY SPECIAL INDIRECT OR CONSEQUENTIAL DAMAGES, OR ANY
 DAMAGES WHATSOEVER RESULTING FROM LOSS OF USE, DATA OR PROFITS, WHETHER IN AN
 ACTION OF CONTRACT, NEGLIGENCE OR OTHER TORTIOUS ACTION, ARISING OUT OF OR IN
 CONNECTION WITH THE USE OR PERFORMANCE OF THE DATA FILES OR SOFTWARE.
 
 Except as contained in this notice, the name of a copyright holder shall not
 be used in advertising or otherwise to promote the sale, use or other dealings
 in these Data Files or Software without prior written authorization of the
 copyright holder.

(6) Contributions by Deutsche Bahn

Our customer Deutsche Bahn provided a patch regarding tables using an agreement
different from the custom Contributor License Agreement, but as liberal as an
MIT-style license agreement.

This contribution involves:
a. extra colspan functionality added to the following classes:
   ColumnText, PdfPTable, and PdfPRow.
b. an extra table event: PdfPTableEventAfterSplit (also involving
   PdfPTableEventForwarder).

(7) Adobe XMP library

In package com.itextpdf.xmp, we're using the Adobe XMP library.
This library was released under the following terms:

Copyright (c) 2006, Adobe Systems Incorporated
All rights reserved.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:
1. Redistributions of source code must retain the above copyright
   notice, this list of conditions and the following disclaimer.
2. Redistributions in binary form must reproduce the above copyright
   notice, this list of conditions and the following disclaimer in the
   documentation and/or other materials provided with the distribution.
3. All advertising materials mentioning features or use of this software
   must display the following acknowledgement:
   This product includes software developed by the Adobe Systems Incorporated.
4. Neither the name of the Adobe Systems Incorporated nor the
   names of its contributors may be used to endorse or promote products
   derived from this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY ADOBE SYSTEMS INCORPORATED ''AS IS'' AND ANY
EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
DISCLAIMED. IN NO EVENT SHALL ADOBE SYSTEMS INCORPORATED BE LIABLE FOR ANY
DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
(INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
(INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.

http://www.adobe.com/devnet/xmp/library/eula-xmp-library-java.html

(8)
Some files use code from different Apache projects.
The source code of these files contains the appropriate copyright notices
as described in the Appendix of http://www.apache.org/licenses/LICENSE-2.0

(See Section 3 below for the verbatim Apache License, Version 2.0 text.)

Extra information:if you use the PdfCleanUp tool in the xtra package, you also need the
following Apache libraries:

- Apache Commons: commons-imaging
- Apache Commons: commons-io
```

---

### 3.2 SpongyCastle (`com.madgag:scprov-jdk15on`, `scpkix-jdk15on`, `sc-light-jdk15on` `1.47.0.2`)

```text
Copyright (c) 2000-2012 The Legion Of The Bouncy Castle (http://www.spongycastle.org) 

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

### 3.2b Bouncy Castle (`org.bouncycastle:bcprov-jdk15to18`, `bcpkix-jdk15to18`, `bcutil-jdk15to18` `1.87`)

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

### 3.3 Apache License, Version 2.0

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

### 3.4 SIL Open Font License, Version 1.1 (SIL OFL-1.1)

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

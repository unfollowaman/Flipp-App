# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Preserve line numbers and source file attributes for actionable crash reporting/stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# iTextG 5.5.10 reflection audit (Phase 4A):
# com.itextpdf.text.Version calls Class.forName("com.itextpdf.license.LicenseKey") inside a
# try/catch block to detect optional commercial licenses. This class is intentionally absent
# in AGPL-3.0 builds.
-dontwarn com.itextpdf.license.LicenseKey

# Intentionally NO blanket -keep rules for com.itextpdf.** or org.spongycastle.**:
# - Password AES-256 (PdfWriter.ENCRYPTION_AES_256) uses direct static calls into
#   org.spongycastle.crypto.* rather than registering BouncyCastleProvider via JCE reflection.
# - Core iTextG font/cmap/l10n Java resources (.afm, glyphlist.txt, *.lng) are packaged by AGP
#   and verified intact in mergeReleaseJavaResource/base.jar.
# - CameraX, ExifInterface, Lifecycle, Core, and graphics-path supply their own consumer rules.
# - PdfBox-Android 2.0.27.0 supplies its own consumer proguard.txt covering reflective
#   SecurityHandler subclasses and documentinterchange.**; verify via :app:minifyReleaseWithR8.
# - PdfBox-Android JPXFilter optionally references unbundled gemalto jp2-android classes
#   (excluded to avoid native OpenJPEG JNI/.so dependencies). These -dontwarn rules only allow
#   R8 compilation when PdfBox is reachable; they do NOT provide JPEG 2000 runtime support.
-dontwarn com.gemalto.jp2.JP2Decoder
-dontwarn com.gemalto.jp2.JP2Encoder
# - Do NOT add blanket com.tom_roush.pdfbox.** or org.bouncycastle.** keeps, and do NOT add
#   QPDF rules until native QPDF enters :app (Phase 5).

# Strip debug/info/verbose logging calls in R8 release builds
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int i(...);
    public static int v(...);
}



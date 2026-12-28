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

# PdfBox-Android 2.0.27.0 + Bouncy Castle 1.87 R8 rules:
# - CameraX, ExifInterface, Lifecycle, Core, and graphics-path supply their own consumer rules.
# - PdfBox-Android 2.0.27.0 supplies its own consumer proguard.txt covering reflective
#   SecurityHandler subclasses and documentinterchange.**; verify via :app:minifyReleaseWithR8.
# - PdfBox-Android JPXFilter optionally references unbundled gemalto jp2-android classes
#   (excluded to avoid native OpenJPEG JNI/.so dependencies). These -dontwarn rules only allow
#   R8 compilation cleanly; they do NOT provide JPEG 2000 runtime support (handled gracefully).
-dontwarn com.gemalto.jp2.JP2Decoder
-dontwarn com.gemalto.jp2.JP2Encoder
# - Do NOT add blanket com.tom_roush.pdfbox.** or org.bouncycastle.** keeps.

# Tesseract4Android 4.9.0 + Leptonica JNI R8 rules:
# Preserve native methods, mNativeData/mNativePix handles, and C++ -> Java JNI callbacks.
-keepclasseswithmembernames class com.googlecode.tesseract.android.** {
    native <methods>;
    long mNativeData;
    long mNativePdfRenderer;
}
-keepclassmembers class com.googlecode.tesseract.android.TessBaseAPI {
    protected void onProgressValues(int, int, int, int, int, int, int, int, int);
}
-keepclasseswithmembernames class com.googlecode.leptonica.android.** {
    native <methods>;
    long mNativePix;
    long mNativePixa;
}

# Strip debug/info/verbose logging calls in R8 release builds
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int i(...);
    public static int v(...);
}



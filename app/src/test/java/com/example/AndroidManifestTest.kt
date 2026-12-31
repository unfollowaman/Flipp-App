package com.example

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidManifestTest {

  @Test
  fun `allowBackup is configured to false`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val flags = context.applicationInfo.flags
    val isAllowBackupEnabled = (flags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0
    assertFalse("android:allowBackup should be set to false in AndroidManifest.xml", isAllowBackupEnabled)
  }

  @Test
  fun `mainActivity is exported as launcher activity`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val componentName = ComponentName(context, MainActivity::class.java)
    val activityInfo = context.packageManager.getActivityInfo(componentName, 0)
    assertTrue("MainActivity must be exported so the system launcher can launch the app", activityInfo.exported)
  }

  @Test
  fun `zero network permissions in manifest`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val packageInfo = context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
    val permissions = packageInfo.requestedPermissions ?: emptyArray()
    assertFalse("Manifest must not declare INTERNET permission", permissions.contains("android.permission.INTERNET"))
    assertFalse("Manifest must not declare ACCESS_NETWORK_STATE permission", permissions.contains("android.permission.ACCESS_NETWORK_STATE"))
    assertFalse("Manifest must not declare READ_EXTERNAL_STORAGE permission", permissions.contains("android.permission.READ_EXTERNAL_STORAGE"))
    assertFalse("Manifest must not declare READ_MEDIA_IMAGES permission", permissions.contains("android.permission.READ_MEDIA_IMAGES"))
    assertFalse("Manifest must not declare READ_MEDIA_VIDEO permission", permissions.contains("android.permission.READ_MEDIA_VIDEO"))
  }

  @Test
  fun `mainActivity resolves external VIEW SEND and SEND_MULTIPLE intents for PDF and images with singleTop`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val componentName = ComponentName(context, MainActivity::class.java)
    val activityInfo = context.packageManager.getActivityInfo(componentName, 0)
    assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP, activityInfo.launchMode)

    val viewPdfIntent = Intent(Intent.ACTION_VIEW).apply {
      setPackage(context.packageName)
      setDataAndType(Uri.parse("content://com.example.docs/sample.pdf"), "application/pdf")
    }
    val sendPdfIntent = Intent(Intent.ACTION_SEND).apply {
      setPackage(context.packageName)
      type = "application/pdf"
    }
    val sendMultiImagesIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
      setPackage(context.packageName)
      type = "image/*"
    }

    assertTrue(
      "MainActivity must resolve ACTION_VIEW for PDFs",
      context.packageManager.queryIntentActivities(viewPdfIntent, PackageManager.MATCH_DEFAULT_ONLY)
        .any { it.activityInfo.name == MainActivity::class.java.name }
    )
    assertTrue(
      "MainActivity must resolve ACTION_SEND for PDFs",
      context.packageManager.queryIntentActivities(sendPdfIntent, PackageManager.MATCH_DEFAULT_ONLY)
        .any { it.activityInfo.name == MainActivity::class.java.name }
    )
    assertTrue(
      "MainActivity must resolve ACTION_SEND_MULTIPLE for images",
      context.packageManager.queryIntentActivities(sendMultiImagesIntent, PackageManager.MATCH_DEFAULT_ONLY)
        .any { it.activityInfo.name == MainActivity::class.java.name }
    )
  }

  @Test
  fun `launcher icons, label, and brand assets are configured`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appInfo = context.applicationInfo
    assertEquals(R.mipmap.ic_launcher, appInfo.icon)
    assertEquals(R.string.app_name, appInfo.labelRes)
    assertEquals("Flipp", context.getString(R.string.app_name))
    assertEquals(0xFFFFD23F.toInt(), ContextCompat.getColor(context, R.color.ic_launcher_background))
    assertNotNull(ContextCompat.getDrawable(context, R.drawable.flipp_logo))
    assertNotNull(ContextCompat.getDrawable(context, R.drawable.flipp_logo_small))
  }

  @Test
  fun `fileProvider restricts shared cache paths to flipp_scratch_v1`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val scratchDir = java.io.File(context.cacheDir, ScratchFileManager.SCRATCH_ROOT_NAME).apply { mkdirs() }
    val allowedFile = java.io.File(scratchDir, "allowed_share.pdf").apply { writeText("ok") }
    val forbiddenRootFile = java.io.File(context.cacheDir, "outside_scratch.tmp").apply { writeText("nope") }

    val uri = androidx.core.content.FileProvider.getUriForFile(
      context,
      "${context.packageName}.fileprovider",
      allowedFile
    )
    assertTrue(uri.toString().contains("shared_files"))

    var rejected = false
    try {
      androidx.core.content.FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        forbiddenRootFile
      )
    } catch (_: IllegalArgumentException) {
      rejected = true
    }
    assertTrue("FileProvider must reject cacheDir files outside flipp_scratch_v1/", rejected)
    allowedFile.delete()
    forbiddenRootFile.delete()
  }

  @Test
  fun `monochrome adaptive launcher icon contains internal transparent cutouts`() {
    val densities = listOf("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")
    densities.forEach { density ->
      val candidates = listOf(
        java.io.File("app/src/main/res/mipmap-$density/ic_launcher_monochrome.png"),
        java.io.File("src/main/res/mipmap-$density/ic_launcher_monochrome.png")
      )
      val file = candidates.firstOrNull { it.exists() }
      assertTrue("Missing ic_launcher_monochrome.png for $density", file != null)
      val bmp = android.graphics.BitmapFactory.decodeFile(file!!.absolutePath)
      assertNotNull("Failed decoding $density monochrome icon", bmp)
      val w = bmp.width
      val h = bmp.height
      var opaqueCount = 0
      var transparentCount = 0
      var interiorCutoutCount = 0
      for (y in 0 until h) {
        for (x in 0 until w) {
          val alpha = (bmp.getPixel(x, y) ushr 24) and 0xFF
          if (alpha >= 200) opaqueCount++
          if (alpha <= 15) transparentCount++
          if (x in (w * 35 / 100)..(w * 65 / 100) && y in (h * 35 / 100)..(h * 65 / 100) && alpha <= 15) {
            interiorCutoutCount++
          }
        }
      }
      bmp.recycle()
      assertTrue("$density monochrome icon must have crisp opaque ink pixels", opaqueCount > 50)
      assertTrue("$density monochrome icon must have transparent background pixels", transparentCount > opaqueCount)
      assertTrue("$density monochrome icon must preserve internal mascot cutouts rather than a solid silhouette blob", interiorCutoutCount > 20)
    }
  }
}

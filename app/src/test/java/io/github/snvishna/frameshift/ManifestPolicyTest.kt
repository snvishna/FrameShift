package io.github.snvishna.frameshift

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import io.github.snvishna.frameshift.ui.share.ShareActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ManifestPolicyTest {

    @Test
    fun `app_name resource matches FrameShift`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("FrameShift", context.getString(R.string.app_name))
    }

    @Test
    fun `manifest enforces Play-compliant least-privilege permissions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val requested = pkgInfo.requestedPermissions?.toSet().orEmpty()

        // Required wallpaper & timer permissions
        assertTrue(requested.contains(android.Manifest.permission.SET_WALLPAPER))
        assertTrue(requested.contains(android.Manifest.permission.FOREGROUND_SERVICE))

        // Google Play allows this request only for a few kinds of apps; App info is opened instead
        assertFalse(requested.contains("android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"))

        // Prohibited broad storage permissions must never be requested
        assertFalse(requested.contains("android.permission.READ_EXTERNAL_STORAGE"))
        assertFalse(requested.contains("android.permission.WRITE_EXTERNAL_STORAGE"))
        assertFalse(requested.contains("android.permission.READ_MEDIA_IMAGES"))
        assertFalse(requested.contains("android.permission.READ_MEDIA_VIDEO"))
    }

    @Test
    fun `uninstalling offers to keep app data, since nothing is backed up`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context.packageManager.getApplicationInfo(context.packageName, 0)
        assertTrue("Auto Backup stays off", app.flags and ApplicationInfo.FLAG_ALLOW_BACKUP == 0)
        // ApplicationInfo does not expose the flag publicly, so read the manifest's <application>.
        val application = javax.xml.parsers.DocumentBuilderFactory.newInstance()
            .apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(java.io.File("src/main/AndroidManifest.xml"))
            .getElementsByTagName("application").item(0) as org.w3c.dom.Element
        assertEquals(
            "Android 10+ shows Keep app data on uninstall",
            "true",
            application.getAttributeNS("http://schemas.android.com/apk/res/android", "hasFragileUserData")
        )
    }

    @Test
    fun `only the launcher and the share sheet are exported app activities`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val activities = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_ACTIVITIES)
            .activities.orEmpty()
        // Debug builds also merge in exported tooling activities from debug-only libraries.
        val exported = activities.filter { it.exported && it.name.startsWith("io.github.snvishna.frameshift.") }
            .map { it.name }.toSet()
        assertEquals(setOf(MainActivity::class.java.name, ShareActivity::class.java.name), exported)

        // The share sheet runs apart from the app's task and stays out of Recents.
        val share = context.packageManager.getActivityInfo(ComponentName(context, ShareActivity::class.java), 0)
        assertTrue(share.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
        assertTrue(share.taskAffinity.isNullOrEmpty())
    }

    @Test
    fun `share sheet accepts images only`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager
        fun handles(intent: Intent) = pm.queryIntentActivities(intent.setPackage(context.packageName), 0)
            .any { it.activityInfo.name == ShareActivity::class.java.name }
        val photo = Uri.parse("content://media/external/images/media/1")

        assertTrue(handles(Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, photo)))
        assertTrue(handles(Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/*")))
        assertFalse(handles(Intent(Intent.ACTION_SEND).setType("text/plain")))
        assertFalse(handles(Intent(Intent.ACTION_SEND).setType("video/mp4")))
        assertFalse(handles(Intent(Intent.ACTION_VIEW).setDataAndType(photo, "image/jpeg")))
    }
}

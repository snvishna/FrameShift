package io.github.snvishna.frameshift

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

        // Prohibited broad storage permissions must never be requested
        assertFalse(requested.contains("android.permission.READ_EXTERNAL_STORAGE"))
        assertFalse(requested.contains("android.permission.WRITE_EXTERNAL_STORAGE"))
        assertFalse(requested.contains("android.permission.READ_MEDIA_IMAGES"))
        assertFalse(requested.contains("android.permission.READ_MEDIA_VIDEO"))
    }
}

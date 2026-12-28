package com.example.authenticator

import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Verifies the installed package's permissions and exported components. */
@RunWith(AndroidJUnit4::class)
class ManifestInstrumentedTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Suppress("DEPRECATION")
    private fun packageInfo(flags: Int): PackageInfo = context.packageManager.getPackageInfo(context.packageName, flags)

    @Test
    fun appHasNoNetworkPermission() {
        val requested = packageInfo(PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toList()
        assertFalse("INTERNET must not be requested: $requested", "android.permission.INTERNET" in requested)
        assertFalse("ACCESS_NETWORK_STATE must not be requested", "android.permission.ACCESS_NETWORK_STATE" in requested)
        assertTrue("android.permission.CAMERA" in requested)
    }

    @Test
    fun onlyTheLauncherActivityIsExported() {
        val info = packageInfo(PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS)
        val exportedActivities = info.activities.orEmpty().filter { it.exported }.map { it.name }
        assertEquals(listOf(MainActivity::class.java.name), exportedActivities)
        info.services.orEmpty().filter { it.exported }.forEach { service ->
            assertTrue("${service.name} is exported without a permission", service.permission != null)
        }
        info.receivers.orEmpty().filter { it.exported }.forEach { receiver ->
            assertTrue("${receiver.name} is exported without a permission", receiver.permission != null)
        }
        info.providers.orEmpty().forEach { provider ->
            assertFalse("${provider.name} must not be exported", provider.exported && provider.readPermission == null)
        }
    }

    @Test
    fun automaticBackupIsDisabled() {
        val flags = context.applicationInfo.flags
        assertEquals(0, flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP)
    }
}

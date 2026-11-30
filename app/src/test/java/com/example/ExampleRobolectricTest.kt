package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.example.data.banner.PhotoBannerRenderer
import com.example.data.exif.ExifMetadataHelper
import com.example.data.local.LocationPreferencesRepository
import com.example.data.repository.PhotoRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("GeoScatto", appName)
    }

    @Test
    fun `exif metadata helper writes and reads gps and capture date`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempFile = File(context.cacheDir, "test_geoscatto.jpg")
        val bitmap = Bitmap.createBitmap(120, 90, Bitmap.Config.ARGB_8888)
        FileOutputStream(tempFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        bitmap.recycle()

        val targetMillis = 1700000000000L
        ExifMetadataHelper.writePhotoMetadata(
            file = tempFile,
            latitude = 45.464211,
            longitude = 9.191383,
            capturedAtMillis = targetMillis,
            notes = "Duomo di Milano",
            preserveExistingMakeModel = false
        )

        val meta = ExifMetadataHelper.readPhotoMetadata(tempFile)
        assertNotNull(meta.latitude)
        assertNotNull(meta.longitude)
        assertEquals(45.464211, meta.latitude!!, 0.0001)
        assertEquals(9.191383, meta.longitude!!, 0.0001)
        assertNotNull(meta.dateTimeOriginal)
        assertEquals("Duomo di Milano", meta.userComment)

        tempFile.delete()
    }

    @Test
    fun `location preferences persist custom save folder and banner style`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsRepo = LocationPreferencesRepository(context)
        assertEquals(com.example.data.model.BannerStyle.COMPLETE, prefsRepo.preferencesFlow.first().bannerStyle)

        prefsRepo.setSaveFolderName("ViaggiRoma")
        prefsRepo.setBannerStyle(com.example.data.model.BannerStyle.MINIMAL)
        val prefs = prefsRepo.preferencesFlow.first()
        assertEquals("ViaggiRoma", prefs.saveFolderName)
        assertEquals("Pictures/ViaggiRoma", prefs.activeFolderDisplay)
        assertEquals(com.example.data.model.BannerStyle.MINIMAL, prefs.bannerStyle)
    }

    @Test
    fun `cache file name has GS_ suffix and banner renderer supports all styles`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = PhotoRepository(context)
        val tempFile = repo.createTempCacheFile()
        assertTrue(tempFile.name.endsWith("_GS_.jpg"))

        val bitmap = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        FileOutputStream(tempFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        bitmap.recycle()

        com.example.data.model.BannerStyle.entries.forEach { style ->
            val applied = PhotoBannerRenderer.applyLocationBanner(
                file = tempFile,
                latitude = 41.9028,
                longitude = 12.4964,
                locationLabel = "Colosseo, Roma",
                capturedAtMillis = 1700000000000L,
                bannerStyle = style
            )
            assertTrue(applied)
        }

        ExifMetadataHelper.writePhotoMetadata(
            file = tempFile,
            latitude = 41.9028,
            longitude = 12.4964,
            capturedAtMillis = 1700000000000L,
            notes = "",
            preserveExistingMakeModel = true
        )
        val meta = ExifMetadataHelper.readPhotoMetadata(tempFile)
        assertEquals(41.9028, meta.latitude!!, 0.0001)
        assertEquals(12.4964, meta.longitude!!, 0.0001)

        tempFile.delete()
    }

    @Test
    fun `drive backup preferences persist settings and status`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsRepo = LocationPreferencesRepository(context)
        val initial = prefsRepo.preferencesFlow.first()
        assertEquals(false, initial.driveAutoBackupEnabled)
        assertEquals(true, initial.driveWifiOnly)
        assertEquals(com.example.data.model.DriveBackupFrequency.IMMEDIATE_AND_DAILY, initial.driveBackupFrequency)

        prefsRepo.setDriveAutoBackupEnabled(true)
        prefsRepo.setDriveWifiOnly(false)
        prefsRepo.setDriveBackupFrequency(com.example.data.model.DriveBackupFrequency.EVERY_6_HOURS)
        prefsRepo.recordDriveBackupResult(
            timestampMillis = 1710000000000L,
            uploadedCount = 4,
            statusMessage = "Caricate 4 foto (4 totali su Drive)"
        )

        val updated = prefsRepo.preferencesFlow.first()
        assertEquals(true, updated.driveAutoBackupEnabled)
        assertEquals(false, updated.driveWifiOnly)
        assertEquals(com.example.data.model.DriveBackupFrequency.EVERY_6_HOURS, updated.driveBackupFrequency)
        assertEquals(1710000000000L, updated.driveLastBackupMillis)
        assertEquals(4, updated.driveLastBackupCount)
        assertEquals("Caricate 4 foto (4 totali su Drive)", updated.driveLastBackupStatus)
    }

    @Test
    fun `drive backup frequency fromId defaults to immediate and daily`() {
        assertEquals(
            com.example.data.model.DriveBackupFrequency.EVERY_6_HOURS,
            com.example.data.model.DriveBackupFrequency.fromId("every_6h")
        )
        assertEquals(
            com.example.data.model.DriveBackupFrequency.DAILY,
            com.example.data.model.DriveBackupFrequency.fromId("daily")
        )
        assertEquals(
            com.example.data.model.DriveBackupFrequency.IMMEDIATE_AND_DAILY,
            com.example.data.model.DriveBackupFrequency.fromId("unknown_value")
        )
    }

    @Test
    fun `drive backup scheduler schedules and cancels periodic work`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (!androidx.work.WorkManager.isInitialized()) {
            androidx.work.WorkManager.initialize(
                context,
                androidx.work.Configuration.Builder().build()
            )
        }
        val wm = androidx.work.WorkManager.getInstance(context)

        com.example.data.drive.DriveBackupScheduler.syncPeriodicSchedule(
            context = context,
            enabled = true,
            wifiOnly = true,
            frequency = com.example.data.model.DriveBackupFrequency.EVERY_6_HOURS
        )
        val scheduled = wm.getWorkInfosForUniqueWork("geoscatto_drive_periodic_backup").get()
        assertEquals(1, scheduled.size)
        assertEquals(androidx.work.WorkInfo.State.ENQUEUED, scheduled.first().state)

        com.example.data.drive.DriveBackupScheduler.syncPeriodicSchedule(
            context = context,
            enabled = true,
            wifiOnly = true,
            frequency = com.example.data.model.DriveBackupFrequency.EVERY_6_HOURS,
            forceUpdate = true
        )
        val updated = wm.getWorkInfosForUniqueWork("geoscatto_drive_periodic_backup").get()
        assertEquals(1, updated.size)
        assertEquals(androidx.work.WorkInfo.State.ENQUEUED, updated.first().state)

        com.example.data.drive.DriveBackupScheduler.syncPeriodicSchedule(
            context = context,
            enabled = false,
            wifiOnly = true,
            frequency = com.example.data.model.DriveBackupFrequency.EVERY_6_HOURS
        )
        val cancelled = wm.getWorkInfosForUniqueWork("geoscatto_drive_periodic_backup").get()
        assertTrue(cancelled.isEmpty() || cancelled.all { it.state == androidx.work.WorkInfo.State.CANCELLED })
    }

    @Test
    fun `banner renderer handles long addresses on portrait and landscape photos`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dimensions = listOf(480 to 800, 1200 to 900)
        val longAddress = "Piazza del Duomo, 1, Centro Storico, Municipio 1, 20121 Milano MI, Italia"

        dimensions.forEach { (w, h) ->
            com.example.data.model.BannerStyle.entries.forEach { style ->
                val tempFile = File(context.cacheDir, "banner_${w}x${h}_${style.id}.jpg")
                val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                FileOutputStream(tempFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                }
                bitmap.recycle()

                val applied = PhotoBannerRenderer.applyLocationBanner(
                    file = tempFile,
                    latitude = 45.464211,
                    longitude = 9.191383,
                    locationLabel = longAddress,
                    capturedAtMillis = 1710000000000L,
                    bannerStyle = style
                )
                assertTrue("Expected banner applied for ${w}x${h} style ${style.id}", applied)
                tempFile.delete()
            }
        }
    }
}

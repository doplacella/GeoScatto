package com.example.data.drive

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.GeoScattoApp
import com.example.data.local.LocationPreferencesRepository
import com.example.data.model.DriveBackupFrequency
import com.example.data.repository.PhotoRepository
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class DriveBackupWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? GeoScattoApp
        val prefsRepo = app?.container?.locationPreferencesRepository
            ?: LocationPreferencesRepository(applicationContext)
        val photoRepo = app?.container?.photoRepository
            ?: PhotoRepository(applicationContext)
        val driveManager = app?.container?.googleDriveBackupManager
            ?: GoogleDriveBackupManager(applicationContext, photoRepo)

        val prefs = prefsRepo.preferencesFlow.first()
        if (!prefs.driveAutoBackupEnabled) {
            return Result.success()
        }

        return when (val outcome = driveManager.backupDevicePhotos(prefs.saveFolderName, prefs.customTreeUri)) {
            is DriveBackupOutcome.Success -> {
                val status = if (outcome.totalCount == 0) {
                    "Nessuna foto da salvare"
                } else if (outcome.uploadedCount == 0) {
                    "Tutte le ${outcome.totalCount} foto sono già su Drive"
                } else {
                    "Caricate ${outcome.uploadedCount} foto (${outcome.totalCount} totali su Drive)"
                }
                prefsRepo.recordDriveBackupResult(
                    timestampMillis = System.currentTimeMillis(),
                    uploadedCount = outcome.uploadedCount,
                    statusMessage = status
                )
                Result.success()
            }

            is DriveBackupOutcome.AuthRequired -> {
                prefsRepo.recordDriveBackupResult(
                    timestampMillis = null,
                    uploadedCount = null,
                    statusMessage = "Consenso Google Drive richiesto: riattiva dalle Impostazioni"
                )
                Result.failure()
            }

            is DriveBackupOutcome.Failed -> {
                prefsRepo.recordDriveBackupResult(
                    timestampMillis = null,
                    uploadedCount = null,
                    statusMessage = outcome.message
                )
                if (runAttemptCount < 3) Result.retry() else Result.failure()
            }
        }
    }
}

object DriveBackupScheduler {
    private const val PERIODIC_WORK_NAME = "geoscatto_drive_periodic_backup"
    private const val IMMEDIATE_WORK_NAME = "geoscatto_drive_immediate_backup"

    fun syncPeriodicSchedule(
        context: Context,
        enabled: Boolean,
        wifiOnly: Boolean,
        frequency: DriveBackupFrequency,
        forceUpdate: Boolean = false
    ) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        if (!enabled) {
            workManager.cancelUniqueWork(PERIODIC_WORK_NAME)
            workManager.cancelUniqueWork(IMMEDIATE_WORK_NAME)
            return
        }

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<DriveBackupWorker>(
            frequency.intervalHours,
            TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        workManager.enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            if (forceUpdate) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun enqueueImmediateBackup(
        context: Context,
        wifiOnly: Boolean
    ) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<DriveBackupWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }
}

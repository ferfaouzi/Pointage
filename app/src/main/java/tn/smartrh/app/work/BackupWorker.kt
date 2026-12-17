package tn.smartrh.app.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import tn.smartrh.app.SmartRhApp
import tn.smartrh.core.backup.BackupService
import tn.smartrh.core.sync.SyncPolicy
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/** Sauvegarde automatique chiffrée (quotidienne par défaut) dans le dossier de l'application ; conserve les 14 dernières. */
class BackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as SmartRhApp
        val password = app.autoBackupPassword() ?: return Result.success()
        return try {
            val dir = backupDir(applicationContext)
            val name = "smart-rh-auto-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")) + ".srhb"
            File(dir, name).writeBytes(BackupService.create(app.store, password, app.deviceId, SyncPolicy.LOCAL_ONLY))
            dir.listFiles()?.filter { it.name.startsWith("smart-rh-auto-") }?.sortedByDescending { it.name }?.drop(14)?.forEach { it.delete() }
            Result.success()
        } catch (e: Exception) { Result.retry() }
    }

    companion object {
        fun backupDir(ctx: Context) = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "backups").apply { mkdirs() }
        fun schedule(ctx: Context, days: Int) {
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("auto-backup", ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<BackupWorker>(days.coerceAtLeast(1).toLong(), TimeUnit.DAYS).build())
        }
    }
}

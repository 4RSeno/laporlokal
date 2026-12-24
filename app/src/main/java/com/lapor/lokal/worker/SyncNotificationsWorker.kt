package com.lapor.lokal.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.lapor.lokal.LaporLokalApp
import com.lapor.lokal.util.NotificationHelper
import java.util.concurrent.TimeUnit

/**
 * WorkManager background worker (Ketentuan Wajib #2 UAS):
 * - Menyinkronkan daftar laporan terbaru dari API ke Room offline cache.
 * - Memeriksa notifikasi baru dari server dan menampilkan notifikasi Android walau aplikasi ditutup.
 */
class SyncNotificationsWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repo = (applicationContext as LaporLokalApp).repository
        if (!repo.hasSavedSession()) return Result.success()

        val (syncErr, _) = repo.syncReportsFromServer()
        val notifPayload = repo.fetchNotifications(pushSystemAlertsForNew = true)

        val showSummary = inputData.getBoolean(KEY_SHOW_SUMMARY, false)
        if (showSummary && syncErr == null) {
            val unread = notifPayload?.unreadCount ?: 0
            val msg = if (unread > 0) {
                "Cache laporan diperbarui di background. Anda memiliki $unread notifikasi belum dibaca."
            } else {
                "Cache laporan & notifikasi berhasil disinkronkan di background."
            }
            NotificationHelper.showSystemNotification(
                context = applicationContext,
                notificationId = 9001,
                title = "Sinkronisasi Lapor Lokal",
                message = msg
            )
        }

        return if (syncErr != null) Result.retry() else Result.success()
    }

    companion object {
        private const val UNIQUE_PERIODIC_WORK = "lapor_lokal_periodic_sync"
        private const val KEY_SHOW_SUMMARY = "show_summary"

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<SyncNotificationsWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun enqueueNow(context: Context, showSummaryNotification: Boolean = false) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<SyncNotificationsWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_SHOW_SUMMARY to showSummaryNotification))
                .build()

            WorkManager.getInstance(context.applicationContext).enqueue(request)
        }
    }
}

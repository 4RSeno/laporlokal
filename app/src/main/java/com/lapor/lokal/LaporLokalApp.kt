package com.lapor.lokal

import android.app.Application
import com.lapor.lokal.data.LaporRepository
import com.lapor.lokal.data.local.AppDatabase
import com.lapor.lokal.data.remote.LaporApiClient
import com.lapor.lokal.worker.SyncNotificationsWorker

class LaporLokalApp : Application() {

    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val apiClient: LaporApiClient by lazy { LaporApiClient(this) }
    val repository: LaporRepository by lazy {
        LaporRepository(
            context = this,
            reportDao = database.reportDao(),
            api = apiClient
        )
    }

    override fun onCreate() {
        super.onCreate()
        // Jadwalkan sinkronisasi & notifikasi periodik di background (WorkManager)
        SyncNotificationsWorker.schedulePeriodic(this)
    }
}

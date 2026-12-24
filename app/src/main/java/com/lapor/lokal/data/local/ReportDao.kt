package com.lapor.lokal.data.local

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

@Dao
interface ReportDao {
    @Query("SELECT * FROM cached_reports ORDER BY createdAtMillis DESC")
    fun observeAllReports(): LiveData<List<ReportEntity>>

    @Query("SELECT * FROM cached_reports ORDER BY createdAtMillis DESC")
    suspend fun getAllNow(): List<ReportEntity>

    @Query("SELECT * FROM cached_reports WHERE id = :reportId LIMIT 1")
    suspend fun getById(reportId: String): ReportEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ReportEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ReportEntity>)

    @Query("DELETE FROM cached_reports")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceAll(items: List<ReportEntity>) {
        clearAll()
        upsertAll(items)
    }
}

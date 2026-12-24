package com.lapor.lokal

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lapor.lokal.data.local.AppDatabase
import com.lapor.lokal.data.local.ReportDao
import com.lapor.lokal.data.local.ReportEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented test Room DAO untuk memastikan operasi offline cache (upsert, replaceAll, getById, clearAll)
 * berjalan konsisten pada SQLite Android.
 */
@RunWith(AndroidJUnit4::class)
class ReportDaoInstrumentedTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: ReportDao

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.reportDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entity(id: String, title: String, archived: Boolean = false) = ReportEntity(
        id = id,
        title = title,
        description = "Deskripsi $title",
        category = "JALAN_RUSAK",
        authorId = "u1",
        authorName = "Warga",
        photoUrl = null,
        latitude = -6.1754,
        longitude = 106.8272,
        address = "Jl. Contoh",
        status = if (archived) "SELESAI" else "MENUNGGU",
        isArchived = archived,
        createdAtMillis = System.currentTimeMillis(),
        agreeCount = 1,
        disagreeCount = 0,
        myVote = "AGREE",
        commentCount = 0,
        hasCompletionProof = archived
    )

    @Test
    fun upsertAndGetById_persistsAndUpdatesReport() = runBlocking {
        dao.upsert(entity("r1", "Jalan Rusak"))
        val loaded = dao.getById("r1")
        assertNotNull(loaded)
        assertEquals("Jalan Rusak", loaded?.title)

        dao.upsert(entity("r1", "Jalan Sudah Diperbaiki", archived = true))
        val updated = dao.getById("r1")
        assertEquals("Jalan Sudah Diperbaiki", updated?.title)
        assertEquals(true, updated?.isArchived)
    }

    @Test
    fun replaceAllAndClearAll_syncsOfflineCacheCleanly() = runBlocking {
        dao.upsert(entity("old-1", "Laporan Lama"))
        dao.replaceAll(listOf(entity("new-1", "Laporan Baru 1"), entity("new-2", "Laporan Baru 2")))

        assertNull(dao.getById("old-1"))
        assertNotNull(dao.getById("new-1"))
        assertNotNull(dao.getById("new-2"))

        dao.clearAll()
        assertNull(dao.getById("new-1"))
        assertNull(dao.getById("new-2"))
    }
}

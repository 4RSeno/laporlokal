package com.lapor.lokal

import com.lapor.lokal.data.local.ReportEntity
import com.lapor.lokal.data.local.toEntity
import com.lapor.lokal.model.CompletionProof
import com.lapor.lokal.model.Report
import com.lapor.lokal.model.ReportCategory
import com.lapor.lokal.model.ReportStatus
import com.lapor.lokal.model.User
import com.lapor.lokal.model.UserRole
import com.lapor.lokal.model.VoteType
import com.lapor.lokal.ui.adapter.ReportListAdapter
import com.lapor.lokal.util.calculateDistanceMeters
import com.lapor.lokal.util.formatCoordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit test JVM untuk mapping Room entity, perhitungan jarak Haversine (rate-limit),
 * DiffUtil RecyclerView, serta aturan hak akses arsip & penyelesaian.
 */
class LaporLokalUnitTest {

    private fun sampleReport(
        id: String = "rep-1",
        status: ReportStatus = ReportStatus.MENUNGGU,
        isArchived: Boolean = false,
        agreeCount: Int = 5,
        disagreeCount: Int = 1,
        myVote: VoteType? = VoteType.AGREE
    ) = Report(
        id = id,
        title = "Jalan Berlubang Depan Kampus",
        description = "Lubang cukup dalam dan membahayakan pengendara motor.",
        category = ReportCategory.JALAN_RUSAK,
        authorId = "user-1",
        authorName = "Budi",
        photoUri = "https://lapoloka.arsan.my.id/uploads/sample.jpg",
        latitude = -6.1754,
        longitude = 106.8272,
        address = "Jl. Merdeka No. 1",
        createdAtMillis = 1735000000000L,
        status = status,
        isArchived = isArchived,
        serverAgreeCount = agreeCount,
        serverDisagreeCount = disagreeCount,
        myVote = myVote,
        serverCommentCount = 3,
        hasCompletionProof = status == ReportStatus.SELESAI
    )

    @Test
    fun reportEntity_roundTripPreservesAllFields() {
        val original = sampleReport(status = ReportStatus.SELESAI, isArchived = true)
        val entity = original.toEntity()
        val restored = entity.toDomain()

        assertEquals(original.id, restored.id)
        assertEquals(original.title, restored.title)
        assertEquals(original.category, restored.category)
        assertEquals(original.status, restored.status)
        assertTrue(restored.isArchived)
        assertEquals(original.agreeCount, restored.agreeCount)
        assertEquals(original.disagreeCount, restored.disagreeCount)
        assertEquals(VoteType.AGREE, restored.myVote)
        assertEquals(3, restored.totalCommentCount)
        assertTrue(restored.isCompletedWithProof)
    }

    @Test
    fun reportEntity_unknownEnumsFallbackSafely() {
        val entity = ReportEntity(
            id = "rep-x",
            title = "Tes Fallback",
            description = "Deskripsi",
            category = "UNKNOWN_CAT",
            authorId = "u1",
            authorName = "Andi",
            photoUrl = null,
            latitude = -6.2,
            longitude = 106.8,
            address = "Jakarta",
            status = "UNKNOWN_STATUS",
            isArchived = false,
            createdAtMillis = 1000L,
            agreeCount = 0,
            disagreeCount = 0,
            myVote = null,
            commentCount = 0,
            hasCompletionProof = false
        )
        val domain = entity.toDomain()
        assertEquals(ReportCategory.FASILITAS_UMUM, domain.category)
        assertEquals(ReportStatus.MENUNGGU, domain.status)
        assertNull(domain.myVote)
    }

    @Test
    fun haversineDistance_detectsNearbyDuplicateLocation() {
        val samePoint = calculateDistanceMeters(-6.1754, 106.8272, -6.1754, 106.8272)
        assertEquals(0.0, samePoint, 0.01)

        // ~33 meter ke utara (masih di dalam radius batas frekuensi 100m)
        val nearby = calculateDistanceMeters(-6.1754, 106.8272, -6.1751, 106.8272)
        assertTrue("Jarak seharusnya < 50m, aktual: $nearby", nearby in 25.0..45.0)

        // ~1.1 km ke utara (di luar radius batas frekuensi)
        val far = calculateDistanceMeters(-6.1754, 106.8272, -6.1654, 106.8272)
        assertTrue("Jarak seharusnya > 1000m, aktual: $far", far > 1000.0)
    }

    @Test
    fun formatCoordinates_formatsFiveDecimals() {
        assertEquals("-6.17540, 106.82720", formatCoordinates(-6.1754, 106.8272))
    }

    @Test
    fun diffUtilCallback_detectsSameIdAndContentChanges() {
        val a = sampleReport(id = "r1", agreeCount = 2)
        val aUpdated = sampleReport(id = "r1", agreeCount = 3)
        val b = sampleReport(id = "r2", agreeCount = 2)

        assertTrue(ReportListAdapter.ReportDiffCallback.areItemsTheSame(a, aUpdated))
        assertFalse(ReportListAdapter.ReportDiffCallback.areContentsTheSame(a, aUpdated))
        assertFalse(ReportListAdapter.ReportDiffCallback.areItemsTheSame(a, b))
    }

    @Test
    fun completionProof_marksReportCompleted() {
        val report = sampleReport().copy(
            hasCompletionProof = false,
            completionProof = CompletionProof(
                completedByUserId = "user-1",
                completedByName = "Budi",
                note = "Sudah diaspal",
                photoUri = null,
                completedAtMillis = 1735000050000L
            )
        )
        assertTrue(report.isCompletedWithProof)
    }

    @Test
    fun ownershipRule_onlyAuthorOrAdminCanArchive() {
        val report = sampleReport() // authorId = "user-1"
        val author = User("user-1", "Budi", "budi@mail.com", "", UserRole.USER)
        val otherUser = User("user-2", "Siti", "siti@mail.com", "", UserRole.USER)
        val admin = User("admin-1", "Admin", "admin@lapor.id", "", UserRole.ADMIN)

        fun canCompleteOrArchive(user: User, r: Report): Boolean =
            user.id == r.authorId || user.role == UserRole.ADMIN

        assertTrue(canCompleteOrArchive(author, report))
        assertFalse(canCompleteOrArchive(otherUser, report))
        assertTrue(canCompleteOrArchive(admin, report))
    }
}

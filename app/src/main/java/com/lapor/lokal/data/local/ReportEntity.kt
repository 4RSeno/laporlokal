package com.lapor.lokal.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.lapor.lokal.model.Report
import com.lapor.lokal.model.ReportCategory
import com.lapor.lokal.model.ReportStatus
import com.lapor.lokal.model.VoteType

/**
 * Tabel Room untuk cache lokal daftar pengaduan agar aplikasi tetap bisa menampilkan data saat offline.
 */
@Entity(tableName = "cached_reports")
data class ReportEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val category: String,
    val authorId: String,
    val authorName: String,
    val photoUrl: String?,
    val latitude: Double,
    val longitude: Double,
    val address: String,
    val status: String,
    val isArchived: Boolean,
    val createdAtMillis: Long,
    val agreeCount: Int,
    val disagreeCount: Int,
    val myVote: String?,
    val commentCount: Int,
    val hasCompletionProof: Boolean
) {
    fun toDomain(): Report = Report(
        id = id,
        title = title,
        description = description,
        category = ReportCategory.values().find { it.name == category } ?: ReportCategory.FASILITAS_UMUM,
        authorId = authorId,
        authorName = authorName,
        photoUri = photoUrl,
        latitude = latitude,
        longitude = longitude,
        address = address,
        createdAtMillis = createdAtMillis,
        status = ReportStatus.values().find { it.name == status } ?: ReportStatus.MENUNGGU,
        isArchived = isArchived,
        serverAgreeCount = agreeCount,
        serverDisagreeCount = disagreeCount,
        myVote = when (myVote) {
            "AGREE" -> VoteType.AGREE
            "DISAGREE" -> VoteType.DISAGREE
            else -> null
        },
        serverCommentCount = commentCount,
        hasCompletionProof = hasCompletionProof
    )
}

fun Report.toEntity(): ReportEntity = ReportEntity(
    id = id,
    title = title,
    description = description,
    category = category.name,
    authorId = authorId,
    authorName = authorName,
    photoUrl = photoUri,
    latitude = latitude,
    longitude = longitude,
    address = address,
    status = status.name,
    isArchived = isArchived,
    createdAtMillis = createdAtMillis,
    agreeCount = agreeCount,
    disagreeCount = disagreeCount,
    myVote = myVote?.name,
    commentCount = totalCommentCount,
    hasCompletionProof = isCompletedWithProof
)

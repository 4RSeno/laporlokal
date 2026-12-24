package com.lapor.lokal.model

enum class UserRole(val label: String) {
    USER("Warga"),
    ADMIN("Admin")
}

data class User(
    val id: String,
    val name: String,
    val email: String,
    val password: String,
    val role: UserRole = UserRole.USER,
    val isBanned: Boolean = false,
    val banReason: String? = null
)

enum class ReportCategory(val label: String) {
    JALAN_RUSAK("Jalan Rusak"),
    LAMPU_JALAN("Lampu Jalan"),
    DRAINASE("Drainase / Banjir"),
    TROTOAR_JEMBATAN("Trotoar & Jembatan"),
    FASILITAS_UMUM("Fasilitas Umum")
}

enum class ReportStatus(val label: String) {
    MENUNGGU("Menunggu"),
    DIPROSES("Diproses"),
    SELESAI("Selesai")
}

enum class VoteType {
    AGREE,
    DISAGREE
}

data class ReportComment(
    val id: String,
    val reportId: String,
    val authorId: String,
    val authorName: String,
    val text: String,
    val photoUri: String? = null,
    val createdAtMillis: Long
)

data class AdminCommentItem(
    val id: String,
    val reportId: String,
    val reportTitle: String,
    val authorId: String,
    val authorName: String,
    val text: String,
    val photoUri: String? = null,
    val createdAtMillis: Long
)

data class CompletionProof(
    val completedByUserId: String,
    val completedByName: String,
    val note: String,
    val photoUri: String?,
    val completedAtMillis: Long
)

data class Report(
    val id: String,
    val title: String,
    val description: String,
    val category: ReportCategory,
    val authorId: String,
    val authorName: String,
    val photoUri: String? = null,
    val latitude: Double,
    val longitude: Double,
    val address: String,
    val createdAtMillis: Long,
    val status: ReportStatus = ReportStatus.MENUNGGU,
    val isArchived: Boolean = false,
    val votes: Map<String, VoteType> = emptyMap(),
    val comments: List<ReportComment> = emptyList(),
    val completionProof: CompletionProof? = null,
    val serverAgreeCount: Int? = null,
    val serverDisagreeCount: Int? = null,
    val myVote: VoteType? = null,
    val serverCommentCount: Int? = null,
    val hasCompletionProof: Boolean = false
) {
    val agreeCount: Int
        get() = serverAgreeCount ?: votes.values.count { it == VoteType.AGREE }

    val disagreeCount: Int
        get() = serverDisagreeCount ?: votes.values.count { it == VoteType.DISAGREE }

    val totalCommentCount: Int
        get() = serverCommentCount ?: comments.size

    val isCompletedWithProof: Boolean
        get() = completionProof != null || hasCompletionProof

    fun userVote(userId: String): VoteType? = myVote ?: votes[userId]
}

data class AppNotification(
    val id: String,
    val reportId: String?,
    val type: String,
    val title: String,
    val message: String,
    val isRead: Boolean,
    val createdAtMillis: Long
)

sealed class LoginResult {
    data class Success(val user: User) : LoginResult()
    data class Banned(val user: User, val reason: String) : LoginResult()
    data class Error(val message: String) : LoginResult()
}

sealed class RegisterResult {
    data class Success(val user: User) : RegisterResult()
    data class Error(val message: String) : RegisterResult()
}

sealed class SubmitReportResult {
    data class Success(val report: Report) : SubmitReportResult()
    data class RateLimited(
        val existingReport: Report,
        val distanceMeters: Int,
        val cooldownHours: Int
    ) : SubmitReportResult()
    data class Error(val message: String) : SubmitReportResult()
}

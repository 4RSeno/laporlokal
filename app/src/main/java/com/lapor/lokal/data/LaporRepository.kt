package com.lapor.lokal.data

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.Transformations
import com.lapor.lokal.data.local.ReportDao
import com.lapor.lokal.data.local.toEntity
import com.lapor.lokal.data.remote.ApiResponse
import com.lapor.lokal.data.remote.LaporApiClient
import com.lapor.lokal.model.AdminCommentItem
import com.lapor.lokal.model.AppNotification
import com.lapor.lokal.model.LoginResult
import com.lapor.lokal.model.RegisterResult
import com.lapor.lokal.model.Report
import com.lapor.lokal.model.ReportCategory
import com.lapor.lokal.model.ReportStatus
import com.lapor.lokal.model.SubmitReportResult
import com.lapor.lokal.model.User
import com.lapor.lokal.model.UserRole
import com.lapor.lokal.model.VoteType
import com.lapor.lokal.util.NotificationHelper
import org.json.JSONArray
import org.json.JSONObject

sealed class SessionRestoreResult {
    data class Authenticated(val user: User, val offline: Boolean = false) : SessionRestoreResult()
    data class Banned(val reason: String) : SessionRestoreResult()
    object Unauthenticated : SessionRestoreResult()
}

data class NotificationsPayload(
    val items: List<AppNotification>,
    val unreadCount: Int
)

/**
 * Repository Pattern — satu-satunya pintu data bagi ViewModel dan WorkManager.
 * Menggabungkan cache lokal Room (offline-first) dengan REST API Go (https://lapoloka.arsan.my.id).
 */
class LaporRepository(
    context: Context,
    private val reportDao: ReportDao,
    private val api: LaporApiClient
) {
    companion object {
        private const val PREFS_NAME = "lapor_lokal_prefs"
        private const val KEY_TOKEN = "auth_token"
        private const val KEY_USER_JSON = "cached_user_json"
        private const val KEY_SEEN_NOTIFS = "seen_notification_ids"
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** LiveData daftar laporan yang selalu dibaca dari Room cache (tetap tersedia saat offline). */
    val reportsLiveData: LiveData<List<Report>> =
        Transformations.map(reportDao.observeAllReports()) { entities ->
            entities.map { it.toDomain() }
        }

    var authToken: String?
        get() = prefs.getString(KEY_TOKEN, null)
        private set(value) {
            prefs.edit().apply {
                if (value == null) remove(KEY_TOKEN) else putString(KEY_TOKEN, value)
            }.apply()
        }

    private fun saveCachedUser(user: User?) {
        prefs.edit().apply {
            if (user == null) {
                remove(KEY_USER_JSON)
            } else {
                val obj = JSONObject()
                    .put("id", user.id)
                    .put("name", user.name)
                    .put("email", user.email)
                    .put("role", user.role.name)
                putString(KEY_USER_JSON, obj.toString())
            }
        }.apply()
    }

    fun getCachedUser(): User? {
        val raw = prefs.getString(KEY_USER_JSON, null) ?: return null
        return try {
            val obj = JSONObject(raw)
            User(
                id = obj.optString("id"),
                name = obj.optString("name"),
                email = obj.optString("email"),
                password = "",
                role = if (obj.optString("role") == "ADMIN") UserRole.ADMIN else UserRole.USER
            )
        } catch (_: Exception) {
            null
        }
    }

    fun hasSavedSession(): Boolean = !authToken.isNullOrBlank()

    private suspend fun clearLocalSession() {
        authToken = null
        saveCachedUser(null)
        prefs.edit().remove(KEY_SEEN_NOTIFS).apply()
        reportDao.clearAll()
    }

    private fun isBannedResponse(resp: ApiResponse): String? {
        if (resp.code == 403 && resp.json?.optString("error") == "ACCOUNT_BANNED") {
            return resp.json.optString("ban_reason", "Akun Anda telah diblokir oleh Admin.")
        }
        return null
    }

    // --- Auth & Session ---

    suspend fun restoreSession(): SessionRestoreResult {
        val token = authToken
        if (token.isNullOrBlank()) return SessionRestoreResult.Unauthenticated

        val resp = api.requestJson("GET", "/api/auth/me", token = token)
        if (resp.networkError != null) {
            // Mode offline: pakai user & Room cache yang tersimpan agar app tetap menampilkan data!
            val cached = getCachedUser()
            return if (cached != null) {
                SessionRestoreResult.Authenticated(cached, offline = true)
            } else {
                SessionRestoreResult.Unauthenticated
            }
        }
        val banReason = isBannedResponse(resp)
        if (banReason != null) {
            clearLocalSession()
            return SessionRestoreResult.Banned(banReason)
        }
        if (resp.code == 200 && resp.json != null) {
            val user = api.parseUser(resp.json)
            saveCachedUser(user)
            return SessionRestoreResult.Authenticated(user, offline = false)
        }
        clearLocalSession()
        return SessionRestoreResult.Unauthenticated
    }

    suspend fun login(email: String, password: String): LoginResult {
        val payload = JSONObject()
            .put("email", email.trim())
            .put("password", password.trim())

        val resp = api.requestJson("POST", "/api/auth/login", body = payload)
        if (resp.networkError != null) return LoginResult.Error(resp.networkError)

        val json = resp.json
        if (resp.code == 200 && json != null) {
            val token = json.optString("token")
            val userObj = json.optJSONObject("user")
            if (token.isNotBlank() && userObj != null) {
                val user = api.parseUser(userObj)
                authToken = token
                saveCachedUser(user)
                return LoginResult.Success(user)
            }
        }
        val banReason = isBannedResponse(resp)
        if (banReason != null) {
            val dummy = User(id = "", name = "", email = email, password = "", isBanned = true, banReason = banReason)
            return LoginResult.Banned(dummy, banReason)
        }
        val msg = json?.optString("message")?.takeIf { it.isNotBlank() }
            ?: "Login gagal (HTTP ${resp.code})."
        return LoginResult.Error(msg)
    }

    suspend fun register(name: String, email: String, password: String): RegisterResult {
        val payload = JSONObject()
            .put("name", name.trim())
            .put("email", email.trim())
            .put("password", password.trim())

        val resp = api.requestJson("POST", "/api/auth/register", body = payload)
        if (resp.networkError != null) return RegisterResult.Error(resp.networkError)

        val json = resp.json
        if (resp.code == 201 && json != null) {
            val token = json.optString("token")
            val userObj = json.optJSONObject("user")
            if (token.isNotBlank() && userObj != null) {
                val user = api.parseUser(userObj)
                authToken = token
                saveCachedUser(user)
                return RegisterResult.Success(user)
            }
        }
        val msg = json?.optString("message")?.takeIf { it.isNotBlank() }
            ?: "Pendaftaran gagal (HTTP ${resp.code})."
        return RegisterResult.Error(msg)
    }

    suspend fun logout() {
        val token = authToken
        if (!token.isNullOrBlank()) {
            api.requestJson("POST", "/api/auth/logout", token = token)
        }
        clearLocalSession()
    }

    // --- Reports (API -> Room Cache) ---

    /** Menyinkronkan daftar laporan dari API ke Room cache. Mengembalikan pesan error atau null jika sukses. */
    suspend fun syncReportsFromServer(): Pair<String?, String?> {
        val token = authToken ?: return (null to null)
        val resp = api.requestJson("GET", "/api/reports", token = token)
        if (resp.networkError != null) return (resp.networkError to null)

        val banReason = isBannedResponse(resp)
        if (banReason != null) {
            clearLocalSession()
            return (null to banReason)
        }
        if (resp.code == 401) {
            clearLocalSession()
            return ("Sesi berakhir, silakan masuk kembali." to null)
        }
        if (resp.code == 200 && resp.json != null) {
            val arr = resp.json.optJSONArray("reports") ?: JSONArray()
            val entities = mutableListOf<com.lapor.lokal.data.local.ReportEntity>()
            for (i in 0 until arr.length()) {
                entities.add(api.parseReportSummary(arr.getJSONObject(i)).toEntity())
            }
            reportDao.replaceAll(entities)
            return (null to null)
        }
        val msg = resp.json?.optString("message")?.takeIf { it.isNotBlank() }
            ?: "Gagal memuat pengaduan (HTTP ${resp.code})."
        return (msg to null)
    }

    suspend fun getReportDetail(reportId: String): Pair<Report?, String?> {
        val token = authToken
        val resp = api.requestJson("GET", "/api/reports/$reportId", token = token)
        if (resp.code == 200 && resp.json != null) {
            val detail = api.parseReportDetail(resp.json)
            reportDao.upsert(detail.toEntity())
            return (detail to null)
        }
        // Fallback offline dari Room cache
        val cached = reportDao.getById(reportId)?.toDomain()
        val err = resp.networkError ?: resp.json?.optString("message")
        return (cached to err)
    }

    suspend fun submitReport(
        title: String,
        description: String,
        category: ReportCategory,
        localPhotoUri: String?,
        latitude: Double,
        longitude: Double,
        address: String
    ): SubmitReportResult {
        val token = authToken ?: return SubmitReportResult.Error("Sesi tidak valid.")
        val (uploadedPath, uploadErr) = api.uploadPhoto(token, localPhotoUri)
        if (uploadErr != null) return SubmitReportResult.Error(uploadErr)

        val payload = JSONObject()
            .put("title", title.trim())
            .put("description", description.trim())
            .put("category", category.name)
            .put("latitude", latitude)
            .put("longitude", longitude)
            .put("address", address.trim())
        if (uploadedPath != null) payload.put("photo_url", uploadedPath)

        val resp = api.requestJson("POST", "/api/reports", token = token, body = payload)
        if (resp.networkError != null) return SubmitReportResult.Error(resp.networkError)

        val json = resp.json
        if (resp.code == 201 && json != null) {
            val created = api.parseReportDetail(json)
            reportDao.upsert(created.toEntity())
            NotificationHelper.showSystemNotification(
                context = appContext,
                notificationId = created.id.hashCode(),
                title = "Pengaduan Terkirim",
                message = "Laporan \"${created.title}\" berhasil dikirim dan menunggu penanganan."
            )
            return SubmitReportResult.Success(created)
        }
        if (resp.code == 429 && json?.optString("error") == "RATE_LIMITED") {
            val existingObj = json.optJSONObject("existing_report")
            val existing = Report(
                id = existingObj?.optString("id").orEmpty(),
                title = existingObj?.optString("title", "Laporan di lokasi ini").orEmpty(),
                description = "",
                category = category,
                authorId = "",
                authorName = "",
                latitude = latitude,
                longitude = longitude,
                address = existingObj?.optString("address").orEmpty(),
                createdAtMillis = System.currentTimeMillis(),
                status = api.parseStatus(existingObj?.optString("status"))
            )
            return SubmitReportResult.RateLimited(
                existingReport = existing,
                distanceMeters = json.optInt("distance_meters", 0),
                cooldownHours = json.optInt("cooldown_hours", 24)
            )
        }
        return SubmitReportResult.Error(
            json?.optString("message")?.takeIf { it.isNotBlank() } ?: "Gagal mengirim pengaduan (HTTP ${resp.code})."
        )
    }

    suspend fun voteReport(reportId: String, voteType: VoteType): Report? {
        val token = authToken ?: return null
        val prevEntity = reportDao.getById(reportId)

        // Optimistic update di Room agar RecyclerView (DiffUtil) langsung terbarui tanpa kedip!
        if (prevEntity != null) {
            val oldVote = prevEntity.myVote
            var agree = prevEntity.agreeCount
            var disagree = prevEntity.disagreeCount
            val nextVote: String?
            if (oldVote == voteType.name) {
                nextVote = null
                if (voteType == VoteType.AGREE) agree = maxOf(0, agree - 1) else disagree = maxOf(0, disagree - 1)
            } else {
                nextVote = voteType.name
                if (oldVote == "AGREE") agree = maxOf(0, agree - 1)
                if (oldVote == "DISAGREE") disagree = maxOf(0, disagree - 1)
                if (voteType == VoteType.AGREE) agree += 1 else disagree += 1
            }
            reportDao.upsert(
                prevEntity.copy(
                    agreeCount = agree,
                    disagreeCount = disagree,
                    myVote = nextVote
                )
            )
        }

        val payload = JSONObject().put("vote_type", voteType.name)
        val resp = api.requestJson("POST", "/api/reports/$reportId/vote", token = token, body = payload)
        if (resp.code == 200 && resp.json != null) {
            val latest = reportDao.getById(reportId)
            if (latest != null) {
                val synced = latest.copy(
                    agreeCount = resp.json.optInt("agree_count"),
                    disagreeCount = resp.json.optInt("disagree_count"),
                    myVote = resp.json.optString("my_vote", "").takeIf { it == "AGREE" || it == "DISAGREE" }
                )
                reportDao.upsert(synced)
                return synced.toDomain()
            }
        } else if (prevEntity != null) {
            // Rollback jika gagal jaringan
            reportDao.upsert(prevEntity)
        }
        return reportDao.getById(reportId)?.toDomain()
    }

    suspend fun addComment(reportId: String, text: String, localPhotoUri: String?): String? {
        val token = authToken ?: return "Sesi tidak valid."
        val (uploadedPath, uploadErr) = api.uploadPhoto(token, localPhotoUri)
        if (uploadErr != null) return uploadErr

        val payload = JSONObject().put("text", text.trim())
        if (uploadedPath != null) payload.put("photo_url", uploadedPath)

        val resp = api.requestJson("POST", "/api/reports/$reportId/comments", token = token, body = payload)
        if (resp.networkError != null) return resp.networkError
        if (resp.code == 201) {
            getReportDetail(reportId)
            return null
        }
        return resp.json?.optString("message") ?: "Gagal mengirim komentar."
    }

    suspend fun suggestFix(reportId: String, note: String, localPhotoUri: String?): String? {
        val token = authToken ?: return "Sesi tidak valid."
        val (uploadedPath, uploadErr) = api.uploadPhoto(token, localPhotoUri)
        if (uploadErr != null) return uploadErr

        val payload = JSONObject().put("note", note.trim())
        if (uploadedPath != null) payload.put("photo_url", uploadedPath)

        val resp = api.requestJson("POST", "/api/reports/$reportId/suggest-fix", token = token, body = payload)
        if (resp.networkError != null) return resp.networkError
        if (resp.code == 201) {
            getReportDetail(reportId)
            return null
        }
        return resp.json?.optString("message") ?: "Gagal mengirim laporan perbaikan."
    }

    suspend fun completeReport(reportId: String, note: String, localPhotoUri: String?): Pair<Report?, String?> {
        val token = authToken ?: return (null to "Sesi tidak valid.")
        val (uploadedPath, uploadErr) = api.uploadPhoto(token, localPhotoUri)
        if (uploadErr != null) return (null to uploadErr)

        val payload = JSONObject().put("note", note.trim())
        if (uploadedPath != null) payload.put("photo_url", uploadedPath)

        val resp = api.requestJson("POST", "/api/reports/$reportId/complete", token = token, body = payload)
        if (resp.networkError != null) return (null to resp.networkError)
        if (resp.code == 200 && resp.json != null) {
            val updated = api.parseReportDetail(resp.json)
            reportDao.upsert(updated.toEntity())
            NotificationHelper.showSystemNotification(
                context = appContext,
                notificationId = (updated.id + "_done").hashCode(),
                title = "Pengaduan Selesai & Diarsipkan",
                message = "\"${updated.title}\" ditandai selesai dan dipindahkan ke Arsip."
            )
            return (updated to null)
        }
        return (null to (resp.json?.optString("message") ?: "Gagal menyelesaikan pengaduan."))
    }

    suspend fun setReportArchived(reportId: String, archived: Boolean): Pair<Report?, String?> {
        val token = authToken ?: return (null to "Sesi tidak valid.")
        val payload = JSONObject().put("archived", archived)
        val resp = api.requestJson("PATCH", "/api/reports/$reportId/archive", token = token, body = payload)
        if (resp.networkError != null) return (null to resp.networkError)
        if (resp.code == 200 && resp.json != null) {
            val updated = api.parseReportDetail(resp.json)
            reportDao.upsert(updated.toEntity())
            return (updated to null)
        }
        return (null to (resp.json?.optString("message") ?: "Gagal mengubah status arsip."))
    }

    // --- Notifications ---

    suspend fun fetchNotifications(pushSystemAlertsForNew: Boolean): NotificationsPayload? {
        val token = authToken ?: return null
        val resp = api.requestJson("GET", "/api/notifications", token = token)
        if (resp.code != 200 || resp.json == null) return null

        val arr = resp.json.optJSONArray("notifications") ?: JSONArray()
        val list = mutableListOf<AppNotification>()
        for (i in 0 until arr.length()) {
            list.add(api.parseNotification(arr.getJSONObject(i)))
        }

        val seenSet = prefs.getStringSet(KEY_SEEN_NOTIFS, null)?.toMutableSet()
        if (pushSystemAlertsForNew && seenSet != null) {
            list.filter { !it.isRead && !seenSet.contains(it.id) }.forEach { n ->
                NotificationHelper.showSystemNotification(
                    context = appContext,
                    notificationId = n.id.hashCode(),
                    title = n.title,
                    message = n.message
                )
            }
        }
        val updatedSeen = (seenSet ?: mutableSetOf()).apply {
            list.forEach { add(it.id) }
        }
        prefs.edit().putStringSet(KEY_SEEN_NOTIFS, updatedSeen).apply()

        val unread = resp.json.optInt("unread_count", list.count { !it.isRead })
        return NotificationsPayload(items = list, unreadCount = unread)
    }

    suspend fun markNotificationRead(notificationId: String) {
        val token = authToken ?: return
        api.requestJson("POST", "/api/notifications/$notificationId/read", token = token)
    }

    suspend fun markAllNotificationsRead() {
        val token = authToken ?: return
        api.requestJson("POST", "/api/notifications/read-all", token = token)
    }

    // --- Admin ---

    suspend fun updateReportStatus(reportId: String, status: ReportStatus): String? {
        val token = authToken ?: return "Sesi tidak valid."
        val payload = JSONObject().put("status", status.name)
        val resp = api.requestJson("PATCH", "/api/admin/reports/$reportId/status", token = token, body = payload)
        if (resp.networkError != null) return resp.networkError
        if (resp.code == 200) {
            val prev = reportDao.getById(reportId)
            if (prev != null) {
                reportDao.upsert(
                    prev.copy(
                        status = status.name,
                        isArchived = if (status == ReportStatus.SELESAI) true else prev.isArchived
                    )
                )
            }
            return null
        }
        return resp.json?.optString("message") ?: "Gagal mengubah status."
    }

    suspend fun fetchAdminUsers(): List<User>? {
        val token = authToken ?: return null
        val resp = api.requestJson("GET", "/api/admin/users", token = token)
        if (resp.code != 200 || resp.json == null) return null
        val arr = resp.json.optJSONArray("users") ?: JSONArray()
        return (0 until arr.length()).map { api.parseUser(arr.getJSONObject(it)) }
    }

    suspend fun fetchAdminComments(): List<AdminCommentItem>? {
        val token = authToken ?: return null
        val resp = api.requestJson("GET", "/api/admin/comments", token = token)
        if (resp.code != 200 || resp.json == null) return null
        val arr = resp.json.optJSONArray("comments") ?: JSONArray()
        return (0 until arr.length()).map { api.parseAdminComment(arr.getJSONObject(it)) }
    }

    suspend fun banUser(userId: String, reason: String): String? {
        val token = authToken ?: return "Sesi tidak valid."
        val payload = JSONObject().put("reason", reason.trim())
        val resp = api.requestJson("POST", "/api/admin/users/$userId/ban", token = token, body = payload)
        return if (resp.code == 200) null else (resp.networkError ?: resp.json?.optString("message") ?: "Gagal memblokir user.")
    }

    suspend fun unbanUser(userId: String): String? {
        val token = authToken ?: return "Sesi tidak valid."
        val resp = api.requestJson("POST", "/api/admin/users/$userId/unban", token = token)
        return if (resp.code == 200) null else (resp.networkError ?: resp.json?.optString("message") ?: "Gagal membuka blokir user.")
    }

    suspend fun deleteUser(userId: String): String? {
        val token = authToken ?: return "Sesi tidak valid."
        val resp = api.requestJson("DELETE", "/api/admin/users/$userId", token = token)
        return if (resp.code == 200) null else (resp.networkError ?: resp.json?.optString("message") ?: "Gagal menghapus user.")
    }

    suspend fun deleteComment(reportId: String, commentId: String): String? {
        val token = authToken ?: return "Sesi tidak valid."
        val resp = api.requestJson("DELETE", "/api/admin/reports/$reportId/comments/$commentId", token = token)
        if (resp.code == 200) {
            getReportDetail(reportId)
            return null
        }
        return resp.networkError ?: resp.json?.optString("message") ?: "Gagal menghapus komentar."
    }
}

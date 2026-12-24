package com.lapor.lokal.data.remote

import android.content.Context
import android.net.Uri
import com.lapor.lokal.model.AdminCommentItem
import com.lapor.lokal.model.AppNotification
import com.lapor.lokal.model.CompletionProof
import com.lapor.lokal.model.Report
import com.lapor.lokal.model.ReportCategory
import com.lapor.lokal.model.ReportComment
import com.lapor.lokal.model.ReportStatus
import com.lapor.lokal.model.User
import com.lapor.lokal.model.UserRole
import com.lapor.lokal.model.VoteType
import com.lapor.lokal.util.compressImageForUpload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ApiResponse(
    val code: Int,
    val json: JSONObject?,
    val networkError: String? = null
)

/**
 * HTTP Client sederhana berbasis OkHttp + org.json untuk berkomunikasi dengan backend Go.
 */
class LaporApiClient(
    context: Context,
    baseUrl: String = DEFAULT_BASE_URL
) {
    companion object {
        const val DEFAULT_BASE_URL = "https://lapoloka.arsan.my.id"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }

    private val appContext = context.applicationContext
    private val cleanBaseUrl = baseUrl.trimEnd('/')

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun requestJson(
        method: String,
        path: String,
        token: String? = null,
        body: JSONObject? = null
    ): ApiResponse = withContext(Dispatchers.IO) {
        try {
            val builder = Request.Builder().url("$cleanBaseUrl$path")
            if (!token.isNullOrBlank()) {
                builder.header("Authorization", "Bearer $token")
            }
            val requestBody = body?.toString()?.toRequestBody(JSON_MEDIA)
            when (method) {
                "GET" -> builder.get()
                "POST" -> builder.post(requestBody ?: "{}".toRequestBody(JSON_MEDIA))
                "PATCH" -> builder.patch(requestBody ?: "{}".toRequestBody(JSON_MEDIA))
                "DELETE" -> if (requestBody != null) builder.delete(requestBody) else builder.delete()
            }

            client.newCall(builder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val parsed = try {
                    if (raw.isNotBlank()) JSONObject(raw) else null
                } catch (_: Exception) {
                    null
                }
                ApiResponse(code = resp.code, json = parsed)
            }
        } catch (e: Exception) {
            ApiResponse(
                code = 0,
                json = null,
                networkError = "Gagal terhubung ke server: ${e.message ?: "periksa koneksi internet"}"
            )
        }
    }

    suspend fun uploadPhoto(token: String?, localUriString: String?): Pair<String?, String?> =
        withContext(Dispatchers.IO) {
            if (localUriString.isNullOrBlank()) return@withContext (null to null)
            try {
                val uri = Uri.parse(localUriString)
                val bytes = compressImageForUpload(appContext, uri)
                    ?: return@withContext (null to "Gagal membaca file foto dari perangkat.")

                val multipart = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart(
                        "file",
                        "photo_${System.currentTimeMillis()}.jpg",
                        bytes.toRequestBody("image/jpeg".toMediaType())
                    )
                    .build()

                val reqBuilder = Request.Builder()
                    .url("$cleanBaseUrl/api/uploads")
                    .post(multipart)
                if (!token.isNullOrBlank()) {
                    reqBuilder.header("Authorization", "Bearer $token")
                }

                client.newCall(reqBuilder.build()).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    val json = try {
                        if (raw.isNotBlank()) JSONObject(raw) else null
                    } catch (_: Exception) {
                        null
                    }
                    if (resp.code == 201 && json != null) {
                        val path = json.optString("photo_url")
                        if (path.isNotBlank()) return@withContext (path to null)
                    }
                    val err = json?.optString("message")?.takeIf { it.isNotBlank() }
                        ?: "Gagal mengunggah foto (HTTP ${resp.code})."
                    return@withContext (null to err)
                }
            } catch (e: Exception) {
                return@withContext (null to "Gagal mengunggah foto: ${e.message ?: "kesalahan jaringan"}")
            }
        }

    fun resolvePhotoUrl(raw: String?): String? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "$cleanBaseUrl$raw"
    }

    fun parseUser(obj: JSONObject): User {
        val role = if (obj.optString("role") == "ADMIN") UserRole.ADMIN else UserRole.USER
        val banReason = obj.optString("ban_reason", "").takeIf { it.isNotBlank() && it != "null" }
        return User(
            id = obj.optString("id"),
            name = obj.optString("name"),
            email = obj.optString("email"),
            password = "",
            role = role,
            isBanned = obj.optBoolean("is_banned", false),
            banReason = banReason
        )
    }

    fun parseReportSummary(obj: JSONObject): Report = Report(
        id = obj.optString("id"),
        title = obj.optString("title"),
        description = obj.optString("description"),
        category = parseCategory(obj.optString("category")),
        authorId = obj.optString("author_id"),
        authorName = obj.optString("author_name"),
        photoUri = resolvePhotoUrl(obj.optString("photo_url", "")),
        latitude = obj.optDouble("latitude", -6.1754),
        longitude = obj.optDouble("longitude", 106.8272),
        address = obj.optString("address"),
        createdAtMillis = obj.optLong("created_at_millis"),
        status = parseStatus(obj.optString("status")),
        isArchived = obj.optBoolean("is_archived", false),
        serverAgreeCount = obj.optInt("agree_count", 0),
        serverDisagreeCount = obj.optInt("disagree_count", 0),
        myVote = parseVote(obj.optString("my_vote")),
        serverCommentCount = obj.optInt("comment_count", 0),
        hasCompletionProof = obj.optBoolean("has_completion_proof", false)
    )

    fun parseReportDetail(obj: JSONObject): Report {
        val commentsArr = obj.optJSONArray("comments") ?: JSONArray()
        val comments = mutableListOf<ReportComment>()
        for (i in 0 until commentsArr.length()) {
            val c = commentsArr.getJSONObject(i)
            comments.add(
                ReportComment(
                    id = c.optString("id"),
                    reportId = c.optString("report_id"),
                    authorId = c.optString("author_id"),
                    authorName = c.optString("author_name"),
                    text = c.optString("text"),
                    photoUri = resolvePhotoUrl(c.optString("photo_url", "")),
                    createdAtMillis = c.optLong("created_at_millis")
                )
            )
        }
        val proofObj = obj.optJSONObject("completion_proof")
        val proof = proofObj?.let {
            CompletionProof(
                completedByUserId = it.optString("completed_by_user_id"),
                completedByName = it.optString("completed_by_name"),
                note = it.optString("note"),
                photoUri = resolvePhotoUrl(it.optString("photo_url", "")),
                completedAtMillis = it.optLong("completed_at_millis")
            )
        }
        return Report(
            id = obj.optString("id"),
            title = obj.optString("title"),
            description = obj.optString("description"),
            category = parseCategory(obj.optString("category")),
            authorId = obj.optString("author_id"),
            authorName = obj.optString("author_name"),
            photoUri = resolvePhotoUrl(obj.optString("photo_url", "")),
            latitude = obj.optDouble("latitude", -6.1754),
            longitude = obj.optDouble("longitude", 106.8272),
            address = obj.optString("address"),
            createdAtMillis = obj.optLong("created_at_millis"),
            status = parseStatus(obj.optString("status")),
            isArchived = obj.optBoolean("is_archived", false),
            comments = comments,
            completionProof = proof,
            serverAgreeCount = obj.optInt("agree_count", 0),
            serverDisagreeCount = obj.optInt("disagree_count", 0),
            myVote = parseVote(obj.optString("my_vote")),
            serverCommentCount = comments.size,
            hasCompletionProof = proof != null
        )
    }

    fun parseAdminComment(obj: JSONObject): AdminCommentItem = AdminCommentItem(
        id = obj.optString("id"),
        reportId = obj.optString("report_id"),
        reportTitle = obj.optString("report_title"),
        authorId = obj.optString("author_id"),
        authorName = obj.optString("author_name"),
        text = obj.optString("text"),
        photoUri = resolvePhotoUrl(obj.optString("photo_url", "")),
        createdAtMillis = obj.optLong("created_at_millis")
    )

    fun parseNotification(obj: JSONObject): AppNotification {
        val repId = obj.optString("report_id", "").takeIf { it.isNotBlank() && it != "null" }
        return AppNotification(
            id = obj.optString("id"),
            reportId = repId,
            type = obj.optString("type"),
            title = obj.optString("title"),
            message = obj.optString("message"),
            isRead = obj.optBoolean("is_read", false),
            createdAtMillis = obj.optLong("created_at_millis")
        )
    }

    fun parseCategory(raw: String?): ReportCategory =
        ReportCategory.values().find { it.name == raw } ?: ReportCategory.FASILITAS_UMUM

    fun parseStatus(raw: String?): ReportStatus =
        ReportStatus.values().find { it.name == raw } ?: ReportStatus.MENUNGGU

    fun parseVote(raw: String?): VoteType? = when (raw) {
        "AGREE" -> VoteType.AGREE
        "DISAGREE" -> VoteType.DISAGREE
        else -> null
    }
}

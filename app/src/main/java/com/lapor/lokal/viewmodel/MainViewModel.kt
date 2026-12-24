package com.lapor.lokal.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.lapor.lokal.LaporLokalApp
import com.lapor.lokal.data.LaporRepository
import com.lapor.lokal.data.SessionRestoreResult
import com.lapor.lokal.model.AdminCommentItem
import com.lapor.lokal.model.AppNotification
import com.lapor.lokal.model.LoginResult
import com.lapor.lokal.model.RegisterResult
import com.lapor.lokal.model.Report
import com.lapor.lokal.model.ReportCategory
import com.lapor.lokal.model.ReportStatus
import com.lapor.lokal.model.SubmitReportResult
import com.lapor.lokal.model.User
import com.lapor.lokal.model.VoteType
import kotlinx.coroutines.launch

/**
 * ViewModel + LiveData terpusat (Ketentuan Wajib #6 UAS).
 * Seluruh logika data melalui LaporRepository; tidak ada logika data di Activity/Fragment,
 * dan seluruh state bertahan secara otomatis saat layar diputar.
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: LaporRepository = (application as LaporLokalApp).repository

    /** Daftar laporan langsung dari Room LiveData (tetap muncul walau offline / saat rotasi). */
    val reports: LiveData<List<Report>> = repository.reportsLiveData

    private val _currentUser = MutableLiveData<User?>(null)
    val currentUser: LiveData<User?> = _currentUser

    private val _isRestoringSession = MutableLiveData(true)
    val isRestoringSession: LiveData<Boolean> = _isRestoringSession

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _errorMessage = MutableLiveData<String?>(null)
    val errorMessage: LiveData<String?> = _errorMessage

    private val _bannedSessionReason = MutableLiveData<String?>(null)
    val bannedSessionReason: LiveData<String?> = _bannedSessionReason

    private val _selectedReport = MutableLiveData<Report?>(null)
    val selectedReport: LiveData<Report?> = _selectedReport

    private val _notifications = MutableLiveData<List<AppNotification>>(emptyList())
    val notifications: LiveData<List<AppNotification>> = _notifications

    private val _unreadNotificationCount = MutableLiveData(0)
    val unreadNotificationCount: LiveData<Int> = _unreadNotificationCount

    private val _adminUsers = MutableLiveData<List<User>>(emptyList())
    val adminUsers: LiveData<List<User>> = _adminUsers

    private val _adminComments = MutableLiveData<List<AdminCommentItem>>(emptyList())
    val adminComments: LiveData<List<AdminCommentItem>> = _adminComments

    private val _isMapFullScreen = MutableLiveData(false)
    val isMapFullScreen: LiveData<Boolean> = _isMapFullScreen

    // Filter state disimpan di ViewModel agar tahan saat layar diputar
    val homeSearchQuery = MutableLiveData("")
    val homeShowArchived = MutableLiveData(false)
    val homeStatusFilter = MutableLiveData<ReportStatus?>(null)
    val mapShowArchived = MutableLiveData(false)

    init {
        restoreSession()
    }

    fun setMapFullScreen(full: Boolean) {
        _isMapFullScreen.value = full
    }

    fun clearBannedNotice() {
        _bannedSessionReason.value = null
    }

    fun restoreSession() {
        _isRestoringSession.value = true
        viewModelScope.launch {
            try {
                when (val result = repository.restoreSession()) {
                    is SessionRestoreResult.Authenticated -> {
                        _currentUser.value = result.user
                        if (!result.offline) {
                            refreshReports()
                            refreshNotifications(pushSystemAlerts = false)
                        }
                    }
                    is SessionRestoreResult.Banned -> {
                        _currentUser.value = null
                        _bannedSessionReason.value = result.reason
                    }
                    SessionRestoreResult.Unauthenticated -> {
                        _currentUser.value = null
                    }
                }
            } finally {
                _isRestoringSession.value = false
            }
        }
    }

    fun login(email: String, password: String, onResult: (LoginResult) -> Unit) {
        viewModelScope.launch {
            val result = repository.login(email, password)
            if (result is LoginResult.Success) {
                _bannedSessionReason.value = null
                _currentUser.value = result.user
                refreshReports()
                refreshNotifications(pushSystemAlerts = false)
            }
            onResult(result)
        }
    }

    fun register(name: String, email: String, password: String, onResult: (RegisterResult) -> Unit) {
        viewModelScope.launch {
            val result = repository.register(name, email, password)
            if (result is RegisterResult.Success) {
                _bannedSessionReason.value = null
                _currentUser.value = result.user
                refreshReports()
                refreshNotifications(pushSystemAlerts = false)
            }
            onResult(result)
        }
    }

    fun logout(onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.logout()
            _currentUser.value = null
            _selectedReport.value = null
            _notifications.value = emptyList()
            _unreadNotificationCount.value = 0
            _adminUsers.value = emptyList()
            _adminComments.value = emptyList()
            _isMapFullScreen.value = false
            onComplete()
        }
    }

    fun refreshReports() {
        viewModelScope.launch {
            _isLoading.value = true
            _errorMessage.value = null
            try {
                val (err, banReason) = repository.syncReportsFromServer()
                if (banReason != null) {
                    _currentUser.value = null
                    _bannedSessionReason.value = banReason
                } else if (err != null) {
                    _errorMessage.value = err
                }
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun loadReportDetail(reportId: String) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val (detail, err) = repository.getReportDetail(reportId)
                if (detail != null) {
                    _selectedReport.value = detail
                }
                if (err != null && detail == null) {
                    _errorMessage.value = err
                }
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun submitReport(
        title: String,
        description: String,
        category: ReportCategory,
        localPhotoUri: String?,
        latitude: Double,
        longitude: Double,
        address: String,
        onResult: (SubmitReportResult) -> Unit
    ) {
        viewModelScope.launch {
            val result = repository.submitReport(
                title = title,
                description = description,
                category = category,
                localPhotoUri = localPhotoUri,
                latitude = latitude,
                longitude = longitude,
                address = address
            )
            if (result is SubmitReportResult.Success) {
                _selectedReport.value = result.report
            }
            onResult(result)
        }
    }

    fun voteReport(reportId: String, voteType: VoteType) {
        viewModelScope.launch {
            val updated = repository.voteReport(reportId, voteType)
            val currentDetail = _selectedReport.value
            if (updated != null && currentDetail != null && currentDetail.id == reportId) {
                _selectedReport.value = currentDetail.copy(
                    serverAgreeCount = updated.agreeCount,
                    serverDisagreeCount = updated.disagreeCount,
                    myVote = updated.myVote
                )
            }
        }
    }

    fun addComment(reportId: String, text: String, localPhotoUri: String?, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val err = repository.addComment(reportId, text, localPhotoUri)
            if (err == null) {
                val (detail, _) = repository.getReportDetail(reportId)
                if (detail != null) _selectedReport.value = detail
            }
            onResult(err)
        }
    }

    fun suggestFix(reportId: String, note: String, localPhotoUri: String?, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val err = repository.suggestFix(reportId, note, localPhotoUri)
            if (err == null) {
                val (detail, _) = repository.getReportDetail(reportId)
                if (detail != null) _selectedReport.value = detail
            }
            onResult(err)
        }
    }

    fun completeReport(reportId: String, note: String, localPhotoUri: String?, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val (updated, err) = repository.completeReport(reportId, note, localPhotoUri)
            if (updated != null) _selectedReport.value = updated
            onResult(err)
        }
    }

    fun setReportArchived(reportId: String, archived: Boolean, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val (updated, err) = repository.setReportArchived(reportId, archived)
            if (updated != null) _selectedReport.value = updated
            onResult(err)
        }
    }

    fun updateReportStatus(reportId: String, status: ReportStatus, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val err = repository.updateReportStatus(reportId, status)
            if (err == null) {
                val (detail, _) = repository.getReportDetail(reportId)
                if (detail != null) _selectedReport.value = detail
            }
            onResult(err)
        }
    }

    fun refreshNotifications(pushSystemAlerts: Boolean = false) {
        viewModelScope.launch {
            val payload = repository.fetchNotifications(pushSystemAlertsForNew = pushSystemAlerts)
            if (payload != null) {
                _notifications.value = payload.items
                _unreadNotificationCount.value = payload.unreadCount
            }
        }
    }

    fun markNotificationRead(id: String) {
        viewModelScope.launch {
            repository.markNotificationRead(id)
            val updated = (_notifications.value ?: emptyList()).map {
                if (it.id == id) it.copy(isRead = true) else it
            }
            _notifications.value = updated
            _unreadNotificationCount.value = updated.count { !it.isRead }
        }
    }

    fun markAllNotificationsRead() {
        viewModelScope.launch {
            repository.markAllNotificationsRead()
            val updated = (_notifications.value ?: emptyList()).map { it.copy(isRead = true) }
            _notifications.value = updated
            _unreadNotificationCount.value = 0
        }
    }

    fun refreshAdminData() {
        viewModelScope.launch {
            repository.fetchAdminUsers()?.let { _adminUsers.value = it }
            repository.fetchAdminComments()?.let { _adminComments.value = it }
        }
    }

    fun banUser(userId: String, reason: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val err = repository.banUser(userId, reason)
            if (err == null) refreshAdminData()
            onResult(err)
        }
    }

    fun unbanUser(userId: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val err = repository.unbanUser(userId)
            if (err == null) refreshAdminData()
            onResult(err)
        }
    }

    fun deleteUser(userId: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val err = repository.deleteUser(userId)
            if (err == null) refreshAdminData()
            onResult(err)
        }
    }

    fun deleteComment(reportId: String, commentId: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val err = repository.deleteComment(reportId, commentId)
            if (err == null) {
                refreshAdminData()
                val (detail, _) = repository.getReportDetail(reportId)
                if (detail != null) _selectedReport.value = detail
            }
            onResult(err)
        }
    }
}

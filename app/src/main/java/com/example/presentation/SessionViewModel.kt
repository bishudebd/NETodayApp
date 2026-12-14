package com.example.presentation

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.BookmarkSyncRepository
import com.example.data.repository.NotificationHistoryRepository
import com.example.domain.model.DeviceRegistrationState
import com.example.domain.model.HomeLayoutStyle
import com.example.domain.model.SignedInUser
import com.example.domain.model.UserSettings
import com.example.firebase.GoogleAuthManager
import com.example.notifications.NetworkReconnectMonitor
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface CloudSyncStatus {
    data object Guest : CloudSyncStatus
    data object Syncing : CloudSyncStatus
    data class Synced(val lastSyncedAtMillis: Long) : CloudSyncStatus
    data class Error(val message: String) : CloudSyncStatus
}

class SessionViewModel(
    private val bookmarkSyncRepository: BookmarkSyncRepository,
    private val notificationHistoryRepository: NotificationHistoryRepository,
    private val networkReconnectMonitor: NetworkReconnectMonitor
) : ViewModel() {

    val signedInUser: StateFlow<SignedInUser?> = GoogleAuthManager.authStateFlow()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = GoogleAuthManager.currentSignedInUser()
        )

    val userSettings: StateFlow<UserSettings> = bookmarkSyncRepository.userSettings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UserSettings()
        )

    val deviceRegistrationState: StateFlow<DeviceRegistrationState> =
        bookmarkSyncRepository.deviceRegistrationState
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = DeviceRegistrationState()
            )

    val unreadNotificationCount: StateFlow<Int> =
        notificationHistoryRepository.observeUnreadCount()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = 0
            )

    private val _cloudSyncStatus = MutableStateFlow<CloudSyncStatus>(CloudSyncStatus.Guest)
    val cloudSyncStatus: StateFlow<CloudSyncStatus> = _cloudSyncStatus.asStateFlow()

    private var activeSyncUid: String? = null
    private var syncCoordinatorJob: Job? = null
    private var profileSyncJob: Job? = null
    private var bookmarksSyncJob: Job? = null

    init {
        // Register device FCM token & subscribe to public job alert topics on startup (no login needed!)
        viewModelScope.launch {
            bookmarkSyncRepository.registerDeviceTokenAndTopics()
        }

        // Automatically replay pending offline topic changes & token registration on reconnect
        viewModelScope.launch {
            networkReconnectMonitor.observeOnlineState().collect { isOnline ->
                if (isOnline) {
                    bookmarkSyncRepository.retryPendingSyncIfNeeded()
                }
            }
        }

        viewModelScope.launch {
            signedInUser.collect { user ->
                if (user != null && user.uid.isNotBlank()) {
                    startAuthenticatedCloudSync(user)
                } else {
                    stopAuthenticatedCloudSync()
                    _cloudSyncStatus.value = CloudSyncStatus.Guest
                }
            }
        }
    }

    private fun startAuthenticatedCloudSync(user: SignedInUser, forceRestart: Boolean = false) {
        if (!forceRestart && activeSyncUid == user.uid && syncCoordinatorJob?.isActive == true) return
        stopAuthenticatedCloudSync()
        activeSyncUid = user.uid
        _cloudSyncStatus.value = CloudSyncStatus.Syncing

        syncCoordinatorJob = viewModelScope.launch {
            // Step 1: Initialize profile + register device FCM token + upload offline bookmarks FIRST
            val initResult = bookmarkSyncRepository.initializeCloudSession(user)
            if (initResult.isFailure) {
                _cloudSyncStatus.value = CloudSyncStatus.Error(
                    initResult.exceptionOrNull()?.localizedMessage ?: "Cloud sync temporarily unavailable."
                )
                return@launch
            }

            _cloudSyncStatus.value = CloudSyncStatus.Synced(System.currentTimeMillis())

            // Step 2: Start real-time Firestore listeners only after initial upload succeeds
            profileSyncJob = launch {
                bookmarkSyncRepository.collectCloudProfileSync(
                    userId = user.uid,
                    onSynced = {
                        _cloudSyncStatus.value = CloudSyncStatus.Synced(System.currentTimeMillis())
                    },
                    onError = { msg ->
                        _cloudSyncStatus.value = CloudSyncStatus.Error(msg)
                    }
                )
            }
            bookmarksSyncJob = launch {
                bookmarkSyncRepository.collectCloudBookmarksSync(
                    userId = user.uid,
                    onSynced = {
                        _cloudSyncStatus.value = CloudSyncStatus.Synced(System.currentTimeMillis())
                    },
                    onError = { msg ->
                        _cloudSyncStatus.value = CloudSyncStatus.Error(msg)
                    }
                )
            }
        }
    }

    fun triggerManualCloudSync() {
        val user = signedInUser.value ?: return
        startAuthenticatedCloudSync(user, forceRestart = true)
    }

    fun refreshDevicePushRegistration() {
        viewModelScope.launch {
            bookmarkSyncRepository.registerDeviceTokenAndTopics(forceWordPressSync = true)
        }
    }

    /**
     * Stops active Firestore snapshot listeners BEFORE signing out so teardown never races into PERMISSION_DENIED.
     */
    suspend fun signOutSafely(context: Context) {
        stopAuthenticatedCloudSync()
        _cloudSyncStatus.value = CloudSyncStatus.Guest
        GoogleAuthManager.signOut(context)
    }

    private fun stopAuthenticatedCloudSync() {
        profileSyncJob?.cancel()
        bookmarksSyncJob?.cancel()
        syncCoordinatorJob?.cancel()
        profileSyncJob = null
        bookmarksSyncJob = null
        syncCoordinatorJob = null
        activeSyncUid = null
    }

    fun setDarkMode(enabled: Boolean) {
        viewModelScope.launch {
            bookmarkSyncRepository.updateSettings { it.copy(darkMode = enabled) }
        }
    }

    fun setHomeLayoutStyle(style: HomeLayoutStyle) {
        viewModelScope.launch {
            bookmarkSyncRepository.setHomeLayoutStyle(style)
        }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            bookmarkSyncRepository.updateSettings { it.copy(notificationsEnabled = enabled) }
        }
    }

    fun setMorningNotificationEnabled(context: Context, enabled: Boolean) {
        viewModelScope.launch {
            bookmarkSyncRepository.setMorningNotificationEnabled(enabled)
            com.example.notifications.MorningNotificationScheduler.syncFromPreferences(context.applicationContext)
        }
    }

    fun setMorningNotificationTime(context: Context, hour: Int, minute: Int) {
        viewModelScope.launch {
            bookmarkSyncRepository.setMorningNotificationTime(hour, minute)
            com.example.notifications.MorningNotificationScheduler.syncFromPreferences(context.applicationContext)
        }
    }

    fun syncMorningNotificationSchedule(context: Context) {
        viewModelScope.launch {
            com.example.notifications.MorningNotificationScheduler.syncFromPreferences(context.applicationContext)
        }
    }

    fun setBreakingNewsAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            bookmarkSyncRepository.setBreakingNewsAlertsEnabled(enabled)
        }
    }

    fun toggleNotificationTopic(topicKey: String) {
        viewModelScope.launch {
            bookmarkSyncRepository.updateSettings { current ->
                val updated = current.notificationTopics.toMutableSet()
                if (!updated.add(topicKey)) {
                    updated.remove(topicKey)
                }
                current.copy(notificationTopics = updated)
            }
        }
    }

    fun togglePreferredCategory(categoryKey: String) {
        viewModelScope.launch {
            bookmarkSyncRepository.updateSettings { current ->
                val updated = current.preferredCategories.toMutableSet()
                if (!updated.add(categoryKey)) {
                    updated.remove(categoryKey)
                }
                current.copy(preferredCategories = updated)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopAuthenticatedCloudSync()
    }
}

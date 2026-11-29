package com.example.di

import android.content.Context
import com.example.R
import com.example.ads.AdMobConfig
import com.example.ads.AdSlotManager
import com.example.data.local.NetodayDatabase
import com.example.data.preferences.UserPreferencesStore
import com.example.data.repository.ArticleRepository
import com.example.data.repository.BookmarkSyncRepository
import com.example.data.repository.DeviceRegistrationRepository
import com.example.data.repository.NotificationHistoryRepository
import com.example.firebase.FirestoreUserRepository
import com.example.firebase.NetodayAnalytics
import com.example.network.NetworkClient
import com.example.notifications.NetworkReconnectMonitor
import com.google.firebase.firestore.FirebaseFirestore

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val wordPressApi = NetworkClient.createWordPressApi(cacheDir = appContext.cacheDir)
    val deviceRegistrationApi = NetworkClient.createDeviceRegistrationApi()
    val database = NetodayDatabase.getInstance(appContext)
    val preferencesStore = UserPreferencesStore(appContext)
    val analytics = NetodayAnalytics(appContext)
    val adSlotManager = AdSlotManager(AdMobConfig())
    val networkReconnectMonitor = NetworkReconnectMonitor(appContext)

    val firestoreDb: FirebaseFirestore = FirebaseFirestore.getInstance(
        appContext.getString(R.string.firestore_database_id)
    )

    val firestoreUserRepository = FirestoreUserRepository(db = firestoreDb)

    val deviceRegistrationRepository = DeviceRegistrationRepository(
        api = deviceRegistrationApi,
        store = preferencesStore
    )

    val articleRepository = ArticleRepository(
        api = wordPressApi,
        articleDao = database.cachedArticleDao(),
        categoryDao = database.cachedCategoryDao(),
        recentSearchDao = database.recentSearchDao()
    )

    val notificationHistoryRepository = NotificationHistoryRepository(
        dao = database.notificationHistoryDao()
    )

    val bookmarkSyncRepository = BookmarkSyncRepository(
        articleDao = database.cachedArticleDao(),
        preferencesStore = preferencesStore,
        firestoreRepo = firestoreUserRepository,
        analytics = analytics,
        deviceRegistrationRepository = deviceRegistrationRepository
    )
}

package com.example

import android.app.Application
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.di.AppContainer
import com.example.notifications.MorningNotificationScheduler
import com.example.notifications.NotificationHelper
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class NetodayApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        ensureFirebaseInitialized()
        NotificationHelper.ensureNotificationChannel(this)
        NotificationHelper.enableFcmAutoInit()
        container = AppContainer(this)
        appScope.launch {
            runCatching {
                MorningNotificationScheduler.syncFromPreferences(this@NetodayApp)
            }.onFailure { err ->
                Log.w(TAG, "Morning notification schedule sync skipped: ${err.message}")
            }
        }
    }

    private fun ensureFirebaseInitialized() {
        runCatching {
            if (FirebaseApp.getApps(this).isEmpty()) {
                FirebaseApp.initializeApp(this)
            }
        }.onFailure { err ->
            Log.e(TAG, "Firebase initialization error: ${err.message}", err)
        }
    }

    override fun newImageLoader(): ImageLoader {
        val imageHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("User-Agent", "NEToday-Android/${BuildConfig.VERSION_NAME}")
                    .build()
                chain.proceed(req)
            }
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(imageHttpClient)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("netoday_image_cache"))
                    .maxSizeBytes(50L * 1024L * 1024L) // 50 MB persistent media cache
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(true)
            .build()
    }

    private companion object {
        const val TAG = "NetodayApp"
    }
}

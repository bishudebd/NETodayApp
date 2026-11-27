package com.example.network

import com.example.BuildConfig
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File
import java.util.concurrent.TimeUnit

object NetworkClient {
    const val BASE_URL = "https://netoday.in/wp-json/wp/v2/"
    private const val HTTP_CACHE_SIZE_BYTES = 15L * 1024L * 1024L // 15 MB

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    fun createWordPressApi(cacheDir: File? = null): WordPressApiService {
        val headerInterceptor = Interceptor { chain ->
            val original = chain.request()
            val builder = original.newBuilder()
                .header("Accept", "application/json")
                .header("User-Agent", "NEToday-Android/${BuildConfig.VERSION_NAME}")
            // Respect explicit no-cache requests so pull-to-refresh and auto-sync always hit live WordPress
            if (original.header("Cache-Control")?.contains("no-cache", ignoreCase = true) == true) {
                builder.header("Pragma", "no-cache")
            }
            chain.proceed(builder.build())
        }

        val okHttpBuilder = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(22, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor(headerInterceptor)

        if (cacheDir != null) {
            runCatching {
                val httpCacheDir = File(cacheDir, "wp_http_cache")
                okHttpBuilder.cache(Cache(httpCacheDir, HTTP_CACHE_SIZE_BYTES))
            }
        }

        if (BuildConfig.DEBUG) {
            val logging = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }
            okHttpBuilder.addInterceptor(logging)
        }

        val contentType = "application/json".toMediaType()
        return Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpBuilder.build())
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()
            .create(WordPressApiService::class.java)
    }
}

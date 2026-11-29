package com.example.network

import com.example.BuildConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

@Serializable
data class DeviceRegistrationRequest(
    @SerialName("device_id") val deviceId: String,
    @SerialName("fcm_token") val fcmToken: String,
    @SerialName("previous_token") val previousToken: String? = null,
    @SerialName("platform") val platform: String = "android",
    @SerialName("app_version") val appVersion: String = BuildConfig.VERSION_NAME,
    @SerialName("registered_at") val registeredAtMillis: Long,
    @SerialName("notifications_enabled") val notificationsEnabled: Boolean = true,
    @SerialName("topics") val topics: List<String> = emptyList()
)

@Serializable
data class DeviceRegistrationResponse(
    @SerialName("success") val success: Boolean = false,
    @SerialName("action") val action: String = "",
    @SerialName("device_id") val deviceId: String = "",
    @SerialName("registered_at") val registeredAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
    @SerialName("general_topic") val generalTopic: String = "",
    @SerialName("message") val message: String? = null
)

/**
 * WordPress REST API contract exposed by the NEToday App Manager plugin at:
 * POST https://netoday.in/wp-json/netoday/v1/devices/register
 */
interface DeviceRegistrationApiService {

    @POST("devices/register")
    suspend fun registerDevice(
        @Body request: DeviceRegistrationRequest,
        @Header("X-NEToday-App-Id") appId: String = BuildConfig.APPLICATION_ID,
        @Header("Cache-Control") cacheControl: String = WordPressApiService.CACHE_CONTROL_NO_CACHE
    ): Response<DeviceRegistrationResponse>
}

package com.example.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfileDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val photoUrl: String? = null,
    val darkMode: Boolean = false,
    val notificationsEnabled: Boolean = false,
    val preferredCategories: List<String> = emptyList(),
    val notificationTopics: List<String> = emptyList(),
    val fcmToken: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SyncedBookmarkDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val articleId: Long = 0L,
    val title: String = "",
    val excerpt: String = "",
    val link: String = "",
    val featuredImageUrl: String? = null,
    val publishedDate: String = "",
    val categoryName: String = "",
    val categorySlug: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserDeviceDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deviceId: String = "",
    val fcmToken: String = "",
    val platform: String = "android",
    val appVersion: String = "1.0",
    val notificationsEnabled: Boolean = false,
    val notificationTopics: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

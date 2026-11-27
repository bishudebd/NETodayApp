package com.example.firebase

import android.content.Context
import com.example.R
import com.example.domain.model.Article
import com.example.domain.model.UserSettings
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirestoreUserRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        }
        return uid
    }

    fun observeUserProfile(userId: String): Flow<UserProfileDoc?> = flow {
        if (userId.isBlank() || auth.currentUser?.uid != userId) return@flow
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfileDoc::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeBookmarks(userId: String): Flow<List<SyncedBookmarkDoc>> = flow {
        if (userId.isBlank() || auth.currentUser?.uid != userId) return@flow
        val path = "users/$userId/bookmarks"
        emitAll(
            db.collection("users").document(userId).collection("bookmarks")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SyncedBookmarkDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(
        displayName: String,
        email: String?,
        photoUrl: String?,
        initialSettings: UserSettings,
        fcmToken: String? = null
    ): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path

            val safeName = displayName.trim().ifBlank { "NEToday Reader" }.take(100)
            val safeEmail = email?.trim()?.take(200)?.takeIf { it.isNotBlank() }
            val safePhoto = photoUrl?.trim()?.take(500)?.takeIf { it.isNotBlank() }
            val safeToken = fcmToken?.trim()?.take(300)?.takeIf { it.isNotBlank() }

            val existing = docRef.get().await()
            if (!existing.exists()) {
                val payload = buildMap<String, Any> {
                    put("userId", uid)
                    put("displayName", safeName)
                    if (safeEmail != null) put("email", safeEmail)
                    if (safePhoto != null) put("photoUrl", safePhoto)
                    put("darkMode", initialSettings.darkMode)
                    put("notificationsEnabled", initialSettings.notificationsEnabled)
                    put("preferredCategories", initialSettings.preferredCategories.take(20).map { it.take(80) })
                    put("notificationTopics", initialSettings.notificationTopics.take(20).map { it.take(80) })
                    if (safeToken != null) put("fcmToken", safeToken)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(payload).await()
            } else {
                val updates = buildMap<String, Any> {
                    put("displayName", safeName)
                    if (safeEmail != null) put("email", safeEmail)
                    if (safePhoto != null) put("photoUrl", safePhoto)
                    if (safeToken != null) put("fcmToken", safeToken)
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateUserSettings(settings: UserSettings): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                val currentUser = auth.currentUser
                return ensureUserProfile(
                    displayName = currentUser?.displayName ?: "NEToday Reader",
                    email = currentUser?.email,
                    photoUrl = currentUser?.photoUrl?.toString(),
                    initialSettings = settings
                )
            }
            val updates = mapOf(
                "darkMode" to settings.darkMode,
                "notificationsEnabled" to settings.notificationsEnabled,
                "preferredCategories" to settings.preferredCategories.take(20).map { it.take(80) },
                "notificationTopics" to settings.notificationTopics.take(20).map { it.take(80) },
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateFcmToken(token: String): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val safeToken = token.trim().take(300)
            if (safeToken.isBlank()) return Result.success(Unit)
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                docRef.update(
                    mapOf(
                        "fcmToken" to safeToken,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Registers or refreshes the signed-in user's per-device FCM token under
     * `/users/{uid}/devices/{deviceId}` (and keeps `/users/{uid}.fcmToken` up to date).
     * Strictly matches `isValidUserDevice` in `firestore.rules`.
     */
    suspend fun registerOrRefreshDeviceToken(
        deviceId: String,
        fcmToken: String,
        appVersion: String,
        notificationsEnabled: Boolean,
        notificationTopics: Set<String>
    ): Result<Unit> {
        val safeDeviceId = deviceId.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "").take(128)
        val safeToken = fcmToken.trim().take(300)
        val safeVersion = appVersion.trim().ifBlank { "1.0" }.take(32)
        if (safeDeviceId.isBlank() || safeToken.length < 10) {
            return Result.success(Unit)
        }

        var docPath = "users/unauthenticated/devices/$safeDeviceId"
        return try {
            val uid = requireUserId()
            val deviceRef = db.collection("users")
                .document(uid)
                .collection("devices")
                .document(safeDeviceId)
            docPath = deviceRef.path

            val safeTopics = notificationTopics.take(20).map { it.take(80) }
            val existing = deviceRef.get().await()
            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "deviceId" to safeDeviceId,
                    "fcmToken" to safeToken,
                    "platform" to "android",
                    "appVersion" to safeVersion,
                    "notificationsEnabled" to notificationsEnabled,
                    "notificationTopics" to safeTopics,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                deviceRef.set(payload).await()
            } else {
                val updates = mapOf(
                    "fcmToken" to safeToken,
                    "appVersion" to safeVersion,
                    "notificationsEnabled" to notificationsEnabled,
                    "notificationTopics" to safeTopics,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                deviceRef.update(updates).await()
            }

            // Keep profile-level latest token in sync when profile exists
            updateFcmToken(safeToken)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertBookmark(article: Article): Result<Unit> {
        val bookmarkDocId = "article_${article.id}"
        var docPath = "users/unauthenticated/bookmarks/$bookmarkDocId"
        return try {
            val uid = requireUserId()
            require(article.id > 0L) { "Article ID must be positive" }
            val docRef = db.collection("users")
                .document(uid)
                .collection("bookmarks")
                .document(bookmarkDocId)
            docPath = docRef.path

            val safeTitle = article.title.trim().ifBlank { "NEToday Update" }.take(300)
            val safeExcerpt = article.excerpt.trim().take(1000)
            val safeLink = article.link.trim().ifBlank { "https://netoday.in/" }.take(500)
            val safeImage = article.featuredImageUrl?.trim()?.take(500)?.takeIf { it.isNotBlank() }
            val safeDate = article.publishedDate.trim().take(64)
            val safeCatName = article.categoryName.trim().take(100)
            val safeCatSlug = article.categorySlug.trim().take(100)

            val existing = docRef.get().await()
            if (!existing.exists()) {
                val payload = buildMap<String, Any> {
                    put("userId", uid)
                    put("articleId", article.id)
                    put("title", safeTitle)
                    put("excerpt", safeExcerpt)
                    put("link", safeLink)
                    if (safeImage != null) put("featuredImageUrl", safeImage)
                    put("publishedDate", safeDate)
                    put("categoryName", safeCatName)
                    put("categorySlug", safeCatSlug)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(payload).await()
            } else {
                val updates = buildMap<String, Any> {
                    put("title", safeTitle)
                    put("excerpt", safeExcerpt)
                    put("link", safeLink)
                    if (safeImage != null) put("featuredImageUrl", safeImage)
                    put("publishedDate", safeDate)
                    put("categoryName", safeCatName)
                    put("categorySlug", safeCatSlug)
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun removeBookmark(articleId: Long): Result<Unit> {
        val bookmarkDocId = "article_$articleId"
        var docPath = "users/unauthenticated/bookmarks/$bookmarkDocId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users")
                .document(uid)
                .collection("bookmarks")
                .document(bookmarkDocId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}

package com.example.domain.model

enum class HomeLayoutStyle(
    val key: String,
    val title: String,
    val subtitle: String
) {
    BENTO("bento", "Bento Hub", "Search bar, 4 quick-access tiles & navy hero"),
    MINIMAL("minimal", "Minimal", "Clean filter pills, spotlight card & simple list"),
    TABS("tabs", "Clean Tabs", "Underlined category tabs & magazine feed");

    companion object {
        fun fromKey(key: String?): HomeLayoutStyle =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: BENTO
    }
}

data class UserSettings(
    val darkMode: Boolean = false,
    val notificationsEnabled: Boolean = false,
    val preferredCategories: Set<String> = setOf("tripura-govt-jobs", "central-govt-jobs"),
    val notificationTopics: Set<String> = NotificationTopic.defaultTopicKeys,
    val homeLayoutStyle: HomeLayoutStyle = HomeLayoutStyle.BENTO,
    val morningNotificationEnabled: Boolean = true,
    val morningNotificationHour: Int = 8,
    val morningNotificationMinute: Int = 0,
    val breakingNewsAlertsEnabled: Boolean = true,
    val lastMorningSentDate: String? = null
) {
    /**
     * Returns the effective FCM topic set taking into account the Breaking News Alerts toggle.
     * Disabling breaking news unsubscribes from the general `netoday-all-updates` feed while
     * preserving category-specific alerts selected by the user.
     */
    fun effectiveNotificationTopics(): Set<String> {
        val normalized = NotificationTopic.normalizeTopics(notificationTopics)
        return if (breakingNewsAlertsEnabled) {
            normalized
        } else {
            normalized - NotificationTopic.GENERAL_TOPIC_KEY
        }
    }
}

data class SignedInUser(
    val uid: String,
    val displayName: String,
    val email: String?,
    val photoUrl: String?
)

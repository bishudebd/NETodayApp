package com.example.domain.model

enum class HomeLayoutStyle(
    val key: String,
    val title: String,
    val subtitle: String
) {
    MINIMAL("minimal", "Minimal", "Clean filter pills, spotlight card & simple list"),
    BENTO("bento", "Bento Hub", "Search bar, 4 quick-access tiles & navy hero"),
    TABS("tabs", "Clean Tabs", "Underlined category tabs & magazine feed");

    companion object {
        fun fromKey(key: String?): HomeLayoutStyle =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: MINIMAL
    }
}

data class UserSettings(
    val darkMode: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val preferredCategories: Set<String> = setOf("tripura-govt-jobs", "central-govt-jobs"),
    val notificationTopics: Set<String> = NotificationTopic.defaultTopicKeys,
    val homeLayoutStyle: HomeLayoutStyle = HomeLayoutStyle.MINIMAL
)

data class SignedInUser(
    val uid: String,
    val displayName: String,
    val email: String?,
    val photoUrl: String?
)

package com.example.firebase

import android.content.Context
import android.os.Bundle
import com.google.firebase.analytics.FirebaseAnalytics

class NetodayAnalytics(context: Context) {
    private val analytics: FirebaseAnalytics? = try {
        FirebaseAnalytics.getInstance(context.applicationContext)
    } catch (_: Exception) {
        null
    }

    fun logArticleViewed(articleId: Long, title: String, category: String) {
        analytics?.logEvent("article_view", Bundle().apply {
            putLong("article_id", articleId)
            putString("article_title", title.take(100))
            putString("article_category", category.take(60))
        })
    }

    fun logCategoryOpened(categoryKey: String, title: String) {
        analytics?.logEvent("category_open", Bundle().apply {
            putString("category_key", categoryKey.take(60))
            putString("category_title", title.take(60))
        })
    }

    fun logSearch(query: String) {
        analytics?.logEvent(FirebaseAnalytics.Event.SEARCH, Bundle().apply {
            putString(FirebaseAnalytics.Param.SEARCH_TERM, query.take(80))
        })
    }

    fun logBookmarkToggled(articleId: Long, bookmarked: Boolean) {
        analytics?.logEvent("bookmark_toggle", Bundle().apply {
            putLong("article_id", articleId)
            putString("action", if (bookmarked) "saved" else "removed")
        })
    }

    fun logExternalApplyClick(articleId: Long, linkType: String) {
        analytics?.logEvent("external_link_click", Bundle().apply {
            putLong("article_id", articleId)
            putString("link_type", linkType)
        })
    }

    fun logNotificationDeepLink(targetType: String, targetValue: String, topic: String? = null) {
        analytics?.logEvent("notification_deep_link", Bundle().apply {
            putString("target_type", targetType.take(40))
            putString("target_value", targetValue.take(100))
            if (!topic.isNullOrBlank()) {
                putString("topic", topic.take(60))
            }
        })
    }
}

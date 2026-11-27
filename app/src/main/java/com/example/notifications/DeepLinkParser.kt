package com.example.notifications

import android.content.Intent
import android.os.Bundle
import com.example.domain.model.NetodayCatalog
import java.net.URI
import java.util.Locale

sealed interface NetodayDeepLink {
    data class ArticleById(val articleId: Long) : NetodayDeepLink
    data class ArticleByUrl(val url: String) : NetodayDeepLink
    data class CategoryByKey(val categoryKey: String) : NetodayDeepLink
    data object None : NetodayDeepLink
}

/**
 * Validates and parses incoming deep links from:
 * 1. Foreground FCM notifications (our own PendingIntent extras)
 * 2. Background FCM system-tray notifications (raw FCM data keys placed in Intent extras as Strings)
 * 3. External HTTPS App Links to https://netoday.in/...
 *
 * Security invariant: Only HTTPS URLs strictly hosted on netoday.in or www.netoday.in are accepted.
 */
object DeepLinkParser {

    private val trustedHosts = setOf("netoday.in", "www.netoday.in")

    fun sanitizeTrustedNetodayUrl(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        return try {
            val trimmed = rawUrl.trim()
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.ENGLISH)
            val host = uri.host?.lowercase(Locale.ENGLISH)
            if (scheme == "https" && host in trustedHosts) {
                trimmed
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun parseFromIntent(intent: Intent?): NetodayDeepLink {
        if (intent == null) return NetodayDeepLink.None
        val extras = intent.extras
        val fromExtras = parseFromBundle(extras)
        if (fromExtras !is NetodayDeepLink.None) return fromExtras

        val dataUriString = intent.dataString
        if (!dataUriString.isNullOrBlank()) {
            return parseFromUrl(dataUriString)
        }
        return NetodayDeepLink.None
    }

    fun parseFromBundle(bundle: Bundle?): NetodayDeepLink {
        if (bundle == null || bundle.isEmpty) return NetodayDeepLink.None

        val map = mutableMapOf<String, String>()
        for (key in bundle.keySet()) {
            @Suppress("DEPRECATION")
            val value = bundle.get(key)
            if (value != null) {
                map[key] = value.toString()
            }
        }
        return parseFromMap(map)
    }

    fun parseFromMap(data: Map<String, String>): NetodayDeepLink {
        // 1. Direct numeric WordPress article ID (handles both app extras and raw FCM background keys)
        val rawId = data[NotificationHelper.EXTRA_ARTICLE_ID]
            ?: data["article_id"]
            ?: data["post_id"]
            ?: data["articleId"]
            ?: data["postId"]
        val parsedId = rawId?.trim()?.toLongOrNull()
        if (parsedId != null && parsedId > 0L) {
            return NetodayDeepLink.ArticleById(parsedId)
        }

        // 2. Trusted NEToday.in URL (either ?p=123, /category/{slug}/, or article permalink)
        val rawUrl = data[NotificationHelper.EXTRA_ARTICLE_URL]
            ?: data["article_url"]
            ?: data["url"]
            ?: data["link"]
        if (!rawUrl.isNullOrBlank()) {
            val parsedUrl = parseFromUrl(rawUrl)
            if (parsedUrl !is NetodayDeepLink.None) return parsedUrl
        }

        // 3. Direct category key / slug
        val rawCat = data[NotificationHelper.EXTRA_CATEGORY_KEY]
            ?: data["category_key"]
            ?: data["category"]
        if (!rawCat.isNullOrBlank()) {
            val matched = matchCatalogCategory(rawCat)
            if (matched != null) return NetodayDeepLink.CategoryByKey(matched)
        }

        return NetodayDeepLink.None
    }

    fun parseFromUrl(rawUrl: String?): NetodayDeepLink {
        val safeUrl = sanitizeTrustedNetodayUrl(rawUrl) ?: return NetodayDeepLink.None
        return try {
            val uri = URI(safeUrl)
            // Check WordPress numeric query permalink: https://netoday.in/?p=12345
            val query = uri.rawQuery.orEmpty()
            val pParam = query.split("&")
                .mapNotNull { part ->
                    val kv = part.split("=", limit = 2)
                    if (kv.size == 2 && kv[0] == "p") kv[1].toLongOrNull() else null
                }
                .firstOrNull()
            if (pParam != null && pParam > 0L) {
                return NetodayDeepLink.ArticleById(pParam)
            }

            val segments = uri.path.orEmpty()
                .split("/")
                .filter { it.isNotBlank() }

            if (segments.isEmpty()) return NetodayDeepLink.None

            // Check category permalink: https://netoday.in/category/tripura-govt-jobs/
            if (segments.size >= 2 && segments[0].equals("category", ignoreCase = true)) {
                val matched = matchCatalogCategory(segments[1])
                if (matched != null) return NetodayDeepLink.CategoryByKey(matched)
            }

            // Otherwise treat as a WordPress article permalink to resolve via /wp/v2/posts?slug=...
            NetodayDeepLink.ArticleByUrl(safeUrl)
        } catch (_: Exception) {
            NetodayDeepLink.None
        }
    }

    private fun matchCatalogCategory(rawSlugOrKey: String): String? {
        val normalized = rawSlugOrKey.trim().lowercase(Locale.ENGLISH)
        if (normalized.isBlank()) return null
        return NetodayCatalog.allCategories.firstOrNull { cat ->
            cat.key == normalized || normalized in cat.wpSlugCandidates
        }?.key
    }
}

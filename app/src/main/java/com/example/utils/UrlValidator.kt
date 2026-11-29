package com.example.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.util.Locale

object UrlValidator {
    private val allowedSchemes = setOf("https", "http")

    private val netodayHosts = setOf("netoday.in", "www.netoday.in")

    private val socialAndCommunityHosts = setOf(
        "t.me",
        "telegram.me",
        "telegram.dog",
        "whatsapp.com",
        "chat.whatsapp.com",
        "wa.me",
        "facebook.com",
        "www.facebook.com",
        "m.facebook.com",
        "fb.com",
        "instagram.com",
        "www.instagram.com",
        "youtube.com",
        "www.youtube.com",
        "youtu.be",
        "twitter.com",
        "www.twitter.com",
        "x.com",
        "www.x.com",
        "linkedin.com",
        "www.linkedin.com",
        "pinterest.com",
        "www.pinterest.com",
        "threads.net",
        "www.threads.net"
    )

    fun isSafeExternalUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        return try {
            val normalized = normalizeUrl(rawUrl)
            val uri = java.net.URI(normalized)
            val scheme = uri.scheme?.lowercase(Locale.ENGLISH)
            val host = uri.host?.lowercase(Locale.ENGLISH)
            scheme in allowedSchemes && !host.isNullOrBlank() && !host.contains("..") && "." in host
        } catch (_: Exception) {
            false
        }
    }

    fun sanitizeUrl(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        val normalized = normalizeUrl(rawUrl)
        return if (isSafeExternalUrl(normalized)) normalized else null
    }

    fun extractHost(rawUrl: String?): String? {
        val safeUrl = sanitizeUrl(rawUrl) ?: return null
        return try {
            java.net.URI(safeUrl).host?.lowercase(Locale.ENGLISH)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Returns true when the URL is a valid HTTP(S) link pointing outside netoday.in.
     */
    fun isExternalToNetoday(rawUrl: String?): Boolean {
        val host = extractHost(rawUrl) ?: return false
        return host !in netodayHosts && !host.endsWith(".netoday.in")
    }

    /**
     * Returns true for social/messaging community links (Telegram, WhatsApp, Facebook, YouTube, etc.)
     * so job link extraction does not mistake them for official government application portals.
     */
    fun isSocialOrCommunityUrl(rawUrl: String?): Boolean {
        val host = extractHost(rawUrl) ?: return false
        return host in socialAndCommunityHosts ||
            socialAndCommunityHosts.any { host.endsWith(".$it") }
    }

    private fun normalizeUrl(rawUrl: String): String {
        val trimmed = rawUrl
            .trim()
            .replace("&amp;", "&")
            .replace(" ", "%20")
        return if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
    }

    /**
     * Opens a validated HTTP/HTTPS URL using a secure browsable browser intent.
     * Adding [Intent.CATEGORY_BROWSABLE] restricts resolution to browser-capable handlers.
     */
    fun openExternalUrl(context: Context, rawUrl: String?): Boolean {
        val safeUrl = sanitizeUrl(rawUrl)
        if (safeUrl == null) {
            Toast.makeText(context, "Invalid or unsafe link", Toast.LENGTH_SHORT).show()
            return false
        }
        val uri = Uri.parse(safeUrl)
        return try {
            val browsableIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(browsableIntent)
            true
        } catch (_: Exception) {
            try {
                val fallbackIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallbackIntent)
                true
            } catch (_: Exception) {
                Toast.makeText(context, "No browser found to open this link", Toast.LENGTH_SHORT).show()
                false
            }
        }
    }

    /**
     * Opens a validated URL in an external browser while explicitly excluding this app's own
     * package so fallback navigation for `netoday.in` URLs can never loop back into MainActivity.
     */
    fun openInExternalBrowser(context: Context, rawUrl: String?): Boolean {
        val safeUrl = sanitizeUrl(rawUrl) ?: return false
        val uri = Uri.parse(safeUrl)
        val probeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val browserPackage = try {
            context.packageManager
                .queryIntentActivities(probeIntent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .firstOrNull { it != context.packageName }
        } catch (_: Exception) {
            null
        }
        return try {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (!browserPackage.isNullOrBlank()) {
                    setPackage(browserPackage)
                }
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareArticle(context: Context, title: String, url: String) {
        val safeUrl = sanitizeUrl(url) ?: "https://netoday.in/"
        val shareText = "$title\n\nRead full details on NEToday:\n$safeUrl"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        val chooser = Intent.createChooser(intent, "Share via NEToday").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun shareApp(context: Context) {
        val shareText = "Stay ahead with Tripura, Northeast India & All India Government Jobs, Admit Cards, Exam Results & Scholarships on NEToday!\nhttps://netoday.in/"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "NEToday – Your Career & Education Update Partner")
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        val chooser = Intent.createChooser(intent, "Share NEToday").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun sendSupportEmail(context: Context, email: String, subject: String) {
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:$email")
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "Email us at $email", Toast.LENGTH_LONG).show()
        }
    }
}

package com.example.utils

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object DateUtils {
    private val wpPatterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd"
    )

    fun todayEditionLabel(): String {
        val formatter = SimpleDateFormat("EEEE, dd MMM yyyy", Locale.ENGLISH)
        return formatter.format(Date()).uppercase(Locale.ENGLISH)
    }

    fun parseWordPressDate(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val cleaned = raw.trim()
        for (pattern in wpPatterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                val parsed = sdf.parse(cleaned)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // Try next pattern
            }
        }
        return 0L
    }

    fun formatEditorialDate(raw: String?): String {
        val millis = parseWordPressDate(raw)
        if (millis <= 0L) return "Recent"
        val formatter = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH)
        return formatter.format(Date(millis))
    }

    fun formatRelativeDate(raw: String?): String {
        val millis = parseWordPressDate(raw)
        if (millis <= 0L) return "Recent"
        val diff = System.currentTimeMillis() - millis
        if (diff < 0L) return formatEditorialDate(raw)

        val minutes = TimeUnit.MILLISECONDS.toMinutes(diff)
        val hours = TimeUnit.MILLISECONDS.toHours(diff)
        val days = TimeUnit.MILLISECONDS.toDays(diff)

        return when {
            minutes < 2L -> "Just now"
            minutes < 60L -> "${minutes}m ago"
            hours < 24L -> "${hours}h ago"
            days == 1L -> "Yesterday"
            days < 7L -> "${days}d ago"
            else -> formatEditorialDate(raw)
        }
    }
}

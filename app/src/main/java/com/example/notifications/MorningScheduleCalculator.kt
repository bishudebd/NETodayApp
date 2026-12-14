package com.example.notifications

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Pure Kotlin date/time scheduler and deduplication helper for the daily morning notification.
 * Uses [Calendar] and [TimeZone] for full compatibility down to API 24 (`minSdk = 24`)
 * without requiring core library desugaring.
 */
object MorningScheduleCalculator {

    const val DEFAULT_HOUR = 8
    const val DEFAULT_MINUTE = 0
    const val HOME_MORNING_BANNER_START_HOUR = 5
    const val HOME_MORNING_BANNER_CUTOFF_HOUR = 9

    /**
     * Shows the Home page Good Morning banner only before 9:00 AM local time (5:00 AM – 8:59 AM),
     * auto-hiding once the clock reaches 9:00 AM.
     */
    fun shouldShowHomeMorningBanner(hourOfDay: Int): Boolean {
        return hourOfDay in HOME_MORNING_BANNER_START_HOUR until HOME_MORNING_BANNER_CUTOFF_HOUR
    }

    /**
     * Returns milliseconds remaining until 9:00 AM local time when the Home Good Morning banner
     * should auto-hide, or `null` if the banner is already outside its display window.
     */
    fun millisUntilMorningBannerHide(
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        if (!shouldShowHomeMorningBanner(cal.get(Calendar.HOUR_OF_DAY))) return null
        val cutoffCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, HOME_MORNING_BANNER_CUTOFF_HOUR)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return (cutoffCal.timeInMillis - nowMillis).coerceAtLeast(1_000L)
    }

    /**
     * Formats [nowMillis] into a local `YYYY-MM-DD` key in [timeZone] used to guarantee
     * at-most-once daily morning notification delivery.
     */
    fun formatLocalDateKey(
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        return String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
    }

    /**
     * Formats 24-hour [hour]:[minute] into a user-friendly 12-hour clock label (e.g., `8:00 AM`).
     */
    fun formatTime12Hour(hour: Int, minute: Int): String {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val amPm = if (safeHour < 12) "AM" else "PM"
        val displayHour = when {
            safeHour == 0 -> 12
            safeHour > 12 -> safeHour - 12
            else -> safeHour
        }
        return String.format(Locale.US, "%d:%02d %s", displayHour, safeMinute, amPm)
    }

    /**
     * Computes the exact delay in milliseconds from [nowMillis] until the next eligible
     * occurrence of [targetHour]:[targetMinute] in [timeZone].
     *
     * Rules:
     * - If today's target time is still in the future AND today has NOT already been sent
     *   (`lastSentDateKey != todayKey`), returns the delay until today's target time.
     * - Otherwise (target time already passed today, or morning notification already sent today),
     *   advances by +1 calendar day in [timeZone] so it fires tomorrow at the preferred local time
     *   and NEVER fires immediately on app launch.
     */
    fun computeDelayUntilNextTriggerMillis(
        nowMillis: Long,
        targetHour: Int,
        targetMinute: Int,
        lastSentDateKey: String?,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val safeHour = targetHour.coerceIn(0, 23)
        val safeMinute = targetMinute.coerceIn(0, 59)
        val todayKey = formatLocalDateKey(nowMillis, timeZone)

        val targetCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, safeHour)
            set(Calendar.MINUTE, safeMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        if (lastSentDateKey == todayKey || targetCal.timeInMillis <= nowMillis) {
            targetCal.add(Calendar.DAY_OF_YEAR, 1)
        }

        return (targetCal.timeInMillis - nowMillis).coerceAtLeast(1_000L)
    }

    /**
     * Returns the absolute epoch timestamp (UTC millis) for the next scheduled morning trigger.
     */
    fun computeNextTriggerAtMillis(
        nowMillis: Long,
        targetHour: Int,
        targetMinute: Int,
        lastSentDateKey: String?,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        return nowMillis + computeDelayUntilNextTriggerMillis(
            nowMillis = nowMillis,
            targetHour = targetHour,
            targetMinute = targetMinute,
            lastSentDateKey = lastSentDateKey,
            timeZone = timeZone
        )
    }

    /**
     * Checks that [nowMillis] has reached today's scheduled [targetHour]:[targetMinute]
     * (allowing a small [earlyToleranceMillis] clock-jitter window) so an early wake-up
     * never fires the morning briefing prematurely.
     */
    fun isWithinOrPastScheduledTimeToday(
        nowMillis: Long,
        targetHour: Int,
        targetMinute: Int,
        timeZone: TimeZone = TimeZone.getDefault(),
        earlyToleranceMillis: Long = 60_000L
    ): Boolean {
        val safeHour = targetHour.coerceIn(0, 23)
        val safeMinute = targetMinute.coerceIn(0, 59)
        val targetCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, safeHour)
            set(Calendar.MINUTE, safeMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return nowMillis + earlyToleranceMillis >= targetCal.timeInMillis
    }

    /**
     * Formats a concise label such as `"Today at 8:00 AM"` or `"Tomorrow at 8:00 AM"` for Profile UI.
     */
    fun formatNextScheduleLabel(
        nowMillis: Long,
        targetHour: Int,
        targetMinute: Int,
        lastSentDateKey: String?,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val nextAt = computeNextTriggerAtMillis(
            nowMillis = nowMillis,
            targetHour = targetHour,
            targetMinute = targetMinute,
            lastSentDateKey = lastSentDateKey,
            timeZone = timeZone
        )
        val todayKey = formatLocalDateKey(nowMillis, timeZone)
        val nextKey = formatLocalDateKey(nextAt, timeZone)
        val dayPrefix = if (nextKey == todayKey) "Today" else "Tomorrow"
        return "$dayPrefix at ${formatTime12Hour(targetHour, targetMinute)}"
    }

    /**
     * Guards against sending disabled, unpermitted, or duplicate morning notifications.
     */
    fun shouldSendMorningNotificationNow(
        morningEnabled: Boolean,
        hasPermission: Boolean,
        lastSentDateKey: String?,
        todayDateKey: String
    ): Boolean {
        if (!morningEnabled || !hasPermission) return false
        if (todayDateKey.isBlank()) return false
        return lastSentDateKey != todayDateKey
    }

    /**
     * Builds the time-aware Home screen welcome title and subtitle displayed when the user opens NEToday.
     */
    fun greetingForHour(hourOfDay: Int, firstName: String? = null): Pair<String, String> {
        val cleanName = firstName?.trim()?.substringBefore(' ')?.take(20)?.takeIf { it.isNotBlank() }
        val suffix = if (cleanName != null) ", $cleanName" else ""
        return when (hourOfDay.coerceIn(0, 23)) {
            in 5..11 -> {
                "Good Morning$suffix! ☀️" to
                    "Start your day with the latest Govt Jobs, Tripura News, Admit Cards & Results."
            }
            in 12..16 -> {
                "Good Afternoon$suffix!" to
                    "Check today's latest Government Jobs, Admit Cards & Examination Results."
            }
            else -> {
                "Good Evening$suffix!" to
                    "Catch up on today's Tripura, Northeast & All India updates on NEToday."
            }
        }
    }
}

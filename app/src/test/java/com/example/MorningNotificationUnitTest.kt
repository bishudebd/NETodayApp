package com.example

import com.example.domain.model.NotificationTopic
import com.example.domain.model.UserSettings
import com.example.notifications.MorningScheduleCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class MorningNotificationUnitTest {

    private fun millisAt(
        timeZoneId: String,
        year: Int,
        monthZeroBased: Int,
        day: Int,
        hour: Int,
        minute: Int
    ): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone(timeZoneId))
        cal.set(year, monthZeroBased, day, hour, minute, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    @Test
    fun schedulesSameDayAt8AmWhenBefore8Am() {
        val tz = TimeZone.getTimeZone("Asia/Kolkata")
        val now = millisAt("Asia/Kolkata", 2026, Calendar.MARCH, 15, 6, 30)

        val delay = MorningScheduleCalculator.computeDelayUntilNextTriggerMillis(
            nowMillis = now,
            targetHour = 8,
            targetMinute = 0,
            lastSentDateKey = null,
            timeZone = tz
        )

        // 1 hour 30 minutes = 90 minutes = 5,400,000 ms
        assertEquals(90L * 60_000L, delay)
    }

    @Test
    fun schedulesNextDayWhenCurrentTimeIsPast8AmAndNeverFiresImmediately() {
        val tz = TimeZone.getTimeZone("Asia/Kolkata")
        val now = millisAt("Asia/Kolkata", 2026, Calendar.MARCH, 15, 10, 0)

        val delay = MorningScheduleCalculator.computeDelayUntilNextTriggerMillis(
            nowMillis = now,
            targetHour = 8,
            targetMinute = 0,
            lastSentDateKey = null,
            timeZone = tz
        )

        // 22 hours until 8:00 AM next day
        assertEquals(22L * 60L * 60_000L, delay)
    }

    @Test
    fun preventsDuplicateSameDayEvenIfUserChangesPreferredTimeLaterToday() {
        val tz = TimeZone.getTimeZone("Asia/Kolkata")
        val now = millisAt("Asia/Kolkata", 2026, Calendar.MARCH, 15, 8, 15)
        val todayKey = MorningScheduleCalculator.formatLocalDateKey(now, tz)

        val delay = MorningScheduleCalculator.computeDelayUntilNextTriggerMillis(
            nowMillis = now,
            targetHour = 9,
            targetMinute = 15,
            lastSentDateKey = todayKey,
            timeZone = tz
        )

        // Must schedule for tomorrow 9:15 AM (25 hours), NOT today 9:15 AM (1 hour)
        assertEquals(25L * 60L * 60_000L, delay)
    }

    @Test
    fun adaptsScheduleToTimezoneChanges() {
        // 07:00 UTC is 12:30 IST (past 8 AM in India, but 1 hour before 8 AM in UTC)
        val instantUtc7Am = millisAt("UTC", 2026, Calendar.MARCH, 15, 7, 0)

        val delayInUtc = MorningScheduleCalculator.computeDelayUntilNextTriggerMillis(
            nowMillis = instantUtc7Am,
            targetHour = 8,
            targetMinute = 0,
            lastSentDateKey = null,
            timeZone = TimeZone.getTimeZone("UTC")
        )
        assertEquals(60L * 60_000L, delayInUtc)

        val delayInIst = MorningScheduleCalculator.computeDelayUntilNextTriggerMillis(
            nowMillis = instantUtc7Am,
            targetHour = 8,
            targetMinute = 0,
            lastSentDateKey = null,
            timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        )
        // 12:30 IST -> 08:00 IST next day = 19 hours 30 minutes
        assertEquals((19L * 60L + 30L) * 60_000L, delayInIst)
    }

    @Test
    fun respectsDisabledPermissionAndDailyDedupGuards() {
        assertFalse(
            MorningScheduleCalculator.shouldSendMorningNotificationNow(
                morningEnabled = false,
                hasPermission = true,
                lastSentDateKey = null,
                todayDateKey = "2026-03-15"
            )
        )
        assertFalse(
            MorningScheduleCalculator.shouldSendMorningNotificationNow(
                morningEnabled = true,
                hasPermission = false,
                lastSentDateKey = null,
                todayDateKey = "2026-03-15"
            )
        )
        assertFalse(
            MorningScheduleCalculator.shouldSendMorningNotificationNow(
                morningEnabled = true,
                hasPermission = true,
                lastSentDateKey = "2026-03-15",
                todayDateKey = "2026-03-15"
            )
        )
        assertTrue(
            MorningScheduleCalculator.shouldSendMorningNotificationNow(
                morningEnabled = true,
                hasPermission = true,
                lastSentDateKey = "2026-03-14",
                todayDateKey = "2026-03-15"
            )
        )
    }

    @Test
    fun formats12HourTimesAccurately() {
        assertEquals("8:00 AM", MorningScheduleCalculator.formatTime12Hour(8, 0))
        assertEquals("6:30 AM", MorningScheduleCalculator.formatTime12Hour(6, 30))
        assertEquals("12:05 AM", MorningScheduleCalculator.formatTime12Hour(0, 5))
        assertEquals("12:00 PM", MorningScheduleCalculator.formatTime12Hour(12, 0))
        assertEquals("7:45 PM", MorningScheduleCalculator.formatTime12Hour(19, 45))
    }

    @Test
    fun breakingNewsToggleControlsGeneralFeedWhilePreservingCategories() {
        val withBreaking = UserSettings(breakingNewsAlertsEnabled = true)
        assertTrue(NotificationTopic.GENERAL_TOPIC_KEY in withBreaking.effectiveNotificationTopics())
        assertTrue(NotificationTopic.TRIPURA_GOVT_JOBS.topicKey in withBreaking.effectiveNotificationTopics())

        val withoutBreaking = UserSettings(breakingNewsAlertsEnabled = false)
        assertFalse(NotificationTopic.GENERAL_TOPIC_KEY in withoutBreaking.effectiveNotificationTopics())
        assertTrue(NotificationTopic.TRIPURA_GOVT_JOBS.topicKey in withoutBreaking.effectiveNotificationTopics())
        assertTrue(NotificationTopic.ADMIT_CARDS.topicKey in withoutBreaking.effectiveNotificationTopics())
        assertTrue(NotificationTopic.RESULTS.topicKey in withoutBreaking.effectiveNotificationTopics())
    }

    @Test
    fun greetingReflectsTimeOfDayAndOptionalUserName() {
        val (morningTitle, _) = MorningScheduleCalculator.greetingForHour(8, null)
        assertEquals("Good Morning! ☀️", morningTitle)

        val (namedMorning, _) = MorningScheduleCalculator.greetingForHour(9, "Rohan Das")
        assertEquals("Good Morning, Rohan! ☀️", namedMorning)

        val (afternoonTitle, _) = MorningScheduleCalculator.greetingForHour(14, null)
        assertEquals("Good Afternoon!", afternoonTitle)

        val (eveningTitle, _) = MorningScheduleCalculator.greetingForHour(20, null)
        assertEquals("Good Evening!", eveningTitle)
    }

    @Test
    fun homeMorningBannerShowsBefore9AmAndAutoHidesAtAndAfter9Am() {
        assertFalse(MorningScheduleCalculator.shouldShowHomeMorningBanner(4))
        assertTrue(MorningScheduleCalculator.shouldShowHomeMorningBanner(5))
        assertTrue(MorningScheduleCalculator.shouldShowHomeMorningBanner(8))
        assertFalse(MorningScheduleCalculator.shouldShowHomeMorningBanner(9))
        assertFalse(MorningScheduleCalculator.shouldShowHomeMorningBanner(10))
        assertFalse(MorningScheduleCalculator.shouldShowHomeMorningBanner(18))

        val tz = TimeZone.getTimeZone("Asia/Kolkata")
        val at830Am = millisAt("Asia/Kolkata", 2026, Calendar.MARCH, 15, 8, 30)
        assertEquals(
            30L * 60_000L,
            MorningScheduleCalculator.millisUntilMorningBannerHide(at830Am, tz)
        )

        val at900Am = millisAt("Asia/Kolkata", 2026, Calendar.MARCH, 15, 9, 0)
        assertEquals(
            null,
            MorningScheduleCalculator.millisUntilMorningBannerHide(at900Am, tz)
        )
    }

    @Test
    fun verifiesScheduledTimeWindowAndNextAlertLabel() {
        val tz = TimeZone.getTimeZone("Asia/Kolkata")
        val at750Am = millisAt("Asia/Kolkata", 2026, Calendar.MARCH, 15, 7, 50)
        val at75930Am = millisAt("Asia/Kolkata", 2026, Calendar.MARCH, 15, 7, 59) + 30_000L
        val at800Am = millisAt("Asia/Kolkata", 2026, Calendar.MARCH, 15, 8, 0)
        val at815Am = millisAt("Asia/Kolkata", 2026, Calendar.MARCH, 15, 8, 15)

        assertFalse(MorningScheduleCalculator.isWithinOrPastScheduledTimeToday(at750Am, 8, 0, tz))
        assertTrue(MorningScheduleCalculator.isWithinOrPastScheduledTimeToday(at75930Am, 8, 0, tz))
        assertTrue(MorningScheduleCalculator.isWithinOrPastScheduledTimeToday(at800Am, 8, 0, tz))
        assertTrue(MorningScheduleCalculator.isWithinOrPastScheduledTimeToday(at815Am, 8, 0, tz))

        assertEquals(
            "Today at 8:00 AM",
            MorningScheduleCalculator.formatNextScheduleLabel(at750Am, 8, 0, null, tz)
        )
        assertEquals(
            "Tomorrow at 8:00 AM",
            MorningScheduleCalculator.formatNextScheduleLabel(at815Am, 8, 0, null, tz)
        )
        assertEquals(
            "Tomorrow at 8:00 AM",
            MorningScheduleCalculator.formatNextScheduleLabel(at750Am, 8, 0, "2026-03-15", tz)
        )
    }
}

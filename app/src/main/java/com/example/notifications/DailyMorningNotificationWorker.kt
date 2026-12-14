package com.example.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * WorkManager safety-net worker for NEToday's daily morning notification.
 * Delegates to [MorningNotificationDeliverer] so delivery is strictly atomic, permission-checked,
 * once-per-day deduplicated, and automatically chained for the next morning.
 */
class DailyMorningNotificationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        MorningNotificationDeliverer.deliverIfEligible(applicationContext)
        return Result.success()
    }
}

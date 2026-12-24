package com.wallstreet.data.reminder

import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Schedules the once-daily journaling reminder. Mirrors [com.wallstreet.data.sync.SyncScheduler]. */
class ReminderScheduler(private val workManager: WorkManager) {

    fun schedule() {
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(initialDelayMinutes(), TimeUnit.MINUTES)
            .build()

        workManager.enqueueUniquePeriodicWork(
            REMINDER_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    /** Minutes until the next occurrence of [REMINDER_HOUR]:00 local time. */
    private fun initialDelayMinutes(): Long {
        val now = ZonedDateTime.now()
        var target = now.with(LocalTime.of(REMINDER_HOUR, 0))
        if (!target.isAfter(now)) target = target.plusDays(1)
        return Duration.between(now, target).toMinutes()
    }

    companion object {
        private const val REMINDER_HOUR = 20 // 8pm local
        const val REMINDER_WORK_NAME = "journal_reminder"
    }
}

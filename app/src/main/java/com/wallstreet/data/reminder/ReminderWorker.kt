package com.wallstreet.data.reminder

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.firebase.auth.FirebaseAuth
import com.wallstreet.MainActivity
import com.wallstreet.R
import com.wallstreet.domain.analytics.ReviewPrompt
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.repository.ReviewNotesRepository
import com.wallstreet.domain.repository.TradeRepository
import com.wallstreet.domain.usecase.reminder.JournalingStreakUseCase
import kotlinx.coroutines.flow.first
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

class ReminderWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params), KoinComponent {

    private val tradeRepository: TradeRepository by inject()
    private val journalingStreakUseCase: JournalingStreakUseCase by inject()
    private val reviewNotesRepository: ReviewNotesRepository by inject()

    override suspend fun doWork(): Result {
        val today = LocalDate.now()
        if (today.dayOfWeek == DayOfWeek.SATURDAY) return Result.success()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return Result.success()
        }

        val userId = FirebaseAuth.getInstance().currentUser?.uid ?: return Result.success()

        val fromMillis = today.minusDays(WINDOW_DAYS)
            .atStartOfDay(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        val trades = tradeRepository.getRecentTrades(userId, fromMillis, TRADE_LIMIT).first()

        if (today.dayOfWeek == DayOfWeek.SUNDAY) {
            remindToReview(userId, trades, today)
            return Result.success()
        }

        val streak = journalingStreakUseCase(trades, today)
        if (streak.loggedToday) return Result.success()

        postReminder(streak.currentStreak)
        return Result.success()
    }

    /** Sunday evening, only when the week has closed trades and hasn't been reviewed yet. */
    private suspend fun remindToReview(userId: String, trades: List<Trade>, today: LocalDate) {
        val notes = reviewNotesRepository.observeNotes(userId).first()
        val due = ReviewPrompt.of(trades, notes, today) as? ReviewPrompt.Due ?: return
        if (!due.isCurrentWeek) return
        val context = applicationContext
        notify(
            id = REVIEW_NOTIFICATION_ID,
            title = context.getString(R.string.notification_review_title),
            body = context.resources.getQuantityString(R.plurals.notification_review_body, due.trades, due.trades),
            openExtra = MainActivity.EXTRA_OPEN_REVIEW,
        )
    }

    private fun postReminder(currentStreak: Int) {
        val context = applicationContext
        val title = if (currentStreak > 0) {
            context.getString(R.string.notification_journal_reminder_title_streak, currentStreak)
        } else {
            context.getString(R.string.notification_journal_reminder_title_default)
        }

        notify(
            id = NOTIFICATION_ID,
            title = title,
            body = context.getString(R.string.notification_journal_reminder_body),
            openExtra = MainActivity.EXTRA_OPEN_LOG_TRADE,
        )
    }

    private fun notify(id: Int, title: String, body: String, openExtra: String) {
        val context = applicationContext
        val contentIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(openExtra, true)
        }
        // The id doubles as request code: with a shared one, Android would hand both
        // notifications the same intent and one of them would open the wrong screen.
        val pendingIntent = PendingIntent.getActivity(
            context,
            id,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            NotificationManagerCompat.from(context).notify(id, notification)
        }
    }

    companion object {
        const val CHANNEL_ID = "journal_reminders"
        private const val NOTIFICATION_ID = 1001
        private const val REVIEW_NOTIFICATION_ID = 1002
        private const val WINDOW_DAYS = 40L
        private const val TRADE_LIMIT = 500
    }
}

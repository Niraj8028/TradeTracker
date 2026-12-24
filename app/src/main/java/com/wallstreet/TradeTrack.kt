package com.wallstreet

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.initialize
import com.wallstreet.core.logging.CrashlyticsTree
import com.wallstreet.data.reminder.ReminderWorker
import com.wallstreet.di.appModule
import com.wallstreet.di.databaseModule
import com.wallstreet.di.firebaseModule
import com.wallstreet.di.insightsModule
import com.wallstreet.di.repositoryModule
import com.wallstreet.di.useCaseModule
import com.wallstreet.di.viewModelModule
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.core.logger.Level
import timber.log.Timber

class TradeTrack: Application() {
    override fun onCreate() {
        super.onCreate()
        FirebaseApp.initializeApp(this)

        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        } else {
            Timber.plant(CrashlyticsTree())
        }

        createReminderNotificationChannel()

        startKoin {
            androidLogger(Level.DEBUG)
            androidContext(this@TradeTrack)
            modules(
                appModule,
                firebaseModule,
                databaseModule,
                repositoryModule,
                useCaseModule,
                insightsModule,
                viewModelModule
            )
        }
    }

    private fun createReminderNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            ReminderWorker.CHANNEL_ID,
            getString(R.string.notification_channel_journal_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = getString(R.string.notification_channel_journal_description)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}
package com.proboo.app

import android.app.Application
import androidx.work.*
import com.proboo.app.data.ImportWorker
import com.proboo.app.data.HabitWorker
import com.proboo.app.focus.FocusRepository
import dagger.hilt.android.HiltAndroidApp
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltAndroidApp
class ProBoo : Application() {
    @Inject lateinit var focus: FocusRepository
    override fun onCreate() {
        super.onCreate()
        focus.restore()
        com.proboo.app.widgets.WidgetUpdates.attach(this)
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "habits", ExistingPeriodicWorkPolicy.KEEP,PeriodicWorkRequestBuilder<HabitWorker>(8,TimeUnit.HOURS).build()
        )
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "history", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ImportWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build()).build()
        )
    }
}

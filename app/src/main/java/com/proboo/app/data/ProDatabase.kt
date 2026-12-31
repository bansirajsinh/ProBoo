package com.proboo.app.data

import android.content.Context
import androidx.room.*
import com.proboo.app.focus.*
import com.proboo.app.limits.*
import com.proboo.app.tasks.*
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Database(
    entities = [
        AppLimit::class, AppSession::class, BlockedAttempt::class,
        FocusSession::class, RewardTransaction::class, RewardPass::class, RewardPolicy::class,
        TaskEntity::class, TaskOccurrenceEntity::class, SubtaskEntity::class, ReminderEntity::class, AlarmEntity::class,
        UsageSpan::class, SyncMark::class, Habit::class, Checkin::class,
        HabitPlan::class, HabitAlert::class, Note::class
    ], version = 7, exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6), AutoMigration(from = 6, to = 7)]
)
abstract class ProDatabase : RoomDatabase() {
    abstract fun usage(): UsageDao
    abstract fun notes(): NoteDao
    abstract fun habits(): HabitDao
    abstract fun tasks(): TaskDao
    abstract fun limits(): LimitDao
    abstract fun focus(): FocusDao
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton
    fun provideDb(@ApplicationContext context: Context): ProDatabase =
        Room.databaseBuilder(context, ProDatabase::class.java, "proboo_database").build()
}

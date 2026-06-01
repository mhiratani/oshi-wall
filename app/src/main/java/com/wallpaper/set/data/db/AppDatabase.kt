package com.wallpaper.set.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.wallpaper.set.data.model.Schedule
import com.wallpaper.set.data.model.Wallpaper

// exportSchema = true: schema JSON is written to app/schemas (see build.gradle.kts)
// and tracked in Git. This intentionally does NOT use
// fallbackToDestructiveMigration(), so existing user data (wallpapers and
// schedules) is preserved across app updates.
//
// IMPORTANT: When changing any @Entity, you MUST:
//   1. bump `version` below, and
//   2. add a Migration (e.g. addMigrations(MIGRATION_1_2)) in databaseBuilder.
// Forgetting a migration would otherwise throw IllegalStateException on DB open
// and make the app fail to start. The Room migration test guards against this.
@Database(entities = [Wallpaper::class, Schedule::class], version = 1, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun wallpaperDao(): WallpaperDao
    abstract fun scheduleDao(): ScheduleDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "setwallpaper_db"
                )
                    // Add .addMigrations(...) here whenever the schema version
                    // changes. Do not add fallbackToDestructiveMigration() — it
                    // would wipe user data on schema mismatch.
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}

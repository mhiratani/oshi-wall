package com.hilamalu.oshiwall.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.hilamalu.oshiwall.data.model.Schedule
import com.hilamalu.oshiwall.data.model.ScheduleWallpaper
import com.hilamalu.oshiwall.data.model.Wallpaper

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
@Database(
    entities = [Wallpaper::class, Schedule::class, ScheduleWallpaper::class],
    version = AppDatabase.DB_VERSION,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun wallpaperDao(): WallpaperDao
    abstract fun scheduleDao(): ScheduleDao
    abstract fun scheduleWallpaperDao(): ScheduleWallpaperDao

    companion object {
        /**
         * Current Room schema version. Exposed so non-Room code (e.g. the
         * backup manifest writer) can record it without duplicating the value.
         * Bump this together with adding a [Migration] in [getDatabase].
         */
        const val DB_VERSION = 5


        @Volatile
        private var INSTANCE: AppDatabase? = null

        /**
         * v1 → v2: introduce the many-to-many [ScheduleWallpaper] join table so a
         * schedule can reference several wallpapers (shuffle), and drop the single
         * `wallpaperId` column from `schedules` in favour of `lastWallpaperId`.
         *
         * Each existing schedule's single wallpaperId is migrated into a join row.
         * SQLite cannot drop a column or change a foreign key in place, so the
         * `schedules` table is recreated (create-new → copy → drop → rename).
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Create the join table.
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `schedule_wallpapers` (" +
                        "`scheduleId` INTEGER NOT NULL, " +
                        "`wallpaperId` INTEGER NOT NULL, " +
                        "`shownInCycle` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`scheduleId`, `wallpaperId`), " +
                        "FOREIGN KEY(`scheduleId`) REFERENCES `schedules`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE, " +
                        "FOREIGN KEY(`wallpaperId`) REFERENCES `wallpapers`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_schedule_wallpapers_scheduleId` " +
                        "ON `schedule_wallpapers` (`scheduleId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_schedule_wallpapers_wallpaperId` " +
                        "ON `schedule_wallpapers` (`wallpaperId`)"
                )

                // 2. Migrate each existing single wallpaperId into a join row.
                db.execSQL(
                    "INSERT INTO `schedule_wallpapers` (`scheduleId`, `wallpaperId`, `shownInCycle`) " +
                        "SELECT `id`, `wallpaperId`, 0 FROM `schedules`"
                )

                // 3. Recreate `schedules` without `wallpaperId` and with `lastWallpaperId`.
                db.execSQL(
                    "CREATE TABLE `schedules_new` (" +
                        "`id` INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, " +
                        "`hour` INTEGER NOT NULL, " +
                        "`minute` INTEGER NOT NULL, " +
                        "`daysOfWeek` INTEGER NOT NULL, " +
                        "`wallpaperTarget` INTEGER NOT NULL, " +
                        "`isEnabled` INTEGER NOT NULL, " +
                        "`lastWallpaperId` INTEGER, " +
                        "`createdAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "INSERT INTO `schedules_new` " +
                        "(`id`, `hour`, `minute`, `daysOfWeek`, `wallpaperTarget`, `isEnabled`, `lastWallpaperId`, `createdAt`) " +
                        "SELECT `id`, `hour`, `minute`, `daysOfWeek`, `wallpaperTarget`, `isEnabled`, `wallpaperId`, `createdAt` " +
                        "FROM `schedules`"
                )
                db.execSQL("DROP TABLE `schedules`")
                db.execSQL("ALTER TABLE `schedules_new` RENAME TO `schedules`")
            }
        }

        /**
         * v2 → v3: add the `triggerType` column to `schedules` (0=TIME via
         * AlarmManager, 1=SCREEN_OFF via the resident foreground service).
         * Existing rows default to 0 (TIME), preserving current behaviour.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `schedules` ADD COLUMN `triggerType` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        /**
         * v3 → v4: 非破壊クロップ対応。`wallpapers` に元画像ファイル名
         * `originalUri` とクロップ矩形の正規化情報 `cropData` を追加する。
         * どちらも NULL 許容で、既存行（レガシー: 元画像を持たない）は NULL のまま。
         * 適用に使う `imageUri`（クロップ後 JPG）は従来どおりなので挙動は不変。
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `wallpapers` ADD COLUMN `originalUri` TEXT")
                db.execSQL("ALTER TABLE `wallpapers` ADD COLUMN `cropData` TEXT")
            }
        }

        /**
         * v4 → v5: サムネイルのスマートクロップ対応。`wallpapers` に注目点の
         * 正規化座標 `focalX` / `focalY` を追加する。どちらも NULL 許容で、
         * 既存行は NULL のまま（= 未計算。起動時のバックフィルが ML Kit で
         * 計算して埋める。表示側は NULL をセンター扱いにフォールバック）。
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `wallpapers` ADD COLUMN `focalX` REAL")
                db.execSQL("ALTER TABLE `wallpapers` ADD COLUMN `focalY` REAL")
            }
        }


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
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)

                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}

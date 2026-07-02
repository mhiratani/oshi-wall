package com.hilamalu.oshiwall.data.db

import android.content.ContentValues
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Guardrail for [AppDatabase] schema evolution.
 *
 * [MigrationTestHelper] reads the schema JSON exported to app/schemas (see
 * build.gradle.kts `room.schemaLocation`). When the schema is changed without
 * bumping the version and adding the corresponding Migration, this test fails —
 * catching the mistake before release instead of letting users hit an
 * IllegalStateException on startup.
 *
 * When you add a Migration, extend this test to run it via
 * `helper.runMigrationsAndValidate(TEST_DB, newVersion, true, MIGRATION_x_y)`.
 */
@RunWith(AndroidJUnit4::class)
class AppDatabaseMigrationTest {

    companion object {
        private const val TEST_DB = "migration-test"

        // Keep in sync with the @Database(version = ...) of AppDatabase.
        private const val CURRENT_VERSION = 5

    }

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    @Test
    fun currentSchemaCanBeCreated() {
        // Creates the database at the current version from the exported schema.
        // Fails if the exported schema is missing or inconsistent.
        helper.createDatabase(TEST_DB, CURRENT_VERSION).close()
    }

    @Test
    fun migrate1To2_movesSingleWallpaperIntoJoinTable() {
        // Create a v1 database with one wallpaper and one schedule referencing it.
        helper.createDatabase(TEST_DB, 1).apply {
            insert(
                "wallpapers",
                android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
                ContentValues().apply {
                    put("id", 1L)
                    put("title", "test")
                    put("imageUri", "wallpaper_1.jpg")
                    put("createdAt", 1000L)
                }
            )
            insert(
                "schedules",
                android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
                ContentValues().apply {
                    put("id", 1L)
                    put("wallpaperId", 1L)
                    put("hour", 7)
                    put("minute", 0)
                    put("daysOfWeek", 0)
                    put("wallpaperTarget", 2)
                    put("isEnabled", 1)
                    put("createdAt", 1000L)
                }
            )
            close()
        }

        // Run the migration and validate against the exported v2 schema.
        val db = helper.runMigrationsAndValidate(
            TEST_DB,
            2,
            true,
            AppDatabase.MIGRATION_1_2
        )

        // The schedule's single wallpaper was copied into the join table...
        db.query("SELECT scheduleId, wallpaperId FROM schedule_wallpapers").use { cursor ->
            assertTrue("expected a join row", cursor.moveToFirst())
            assertEquals(1L, cursor.getLong(0))
            assertEquals(1L, cursor.getLong(1))
            assertEquals(1, cursor.count)
        }

        // ...and lastWallpaperId preserves the previously assigned wallpaper.
        db.query("SELECT lastWallpaperId FROM schedules WHERE id = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1L, cursor.getLong(0))
        }
        db.close()
    }

    @Test
    fun migrate2To3_addsTriggerTypeColumnDefaultingToTime() {
        // Create a v2 database with one schedule (no triggerType column yet).
        helper.createDatabase(TEST_DB, 2).apply {
            insert(
                "schedules",
                android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
                ContentValues().apply {
                    put("id", 1L)
                    put("hour", 7)
                    put("minute", 0)
                    put("daysOfWeek", 0)
                    put("wallpaperTarget", 2)
                    put("isEnabled", 1)
                    put("lastWallpaperId", null as Long?)
                    put("createdAt", 1000L)
                }
            )
            close()
        }

        // Run the migration and validate against the exported v3 schema.
        val db = helper.runMigrationsAndValidate(
            TEST_DB,
            3,
            true,
            AppDatabase.MIGRATION_2_3
        )

        // Existing row gains triggerType defaulting to 0 (TIME).
        db.query("SELECT triggerType FROM schedules WHERE id = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
        db.close()
    }

    @Test
    fun migrate3To4_addsOriginalUriAndCropDataDefaultingToNull() {
        // Create a v3 database with one wallpaper (no originalUri / cropData yet).
        helper.createDatabase(TEST_DB, 3).apply {
            insert(
                "wallpapers",
                android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
                ContentValues().apply {
                    put("id", 1L)
                    put("title", "legacy")
                    put("imageUri", "wallpaper_1.jpg")
                    put("createdAt", 1000L)
                }
            )
            close()
        }

        // Run the migration and validate against the exported v4 schema.
        val db = helper.runMigrationsAndValidate(
            TEST_DB,
            4,
            true,
            AppDatabase.MIGRATION_3_4
        )

        // Existing row gains originalUri / cropData columns, both NULL (legacy).
        db.query("SELECT originalUri, cropData FROM wallpapers WHERE id = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertTrue(cursor.isNull(0))
            assertTrue(cursor.isNull(1))
        }
        db.close()
    }

    @Test
    fun migrate4To5_addsFocalPointColumnsDefaultingToNull() {
        // Create a v4 database with one wallpaper (no focalX / focalY yet).
        helper.createDatabase(TEST_DB, 4).apply {
            insert(
                "wallpapers",
                android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
                ContentValues().apply {
                    put("id", 1L)
                    put("title", "test")
                    put("imageUri", "wallpaper_1.jpg")
                    put("createdAt", 1000L)
                }
            )
            close()
        }

        // Run the migration and validate against the exported v5 schema.
        val db = helper.runMigrationsAndValidate(
            TEST_DB,
            5,
            true,
            AppDatabase.MIGRATION_4_5
        )

        // Existing row gains focalX / focalY columns, both NULL (= 未計算。
        // 起動時のバックフィルが埋めるまで表示はセンターにフォールバック).
        db.query("SELECT focalX, focalY FROM wallpapers WHERE id = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertTrue(cursor.isNull(0))
            assertTrue(cursor.isNull(1))
        }
        db.close()
    }
}



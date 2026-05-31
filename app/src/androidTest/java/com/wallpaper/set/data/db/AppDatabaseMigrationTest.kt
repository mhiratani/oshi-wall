package com.wallpaper.set.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
        private const val CURRENT_VERSION = 1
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
}

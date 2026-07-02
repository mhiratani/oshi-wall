package com.hilamalu.oshiwall.data.backup

import android.content.Context
import android.net.Uri
import android.util.Log
import com.hilamalu.oshiwall.BuildConfig
import com.hilamalu.oshiwall.R
import com.hilamalu.oshiwall.data.WallpaperStorage
import com.hilamalu.oshiwall.data.db.AppDatabase
import com.hilamalu.oshiwall.data.model.Schedule
import com.hilamalu.oshiwall.data.model.ScheduleWallpaper
import com.hilamalu.oshiwall.data.model.Wallpaper
import com.hilamalu.oshiwall.service.ScreenWallpaperServiceController
import com.hilamalu.oshiwall.service.WallpaperScheduler
import com.hilamalu.oshiwall.ui.common.UiMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Backup / restore (洗替) of all app data into a single self-contained file.
 *
 * File layout (zip, extension `.owbk`):
 * ```
 *   manifest.json         { schemaVersion, dbVersion, appVersionCode, createdAt }
 *   data.json             { wallpapers:[], schedules:[], scheduleWallpapers:[] }
 *   wallpapers/<file.jpg> binary contents of WallpaperStorage.dir(context)
 * ```
 *
 * The user picks the destination / source via SAF
 * (`ACTION_CREATE_DOCUMENT` / `ACTION_OPEN_DOCUMENT`), so the same UX as image
 * import works for cloud locations like Google Drive ("次から開く: ドライブ").
 *
 * Restore is destructive ("洗替"): all existing rows + image files are removed
 * before the backup contents are written back. The caller must confirm with
 * the user beforehand.
 */
object BackupManager {

    private const val TAG = "BackupManager"

    private const val SCHEMA_VERSION = 1
    private const val MANIFEST_ENTRY = "manifest.json"
    private const val DATA_ENTRY = "data.json"
    private const val WALLPAPERS_DIR_PREFIX = "wallpapers/"

    const val FILE_MIME_TYPE = "application/zip"
    const val FILE_EXTENSION = "owbk"

    /**
     * @return a default file name for a new backup, including a timestamp so
     * users naturally get N-generation history when saving to the same folder.
     */
    fun defaultFileName(now: Long = System.currentTimeMillis()): String {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(now))
        return "oshiwall_backup_$ts.$FILE_EXTENSION"
    }

    sealed class BackupResult {
        data class Success(val wallpaperCount: Int, val scheduleCount: Int) : BackupResult()
        /**
         * Failure carries a [UiMessage] (string-res based) so the caller can
         * resolve the message in the user's current locale at display time.
         */
        data class Failure(val reason: UiMessage) : BackupResult()
    }

    sealed class RestoreResult {
        data class Success(val wallpaperCount: Int, val scheduleCount: Int) : RestoreResult()
        data class Failure(val reason: UiMessage) : RestoreResult()
    }

    /**
     * Write a backup of the entire database + wallpaper image directory to
     * [destination]. The caller is expected to have obtained [destination]
     * through [android.content.Intent.ACTION_CREATE_DOCUMENT].
     */
    suspend fun createBackup(context: Context, destination: Uri): BackupResult =
        withContext(Dispatchers.IO) {
            val db = AppDatabase.getDatabase(context)
            try {
                val wallpapers = db.wallpaperDao().getAllSnapshot()
                val schedules = db.scheduleDao().getAllSnapshot()
                val refs = db.scheduleWallpaperDao().getAllSnapshot()

                val resolver = context.contentResolver
                val out = resolver.openOutputStream(destination, "w")
                    ?: return@withContext BackupResult.Failure(
                        UiMessage(R.string.backup_error_cannot_write_file)
                    )

                ZipOutputStream(BufferedOutputStream(out)).use { zip ->
                    // manifest.json
                    val manifest = JSONObject().apply {
                        put("schemaVersion", SCHEMA_VERSION)
                        put("dbVersion", AppDatabase.DB_VERSION)
                        put("appVersionCode", BuildConfig.VERSION_CODE)
                        put("appVersionName", BuildConfig.VERSION_NAME)
                        put("createdAt", System.currentTimeMillis())
                    }
                    zip.putEntry(MANIFEST_ENTRY, manifest.toString().toByteArray(Charsets.UTF_8))

                    // data.json
                    val data = JSONObject().apply {
                        put("wallpapers", JSONArray().also { arr ->
                            wallpapers.forEach { arr.put(it.toJson()) }
                        })
                        put("schedules", JSONArray().also { arr ->
                            schedules.forEach { arr.put(it.toJson()) }
                        })
                        put("scheduleWallpapers", JSONArray().also { arr ->
                            refs.forEach { arr.put(it.toJson()) }
                        })
                    }
                    zip.putEntry(DATA_ENTRY, data.toString().toByteArray(Charsets.UTF_8))

                    // image files referenced by wallpapers (use the filenames so
                    // even legacy absolute-path records resolve correctly).
                    // クロップ後 JPG に加え、元画像(originalUri)も含める（3点保存）。
                    val seenFileNames = HashSet<String>()
                    val refsToBackup = buildList {
                        for (w in wallpapers) {
                            add(w.imageUri)
                            w.originalUri?.takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    }
                    for (ref in refsToBackup) {
                        val file = WallpaperStorage.resolveFile(context, ref)
                        if (!file.exists()) {
                            Log.w(TAG, "Backup: missing image file ref=$ref")
                            continue
                        }
                        if (!seenFileNames.add(file.name)) continue
                        zip.putNextEntry(ZipEntry(WALLPAPERS_DIR_PREFIX + file.name))
                        file.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }

                }
                BackupResult.Success(
                    wallpaperCount = wallpapers.size,
                    scheduleCount = schedules.size
                )
            } catch (e: Exception) {
                Log.e(TAG, "createBackup failed", e)
                val localized = e.localizedMessage
                BackupResult.Failure(
                    if (localized.isNullOrBlank()) UiMessage(R.string.backup_error_default)
                    else UiMessage(R.string.message_backup_failed, listOf(localized))
                )
            }
        }

    /**
     * Wipe and restore all app data from the backup at [source].
     *
     * Steps:
     *  1. Read manifest & validate schema/db version.
     *  2. Cancel every existing alarm.
     *  3. Clear DB tables and the wallpapers image directory.
     *  4. Extract image files from the zip into the wallpapers directory.
     *  5. Re-insert rows preserving their original ids.
     *  6. Reschedule alarms for all enabled schedules.
     */
    suspend fun restoreBackup(context: Context, source: Uri): RestoreResult =
        withContext(Dispatchers.IO) {
            val db = AppDatabase.getDatabase(context)
            try {
                val resolver = context.contentResolver

                // Pass 1: read manifest + data.json + collect image entries
                // Two-pass approach: ZipInputStream is forward-only and we want
                // to validate manifest before applying any destructive change.
                var manifest: JSONObject? = null
                var dataJson: JSONObject? = null
                val imageBytes = HashMap<String, ByteArray>()

                resolver.openInputStream(source)?.let { input ->
                    ZipInputStream(BufferedInputStream(input)).use { zip ->
                        var entry: ZipEntry? = zip.nextEntry
                        while (entry != null) {
                            when {
                                entry.name == MANIFEST_ENTRY -> {
                                    manifest = JSONObject(zip.readBytes().toString(Charsets.UTF_8))
                                }
                                entry.name == DATA_ENTRY -> {
                                    dataJson = JSONObject(zip.readBytes().toString(Charsets.UTF_8))
                                }
                                entry.name.startsWith(WALLPAPERS_DIR_PREFIX) && !entry.isDirectory -> {
                                    val name = entry.name.removePrefix(WALLPAPERS_DIR_PREFIX)
                                    if (name.isNotEmpty() && !name.contains('/')) {
                                        imageBytes[name] = zip.readBytes()
                                    }
                                }
                            }
                            zip.closeEntry()
                            entry = zip.nextEntry
                        }
                    }
                } ?: return@withContext RestoreResult.Failure(
                    UiMessage(R.string.backup_error_cannot_open_file)
                )

                val mf = manifest ?: return@withContext RestoreResult.Failure(
                    UiMessage(R.string.backup_error_invalid_no_manifest)
                )
                val data = dataJson ?: return@withContext RestoreResult.Failure(
                    UiMessage(R.string.backup_error_invalid_no_data)
                )

                val backupDbVersion = mf.optInt("dbVersion", -1)
                if (backupDbVersion <= 0) {
                    return@withContext RestoreResult.Failure(
                        UiMessage(R.string.backup_error_unknown_db_version)
                    )
                }
                if (backupDbVersion > AppDatabase.DB_VERSION) {
                    return@withContext RestoreResult.Failure(
                        UiMessage(R.string.backup_error_newer_version, listOf(backupDbVersion))
                    )
                }

                // Decode rows up front so we can fail before any destructive change.
                val wallpapers = data.optJSONArray("wallpapers")?.let { arr ->
                    List(arr.length()) { Wallpaper.fromJson(arr.getJSONObject(it)) }
                } ?: emptyList()
                val schedules = data.optJSONArray("schedules")?.let { arr ->
                    List(arr.length()) { Schedule.fromJson(arr.getJSONObject(it)) }
                } ?: emptyList()
                val refs = data.optJSONArray("scheduleWallpapers")?.let { arr ->
                    List(arr.length()) { ScheduleWallpaper.fromJson(arr.getJSONObject(it)) }
                } ?: emptyList()

                // ------------------------------------------------------------
                // From here on we mutate the device state. Best-effort recovery
                // only: if extraction half-fails the user is left with an empty
                // app which is still launchable.
                // ------------------------------------------------------------

                // 1. Cancel existing alarms
                val existingSchedules = db.scheduleDao().getAllSnapshot()
                runCatching { WallpaperScheduler.cancelAll(context, existingSchedules) }
                    .onFailure { Log.w(TAG, "cancelAll failed", it) }

                // 2. Wipe DB rows. Order respects FK constraints
                //    (schedule_wallpapers references both schedules and wallpapers).
                db.scheduleWallpaperDao().deleteAll()
                db.scheduleDao().deleteAll()
                db.wallpaperDao().deleteAll()

                // 3. Wipe wallpaper image dir
                val dir = WallpaperStorage.dir(context)
                if (dir.exists()) {
                    dir.listFiles()?.forEach { runCatching { it.delete() } }
                }
                if (!dir.exists()) dir.mkdirs()

                // 4. Restore image files
                for ((name, bytes) in imageBytes) {
                    val target = WallpaperStorage.resolveFile(context, name)
                    target.outputStream().use { it.write(bytes) }
                }

                // 5. Restore rows preserving ids
                wallpapers.forEach { db.wallpaperDao().insertWithId(it) }
                schedules.forEach { db.scheduleDao().insertWithId(it) }
                if (refs.isNotEmpty()) db.scheduleWallpaperDao().upsertAll(refs)

                // 6. Reschedule alarms for any restored enabled schedules and
                //    restart the screen-off service if a screen-off schedule was restored.
                runCatching {
                    WallpaperScheduler.rescheduleAll(context, db.scheduleDao().getEnabledSchedules())
                    ScreenWallpaperServiceController.sync(context)
                }.onFailure { Log.w(TAG, "rescheduleAll / service sync failed", it) }

                RestoreResult.Success(
                    wallpaperCount = wallpapers.size,
                    scheduleCount = schedules.size
                )
            } catch (e: Exception) {
                Log.e(TAG, "restoreBackup failed", e)
                val localized = e.localizedMessage
                RestoreResult.Failure(
                    if (localized.isNullOrBlank()) UiMessage(R.string.restore_error_default)
                    else UiMessage(R.string.message_restore_failed, listOf(localized))
                )
            }
        }

    // ---------------- Internal helpers ----------------

    private fun ZipOutputStream.putEntry(name: String, bytes: ByteArray) {
        putNextEntry(ZipEntry(name))
        write(bytes)
        closeEntry()
    }

    private fun Wallpaper.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("imageUri", imageUri)
        put("originalUri", originalUri ?: JSONObject.NULL)
        put("cropData", cropData ?: JSONObject.NULL)
        put("focalX", focalX ?: JSONObject.NULL)
        put("focalY", focalY ?: JSONObject.NULL)
        put("createdAt", createdAt)
    }

    private fun Wallpaper.Companion.fromJson(o: JSONObject): Wallpaper = Wallpaper(
        id = o.getLong("id"),
        title = o.optString("title", ""),
        // Backups store only the relative file name (legacy absolute path
        // records were normalised to filename when written above).
        imageUri = o.optString("imageUri", ""),
        // originalUri / cropData は v4 で追加。古いバックアップには存在しないため
        // null 許容で読み込む（レガシー壁紙として扱う）。
        originalUri = if (o.isNull("originalUri")) null else o.optString("originalUri", "").ifBlank { null },
        cropData = if (o.isNull("cropData")) null else o.optString("cropData", "").ifBlank { null },
        // focalX / focalY は v5 で追加。存在しなければ null（起動時バックフィルが再計算）。
        focalX = if (o.isNull("focalX")) null else o.optDouble("focalX").toFloat(),
        focalY = if (o.isNull("focalY")) null else o.optDouble("focalY").toFloat(),
        createdAt = o.optLong("createdAt", System.currentTimeMillis())
    )


    private fun Schedule.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("hour", hour)
        put("minute", minute)
        put("daysOfWeek", daysOfWeek)
        put("wallpaperTarget", wallpaperTarget)
        put("triggerType", triggerType)
        put("isEnabled", isEnabled)
        put("lastWallpaperId", lastWallpaperId ?: JSONObject.NULL)
        put("createdAt", createdAt)
    }

    private fun Schedule.Companion.fromJson(o: JSONObject): Schedule = Schedule(
        id = o.getLong("id"),
        hour = o.getInt("hour"),
        minute = o.getInt("minute"),
        daysOfWeek = o.getInt("daysOfWeek"),
        wallpaperTarget = o.optInt("wallpaperTarget", 2),
        triggerType = o.optInt("triggerType", 0),
        isEnabled = o.optBoolean("isEnabled", true),
        lastWallpaperId = if (o.isNull("lastWallpaperId")) null else o.getLong("lastWallpaperId"),
        createdAt = o.optLong("createdAt", System.currentTimeMillis())
    )

    private fun ScheduleWallpaper.toJson(): JSONObject = JSONObject().apply {
        put("scheduleId", scheduleId)
        put("wallpaperId", wallpaperId)
        put("shownInCycle", shownInCycle)
    }

    private fun ScheduleWallpaper.Companion.fromJson(o: JSONObject): ScheduleWallpaper =
        ScheduleWallpaper(
            scheduleId = o.getLong("scheduleId"),
            wallpaperId = o.getLong("wallpaperId"),
            shownInCycle = o.optBoolean("shownInCycle", false)
        )
}

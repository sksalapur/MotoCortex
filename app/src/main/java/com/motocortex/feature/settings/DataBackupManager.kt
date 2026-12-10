package com.motocortex.feature.settings

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.util.Xml
import androidx.core.content.FileProvider
import androidx.core.content.edit
import com.motocortex.BuildConfig
import com.motocortex.data.local.MotoCortexDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class BackupExportResult(
    val fileName: String,
    val displayLocation: String,
    val cacheZipFile: File,
    val entryCount: Int
)

data class BackupImportSummary(
    val dbRestored: Boolean,
    val prefFilesRestored: List<String>,
    val profileCount: Int,
    val tripCount: Int,
    val serviceCount: Int,
    val perfRunCount: Int,
    val fuelLogCount: Int = 0,
    val calibratedDteKm: Int? = null,
    val remainingFuelL: Double? = null
)

/**
 * Full-state local ZIP backup and restore utility.
 *
 * Packages both the Room SQLite database (bike profiles, TPS bounds, gear ratios JSON,
 * VE factor, odometer, voltage offset, trips, GPS telemetry samples, fuel logs, DTC history,
 * performance runs, service records) AND all app `shared_prefs/` XML files (`cockpit_prefs.xml`
 * visuals/HUD settings and `sensor_calibration.xml` mount IMU + daily peaks) into a single
 * `.zip` archive, and restores cleanly from any user-selected `.zip` via Android's File Picker.
 */
object DataBackupManager {
    private const val TAG = "DataBackupManager"
    private const val DB_NAME = MotoCortexDatabase.DATABASE_NAME
    private const val MANIFEST_ENTRY = "backup_manifest.json"
    private const val SQLITE_HEADER = "SQLite format 3\u0000"

    suspend fun exportFullBackupZip(
        context: Context,
        database: MotoCortexDatabase? = null
    ): Result<BackupExportResult> = withContext(Dispatchers.IO) {
        try {
            // Flush all pending WAL transactions cleanly into the main .db file before archiving
            try {
                database?.openHelper?.writableDatabase?.query("PRAGMA wal_checkpoint(TRUNCATE)")?.use { cursor ->
                    cursor.moveToFirst()
                }
            } catch (e: Exception) {
                Log.w(TAG, "WAL checkpoint before export skipped: ${e.message}")
            }

            val dbFile = context.getDatabasePath(DB_NAME)
            if (!dbFile.exists()) {
                return@withContext Result.failure(IllegalStateException("Database file not found"))
            }
            val dbDir = dbFile.parentFile ?: context.filesDir
            val sharedPrefsDir = File(context.applicationInfo.dataDir, "shared_prefs")

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val zipFileName = "MotoCortex_Backup_$timestamp.zip"
            val cacheBackupDir = File(context.cacheDir, "backups").apply { mkdirs() }
            // Keep cache tidy (latest backup + recent ones)
            cacheBackupDir.listFiles()?.forEach { old ->
                if (old.isFile && old.name != zipFileName) old.delete()
            }
            val cacheZipFile = File(cacheBackupDir, zipFileName)

            val entryCount = createFullBackupArchive(
                dbDir = dbDir,
                dbName = DB_NAME,
                sharedPrefsDir = sharedPrefsDir,
                outputZipFile = cacheZipFile,
                appVersion = BuildConfig.VERSION_NAME
            )

            val displayLocation = writeZipToPublicDownloads(context, cacheZipFile, zipFileName)
            Result.success(
                BackupExportResult(
                    fileName = zipFileName,
                    displayLocation = displayLocation,
                    cacheZipFile = cacheZipFile,
                    entryCount = entryCount
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Full ZIP export failed", e)
            Result.failure(e)
        }
    }

    suspend fun importFullBackupFromUri(
        context: Context,
        uri: Uri,
        database: MotoCortexDatabase? = null,
        onPrefsRestored: () -> Unit = {}
    ): Result<BackupImportSummary> = withContext(Dispatchers.IO) {
        val stageDir = File(context.cacheDir, "restore_stage_${System.currentTimeMillis()}")
        try {
            stageDir.mkdirs()
            val input = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(IllegalArgumentException("Unable to open selected backup file"))

            input.use { stream ->
                extractValidatedZip(stream, stageDir)
            }

            // Locate database (supports standard databases/motocortex.db or flat motocortex.db)
            val stagedDb = File(stageDir, "databases/$DB_NAME").takeIf { it.exists() }
                ?: File(stageDir, DB_NAME).takeIf { it.exists() }
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Invalid backup ZIP: $DB_NAME not found inside archive")
                )

            if (!hasValidSqliteHeader(stagedDb)) {
                return@withContext Result.failure(
                    IllegalArgumentException("Selected file does not contain a valid SQLite database")
                )
            }

            val stagedWal = File(stagedDb.parentFile, "$DB_NAME-wal").takeIf { it.exists() && it.length() > 0L }
            val stagedShm = File(stagedDb.parentFile, "$DB_NAME-shm").takeIf { it.exists() && it.length() > 0L }

            // Validate MotoCortex tables & summarize restored counts + DTE calibration before mutating live data
            val inspection = inspectDatabaseSummary(stagedDb)

            // Locate all preference XML files (`shared_prefs/*.xml` or root `*.xml`)
            val stagedPrefFiles = collectStagedPrefFiles(stageDir)
            val restoredPrefNames = mutableListOf<String>()

            // 1. Restore SharedPreferences into both in-memory Android SharedPreferences & XML files
            stagedPrefFiles.forEach { xmlFile ->
                val prefName = xmlFile.nameWithoutExtension
                applyXmlToSharedPreferences(context, prefName, xmlFile)
                restoredPrefNames += xmlFile.name
            }
            withContext(Dispatchers.Main) {
                onPrefsRestored()
            }

            // 2. Close active Room handle so replacing DB/WAL/SHM cannot corrupt live pool
            try {
                if (database != null && database.isOpen) {
                    database.close()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error closing Room database prior to restore: ${e.message}")
            }

            val destDb = context.getDatabasePath(DB_NAME)
            destDb.parentFile?.mkdirs()
            val destWal = File(destDb.path + "-wal")
            val destShm = File(destDb.path + "-shm")

            stagedDb.copyTo(destDb, overwrite = true)
            if (stagedWal != null && stagedShm != null) {
                stagedWal.copyTo(destWal, overwrite = true)
                stagedShm.copyTo(destShm, overwrite = true)
            } else {
                if (destWal.exists()) destWal.delete()
                if (destShm.exists()) destShm.delete()
            }

            Result.success(
                BackupImportSummary(
                    dbRestored = true,
                    prefFilesRestored = restoredPrefNames,
                    profileCount = inspection.profileCount,
                    tripCount = inspection.tripCount,
                    serviceCount = inspection.serviceCount,
                    perfRunCount = inspection.perfRunCount,
                    fuelLogCount = inspection.fuelLogCount,
                    calibratedDteKm = inspection.calibratedDteKm,
                    remainingFuelL = inspection.remainingFuelL
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Full ZIP import failed", e)
            Result.failure(e)
        } finally {
            stageDir.deleteRecursively()
        }
    }

    fun buildShareZipIntent(context: Context, cacheZipFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            cacheZipFile
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "MotoCortex Full Backup (${cacheZipFile.name})")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun relaunchApp(context: Context) {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        val component = launchIntent.component ?: return
        val restartIntent = Intent.makeRestartActivityTask(component)
        restartIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(restartIntent)
        Runtime.getRuntime().exit(0)
    }

    internal fun createFullBackupArchive(
        dbDir: File,
        dbName: String,
        sharedPrefsDir: File,
        outputZipFile: File,
        appVersion: String
    ): Int {
        outputZipFile.parentFile?.mkdirs()
        val dbFiles = listOfNotNull(
            File(dbDir, dbName).takeIf { it.exists() },
            File(dbDir, "$dbName-wal").takeIf { it.exists() && it.length() > 0L },
            File(dbDir, "$dbName-shm").takeIf { it.exists() && it.length() > 0L }
        )
        require(dbFiles.any { it.name == dbName }) { "Primary SQLite file $dbName missing" }

        val prefFiles = sharedPrefsDir
            .listFiles { f -> f.isFile && f.extension.equals("xml", ignoreCase = true) }
            ?.sortedBy { it.name }
            .orEmpty()

        val dbInspection = try {
            val primaryDb = File(dbDir, dbName)
            if (hasValidSqliteHeader(primaryDb)) inspectDatabaseSummary(primaryDb) else null
        } catch (_: Exception) {
            null
        }
        val cockpitPrefsMap = try {
            val cockpitXml = prefFiles.firstOrNull { it.name == "cockpit_prefs.xml" }
            if (cockpitXml != null) {
                FileInputStream(cockpitXml).use { parseSharedPrefsXmlToMap(it) }
            } else null
        } catch (_: Exception) {
            null
        }
        val cockpitMapMode = cockpitPrefsMap?.get("route_map_mode") as? String
        val autoMetricsPref = cockpitPrefsMap?.get("auto_app_metrics") as? String
        val widgetMetricsPref = cockpitPrefsMap?.get("widget_metrics") as? String

        val manifestJson = JSONObject().apply {
            put("format", "motocortex-backup-v2")
            put("dbVersion", 2)
            put("appVersion", appVersion)
            put("createdAtMs", System.currentTimeMillis())
            put("includesDteCalibration", true)
            put("includesFuelLogs", true)
            put("includesRouteViewerPreference", true)
            put("includesAutoWidgetPreferences", true)
            put(
                "schemaFeatures",
                JSONArray(
                    listOf(
                        "bike_profiles",
                        "dte_range_calibration",
                        "fuel_logs",
                        "gear_ratios",
                        "tps_bounds",
                        "mount_imu",
                        "hud_visuals",
                        "route_map_preference",
                        "auto_app_metrics",
                        "widget_metrics",
                        "service_records",
                        "performance_runs",
                        "dtc_history"
                    )
                )
            )
            if (cockpitMapMode != null) {
                put("routeMapMode", cockpitMapMode)
            }
            if (autoMetricsPref != null) {
                put("autoAppMetrics", autoMetricsPref)
            }
            if (widgetMetricsPref != null) {
                put("widgetMetrics", widgetMetricsPref)
            }
            if (dbInspection != null) {
                put("profileCount", dbInspection.profileCount)
                put("tripCount", dbInspection.tripCount)
                put("fuelLogCount", dbInspection.fuelLogCount)
                put(
                    "activeFuelCalibration",
                    JSONObject().apply {
                        dbInspection.activeBikeName?.let { put("bikeName", it) }
                        dbInspection.tankCapacityL?.let { put("fuelTankCapacityL", it) }
                        dbInspection.remainingFuelL?.let { put("remainingFuelL", it) }
                        dbInspection.baselineMileageKmL?.let { put("baselineMileageKmL", it) }
                        dbInspection.calibratedDteKm?.let { put("estimatedDteKm", it) }
                        dbInspection.veCorrectionFactor?.let { put("veCorrectionFactor", it) }
                        dbInspection.currentOdometerKm?.let { put("currentOdometerKm", it) }
                    }
                )
            }
            put("databaseFiles", JSONArray(dbFiles.map { "databases/${it.name}" }))
            put("prefFiles", JSONArray(prefFiles.map { "shared_prefs/${it.name}" }))
        }.toString(2)

        var count = 0
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outputZipFile))).use { zos ->
            zos.putNextEntry(ZipEntry(MANIFEST_ENTRY))
            zos.write(manifestJson.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            count++

            dbFiles.forEach { file ->
                addFileToZip(zos, "databases/${file.name}", file)
                count++
            }
            prefFiles.forEach { file ->
                addFileToZip(zos, "shared_prefs/${file.name}", file)
                count++
            }
        }
        return count
    }

    internal fun extractValidatedZip(zipStream: InputStream, targetDir: File) {
        val targetCanonical = targetDir.canonicalPath
        var entryCount = 0
        ZipInputStream(BufferedInputStream(zipStream)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryCount++
                val normalized = entry.name.replace('\\', '/').trimStart('/')
                if (normalized.isNotEmpty()) {
                    val outFile = File(targetDir, normalized)
                    val outCanonical = outFile.canonicalPath
                    if (!outCanonical.startsWith(targetCanonical + File.separator)) {
                        throw SecurityException("Blocked unsafe ZIP path: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { out ->
                            zis.copyTo(out)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        if (entryCount == 0) {
            throw IllegalArgumentException("Selected ZIP archive is empty or not a valid ZIP file")
        }
    }

    internal fun hasValidSqliteHeader(file: File): Boolean {
        if (!file.exists() || file.length() < 16L) return false
        val header = ByteArray(16)
        FileInputStream(file).use { fis ->
            if (fis.read(header) < 16) return false
        }
        return String(header, Charsets.US_ASCII) == SQLITE_HEADER
    }

    private data class DatabaseSummaryInspection(
        val profileCount: Int,
        val tripCount: Int,
        val serviceCount: Int,
        val perfRunCount: Int,
        val fuelLogCount: Int,
        val activeBikeName: String?,
        val tankCapacityL: Double?,
        val remainingFuelL: Double?,
        val baselineMileageKmL: Double?,
        val calibratedDteKm: Int?,
        val veCorrectionFactor: Double?,
        val currentOdometerKm: Double?
    )

    private fun inspectDatabaseSummary(dbFile: File): DatabaseSummaryInspection {
        val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        return try {
            val requiredTables = listOf("bike_profiles", "trip_summaries", "telemetry_samples")
            requiredTables.forEach { table ->
                db.rawQuery(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
                    arrayOf(table)
                ).use { c ->
                    if (!c.moveToFirst()) {
                        throw IllegalArgumentException("Backup database is missing required MotoCortex table '$table'")
                    }
                }
            }
            var bikeName: String? = null
            var tankCap: Double? = null
            var remFuel: Double? = null
            var baselineKmL: Double? = null
            var dteKm: Int? = null
            var veFactor: Double? = null
            var odoKm: Double? = null
            try {
                db.rawQuery(
                    "SELECT bikeName, fuelTankCapacityL, remainingFuelL, baselineMileageKmL, veCorrectionFactor, currentOdometerKm " +
                        "FROM bike_profiles WHERE isActive = 1 LIMIT 1",
                    null
                ).use { c ->
                    if (c.moveToFirst()) {
                        bikeName = c.getString(0)
                        tankCap = c.getDouble(1)
                        remFuel = c.getDouble(2)
                        baselineKmL = c.getDouble(3)
                        dteKm = ((remFuel ?: 0.0) * (baselineKmL ?: 0.0)).coerceAtLeast(0.0).toInt()
                        veFactor = c.getDouble(4)
                        odoKm = c.getDouble(5)
                    }
                }
            } catch (_: Exception) {
            }

            DatabaseSummaryInspection(
                profileCount = queryCount(db, "bike_profiles"),
                tripCount = queryCount(db, "trip_summaries"),
                serviceCount = queryCountSafe(db, "service_records"),
                perfRunCount = queryCountSafe(db, "performance_runs"),
                fuelLogCount = queryCountSafe(db, "fuel_logs"),
                activeBikeName = bikeName,
                tankCapacityL = tankCap,
                remainingFuelL = remFuel,
                baselineMileageKmL = baselineKmL,
                calibratedDteKm = dteKm,
                veCorrectionFactor = veFactor,
                currentOdometerKm = odoKm
            )
        } finally {
            db.close()
        }
    }

    private fun queryCount(db: SQLiteDatabase, table: String): Int {
        db.rawQuery("SELECT COUNT(*) FROM `$table`", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    private fun queryCountSafe(db: SQLiteDatabase, table: String): Int {
        return try {
            queryCount(db, table)
        } catch (_: Exception) {
            0
        }
    }

    private fun collectStagedPrefFiles(stageDir: File): List<File> {
        val nestedDir = File(stageDir, "shared_prefs")
        val nested = nestedDir.listFiles { f -> f.isFile && f.extension.equals("xml", true) }?.toList().orEmpty()
        if (nested.isNotEmpty()) return nested
        return stageDir.listFiles { f -> f.isFile && f.extension.equals("xml", true) }?.toList().orEmpty()
    }

    internal fun parseSharedPrefsXmlToMap(xmlInput: InputStream): Map<String, Any?> {
        val parser = Xml.newPullParser()
        parser.setInput(xmlInput, Charsets.UTF_8.name())
        val map = linkedMapOf<String, Any?>()
        var currentSetName: String? = null
        var currentSetValues: MutableSet<String>? = null

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name
                    val key = parser.getAttributeValue(null, "name")
                    val valueAttr = parser.getAttributeValue(null, "value")
                    when (tag) {
                        "string" -> {
                            val textVal = parser.nextText()
                            if (key != null) {
                                map[key] = textVal
                            } else {
                                currentSetValues?.add(textVal)
                            }
                        }
                        "boolean" -> if (key != null && valueAttr != null) map[key] = valueAttr.toBooleanStrictOrNull()
                        "int" -> if (key != null && valueAttr != null) map[key] = valueAttr.toIntOrNull()
                        "long" -> if (key != null && valueAttr != null) map[key] = valueAttr.toLongOrNull()
                        "float" -> if (key != null && valueAttr != null) map[key] = valueAttr.toFloatOrNull()
                        "set" -> if (key != null) {
                            currentSetName = key
                            currentSetValues = linkedSetOf()
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "set" && currentSetName != null && currentSetValues != null) {
                        map[currentSetName] = currentSetValues.toSet()
                        currentSetName = null
                        currentSetValues = null
                    }
                }
            }
            event = parser.next()
        }
        return map
    }

    private fun applyXmlToSharedPreferences(context: Context, prefName: String, xmlFile: File) {
        val parsed = FileInputStream(xmlFile).use { parseSharedPrefsXmlToMap(it) }
        context.getSharedPreferences(prefName, Context.MODE_PRIVATE).edit(commit = true) {
            clear()
            parsed.forEach { (key, value) ->
                when (value) {
                    is String -> putString(key, value)
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Float -> putFloat(key, value)
                    is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
                }
            }
        }
    }

    private fun writeZipToPublicDownloads(context: Context, cacheZipFile: File, fileName: String): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore Downloads insert failed")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(cacheZipFile).use { input ->
                        input.copyTo(out)
                    }
                } ?: throw IllegalStateException("Unable to open output stream for $fileName")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return "Downloads/$fileName"
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!downloadsDir.exists()) downloadsDir.mkdirs()
            val dest = File(downloadsDir, fileName)
            cacheZipFile.copyTo(dest, overwrite = true)
            return dest.absolutePath
        }
    }

    private fun addFileToZip(zos: ZipOutputStream, entryName: String, source: File) {
        zos.putNextEntry(ZipEntry(entryName))
        BufferedInputStream(FileInputStream(source)).use { input ->
            input.copyTo(zos)
        }
        zos.closeEntry()
    }
}

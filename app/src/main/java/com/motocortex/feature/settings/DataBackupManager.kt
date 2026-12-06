package com.motocortex.feature.settings

import android.content.Context
import android.os.Environment
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DataBackupManager {
    private const val TAG = "DataBackupManager"
    private const val DB_NAME = "motocortex.db"

    /**
     * Exports the Room database (and its WAL/SHM files) to the public Downloads folder.
     */
    suspend fun exportDatabase(context: Context): Result<String> = withContext(Dispatchers.IO) {
        try {
            val dbFile = context.getDatabasePath(DB_NAME)
            val walFile = File(dbFile.path + "-wal")
            val shmFile = File(dbFile.path + "-shm")

            if (!dbFile.exists()) {
                return@withContext Result.failure(Exception("Database file not found"))
            }

            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!downloadsDir.exists()) downloadsDir.mkdirs()

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val exportDir = File(downloadsDir, "MotoCortex_Backup_$timestamp")
            exportDir.mkdirs()

            val destDb = File(exportDir, DB_NAME)
            copyFile(dbFile, destDb)

            if (walFile.exists()) copyFile(walFile, File(exportDir, "$DB_NAME-wal"))
            if (shmFile.exists()) copyFile(shmFile, File(exportDir, "$DB_NAME-shm"))

            Result.success("Exported to: ${exportDir.absolutePath}")
        } catch (e: Exception) {
            Log.e(TAG, "Export failed", e)
            Result.failure(e)
        }
    }

    /**
     * Imports a database backup from a specified directory in the Downloads folder.
     * Note: App must be restarted after this for Room to pick up the new database.
     */
    suspend fun importDatabase(context: Context, backupDirName: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val backupDir = File(downloadsDir, backupDirName)
            
            if (!backupDir.exists() || !backupDir.isDirectory) {
                return@withContext Result.failure(Exception("Backup folder not found"))
            }

            val sourceDb = File(backupDir, DB_NAME)
            if (!sourceDb.exists()) {
                return@withContext Result.failure(Exception("Database file not found in backup"))
            }

            val destDb = context.getDatabasePath(DB_NAME)
            val destWal = File(destDb.path + "-wal")
            val destShm = File(destDb.path + "-shm")

            // Close Room database connections if possible, but since we are doing this live,
            // we will overwrite and require an app restart.
            copyFile(sourceDb, destDb)
            
            val sourceWal = File(backupDir, "$DB_NAME-wal")
            if (sourceWal.exists()) copyFile(sourceWal, destWal) else if (destWal.exists()) destWal.delete()
            
            val sourceShm = File(backupDir, "$DB_NAME-shm")
            if (sourceShm.exists()) copyFile(sourceShm, destShm) else if (destShm.exists()) destShm.delete()

            Result.success("Import successful. Please restart the app.")
        } catch (e: Exception) {
            Log.e(TAG, "Import failed", e)
            Result.failure(e)
        }
    }

    private fun copyFile(source: File, dest: File) {
        FileInputStream(source).use { inStream ->
            FileOutputStream(dest).use { outStream ->
                inStream.copyTo(outStream)
            }
        }
    }
}

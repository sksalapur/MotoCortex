package com.motocortex.data.local

import android.content.Context
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.motocortex.data.local.dao.BikeProfileDao
import com.motocortex.data.local.dao.DtcDao
import com.motocortex.data.local.dao.TelemetryDao
import com.motocortex.data.local.dao.TripDao
import com.motocortex.data.local.entity.BikeProfileEntity
import com.motocortex.data.local.entity.DtcEntity
import com.motocortex.data.local.entity.TelemetrySampleEntity
import com.motocortex.data.local.entity.TripSummaryEntity
import org.json.JSONArray

/**
 * Room database for MotoCortex.
 *
 * Contains 4 tables:
 * - [TripSummaryEntity] — aggregated ride statistics
 * - [TelemetrySampleEntity] — per-second telemetry samples
 * - [DtcEntity] — DTC trouble code lookup table (seeded from JSON)
 * - [BikeProfileEntity] — per-bike configuration profiles
 *
 * On first creation, the [DtcSeedCallback] populates the DTC table
 * from `assets/dtc_codes.json`.
 */
@Database(
    entities = [
        TripSummaryEntity::class,
        TelemetrySampleEntity::class,
        DtcEntity::class,
        BikeProfileEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class MotoCortexDatabase : RoomDatabase() {

    abstract fun tripDao(): TripDao
    abstract fun telemetryDao(): TelemetryDao
    abstract fun dtcDao(): DtcDao
    abstract fun bikeProfileDao(): BikeProfileDao

    companion object {
        const val DATABASE_NAME = "motocortex.db"
    }
}

/**
 * Room callback that seeds the DTC table from `assets/dtc_codes.json`
 * on first database creation.
 *
 * Uses raw SQL inserts via [SupportSQLiteDatabase] since DAOs are not
 * available during the callback lifecycle.
 */
class DtcSeedCallback(private val context: Context) : RoomDatabase.Callback() {

    companion object {
        private const val TAG = "DtcSeedCallback"
    }

    override fun onCreate(db: SupportSQLiteDatabase) {
        super.onCreate(db)
        try {
            val json = context.assets.open("dtc_codes.json")
                .bufferedReader()
                .use { it.readText() }

            val codes = JSONArray(json)
            var inserted = 0

            db.beginTransaction()
            try {
                for (i in 0 until codes.length()) {
                    val obj = codes.getJSONObject(i)
                    db.execSQL(
                        """
                        INSERT OR REPLACE INTO dtc_codes 
                        (code, category, shortDescription, longDescription, severity, suggestedAction) 
                        VALUES (?, ?, ?, ?, ?, ?)
                        """.trimIndent(),
                        arrayOf(
                            obj.getString("code"),
                            obj.getString("category"),
                            obj.getString("shortDescription"),
                            obj.getString("longDescription"),
                            obj.getString("severity"),
                            obj.getString("suggestedAction")
                        )
                    )
                    inserted++
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }

            Log.i(TAG, "Seeded $inserted DTC codes from dtc_codes.json")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to seed DTC codes: ${e.message}", e)
        }
    }
}

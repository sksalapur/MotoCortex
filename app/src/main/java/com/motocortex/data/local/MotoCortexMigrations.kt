package com.motocortex.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Explicit non-destructive Room migrations for MotoCortex.
 */
object MotoCortexMigrations {

    /**
     * Migrates MotoCortex schema from v1 to v2:
     * - Expands `bike_profiles` with TPS bounds, engine/rider physics specs,
     *   shift/redline/warm-up thresholds, VE factor, odometer, remaining fuel, baseline mileage.
     * - Expands `trip_summaries` with location names, peak power/torque/G, score breakdown JSON.
     * - Creates `fuel_logs`, `dtc_history`, `performance_runs`, and `service_records`.
     */
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // ── Expand bike_profiles ─────────────────────────────────
            db.execSQL("ALTER TABLE `bike_profiles` ADD COLUMN `tpsIdlePct` REAL NOT NULL DEFAULT 12.0")
            db.execSQL("ALTER TABLE `bike_profiles` ADD COLUMN `tpsWotPct` REAL NOT NULL DEFAULT 88.0")
            db.execSQL("ALTER TABLE `bike_profiles` ADD COLUMN `displacementCc` REAL NOT NULL DEFAULT 225.9")
            db.execSQL("ALTER TABLE `bike_profiles` ADD COLUMN `kerbWeightKg` REAL NOT NULL DEFAULT 160.0")
            db.execSQL("ALTER TABLE `bike_profiles` ADD COLUMN `riderWeightKg` REAL NOT NULL DEFAULT 70.0")
            db.execSQL("ALTER TABLE `bike_profiles` ADD COLUMN `redlineRpm` INTEGER NOT NULL DEFAULT 8500")
            db.execSQL("ALTER TABLE `bike_profiles` ADD COLUMN `shiftRpm` INTEGER NOT NULL DEFAULT 6000")
            db.execSQL("ALTER TABLE `bike_profiles` ADD COLUMN `warmUpTempC` REAL NOT NULL DEFAULT 60.0")
            db.execSQL("ALTER TABLE `bike_profiles` ADD COLUMN `veCorrectionFactor` REAL NOT NULL DEFAULT 1.0")
            db.execSQL("ALTER TABLE `bike_profiles` ADD COLUMN `currentOdometerKm` REAL NOT NULL DEFAULT 0.0")
            db.execSQL("ALTER TABLE `bike_profiles` ADD COLUMN `remainingFuelL` REAL NOT NULL DEFAULT 14.0")
            db.execSQL("ALTER TABLE `bike_profiles` ADD COLUMN `baselineMileageKmL` REAL NOT NULL DEFAULT 40.0")

            // ── Expand trip_summaries ────────────────────────────────
            db.execSQL("ALTER TABLE `trip_summaries` ADD COLUMN `startLocationName` TEXT")
            db.execSQL("ALTER TABLE `trip_summaries` ADD COLUMN `endLocationName` TEXT")
            db.execSQL("ALTER TABLE `trip_summaries` ADD COLUMN `peakPowerKw` REAL NOT NULL DEFAULT 0.0")
            db.execSQL("ALTER TABLE `trip_summaries` ADD COLUMN `peakTorqueNm` REAL NOT NULL DEFAULT 0.0")
            db.execSQL("ALTER TABLE `trip_summaries` ADD COLUMN `maxBrakingG` REAL NOT NULL DEFAULT 0.0")
            db.execSQL("ALTER TABLE `trip_summaries` ADD COLUMN `maxLateralG` REAL NOT NULL DEFAULT 0.0")
            db.execSQL("ALTER TABLE `trip_summaries` ADD COLUMN `riderScoreBreakdownJson` TEXT NOT NULL DEFAULT '{}'")

            // ── Create fuel_logs ─────────────────────────────────────
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `fuel_logs` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `bikeProfileId` TEXT NOT NULL,
                    `timestampMs` INTEGER NOT NULL,
                    `odometerKm` REAL NOT NULL,
                    `litresAdded` REAL NOT NULL,
                    `isFullTank` INTEGER NOT NULL,
                    `costInr` REAL NOT NULL,
                    `computedMileageKmL` REAL
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_fuel_logs_bikeProfileId` ON `fuel_logs` (`bikeProfileId`)")

            // ── Create dtc_history ───────────────────────────────────
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `dtc_history` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `bikeProfileId` TEXT NOT NULL,
                    `code` TEXT NOT NULL,
                    `mode` TEXT NOT NULL,
                    `detectedAtMs` INTEGER NOT NULL,
                    `clearedAtMs` INTEGER,
                    `freezeFrameJson` TEXT,
                    `status` TEXT NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_dtc_history_bikeProfileId` ON `dtc_history` (`bikeProfileId`)")

            // ── Create performance_runs ──────────────────────────────
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `performance_runs` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `bikeProfileId` TEXT NOT NULL,
                    `timestampMs` INTEGER NOT NULL,
                    `runType` TEXT NOT NULL,
                    `timeSec` REAL NOT NULL,
                    `distanceMeters` REAL NOT NULL,
                    `peakSpeedKmh` REAL NOT NULL,
                    `peakRpm` INTEGER NOT NULL,
                    `peakPowerKw` REAL NOT NULL,
                    `peakTorqueNm` REAL NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_performance_runs_bikeProfileId` ON `performance_runs` (`bikeProfileId`)")

            // ── Create service_records ───────────────────────────────
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `service_records` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `bikeProfileId` TEXT NOT NULL,
                    `serviceDateMs` INTEGER NOT NULL,
                    `odometerKm` REAL NOT NULL,
                    `category` TEXT NOT NULL,
                    `notes` TEXT NOT NULL,
                    `costInr` REAL NOT NULL,
                    `nextDueKm` REAL,
                    `nextDueDateMs` INTEGER
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_service_records_bikeProfileId` ON `service_records` (`bikeProfileId`)")
        }
    }
}

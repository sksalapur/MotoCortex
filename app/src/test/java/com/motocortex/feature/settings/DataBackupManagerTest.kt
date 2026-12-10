package com.motocortex.feature.settings

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, application = Application::class)
class DataBackupManagerTest {

    @Test
    fun `full backup ZIP packages database, mount IMU & HUD prefs XML, and extracts safely`() {
        val tempRoot = Files.createTempDirectory("motocortex_backup_test").toFile()
        try {
            val dbDir = File(tempRoot, "databases").apply { mkdirs() }
            val prefsDir = File(tempRoot, "shared_prefs").apply { mkdirs() }
            val stageDir = File(tempRoot, "stage").apply { mkdirs() }

            val dbFile = File(dbDir, "motocortex.db")
            dbFile.writeBytes("SQLite format 3\u0000dummy-db-content".toByteArray(Charsets.US_ASCII))

            val cockpitXml = """
                <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
                <map>
                    <string name="hud_layout">apex</string>
                    <string name="hud_palette">racing_amber</string>
                    <string name="liquid_glass_mode">full</string>
                    <boolean name="power_unit_kw" value="true" />
                    <boolean name="external_imu_enabled" value="true" />
                </map>
            """.trimIndent()
            File(prefsDir, "cockpit_prefs.xml").writeText(cockpitXml)

            val imuXml = """
                <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
                <map>
                    <boolean name="is_calibrated" value="true" />
                    <float name="roll_offset_deg" value="-3.85" />
                    <float name="cal_up_z" value="0.997" />
                    <string name="daily_peaks_date">2026-12-08</string>
                </map>
            """.trimIndent()
            File(prefsDir, "sensor_calibration.xml").writeText(imuXml)

            val outZip = File(tempRoot, "MotoCortex_Backup_Test.zip")
            val entryCount = DataBackupManager.createFullBackupArchive(
                dbDir = dbDir,
                dbName = "motocortex.db",
                sharedPrefsDir = prefsDir,
                outputZipFile = outZip,
                appVersion = "2.0"
            )

            assertTrue(outZip.exists())
            assertEquals(4, entryCount) // manifest + motocortex.db + 2 shared_prefs XMLs

            ZipFile(outZip).use { zf ->
                assertTrue(zf.getEntry("backup_manifest.json") != null)
                assertTrue(zf.getEntry("databases/motocortex.db") != null)
                assertTrue(zf.getEntry("shared_prefs/cockpit_prefs.xml") != null)
                assertTrue(zf.getEntry("shared_prefs/sensor_calibration.xml") != null)
            }

            FileInputStream(outZip).use { fis ->
                DataBackupManager.extractValidatedZip(fis, stageDir)
            }
            val extractedDb = File(stageDir, "databases/motocortex.db")
            assertTrue(DataBackupManager.hasValidSqliteHeader(extractedDb))
            assertFalse(DataBackupManager.hasValidSqliteHeader(File(stageDir, "backup_manifest.json")))

            val parsedCockpit = FileInputStream(File(stageDir, "shared_prefs/cockpit_prefs.xml")).use {
                DataBackupManager.parseSharedPrefsXmlToMap(it)
            }
            assertEquals("apex", parsedCockpit["hud_layout"])
            assertEquals("racing_amber", parsedCockpit["hud_palette"])
            assertEquals(true, parsedCockpit["external_imu_enabled"])

            val parsedImu = FileInputStream(File(stageDir, "shared_prefs/sensor_calibration.xml")).use {
                DataBackupManager.parseSharedPrefsXmlToMap(it)
            }
            assertEquals(true, parsedImu["is_calibrated"])
            assertEquals(-3.85f, (parsedImu["roll_offset_deg"] as Float), 0.001f)
            assertEquals("2026-12-08", parsedImu["daily_peaks_date"])
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test(expected = SecurityException::class)
    fun `extractValidatedZip blocks zip-slip path traversal entries`() {
        val tempRoot = Files.createTempDirectory("motocortex_zipslip_test").toFile()
        try {
            val maliciousZip = File(tempRoot, "evil.zip")
            ZipOutputStream(maliciousZip.outputStream()).use { zos ->
                zos.putNextEntry(ZipEntry("../../evil.txt"))
                zos.write("bad".toByteArray())
                zos.closeEntry()
            }
            val stageDir = File(tempRoot, "stage").apply { mkdirs() }
            FileInputStream(maliciousZip).use { fis ->
                DataBackupManager.extractValidatedZip(fis, stageDir)
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `parseSharedPrefsXmlToMap handles string sets and typed scalars`() {
        val xml = """
            <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
            <map>
                <int name="count" value="5" />
                <long name="ts" value="1700000000000" />
                <set name="tags">
                    <string>ronin</string>
                    <string>obd</string>
                </set>
            </map>
        """.trimIndent()
        val parsed = DataBackupManager.parseSharedPrefsXmlToMap(
            ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8))
        )
        assertEquals(5, parsed["count"])
        assertEquals(1700000000000L, parsed["ts"])
        assertEquals(setOf("ronin", "obd"), parsed["tags"])
    }

    @Test
    fun `backup manifest includes DTE range calibration and route viewer mode attributes`() {
        val tempRoot = Files.createTempDirectory("motocortex_dte_backup_test").toFile()
        try {
            val dbDir = File(tempRoot, "databases").apply { mkdirs() }
            val prefsDir = File(tempRoot, "shared_prefs").apply { mkdirs() }
            val dbFile = File(dbDir, "motocortex.db")

            val db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
            db.execSQL(
                """
                CREATE TABLE bike_profiles (
                    profileId TEXT PRIMARY KEY,
                    bikeName TEXT,
                    fuelTankCapacityL REAL,
                    remainingFuelL REAL,
                    baselineMileageKmL REAL,
                    veCorrectionFactor REAL,
                    currentOdometerKm REAL,
                    isActive INTEGER
                )
                """.trimIndent()
            )
            db.execSQL("CREATE TABLE trip_summaries (tripId TEXT PRIMARY KEY)")
            db.execSQL("CREATE TABLE telemetry_samples (id INTEGER PRIMARY KEY)")
            db.execSQL("CREATE TABLE fuel_logs (id INTEGER PRIMARY KEY)")
            db.execSQL(
                "INSERT INTO bike_profiles VALUES ('p1', 'TVS Ronin 225', 14.0, 0.75, 40.0, 1.0, 17320.0, 1)"
            )
            db.execSQL("INSERT INTO fuel_logs VALUES (1)")
            db.close()

            File(prefsDir, "cockpit_prefs.xml").writeText(
                """
                <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
                <map>
                    <string name="route_map_mode">osm_map</string>
                    <string name="auto_app_metrics">speed,rpm_gear,coolant,dte_fuel</string>
                    <string name="widget_metrics">dte_fuel,coolant</string>
                </map>
                """.trimIndent()
            )

            val outZip = File(tempRoot, "dte_backup.zip")
            DataBackupManager.createFullBackupArchive(
                dbDir = dbDir,
                dbName = "motocortex.db",
                sharedPrefsDir = prefsDir,
                outputZipFile = outZip,
                appVersion = "2.0"
            )

            ZipFile(outZip).use { zf ->
                val manifestEntry = zf.getEntry("backup_manifest.json")!!
                val manifestJson = zf.getInputStream(manifestEntry).bufferedReader().use { it.readText() }
                val root = JSONObject(manifestJson)
                assertTrue(root.getBoolean("includesDteCalibration"))
                assertTrue(root.getBoolean("includesRouteViewerPreference"))
                assertTrue(root.getBoolean("includesAutoWidgetPreferences"))
                assertEquals("osm_map", root.getString("routeMapMode"))
                assertEquals("speed,rpm_gear,coolant,dte_fuel", root.getString("autoAppMetrics"))
                assertEquals("dte_fuel,coolant", root.getString("widgetMetrics"))
                assertEquals(1, root.getInt("fuelLogCount"))
                val cal = root.getJSONObject("activeFuelCalibration")
                assertEquals(0.75, cal.getDouble("remainingFuelL"), 1e-6)
                assertEquals(40.0, cal.getDouble("baselineMileageKmL"), 1e-6)
                assertEquals(30, cal.getInt("estimatedDteKm"))
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}

# MotoCortex Architecture Reference

> **Status:** Architectural baseline synced with `github.com/sksalapur/motocortex` (`main` @ `v0.0.1`) + merged local offline improvements (`versionCode = 1`, `versionName = "0.0.1"`).

---

## 1. Repository & Dependency Audit

### 1.1 Module Structure & Build Configuration
MotoCortex is a single-module, **100% offline** Android application (`:app`) built with Gradle Kotlin DSL (`gradle-wrapper` 8.11.1, AGP `8.10.1`, Kotlin `2.1.10`).

| Setting | Value | Source |
| :--- | :--- | :--- |
| Application ID / Namespace | `com.motocortex` | `app/build.gradle.kts` |
| `minSdk` | `26` (Android 8.0) | `app/build.gradle.kts` |
| `compileSdk` / `targetSdk` | `35` | `app/build.gradle.kts` |
| Java / Kotlin JVM Target | `17` | `app/build.gradle.kts` |
| Compose Compiler | `org.jetbrains.kotlin.plugin.compose` (`2.1.10`) | `gradle/libs.versions.toml` |
| Annotation Processing | `kapt` (`correctErrorTypes = true`) | `app/build.gradle.kts` |

### 1.2 Package Hierarchy (`app/src/main/java/com/motocortex`)

```text
com.motocortex
├── MainActivity.kt                       # Edge-to-edge, FLAG_KEEP_SCREEN_ON, HUD immersive mode helpers
├── app
│   ├── MotoCortexApp.kt                  # @HiltAndroidApp
│   ├── di
│   │   ├── AppModule.kt                  # Application Hilt module
│   │   └── DatabaseModule.kt             # Room DB + DtcSeedCallback + DAO bindings
│   └── navigation
│       ├── Routes.kt                     # Route string constants
│       └── MotoCortexNavHost.kt          # Compose NavHost + BottomBar + immersive mode toggle
├── core
│   ├── bluetooth
│   │   ├── AutoPairingReceiver.kt        # BroadcastReceiver for PIN 1234 / 0000
│   │   ├── BluetoothPermissionGate.kt    # Runtime permission gate Composable
│   │   ├── ConnectionState.kt            # Sealed connection lifecycle state
│   │   └── Elm327Service.kt              # Bluetooth Classic RFCOMM (+ channel 1 fallback), AT init, polling
│   ├── model
│   │   ├── AlertEvent.kt                 # AlertEvent + AlertType enum
│   │   └── TelemetryState.kt             # Live PID state + per-field timestamps
│   └── obd
│       ├── ObdCommand.kt                 # PID command descriptor + decoder lambda
│       ├── PidRegistry.kt                # 14 SAE J1979 / AT commands in 3 priority groups
│       └── ResponseParser.kt             # ELM327 response cleaner, validator, decoder
├── data
│   ├── local
│   │   ├── MotoCortexDatabase.kt         # Room DB (version 1) + DtcSeedCallback
│   │   ├── dao/                          # BikeProfileDao, DtcDao, TelemetryDao, TripDao
│   │   └── entity/                       # BikeProfileEntity, DtcEntity, TelemetrySampleEntity, TripSummaryEntity
│   └── repository
│       ├── BikeProfileRepository.kt      # Profile CRUD + 0100/0120/0140 PID discovery
│       ├── DiagnosticRepository.kt       # Mode 03 read, Mode 04 clear, local DTC lookup
│       ├── ExportManager.kt              # GPX / CSV / text summary export via FileProvider
│       └── TripRepository.kt             # Trip summary + telemetry sample Flow queries
├── domain
│   ├── alerts
│   │   ├── AlertCooldownManager.kt       # 5-min cooldown (CRITICAL/ADVISORY) & once/ride (INFO)
│   │   ├── AlertEngine.kt                # Rule evaluator emitting SharedFlow<AlertEvent>
│   │   └── AlertPriority.kt              # CRITICAL, ADVISORY, INFORMATIONAL
│   ├── metrics
│   │   ├── BatteryHealthAnalyzer.kt      # Cranking & charging voltage diagnostics
│   │   ├── ClutchSlipDetector.kt         # Throttle + RPM rate + gear ratio deviation detector
│   │   ├── DerivedMetricsEngine.kt       # TelemetryState + BikeProfileEntity -> DerivedMetrics + IgnitionState
│   │   ├── FuelEconomyCalculator.kt      # MAF-based flow, rolling km/L, trip avg, DTE
│   │   └── GearDetector.kt               # Speed/RPM ratio matcher -> GearState
│   └── trip
│       ├── RiderScoreCalculator.kt       # 0–100 aggression score (4x 0–25 dimensions)
│       ├── SensorFusionManager.kt        # Rotation vector + linear accel -> lean angle & braking G
│       ├── TripManager.kt                # 1 Hz trip recorder, FusedLocation GPS, OBD/GPS distance, auto-stop
│       └── TripRecordingService.kt       # Foreground service + PARTIAL_WAKE_LOCK for screen-off trips
├── feature
│   ├── diagnostics/                      # DiagnosticsViewModel + DiagnosticsScreen
│   ├── health/                           # EngineHealthViewModel + EngineHealthScreen (with range sliders)
│   ├── hud/                              # HudViewModel + HudScreen + AlertBanner
│   ├── profile/                          # ProfileSetupViewModel/Wizard + GearCalibrationViewModel/Screen
│   ├── settings/                         # Settings, DevicePicker, CalibrateMount, DataBackupManager
│   └── trip/                             # TripHistoryViewModel/Screen + PostRideSummaryViewModel/Screen
└── ui/theme/                             # Color.kt + Theme.kt (permanently dark Material 3)
```

### 1.3 Key Dependencies (`gradle/libs.versions.toml`)
- **UI & Navigation:** Jetpack Compose BOM `2025.05.01` (`ui`, `ui-graphics`, `ui-tooling-preview`, `material3`), `navigation-compose:2.9.0`, `activity-compose:1.10.1`.
- **DI:** Hilt `2.56.2`, `hilt-navigation-compose:1.2.0`.
- **Persistence:** Room `2.7.1` (`room-runtime`, `room-ktx`, `room-compiler`); `android.content.SharedPreferences` (`"sensor_calibration"`); manual SQLite file backup via `DataBackupManager`. *(No DataStore, no Firebase, no WorkManager.)*
- **Concurrency:** Kotlin Coroutines / `StateFlow` / `SharedFlow`.
- **Sensors & Location:** Android `SensorManager` (`TYPE_ROTATION_VECTOR`, `TYPE_LINEAR_ACCELERATION`); Google Play Services Location `21.3.0` (`FusedLocationProviderClient`).
- **External Surfaces Not Present:** No `androidx.car.app` (Android Auto), no `androidx.glance` (widgets), no BLE library.

### 1.4 Manifest Declarations (`app/src/main/AndroidManifest.xml`)
- **Permissions:**
  - Legacy BT (API < 31): `BLUETOOTH`, `BLUETOOTH_ADMIN`
  - Android 12+ BT (API 31+): `BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN`
  - Location (GPS + legacy BT scan): `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`
  - Foreground & Notifications: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `WAKE_LOCK`, `POST_NOTIFICATIONS`
- **Components:**
  - `MainActivity`: `exported="true"`, `MAIN`/`LAUNCHER`, `Theme.MotoCortex`.
  - `TripRecordingService`: `foregroundServiceType="connectedDevice"`, `exported="false"`.
  - `AutoPairingReceiver`: `exported="true"`, `priority="1000"`, `android.bluetooth.device.action.PAIRING_REQUEST`.
  - `androidx.core.content.FileProvider`: authorities `${applicationId}.fileprovider`, exposes `cache/exports/` via `res/xml/file_paths.xml`.
- **Absent Declarations:** No `INTERNET` permission, no `CarAppService`, no `AppWidgetProvider`.

---

## 2. Subsystem Deep-Dive

### 2.1 Bluetooth & ELM327 OBD-II Pipeline

#### Transport, Fallback & Pairing
- **Transport:** Bluetooth Classic SPP/RFCOMM (`SPP_UUID = 00001101-0000-1000-8000-00805F9B34FB`) inside `@Singleton Elm327Service`. If `createRfcommSocketToServiceRecord(SPP_UUID).connect()` throws `IOException`, `Elm327Service` falls back via reflection to `createRfcommSocket(1)` (RFCOMM channel 1) to support cheap ELM327 clones that mis-advertise SDP UUIDs. There is no BLE GATT client.
- **Device Discovery:** `DevicePickerViewModel.getPairedDevices()` reads `BluetoothManager.adapter.bondedDevices` (filtering names containing `"OBD"` or `"ELM"` unless `showAll` is toggled). `BluetoothPermissionGate` gates `DevicePickerScreen`.
- **Auto-Pairing (`AutoPairingReceiver`):** Intercepts `ACTION_PAIRING_REQUEST` for `"OBD"` / `"ELM"` devices, attempts `"1234"` then `"0000"` via `device.setPin(...)` + `abortBroadcast()`, then falls back to the system PIN dialog on further attempts.

#### Connection Lifecycle & AT Initialization
`Elm327Service.connect(device)` runs on `serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)`:

```mermaid
stateDiagram-v2
    [*] --> Disconnected
    Disconnected --> Connecting: connect(device)
    Connecting --> Initializing: RFCOMM SPP or Channel 1 connected
    Connecting --> Error: IOException / Exception
    Initializing --> Live: ATZ -> ATE0 -> ATL0 -> ATH0 -> ATSP6/ATSP0
    Initializing --> Error: Exception
    Live --> Reconnecting: IOException in sendCommand()
    Reconnecting --> Live: RFCOMM + AT init succeeds (<= 5 attempts)
    Reconnecting --> Disconnected: 5 attempts exhausted (clears TelemetryState)
    Live --> Disconnected: disconnect() (clears TelemetryState)
    Error --> Connecting: connect(device)
```

During `initializeElm327()`, commands use `sendCommandDirect()`:
1. `ATZ` — resets adapter, waits `ATZ_DELAY_MS = 1000L`, extracts version with regex `(ELM327\s*v[\d.]+[a-zA-Z]?)`.
2. `ATE0` — echo off.
3. `ATL0` — linefeeds off.
4. `ATH0` — headers off.
5. `ATSP6` — forces ISO 15765-4 CAN (11-bit, 500 kbaud). If response contains `"?"`, falls back to `ATSP0`.

#### Serial Command Queue & Priority Polling Loop
- **Serial Discipline:** `sendCommand(command)` acquires `commandMutex = Mutex()` on `Dispatchers.IO`, writes `"$command\r"` (`US_ASCII`), flushes, and reads until `'>'`.
- **Polling Groups (`PidRegistry`):** `startPollingLoop()` runs while `isActive && connectionState.value is ConnectionState.Live`:
  - **Every cycle** (`hudGroup`, ~3 Hz latency-paced): `010C` (RPM), `010D` (Speed), `0105` (Coolant Temp), `0111` (Throttle Position).
  - **Every 3rd cycle** (`healthGroup`, `HEALTH_POLL_INTERVAL = 3`): `0104` (Engine Load), `010F` (IAT), `0106` (STFT Bank 1), `0107` (LTFT Bank 1).
  - **Every 10th cycle** (`slowGroup`, `SLOW_POLL_INTERVAL = 10`): `010B` (MAP), `0110` (MAF), `010E` (Timing Advance), `ATRV` (Adapter Battery Voltage).
  - **Additional registered PIDs** (not in default polling groups): `0114` (`O2_VOLTAGE`), `0103` (`FUEL_SYSTEM_STATUS`).

#### Response Framing, Error Recovery & Supported-PID Filtering
- `readResponse(stream)` loops under `withTimeoutOrNull(1500L)` until `'>'` (`ELM_PROMPT`) or EOF (`-1`), stripping `\r` and `\n`.
- `ResponseParser.parse()` checks `ERROR_PATTERNS` (`NO DATA`, `UNABLE TO CONNECT`, `BUS INIT`, `BUS ERROR`, `CAN ERROR`, `STOPPED`, `ERROR`, `?`), parses `ATRV` floats via `(\d+\.?\d*)`, or validates `"41" + pid` and decodes bytes `A`/`B`.
- **`NO DATA` Backoff:** Skips the failing PID for `NO_DATA_BACKOFF_CYCLES = 30` cycles.
- **Disconnect / Reconnection:** On `IOException`, `handleConnectionLoss()` cancels `pollingJob` and retries `1..MAX_RECONNECT_ATTEMPTS` (`5`) with exponential backoff (`1s, 2s, 4s, 8s, 16s`), using both SPP UUID and Channel 1 fallback. Last-known values remain in `_telemetryState` during `ConnectionState.Reconnecting`, and `_telemetryState` is reset to `TelemetryState()` on `disconnect()` or after all 5 attempts fail.
- **Supported-PID Filtering:** `BikeProfileRepository.discoverSupportedPids()` queries `0100`, `0120`, `0140` and stores supported `"01XX"` codes in `BikeProfileEntity.supportedPidsJson`. `DerivedMetricsEngine` updates `Elm327Service.setSupportedPids()`; empty set polls all PIDs, and `AT*` commands bypass the filter.

---

### 2.2 Telemetry Decoding & Calibration Engine

#### Raw PID Formulas (`PidRegistry`)
| Command | Metric | Bytes | Formula (`A`, `B` in `0..255`) |
| :--- | :--- | :---: | :--- |
| `010C` | Engine RPM | 2 | `((A * 256) + B) / 4.0` |
| `010D` | Vehicle Speed | 1 | `A.toDouble()` (km/h) |
| `0105` | Coolant Temp | 1 | `(A - 40).toDouble()` (°C) |
| `0111` | Throttle Position | 1 | `(A * 100) / 255.0` (%) |
| `0104` | Engine Load | 1 | `(A * 100) / 255.0` (%) |
| `010F` | Intake Air Temp | 1 | `(A - 40).toDouble()` (°C) |
| `0106` | STFT Bank 1 | 1 | `(A - 128) * 100.0 / 128.0` (%) |
| `0107` | LTFT Bank 1 | 1 | `(A - 128) * 100.0 / 128.0` (%) |
| `010B` | MAP | 1 | `A.toDouble()` (kPa) |
| `0110` | MAF | 2 | `((A * 256) + B) / 100.0` (g/s) |
| `010E` | Timing Advance | 1 | `(A / 2.0) - 64.0` (°) |
| `ATRV` | Battery Voltage | 0 | Regex `(\d+\.?\d*)` (V) |
| `0114` | O₂ Sensor Voltage | 1 | `A / 200.0` (V) |
| `0103` | Fuel System Status | 2 | `A.toDouble()` (bitmask raw) |

#### Throttle Position Sensor (TPS) Calibration
In `Elm327Service.updateTelemetryField("0111", ...)`, raw SAE J1979 throttle `(A * 100) / 255.0` is linearly normalized from TVS Ronin physical bounds (`12.0` idle → `88.0` WOT) to `0.0..100.0`:
```kotlin
val calibrated = ((value - 12.0) / (88.0 - 12.0) * 100.0).coerceIn(0.0, 100.0)
```

#### Gear Position Estimation & Calibration Wizard
1. **Wizard (`GearCalibrationViewModel`):** For each gear `1..totalGears`, `captureGear()` takes 9 samples over 3s (`333ms` interval) where `rpm > 500.0 && speedKmh > 3.0`, averaging `speedKmh / rpm` (requires `>= 3` samples). `computeGearRanges()` calculates midpoint boundaries `(r[i-1] + r[i]) / 2.0` and `(r[i] + r[i+1]) / 2.0` with outer bounds `ratio * 0.7` (gear 1 min) and `ratio * 1.3` (top gear max), saving JSON `{"1":[min,max],...}` via `BikeProfileRepository.updateGearRatios()`.
2. **Runtime (`GearDetector`):** `speedKmh < 3.0` or `rpm < 1.0` → `GearState.Neutral`; empty `gearRatios` or `null` inputs → `GearState.Uncalibrated`; `ratio = speedKmh / rpm` matched against `1..gearCount` → `GearState.Gear(n)`; unmatched → `GearState.BetweenGears`.

#### Ignition State, Fuel Economy, Battery Health, Clutch Slip & IMU
- **Ignition Detection (`DerivedMetricsEngine`):** `ConnectionState !is Live` → `UNKNOWN`; `rpm > 0` → `RUNNING`; `rpm == 0.0 && (coolantTempC == null || coolantTempC <= 40.0) && (engineLoadPct == null || engineLoadPct == 0.0)` → `OFF`; `rpm == 0.0` while warm/loaded → `RUNNING` (stalled, not key-off).
- **`FuelEconomyCalculator`:** `fuelFlowLhr = (mafGps * 3600.0) / (14.7 * 710.0)`, 15-sample rolling average (`(0.0, 200.0)`), `tripTotalFuelL`, `tripAverageKmL`, `dteKm`, and `isIdling` (`speed < 1.0`).
- **`BatteryHealthAnalyzer`:** Cranking test (`rpm < 100` → `> 800`, 3s window, `< 9.6V` critical, `< 10.5V` adequate) and charging test (`rpm >= 3000` for 5s, `< 13.0V` failure, `<= 14.5V` OK, `> 14.8V` overcharging).
- **`ClutchSlipDetector`:** Fires when `throttlePct > 40%`, `dRPM/dt > 500 RPM/s`, and `|actualRatio - expectedMid| / expectedMid > 15%` sustain for `>= 2000ms`.
- **`SensorFusionManager`:** Fuses `TYPE_ROTATION_VECTOR` and `TYPE_LINEAR_ACCELERATION` (`SENSOR_DELAY_GAME`). `calibrateMount()` averages 3s (`>= 10` samples) into `SharedPreferences("sensor_calibration")` (`roll_offset_deg`, `pitch_offset_deg`, `is_calibrated`). Computes `leanAngleDeg = rawRollDeg - rollOffsetDeg` and `brakingGForce`.

---

### 2.3 State Management & Persistence

#### ViewModels & Reactive State
- `HudViewModel`: `connectionState`, `telemetryState`, `derivedMetrics`, `alerts` (`SharedFlow`), `tripState`, `autoStopPrompt` (`SharedFlow`).
- `EngineHealthViewModel`: `telemetryState`, `derivedMetrics`.
- `DiagnosticsViewModel`: `connectionState`, `scanState`, `searchQuery`, `searchResults`, `clearState`.
- `DevicePickerViewModel`: `connectionState`, `showAll`.
- `SettingsViewModel`: `activeProfile`, `allProfiles`, `voltageOffset`, `backupStatus` (`exportData`, `importData`).
- `ProfileSetupViewModel`: `connectionState`, `currentStep` (1..5), `bikeName`, `tankCapacity`, `gearCount`, `discoveryState`, `createdProfileId`, `discoveredPids`.
- `GearCalibrationViewModel`: `connectionState`, `telemetryState`, `totalGears`, `currentGear`, `captureState`, `capturedRatios`, `gearRanges`, `isComplete`, `isSaved`.
- `CalibrateMountViewModel`: `rawAccel`, `calibrationState`, `isCalibrated`.
- `TripHistoryViewModel`: `trips`.
- `PostRideSummaryViewModel`: `tripId`, `summary`, `samples`.

#### Room Database (`MotoCortexDatabase`)
- **Database name:** `motocortex.db`, **version:** `1`, `exportSchema = false`, `.fallbackToDestructiveMigration(false)`.
- **Pre-population:** `DtcSeedCallback` seeds 51 DTCs from `assets/dtc_codes.json` on `onCreate`.

| Table | Entity | Primary Key | Key Columns & Relations |
| :--- | :--- | :--- | :--- |
| `bike_profiles` | `BikeProfileEntity` | `profileId: String` | `bikeName`, `fuelTankCapacityL`, `voltageOffsetV` (`0.3f`), `gearCount`, `gearRatiosJson`, `supportedPidsJson`, `isActive` |
| `trip_summaries` | `TripSummaryEntity` | `tripId: String` | `bikeProfileId`, `startTimestamp`, `endTimestamp`, `totalDistanceKm`, `averageSpeedKmh`, `maxSpeedKmh`, `totalFuelConsumedL`, `averageMileageKmL`, `maxLeanAngleDeg`, `riderAggressionScore`, `isSyncedToCloud` |
| `telemetry_samples` | `TelemetrySampleEntity` | `id: Long` (autoGen) | `tripId` (FK → `trip_summaries.tripId` `ON DELETE CASCADE`, indexed), `timestampMs`, `latitude`, `longitude`, `speedKmh`, `rpm`, `coolantTempC`, `throttlePct`, `engineLoadPct`, `instantFuelRateKmL`, `leanAngleDeg` |
| `dtc_codes` | `DtcEntity` | `code: String` | `category`, `shortDescription`, `longDescription`, `severity`, `suggestedAction` |

#### Trip Recording Lifecycle (`TripManager` + `TripRecordingService`)
- `startTrip()` inserts an initial `TripSummaryEntity`, starts `FusedLocationProviderClient` (1 Hz high accuracy), starts `SensorFusionManager`, starts `TripRecordingService` (foreground notification + 4-hour `PARTIAL_WAKE_LOCK`), runs 1 Hz sampling with 10-row batch inserts, and monitors auto-stop (`RPM < 50` → prompt at 60s, force stop at 180s).
- **Distance:** Integrates OBD speed (`(speed / 3600.0) * dtSec` for `dtSec in 0.0..5.0`) whenever `telemetry.speedKmh != null`, falling back to GPS Haversine (`distKm > 0.002`) only if OBD speed is unavailable.
- `stopTrip()` stops GPS, sensors, and `TripRecordingService`, computes `RiderScoreCalculator.calculateScore()`, updates `TripSummaryEntity`, emits `TripState.Ended(tripId)`, and resets to `Idle` after 500ms.
- **Local Backup:** `DataBackupManager` copies `motocortex.db` (`-wal`, `-shm`) to/from `Downloads/MotoCortex_Backup_<timestamp>`.

---

### 2.4 UI & External Surfaces

#### Navigation Graph (`Routes` & `MotoCortexNavHost`)
- **Start Destination:** `Routes.HUD` (`"hud"`).
- **Bottom Navigation Bar (`MotoCortexBottomNav`):** Visible on `HUD`, `DIAGNOSTICS`, `TRIP`, `SETTINGS`. Hidden on detail/wizard routes (`HEALTH`, `DEVICE_PICKER`, `PROFILE_SETUP`, `GEAR_CALIBRATION`, `CALIBRATE_MOUNT`, `POST_RIDE_SUMMARY`).
- **Immersive Mode:** `MotoCortexNavHost` calls `MainActivity.enterImmersiveMode()` on `Routes.HUD` and `exitImmersiveMode()` on all other routes.
- **HUD Controls:** `BottomInfoStrip` (Load, IAT, Gear) sits beside the Trip Start/Stop FAB (which guards against starting when `connectionState !is ConnectionState.Live`) and navigates to `EngineHealthScreen` on tap.
- **Theme (`ui/theme/`):** Permanently dark Material 3 (`#0A0A0A` background, `#1A1A1A` surface, `#00E5FF` primary cyan, RPM & coolant zone colors).
- **Exports (`ExportManager`):** GPX 1.1 (with `motocortex:*` extensions), CSV, and formatted text via `FileProvider`.
- **External Surfaces:** None (no Android Auto `CarAppService`, no Glance widgets).

---

### 2.5 Current Gaps & Technical Debt

1. **OBD-II Protocol & Discovery Gaps:**
   - `BikeProfileRepository.discoverSupportedPids()` queries only `0100`, `0120`, `0140` (no `0160`+ continuation check) and splits strictly on spaces.
   - Missing Mode `07` (pending DTCs), Mode `0A` (permanent DTCs), Mode `09` (VIN/Calibration ID), Mode `02` (freeze frame), `0101` (MIL/readiness), and Mode `22` (manufacturer PIDs); `DiagnosticRepository` Mode `03` assumes single-frame responses.
   - `ATSP6` fallback to `ATSP0` only triggers on `"?"`, not `UNABLE TO CONNECT` during Mode `01`. No BLE GATT support.
2. **Hardcoded Bike Constants & Unwired Fields:**
   - TPS bounds (`12.0`–`88.0`) are hardcoded for TVS Ronin in `Elm327Service.kt` rather than stored per `BikeProfileEntity`.
   - `DerivedMetricsEngine` calls `batteryAnalyzer.reset()` instead of applying `profile.voltageOffsetV` (remains `0.3f`).
   - `FuelEconomyCalculator` has no Speed-Density (MAP + IAT + RPM) fallback for bikes without MAF (`0110`).
   - `RiderScoreCalculator.DEFAULT_BASELINE_KML = 40.0` is hardcoded.
3. **Concurrency & Edge-Case Bugs:**
   - `TripManager.stopTrip()` emits `TripState.Ended(tripId)` concurrently with the async Room `TripSummaryEntity` update, risking a brief race when `PostRideSummaryScreen` opens; `startSampling()` flushes `sampleBuffer` outside a `NonCancellable` `finally` block.
   - `SensorFusionManager` computes `brakingGForce` along world Y (North) rather than vehicle longitudinal heading.
   - `DiagnosticsViewModel.updateSearch()` starts a new uncancelled collector per keystroke.
   - `BikeProfileRepository.updateGearRatios()` / `updateVoltageOffset()` no-op if `profileId != activeProfile.profileId`.
   - `PostRideSummaryScreen` computes `.average()` on empty `samples` (`NaN` if 0 samples).
   - `TripRecordingService` declares `foregroundServiceType="connectedDevice"` without `location` (for `FusedLocationProviderClient` background location on Android 14+).
4. **Missing Automated Tests:** No unit tests (`src/test`) or instrumentation tests (`src/androidTest`).

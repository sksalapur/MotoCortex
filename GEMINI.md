# GEMINI.md — MotoCortex Project Context & Invariants

## Project Overview
MotoCortex is a single-module, **100% offline** (`:app`, package `com.motocortex`, `minSdk = 26`, `targetSdk = 35`, JVM 17) Kotlin + Jetpack Compose motorcycle OBD-II telemetry HUD, diagnostics scanner, and trip logger. Primary reference platform: **TVS Ronin 225** (ISO 15765-4 CAN, 11-bit, 500 kbaud).

## Tech Stack & Core Subsystem Map
- **UI & Navigation:** Jetpack Compose (BOM `2025.05.01`), Material 3 permanently dark theme (`ui/theme/`), Navigation Compose (`app/navigation/Routes.kt`, `MotoCortexNavHost.kt`), per-route HUD immersive mode in `MainActivity.kt`.
- **DI & Async:** Hilt (`app/di/`), Kotlin Coroutines, `StateFlow`/`SharedFlow`. (No Firebase, no WorkManager, no cloud dependencies.)
- **Bluetooth & OBD-II (`core/bluetooth/`, `core/obd/`):**
  - `Elm327Service.kt`: Bluetooth Classic RFCOMM (`SPP_UUID` with reflection Channel 1 fallback), AT initialization, `Mutex`-serialized command queue, 3-tier priority polling loop, `NO DATA` backoff, bounded 5-attempt reconnect (`1s–16s`).
  - `ObdCommand.kt`, `PidRegistry.kt`, `ResponseParser.kt`: 14 Mode `01`/AT commands and response decoder.
  - `AutoPairingReceiver.kt`: PIN `1234` / `0000` broadcast handler; `BluetoothPermissionGate.kt`: runtime permission UI gate.
- **Domain Engine (`domain/metrics/`, `domain/alerts/`, `domain/trip/`):**
  - `DerivedMetricsEngine.kt`: Combines `TelemetryState` + active `BikeProfileEntity` into `DerivedMetrics` and `IgnitionState` (`OFF` requires `rpm == 0 && coolant <= 40°C && load == 0%`).
  - `GearDetector.kt`, `FuelEconomyCalculator.kt`, `BatteryHealthAnalyzer.kt`, `ClutchSlipDetector.kt`.
  - `AlertEngine.kt`, `AlertCooldownManager.kt`, `AlertPriority.kt`.
  - `TripManager.kt` (1 Hz Room sampling, OBD-speed distance with GPS Haversine fallback, `FusedLocationProviderClient` GPS, auto-stop), `TripRecordingService.kt` (foreground service + `PARTIAL_WAKE_LOCK`), `SensorFusionManager.kt` (IMU lean angle & mount calibration), `RiderScoreCalculator.kt`.
- **Persistence & Backup (`data/local/`, `data/repository/`, `feature/settings/`):**
  - `MotoCortexDatabase.kt` (`motocortex.db`, Room `version = 1`): `bike_profiles`, `trip_summaries`, `telemetry_samples`, `dtc_codes` (seeded from `app/src/main/assets/dtc_codes.json`).
  - `BikeProfileRepository.kt`, `DiagnosticRepository.kt`, `TripRepository.kt`, `ExportManager.kt` (GPX/CSV/Text via `FileProvider`), `DataBackupManager.kt` (local SQLite backup/restore to `Downloads/`).
  - `SensorFusionManager.kt` uses `SharedPreferences("sensor_calibration")` for mount roll/pitch offsets.

---

## Architectural Invariants (Do Not Break)

### 1. ELM327 Transport & Serial Discipline (`Elm327Service.kt`, `ResponseParser.kt`)
- **Single in-flight command:** All socket writes to the ELM327 adapter MUST go through `commandMutex` (or `sendCommandDirect()` exclusively during pre-polling `initializeElm327()`). Never issue concurrent socket writes or reads.
- **Framing, fallback & initialization order:** Preserve both `SPP_UUID` and the Channel 1 reflection fallback (`createRfcommSocket(1)`). Commands terminate with `\r` (`US_ASCII`), and `readResponse()` reads until `'>'` within `READ_TIMEOUT_MS` (`1500L`). Preserve the AT init sequence (`ATZ` + 1000ms delay → `ATE0` → `ATL0` → `ATH0` → `ATSP6` with `ATSP0` fallback).
- **Transient loss vs. disconnect state:** Retain `lastKnownValues` and `_telemetryState` during `ConnectionState.Reconnecting` (`1..5` attempts), and clear `_telemetryState = TelemetryState()` on explicit `disconnect()` or after all 5 reconnect attempts fail so stale readings never linger when disconnected.
- **Polling tier & backoff semantics:** Preserve priority polling (`hudGroup` every cycle, `healthGroup` every 3rd, `slowGroup` every 10th), `NO DATA` 30-cycle backoff, and `supportedPids` filtering (empty set = poll all; `"AT*"` bypasses filter).

### 2. TPS Min/Max Calibration Math (`Elm327Service.kt` + `PidRegistry.kt`)
- `PidRegistry.THROTTLE` (`0111`) decodes the raw SAE J1979 byte via `(a * 100) / 255.0`.
- `Elm327Service.updateTelemetryField("0111", ...)` normalizes raw throttle bounds (`12.0` idle → `88.0` WOT for TVS Ronin) to `0.0..100.0`:
  ```kotlin
  ((value - 12.0) / (88.0 - 12.0) * 100.0).coerceIn(0.0, 100.0)
  ```
- If generalizing TPS bounds per `BikeProfileEntity` in the future, default new/migrated profiles to `12.0` / `88.0` and keep this exact linear normalization + `coerceIn(0.0, 100.0)` formula. Never shift the raw PID decoder formula in `PidRegistry.THROTTLE`.

### 3. RPM-to-Speed Gear Calibration & Detection (`GearCalibrationViewModel.kt`, `GearDetector.kt`, `ClutchSlipDetector.kt`)
- **Ratio convention:** MotoCortex defines gear ratio consistently as **`speedKmh / rpm`** (NOT `rpm / speedKmh`). `GearCalibrationViewModel`, `GearDetector`, and `ClutchSlipDetector` all depend on this direction.
- **Calibration wizard math:** Samples `speed / rpm` where `rpm > 500.0 && speedKmh > 3.0`, computes midpoint boundaries between adjacent gears `(r[i-1] + r[i]) / 2.0` and `(r[i] + r[i+1]) / 2.0`, with outer bounds `ratio * 0.7` (gear 1 min) and `ratio * 1.3` (top gear max).
- **JSON persistence format:** `BikeProfileEntity.gearRatiosJson` MUST remain `{"1": [min, max], "2": [min, max], ...}` so `DerivedMetricsEngine.parseGearRatios()` and `GearDetector.loadCalibration()` remain compatible.
- **Standstill/Neutral guards:** `speedKmh < 3.0` or `rpm < 1.0` returns `GearState.Neutral`; empty `gearRatios` returns `GearState.Uncalibrated`; unmatched moving ratios return `GearState.BetweenGears`.

### 4. Room Database Schema (`MotoCortexDatabase.kt`, `entity/*`, `DatabaseModule.kt`)
- Current schema is **Room `version = 1`** with 4 tables: `bike_profiles`, `trip_summaries`, `telemetry_samples` (FK `tripId` → `trip_summaries.tripId` `ON DELETE CASCADE`, indexed on `tripId`), and `dtc_codes`.
- **No destructive schema changes:** Any new column or table MUST bump `version` and provide an explicit `Migration(n, n+1)` — do NOT rely on `fallbackToDestructiveMigration` to wipe user trip history, bike profiles, or gear calibrations.
- Preserve `DtcSeedCallback` seeding `dtc_codes` from `assets/dtc_codes.json` on `onCreate`, and preserve `motocortex.db` file/WAL/SHM compatibility with `DataBackupManager`.

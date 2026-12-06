# MotoCortex Overnight Revamp — Progress Ledger

Branch: `revamp/v2-autonomous`
Started: 2026-12-07

## Master Checklist

### Setup & Verification Harness
- [x] `gradle/libs.versions.toml`, `app/build.gradle.kts`: Added unit test stack (`junit`, `kotlinx-coroutines-test`, `room-testing`, `robolectric`, `androidx.test:core-ktx`, `org.json`) and Room `schemaLocation` export
- [x] Baseline unit test & `assembleDebug` verification

---

### PHASE 1: Core Bug Fixes, Room Migration (v1 -> v2) & Physics Engine
- [x] **1.1 OBD-II & Engine Protection Foundations**
  - [x] `ResponseParser.kt`: Handle UDS NRC `7F xx 78` (Response Pending) and generic `7F xx yy` NRCs without false `NO DATA` backoff
  - [x] `PidRegistry.kt` / `TelemetryState.kt`: Add `PID 0142` Control Module Voltage (`ecuVoltage`) for optional `ATRV` vs ECU voltage-drop cross-check
  - [x] `Elm327Service.kt`: Preserve all `GEMINI.md` invariants; expose configurable `setTpsBounds(idlePct, wotPct)` + `rawThrottlePct` telemetry field
  - [x] `DerivedMetricsEngine.kt`, `AlertEvent.kt`, `AlertEngine.kt`: Add `coldRevving` (`< warmUpTempC`), closed-throttle downshift `overRev`, and `engineLugging` detection + alerts
- [x] **1.2 Core Bug Fixes & Disconnect Gating**
  - [x] Gate HUD metrics cleanly on `ConnectionState.Live` / `Reconnecting`; reset `DerivedMetrics` on `Disconnected` (`--` for Speed, Coolant, km/L — never `Idling`, DTE, Gear — never `Gear: N`)
  - [x] Wire `profile.voltageOffsetV` in `DerivedMetricsEngine` & `BatteryHealthAnalyzer` (cranking + charging + displayed voltage)
  - [x] `AndroidManifest.xml` & `TripRecordingService.kt`: Add `FOREGROUND_SERVICE_LOCATION` & `connectedDevice|location`
  - [x] `TripManager.kt`: Fix `stopTrip()` race condition (`NonCancellable` flush, `cancelAndJoin`, await Room summary write before emitting `TripState.Ended`)
  - [x] `DiagnosticsViewModel.kt`: Replace leaked search collector with `flatMapLatest`
  - [x] `BikeProfileDao.kt` & `BikeProfileRepository.kt`: Fix `updateGearRatios()`/`updateVoltageOffset()` for non-active profiles via `getByIdOnce(profileId)`
  - [x] `PostRideSummaryScreen.kt`: Guard against empty sample list (`NaN`) and negative durations
- [x] **1.3 Body-Frame IMU & Daily Max Lean Tracker**
  - [x] `SensorFusionManager.kt`: Project longitudinal G & lateral G onto calibrated bike body chassis frame (road-horizontal forward/right) with gimbal-free lean angle & low-pass filter
  - [x] `DailyLeanTracker.kt`: Persist `maxLeftLeanTodayDeg`, `maxRightLeanTodayDeg`, `peakBrakingGToday`, `peakLateralGToday` keyed by `YYYY-MM-DD` with midnight auto-reset + manual reset
- [x] **1.4 Room Migration (`version = 1` -> `version = 2`)**
  - [x] Expand `BikeProfileEntity` (`tpsIdlePct`, `tpsWotPct`, `displacementCc`, `kerbWeightKg`, `riderWeightKg`, `redlineRpm`, `shiftRpm`, `warmUpTempC`, `veCorrectionFactor`, `currentOdometerKm`, `remainingFuelL`, `baselineMileageKmL`)
  - [x] Expand `TripSummaryEntity` (`startLocationName`, `endLocationName`, `peakPowerKw`, `peakTorqueNm`, `maxBrakingG`, `maxLateralG`, `riderScoreBreakdownJson`)
  - [x] Add `FuelLogEntity`, `DtcHistoryEntity`, `PerformanceRunEntity`, `ServiceRecordEntity` + DAOs + DI bindings
  - [x] Write explicit `MIGRATION_1_2` in `MotoCortexMigrations.kt`, wire in `DatabaseModule.kt` (no destructive fallback)
- [x] **1.5 Physics Calculators & Calibrations**
  - [x] `FuelEconomyCalculator.kt`: Speed-Density airflow fallback (`MAP`, `IAT`, `RPM`, `displacementCc`, VE table, `veCorrectionFactor`, STFT/LTFT trims), continuous `remainingFuelL` + `DTE`
  - [x] `PowerTorqueCalculator.kt`: Live kW, HP, Nm from fuel flow & load-dependent thermal efficiency with EMA smoothing
  - [x] Settings: TPS Calibration Wizard (Idle + WOT capture) & Log Refuel modal sheet (Full Tank / Partial + VE calibration)
- [x] **1.6 Phase 1 Unit Tests, Docs, Visual Audit & Checkpoint**
  - [x] Unit tests: `ResponseParserTest` (8), `Migration1To2Test` (1), `FuelEconomyCalculatorTest` (4), `PowerTorqueCalculatorTest` (4), `DailyLeanTrackerTest` (3), `EngineProtectionTest` (3) — **23/23 passed**
  - [x] Update `GEMINI.md` with Room v2 schema & invariants
  - [x] Build, install, capture screenshots (`phase1_hud.png`, `phase1_hud_disconnected.png`, `phase1_settings.png`, `phase1_health.png`), self-inspect UI, commit Phase 1

---

### PHASE 2: Motorsport OLED Cockpit Revamp, Themes & Overlays
- [ ] **2.1 Unified Motorsport Design System**
  - [ ] Palette tokens (`OledNight`, `RacingAmber`, `AvionicsCyan`, `DaylightHighContrast`), `tnum` typography styles, glass/carbon cards, hairline borders, vector icons
  - [ ] Polish navigation chrome, Settings, Device Picker, Engine Health, Diagnostics, Trips, Garage/Bike Profile screens
- [ ] **2.2 Global HUD Overlays & Cockpit Controls**
  - [ ] Cold-Engine Warm-Up Overlay (`< warmUpTempC`) with soft-rev guidance
  - [ ] Progressive Top-Edge Shift Light LED bar (`shiftRpm - 500` -> `shiftRpm` -> `redlineRpm`)
  - [ ] Toggleable G-Force Friction Circle + Live Max Lean Today pod
  - [ ] Optional speed-simplified RIDE mode toggle (`> 30 km/h`)
  - [ ] API 33+ AGSL `RuntimeShader` gauge bezel sheen driven by `SensorFusionManager` tilt + `Brush` fallback on API 26–32
- [ ] **2.3 4 Pluggable Compose Canvas HUD Themes (Portrait + Landscape)**
  - [ ] Theme 1: MotoCortex Neo (Segmented RPM bar + bold gear badge + polished telemetry grid)
  - [ ] Theme 2: Apex Tach (Supersport curved tach arc + giant centered gear/speed + side pods)
  - [ ] Theme 3: Fighter Cockpit (Avionics HUD frame + artificial horizon + kW/HP/Nm bars)
  - [ ] Theme 4: Track & G-Force Pro (Hero Friction Circle + Lean Wing Gauge + Max Lean L/R)
- [ ] **2.4 Phase 2 Visual Audit & Checkpoint**
  - [ ] Update `debug_demo_mode` & capture all 4 HUD themes (portrait + landscape), Daylight palette, Settings, Engine Health
  - [ ] Self-inspect every PNG, fix defects, commit `feat(phase-2): ...`

---

### PHASE 3: Deep Diagnostics + Performance Lab + Service Log + Trip Maps + Rider Score
- [ ] **3.1 Expanded DTC Database & Multi-Frame ISO-TP Diagnostics**
  - [ ] Expand `assets/dtc_codes.json` with rich P0/P1/P2/U0/C0/B0 explanations
  - [ ] Upgrade `DiagnosticRepository`: multi-frame ISO-TP + Modes `03`/`07`/`0A`/`02` freeze frame + persist to `dtc_history`
  - [ ] Redesign `DiagnosticsScreen` with Active vs. History tabs & expandable diagnosis cards
- [ ] **3.2 Performance Test Suite (`PerformanceLabScreen`)**
  - [ ] Temporary High-Speed Polling Mode in `Elm327Service` (`010D` + `010C` rapid loop) fused with 50 Hz accel
  - [ ] Arm-and-launch tests (`0_60`, `0_100`, `60_0_BRAKE`, `QUARTER_MILE`, `TOP_SPEED`) saved to `performance_runs`
- [ ] **3.3 Service & Maintenance Tracker (`ServiceLogScreen`)**
  - [ ] Automatic trip odometer increment + manual odometer sync + INR cost/interval progress bars
- [ ] **3.4 Trip Maps & Multi-Dimensional Rider Score**
  - [ ] Add `INTERNET` permission + OSM/MapLibre route polyline in `PostRideSummaryScreen` + offline Canvas fallback + `Geocoder` start/end names
  - [ ] Upgrade `RiderScoreCalculator` (4-dimension 0–100 rating) + Rider Rating & Trends view
- [ ] **3.5 Phase 3 Tests, Visual Audit & Checkpoint**
  - [ ] Unit tests (`IsoTpDtcParserTest`, `PerformanceCalculatorTest`, `RiderScoreCalculatorTest`)
  - [ ] Demo fixtures + screenshots (`Diagnostics`, `Trips`, `PostRideSummary`, `PerformanceLab`, `ServiceLog`, `RiderScore`), self-inspect, commit `feat(phase-3): ...`

---

### PHASE 4: `camellia` Remote IMU Bridge & Android Auto Surfaces
- [ ] **4.1 Remote Handlebar IMU UDP Bridge**
  - [ ] UDP listener on port `49155` in `SensorFusionManager` (JSON/binary packets, <500ms freshness fallback) + Settings toggle
  - [ ] Author `docs/CAMELLIA_IMU_PROTOCOL.md`
- [ ] **4.2 Android Auto (`CarAppService`) & Glance Split-Screen Widget**
  - [ ] Add `androidx.car.app:app` + `androidx.glance:glance-appwidget` dependencies & `automotive_app_desc.xml`
  - [ ] Build `MotoCortexCarWidget` (Glance) + `MotoCortexCarAppService` (`PaneTemplate` / `GridTemplate` + Trip controls)
- [ ] **4.3 Final Full Verification & Morning Report**
  - [ ] Run full `./gradlew testDebugUnitTest assembleDebug`, install final APK on device `CPH2723`
  - [ ] Capture `build_artifacts/screenshots/final_*.png` gallery, visually inspect every PNG
  - [ ] Finalize morning summary in `docs/OVERNIGHT_PROGRESS.md`, update `GEMINI.md`, commit `feat(phase-4): ...`

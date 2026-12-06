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
- [x] **2.1 Unified Motorsport Design System**
  - [x] Palette tokens (`OLED_CYAN`, `RACING_AMBER`, `AVIONICS_GREEN`, `DAYLIGHT`), `tnum` tabular styles, glass/carbon `CockpitCard`s, hairline borders, crisp `MotoIcons` vector set
  - [x] Polished navigation bar, Settings (`Cockpit & Garage`), Device Picker, Engine Health, Diagnostics, Trips, Profile Setup presets
- [x] **2.2 Global HUD Overlays & Cockpit Controls**
  - [x] Cold-Engine Warm-Up Overlay (`< warmUpTempC`) with `<4500 RPM` ceiling advice & cold-rev escalation
  - [x] Progressive 16-LED Top-Edge Shift Light bar (`shiftRpm - 500` -> `shiftRpm` -> `redlineRpm`)
  - [x] Toggleable G-Force Friction Circle + Live Max Lean Today pod with trail & reset
  - [x] Optional speed-simplified RIDE mode toggle (`> 30 km/h`)
  - [x] API 33+ AGSL `RuntimeShader` gauge bezel glass sheen driven by `SensorFusionManager` tilt + `Brush` fallback on API 26–32
- [x] **2.3 4 Pluggable Compose Canvas HUD Themes (Portrait + Landscape)**
  - [x] Theme 1: `NeoHudTheme` (Segmented RPM bar + bold gear badge + polished telemetry grid)
  - [x] Theme 2: `ApexTachHudTheme` (Supersport 240° curved tach arc + giant centered gear/speed + side pods)
  - [x] Theme 3: `FighterCockpitHudTheme` (Avionics HUD reticle + artificial horizon + kW/HP/Nm thrust bars)
  - [x] Theme 4: `TrackGForceHudTheme` (Hero Friction Circle + Lean Wing Gauge + Max Lean L/R + Peak Brake G)
- [x] **2.4 Phase 2 Visual Audit & Checkpoint**
  - [x] Captured & self-inspected all 4 themes in Portrait & Landscape, Daylight High-Contrast, Shift Light, Warm-Up, Settings, and Engine Health; fixed landscape density, switch contrast, and bezel sheen subtly
  - [x] Commit `feat(phase-2): motorsport OLED cockpit, 4 pluggable HUD themes, AGSL bezel & overlays`

---

### PHASE 3: Deep Diagnostics + Performance Lab + Service Log + Trip Maps + Rider Score
- [x] **3.1 Expanded DTC Database & Multi-Frame ISO-TP Diagnostics**
  - [x] Expand `assets/dtc_codes.json` to 185 SAE J2012 codes (P0/P1/P2/U0/C0/B0/B1 with rich descriptions & motorcycle checks)
  - [x] `IsoTpDtcParser.kt` & `DiagnosticRepository`: multi-frame ISO-TP (`0:`/`1:`/`2:` & CAN `10 XX`/`21..2F`) + Modes `03`/`07`/`0A`/`02` freeze frame + persist to `dtc_history`
  - [x] Redesign `DiagnosticsScreen` with Active vs. History tabs & expandable diagnosis + freeze-frame cards
- [x] **3.2 Performance Test Suite (`PerformanceLabScreen`)**
  - [x] Temporary High-Speed Polling Mode in `Elm327Service` (`010D` + `010C` rapid loop) fused with 50 Hz longitudinal accel in `PerformanceCalculator.kt`
  - [x] Arm-and-launch tests (`0_60`, `0_100`, `60_0_BRAKE`, `QUARTER_MILE`, `TOP_SPEED`) saved to `performance_runs` with PB tracking
- [x] **3.3 Service & Maintenance Tracker (`ServiceLogScreen`)**
  - [x] `ServiceRepository.kt` + `ServiceLogViewModel.kt` + `ServiceLogScreen.kt` with auto trip odo increment, manual odo sync, INR spend total & interval progress bars
- [x] **3.4 Trip Maps & Multi-Dimensional Rider Score**
  - [x] Add `INTERNET` permission + OSMDroid (`6.1.20`) route polyline in `PostRideSummaryScreen` + offline Canvas Speed Trace fallback + `LocationResolver` (`Geocoder`) start/end names
  - [x] Upgrade `RiderScoreCalculator` (4-dimension 0–100 rating) + `RiderScoreScreen` trends & coaching view
- [x] **3.5 Phase 3 Tests, Visual Audit & Checkpoint**
  - [x] Unit tests (`IsoTpDtcParserTest` 5, `PerformanceCalculatorTest` 4, `RiderScoreCalculatorTest` 3 — **35/35 total passed**)
  - [x] Demo fixtures (`DemoDataSeeder.kt`) + screenshots (`Diagnostics`, `Trips`, `PostRideSummary`, `PerformanceLab`, `ServiceLog`, `RiderScore`), visual audit & polish, committed Phase 3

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

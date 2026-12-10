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
- [x] **4.1 Remote Handlebar IMU UDP Bridge**
  - [x] `ExternalImuPacketParser.kt` & UDP listener on port `49155` in `SensorFusionManager` (JSON & `"MC"` v1 binary packets, <500ms local-sensor fallback) + Settings toggle & live packet readout
  - [x] Authored `docs/CAMELLIA_IMU_PROTOCOL.md` & `ExternalImuPacketParserTest` (3 unit tests)
- [x] **4.2 Android Auto (`CarAppService`) & Glance Split-Screen Widget**
  - [x] Added `androidx.car.app:app:1.4.0` + `androidx.glance:glance-appwidget:1.1.1` dependencies, `automotive_app_desc.xml`, `moto_widget_info.xml`, and `AndroidManifest.xml` declarations
  - [x] Implemented `MotoCortexCarAppService` (`IOT` category `PaneTemplate` + `GridTemplate` + Trip Start/Stop) and `MotoCortexCarWidget` / `WidgetUpdateBridge` (15s throttled DTE, km/L, Temp + Warm-Up badge, Gear, Max Lean Today, DTC status)
- [x] **4.3 Final Full Verification & Morning Report**
  - [x] Ran full `./gradlew testDebugUnitTest assembleDebug` (**38/38 unit tests across 10 suites passing**, 0 failures, 0 errors, 0 skipped) and installed final APK on attached `CPH2723` (`65cf97f4`)
  - [x] Captured & visually inspected complete `build_artifacts/screenshots/final_*.png` gallery (13 screens, zero crash logs)
  - [x] Updated `GEMINI.md` and `docs/OVERNIGHT_PROGRESS.md`, committed Phase 4

---

## Morning Summary & Physical Bike Verification Checklist

All 4 phases of the MotoCortex v2 overhaul are implemented, unit-tested (38/38 passing), installed on `CPH2723`, and visually audited across 13 screenshot captures in `build_artifacts/screenshots/final_*.png`.

### Phase Commit Checkpoints on `revamp/v2-autonomous`
1. **Phase 1 (`047fc72`)**: OBD UDS `7F xx 78` handling, `0142` ECU voltage, Speed-Density fuel fallback + Live Power/Torque, `coldRevving` / downshift `overRev` / `engineLugging`, disconnect gating, TPS calibration bounds, chassis-projected IMU + `DailyLeanTracker`, `TripManager` race fix, Room `v1 -> v2` migration + Fuel Log.
2. **Phase 2 (`d15c076`)**: 4 HUD layouts (`Neo`, `Apex Tach`, `Fighter Cockpit`, `Track & G-Force`) × 4 palettes (`OLED Cyan`, `Racing Amber`, `Avionics`, `Daylight`), 16-LED shift bar, cold-engine warm-up pill, G-Force friction pod, speed-simplified RIDE mode, API 33+ AGSL bezel sheen, portrait + landscape layouts.
3. **Phase 3 (`b80c5f9`)**: 185-code SAE J2012 catalog, `IsoTpDtcParser` (Modes `03`/`07`/`0A`/`02` freeze frame), persistent `dtc_history`, Performance Lab (`010D`+`010C` high-speed mode + 50 Hz accel), INR Service & Maintenance Tracker, OSMDroid + Canvas post-ride maps (`LocationResolver`), 4-axis `RiderScoreCalculator` + `RiderScoreScreen`.
4. **Phase 4 (`8db6fad`)**: `camellia` UDP `:49155` external IMU bridge + `docs/CAMELLIA_IMU_PROTOCOL.md`, Android Auto `MotoCortexCarAppService` (`IOT` Pane + Grid) & Jetpack Glance `MotoCortexCarWidget`.

---

## Phase 5 Progress (Autonomous Craft, Hardening & Verification)

- [x] **Sub-Phase 5A: Liquid Glass Visual Upgrade & GPU Audit**
  - [x] Built `ui/theme/LiquidGlass.kt`: API 33+ AGSL SDF rim refraction + chromatic dispersion (`LIQUID_GLASS_OVERLAY_AGSL` with interior fast path) + layout-cached `LiquidGlassBackdropPlate` (`RenderEffect` refraction + blur) + API 26–32 cached Fresnel `Brush` fallback + `LiquidGlassMode` (`FULL`/`LITE`/`OFF`) & RIDE mode auto-downgrade (`> 30 km/h`)
  - [x] Upgraded `BezelGlassEffect.kt` & `CockpitPrimitives.kt` (`CockpitCard`, `CockpitPillButton`) to zero-allocation cached shaders/brushes
  - [x] Replaced bottom bar with **Floating Liquid Glass Bottom Dock** pill in `MotoCortexNavHost.kt` (spring capsule selection, compact landscape bar)
  - [x] Updated HUD shell/themes, `SettingsScreen` (`Liquid Glass Effects` + frosted `ModalBottomSheet` Log Refuel), `CalibrateMountScreen`, `PerformanceLabScreen`, `RiderScoreScreen`, and `PostRideSummaryScreen` floating stat pill over OSMDroid map
  - [x] Fixed `phase5a_neo_land` & `phase5a_fighter_land` landscape spacing + `phase5a_trips` `SwipeToDismissBox` delete text bleed-through (`build_artifacts/screenshots/phase5a_*.png`)
  - [x] Verified live 60 Hz `dumpsys gfxinfo` across `neo`/`apex`/`fighter`/`track` on `CPH2723`: **99th GPU percentile = 4ms** across all 4 themes; actual janky frames `0.14%–0.97%` at 90 Hz display refresh
- [x] **Sub-Phase 5B: Lint Audit, Dead Code Cleanup, Compose Stability & R8 Hardening**
  - [x] Resolved both critical API < 33 `[NewApi]` Lint errors (`BezelGlassEffect.kt:70`, `LiquidGlass.kt:296` `ShaderBrush(RuntimeShader)` guarded by `SDK_INT >= TIRAMISU`)
  - [x] Eliminated all 87 `[DefaultLocale]` warnings (`Locale.US` across HUD, Health, Alerts, CalibrateMount, Settings, ExportManager GPX/CSV), fixed `[ObsoleteSdkInt]`, `[ConfigurationScreenWidthHeight]`, `[UseKtx]`, and `IntentCompat.getParcelableExtra`; converted all 11 JPEG-mislabeled launcher icons to genuine PNGs (**Lint dropped from 2 errors / 154 warnings → 0 errors / 41 warnings**)
  - [x] Hardened `SensorFusionManager` UDP socket shutdown (`activeUdpSocket?.close()`), `TripRecordingService` WakeLock safety, and annotated hot UI state/entity classes with `@Immutable` (`TelemetryState`, `DerivedMetrics`, `HudSnapshot`, `SensorData`, `DailyPeaks`, `CockpitUiConfig`, `CockpitColors`, Room entities, ViewModel UI models)
  - [x] Enabled `isMinifyEnabled = true` + `isShrinkResources = true` in `app/build.gradle.kts`, expanded `app/proguard-rules.pro` (Bluetooth RFCOMM/PIN reflection, Room v2, JSON models, Android Auto, Glance, OSMDroid), and verified `./gradlew lintDebug testDebugUnitTest assembleRelease` (`app-release-unsigned.apk` **3,459,985 bytes**, 0 R8 missing classes)
- [x] **Sub-Phase 5C: Expanded Unit Suite (65+), Live `camellia` UDP & Rotation/Nav Stress Test**
  - [x] Fixed real multi-sample cranking state-machine bug discovered in `BatteryHealthAnalyzer.kt` (`crankingInProgress` allows full 3s cranking capture across samples) and extracted pure `ChassisImuProjection` for unit testing
  - [x] Added 7 new unit test suites (`GearDetectorTest`, `ClutchSlipDetectorTest`, `BatteryHealthAnalyzerTest`, `AlertEngineAndCooldownTest`, `SensorFusionProjectionTest`, `ExportManagerTest`, `LiquidGlassFallbackTest`) — reaching **74/74 passing tests across 17 suites** (`skipped=0, failures=0, errors=0`)
  - [x] Executed live `camellia` UDP `:49155` Wi-Fi LAN verification on `CPH2723` (`10.255.74.48:49155`): JSON + `"MC"` v1 big-endian binary datagrams shifted live HUD readout to `LEAN 27.5° R` / `PEAK G 0.48g` (`final_v2_udp_hud_live.png`), and reverted to `Listening on UDP :49155 · Using phone IMU fallback until packets arrive` after 500 ms (`final_v2_udp_settings.png`)
  - [x] Completed full 20-route portrait + landscape stress capture (`build_artifacts/screenshots/final_v2_*.png`) with **0 fatal exceptions / errors** in `adb logcat -d -s AndroidRuntime:E MotoCortex:E`

---

## Phase 5 Morning Verification Report (`revamp/v2-autonomous`)

- **Commits on `revamp/v2-autonomous`:**
  - `c85b751` — `feat(phase-5a): AGSL liquid glass cockpit system, floating glass dock & GPU-verified polish`
  - `129c84c` — `chore(phase-5b): lint cleanup, compose stability optimization & R8 release hardening`
  - Phase 5C (`HEAD`) — `test(phase-5c): comprehensive unit suite, UDP IMU & on-device stress verification`
- **Automated Verification Evidence (Post-Final Edits):**
  - **Unit Tests:** `./gradlew testDebugUnitTest` -> **74/74 tests passing across 17 suites** (`0 failures`, `0 errors`, `0 skipped`)
  - **Android Lint:** `./gradlew lintDebug` -> **0 errors, 41 remaining warnings** (down from 2 errors / 154 warnings)
  - **R8 Release Verification:** `./gradlew assembleRelease` -> `BUILD SUCCESSFUL` with `isMinifyEnabled = true` + `isShrinkResources = true` (`app-release-unsigned.apk` **3,459,985 bytes**)
  - **60 Hz GPU Profiling (`dumpsys gfxinfo`, `CPH2723` 90 Hz display):** **99th GPU percentile = 4 ms** across `Neo`, `Apex`, `Fighter`, `Track`; actual janky frames `0.14%–0.97%` (`0–5` Missed Vsync across ~730 frames/theme)
  - **Visual Gallery (`build_artifacts/screenshots/final_v2_*.png`):** 22 captures (Portrait + Landscape HUD layouts, Daylight theme, Diagnostics, Trip History, OSMDroid Ride Summary, Performance Lab, Service Log, Rider Score, Engine Health, Settings, Calibrate Mount, Device Picker, Gear Calibration, Live UDP) visually audited clean with zero clipping or `logcat` errors.

### On-Bike Field Checks (TVS Ronin 225)
1. **ELM327 + Cold Start Check:** Key ON, start cold engine (< 60°C), verify warm-up banner displays live coolant progress (`<4500 RPM` ceiling) and `0111` Calibrated TPS reaches `0%` at idle and `100%` at WOT (fine-tune via **Settings → Calibrate TPS**).
2. **ECU vs. Adapter Voltage Drop:** Compare battery voltage vs. `0142` ECU voltage on **Engine Health** (`wiringVoltageDeltaV`), and tune `Harness Offset` slider if delta > 0.3V.
3. **High-Speed Performance Lab:** Arm `0–60 km/h` from standstill in an empty stretch and verify slow PIDs pause while `010D`+`010C` speed capture runs.
4. **Android Auto / Widget:** Connect to Android Auto DHU or head unit (`IOT` category) to test `PaneTemplate`/`GridTemplate` & `Start/Stop Trip`, and pin the MotoCortex Glance widget to your home/split screen.
5. **`camellia` UDP IMU Test:** Toggle **Remote IMU (`camellia` · UDP :49155)** in Settings and send sample UDP datagrams per `docs/CAMELLIA_IMU_PROTOCOL.md`; confirm fallback back to phone sensors occurs cleanly after 500 ms if stopped.

---

## BitChord / Kyant0 Liquid Glass Architecture Upgrade (`revamp/v2-autonomous`)

- [x] **Ported Backdrop Optical Engine (`com.motocortex.ui.theme.backdrop.*`):**
  - [x] Vendored `Kyant0/backdrop` v2.0.0 (`LayerBackdrop`, `LayerBackdropModifier`, `SnapshotBackdrop`, `DrawBackdropModifier`, `BackdropEffectScope`, `blur()`, `colorControls()`, 7-tap spectral chromatic dispersion `lens()`, `Highlight`/`HighlightModifier`/`HighlightStyle`, `Shadow`, `InnerShadow`, `RuntimeShaderCache`, `Shaders.kt`) with BitChord mobile resolution scaling (`0.33f` FULL / `0.25f` LITE) and single-pass `exportedBackdrop` reuse.
  - [x] Added `@RequiresApi(Build.VERSION_CODES.TIRAMISU)` safety on `RuntimeShaderCache.obtainRuntimeShader` so Android Lint enforces API 33 runtime shader guards cleanly across Compose callers.
- [x] **Liquid Glass Tiers & Selection Pill Physics (`LiquidGlass.kt`, `GlassSelectionPill.kt`):**
  - [x] Split true sampled backdrop refraction (`Modifier.liquidGlassBackdrop`) from capture-free specular bevel rims (`Modifier.liquidGlass`), preventing recursive parent-layer captures while keeping interior telemetry digits sharp.
  - [x] Ported `GlassPillMotion`, `PillSquashModel`, `pillPlacement`, `FlatSelectionPill`, and `GlassSelectionPill` (refracting `page` + `barGlass` + `tabRow` during lift/travel/horizontal drag across tabs).
  - [x] Added `isGlassSupported(sdkInt)` (API 31+ `RenderEffect`) and `isLensSupported(sdkInt)` (API 33+ AGSL `lens()`), expanding `LiquidGlassFallbackTest`.
- [x] **Real Scene Capture Integration:**
  - [x] `MotoCortexNavHost.kt`: Removed opaque bottom scrim and `Scaffold` bottom shrink; wrapped full-screen edge-to-edge `NavHost` content in `Modifier.layerBackdrop(appBackdrop)` with opaque `colors.canvas` floor, wired `LocalAppBackdrop` + `LocalBottomDockClearance`, and implemented full `GlassSelectionPill` + drag gesture on `MotoCortexBottomNav`.
  - [x] `HudScreen.kt`: Added subtle radial cockpit aura + `LocalBottomDockClearance` padding so HUD gauges and `BottomActionBar` never overlap the floating dock.
  - [x] `PostRideSummaryScreen.kt`, `PerformanceLabScreen.kt`, `RiderScoreScreen.kt`: Wired dedicated sibling `LayerBackdrop` sources behind floating/hero `LiquidGlassBox` / `LiquidGlassSurface` elements (`OsmRouteMap`/`GpsTraceCanvas` map pill and Chrono/Score ambient hero cards), and expanded bottom scroll clearances (`104.dp`) on `TripHistoryScreen`, `DiagnosticsScreen`, and `SettingsScreen`.
- [x] **Verified Post-Final Code Edit Checks:**
  - [x] Unit Tests (`./gradlew testDebugUnitTest --rerun-tasks`): **75/75 passing across 17 suites** (`0 failures`, `0 errors`, `0 skipped`).
  - [x] Android Lint (`./gradlew lintDebug`): **0 errors**, 41 warnings.
  - [x] Debug & R8 Release Builds (`./gradlew assembleDebug assembleRelease`): `BUILD SUCCESSFUL` (`app-debug.apk` **17,346,145 bytes**, `app-release-unsigned.apk` **3,476,369 bytes**).
  - [ ] Live On-Device Verification: Deferred — `adb devices -l` showed no attached device/emulator during this verification pass (`./scripts/adb_verify.sh` / APK install ready to run once `CPH2723` is reconnected).

---

## Full-State Backup, Categorized Settings, GPS Trace Fix & Camellia Migration (`revamp/v2-autonomous`)

- [x] **Root-Caused & Fixed Missing GPS Route Coordinates (`TripDao.kt`, `TripManager.kt`):**
  - [x] Identified exact failure in OnePlus ride data (`ddd68fce...`, 1.72 km, `startLocationName`/`endLocationName` populated but `0` rows left in `telemetry_samples`): `TripDao.insert()` previously used `OnConflictStrategy.REPLACE` (`DELETE` + `INSERT`), which fired `ON DELETE CASCADE` on `telemetry_samples` when `stopTrip()` saved the finalized trip summary.
  - [x] Replaced `@Insert(onConflict = OnConflictStrategy.REPLACE)` on `TripDao.insert()` with `@Upsert` + added `@Update`; synchronized `initialTripInsertJob.join()` before sample writes, started `TripRecordingService` prior to tracking, added cached `lastLocation` seed + native hardware `LocationManager.GPS_PROVIDER` fallback alongside `FusedLocationProviderClient` (`PRIORITY_HIGH_ACCURACY`, `setWaitForAccurateLocation(false)`), and added non-blocking `POST_NOTIFICATIONS` request on Android 13+ in `BluetoothPermissionGate`.
  - [x] Verified regression protection via `TripDaoCascadeRetentionTest`.
- [x] **Full-State `.zip` Backup & System File Picker Restore (`DataBackupManager.kt`, `SettingsViewModel.kt`, `file_paths.xml`):**
  - [x] Replaced 3-file folder export with single-archive `MotoCortex_Backup_yyyyMMdd_HHmmss.zip` saved via `MediaStore.Downloads` (API 29+) / `Downloads` + optional `Share ZIP` (`FileProvider`), checkpointing WAL via `PRAGMA wal_checkpoint(TRUNCATE)` and bundling `databases/motocortex.db` (all profiles, TPS bounds, gear ratios, VE/odo/harness offset, trips, GPS samples, fuel logs, DTC history, performance runs, service logs) + `shared_prefs/*.xml` (`cockpit_prefs.xml` & `sensor_calibration.xml` Mount IMU/Daily Peaks) + `backup_manifest.json`.
  - [x] Replaced folder text prompt with `ActivityResultContracts.OpenDocument()` `.zip` picker + Zip-Slip path guard + SQLite header/table verification + synchronous `XmlPullParser` SharedPreferences restoration + `reload()`/`reloadFromPrefs()` + clean app relaunch dialog (`relaunchApp`).
  - [x] Added `DataBackupManagerTest` unit suite covering full `.zip` packaging, XML scalar/set parsing, and Zip-Slip blocking.
- [x] **Minimal Categorized Settings Hub & Sub-Screens (`SettingsScreen.kt`):**
  - [x] Refactored `SettingsScreen` into a clean 5-option hub (**Visuals & HUD**, **Bike & Calibrations**, **Garage & Chrono**, **Backup & Restore**, **System Info**) that opens dedicated category sub-pages on tap with `BackHandler` and top-left `onBack` navigation (`rememberSaveable` preserves selected category across calibration pushes).
- [x] **OnePlus -> Redmi `camellia` Migration & Build Verification:**
  - [x] Verified post-final edit `./gradlew testDebugUnitTest --rerun-tasks lintDebug assembleDebug assembleRelease`: **79/79 unit tests across 19 suites passing** (`0` failures, `0` errors, `0` skipped), **0 Lint errors** (43 warnings), `app-debug.apk` (**17,395,337 bytes**), R8 `app-release-unsigned.apk` (**3,493,089 bytes**).
  - [x] Installed updated `app-debug.apk` onto `camellia` (`10.198.47.242:36905`, Android 13 / SDK 33), migrated checkpointed `motocortex.db` (`TVS Ronin 225` profile, gear ratios, 17,313.7 km odo, 1 trip, 3 service records, 1 fuel log) + `cockpit_prefs.xml` + `sensor_calibration.xml` (Mount IMU offsets/axes) into `camellia`'s app sandbox, and copied `MotoCortex_Backup_OnePlus_Transfer.zip` (`23,200` bytes) to `/sdcard/Download/`.
  - [ ] Live on-screen `camellia` visual screenshots & unlocked `gfxinfo`: blocked by device lockscreen (`mDreamingLockscreen=true`) right as automated capture began.

---

## Bluetooth Discovery, In-App PIN Sequence & System BT Pairing Fix (`revamp/v2-autonomous`)

- [x] **Eliminated System Bluetooth Settings Hijack (`AndroidManifest.xml`, `AutoPairingReceiver.kt`):**
  - [x] Removed static `priority="1000"` `ACTION_PAIRING_REQUEST` receiver from `AndroidManifest.xml` so Android System Bluetooth Settings prompts normally instead of aborting with `"Can't communicate with OBDII"` on non-`1234` PINs.
  - [x] Added pure Kotlin `PairingPinPolicy` (`1234` -> `1111` -> manual fallback) + `AutoPairingCoordinator` scoped strictly to active foreground in-app pairing targets inside `DevicePickerViewModel`.
- [x] **Nearby Bluetooth Discovery, Refresh & Manual PIN UI (`DevicePickerViewModel.kt`, `DevicePickerScreen.kt`, `MotoCortexNavHost.kt`, `CockpitPrimitives.kt`):**
  - [x] Added live Bluetooth Classic/Dual discovery (`startDiscovery()` + `ACTION_FOUND` / `ACTION_BOND_STATE_CHANGED`), header `Refresh`/`Scanning` button, live `PairingProgressBanner` (`1234` -> `1111`), and `ManualPinEntryDialog` (quick chips `1234`/`1111`/`0000`/`6789`, custom numeric PIN, and `OS Dialog` fallback).
  - [x] Fixed `CockpitPageHeader` row `weight(1f)` + `softWrap = false` after live Redmi visual screenshot audit caught vertical character wrapping on the `Scanning`/`Refresh` button.
- [x] **Verified Post-Final Code Edit Checks & On-Device Verification:**
  - [x] Unit Tests (`./gradlew testDebugUnitTest --rerun-tasks`): **83/83 passing across 20 suites** (`0` failures, `0` skipped), including `AutoPairingPinPolicyTest` (4/4).
  - [x] Android Lint (`./gradlew lintDebug`): **0 errors**, 43 warnings (0 touching `AutoPairingReceiver`/`DevicePicker`).
  - [x] Debug & R8 Release Builds (`./gradlew assembleDebug assembleRelease`): `BUILD SUCCESSFUL` (`app-debug.apk` **17,427,993 bytes**, `app-release-unsigned.apk` **3,509,345 bytes**).
  - [x] Redmi (`7dx4jr7x7tv4delb`, `camellia_in`): installed `app-debug.apk` (`Success`), confirmed `PAIRING_REQUEST` manifest receiver removed while retaining `motocortex.db` and `shared_prefs`, and visually inspected `bt_device_picker_v2.png` & `bt_device_picker_all.png`.

---

## Interactive Full-Screen Route Viewer, Manual DTE Calibration & Backup Sync (`revamp/v2-autonomous`)

- [x] **Interactive Full-Screen Live Map & Speed Trace (`LocationResolver.kt`, `RouteViewportMath.kt`, `PostRideSummaryViewModel.kt`, `PostRideSummaryScreen.kt`, `CockpitPreferences.kt`, `MotoIcons.kt`):**
  - [x] Added reactive `NetworkCallback` reachability (`LocationResolver.observeInternetAvailability()`) so `PostRideSummaryViewModel.isOnline` updates automatically when Wi-Fi/cellular reconnects after a ride.
  - [x] Made both `OsmRouteMap` and `GpsTraceCanvas` previews clickable (`Expand` pill + full box tap target) opening full-screen `ExpandedRouteViewerDialog` with multi-touch OSMDroid pinch/pan/Peak/Start/Finish pins, focal-pinned pinch-to-zoom (`1×–16×`), double-tap zoom, drag pan, `+`/`−`/`Fit` controls, collision-free `START`/`MAX`/`FINISH` canvas callouts, and persisted `RouteMapPreference` (`route_map_mode` in `cockpit_prefs.xml`).
- [x] **Manual Distance-to-Empty (DTE) Range Calibration & Backup Inclusion (`FuelRepository.kt`, `FuelEconomyCalculator.kt`, `DerivedMetricsEngine.kt`, `SettingsViewModel.kt`, `SettingsScreen.kt`, `DataBackupManager.kt`):**
  - [x] Added `DteCalibrationMath.computeFromTargetDte` + `FuelRepository.calibrateRangeFromDte(...)` + `DerivedMetricsEngine.notifyFuelCalibrationUpdated(...)` to align remaining tank fuel & baseline `km/L` directly from bike cluster DTE (`CalibrateRangeDteDialog` under both *Bike & Calibrations* `Range / DTE` and *Garage & Chrono* `Calibrate DTE`), plus live projected tank/range preview inside `LogRefuelDialog`.
  - [x] Extended `DataBackupManager` `backup_manifest.json` and `BackupImportSummary` with explicit DTE calibration (`activeFuelCalibration`: `remainingFuelL`, `baselineMileageKmL`, `estimatedDteKm`, `veCorrectionFactor`, `currentOdometerKm`), `fuelLogCount`, and `routeMapMode` (`cockpit_prefs.xml`), plus unit suites (`RouteViewportMathTest`, `DteCalibrationMathTest`, `DataBackupManagerTest`).
- [x] **Verified Post-Final Code Edit Checks & On-Device Inspection:**
  - [x] Unit Tests (`./gradlew testDebugUnitTest --rerun-tasks`): **91/91 passing across 22 suites** (`0` failures, `0` skipped).
  - [x] Android Lint (`./gradlew lintDebug`): **0 errors**, 42 warnings (cleaned all `ModifierParameter` and `UseKtx`/`commit` warnings in edited files).
  - [x] Debug & R8 Release Builds (`./gradlew assembleDebug assembleRelease`): `BUILD SUCCESSFUL` (`app-debug.apk` **17,509,913 bytes**, `app-release-unsigned.apk` **3,525,729 bytes**).
  - [x] Redmi (`7dx4jr7x7tv4delb`) deploy + live visual inspection: verified `route_preview_osm.png`, `route_expanded_live_osm.png`, `route_zoomed_trace_v2.png`, `settings_bike_cal.png`, and `settings_dte_dialog.png` with zero crashes.

---

## Torque Calibration, Customizable Android Auto & Widget Attributes (`revamp/v2-autonomous`)

- [x] **High-Load Torque Estimation Fix (`PowerTorqueCalculator.kt`, `DerivedMetricsEngine.kt`, `PowerTorqueCalculatorTest.kt`):**
  - [x] Bound asynchronous slow-tier OBD MAF/fuel-flow spikes against physical naturally aspirated 90% VE airflow ceiling for active `displacementCc`, and applied a smooth `>65%` load rich-mixture taper (`HIGH_LOAD_ENRICHMENT_TAPER = 0.06`), reducing Ronin peak pull over-estimation from `22.1 Nm` to `~20.0 Nm` (stock `19.93 Nm`) while keeping Speed-Density & part-load curves intact.
- [x] **Customizable Android Auto & Home/Split-Screen Widget Attributes (`CockpitPreferences.kt`, `TelemetrySurfaceFormatter.kt`, `MotoCortexCarWidget.kt`, `MotoCortexCarAppService.kt`, `MotoCortexAutoEntryPoint.kt`, `SettingsScreen.kt`, `SettingsViewModel.kt`, `DataBackupManager.kt`):**
  - [x] Added `TelemetrySurfaceMetric` (10 metrics) and `TelemetrySurfaceSelectionMath` (`auto_app_metrics` multi-select + subset `widget_metrics` 1–4 tiles) stored in `cockpit_prefs.xml`, packaged in ZIP backups & `backup_manifest.json` (`includesAutoWidgetPreferences`), and backed by `TelemetrySurfaceConfigAndFormatterTest`.
  - [x] Added `AutoWidgetAttributesDialog` under **Visuals & HUD** and **Garage & Chrono**, wired instant `WidgetUpdateBridge.triggerImmediateUpdate()`, updated `MotoCortexCarAppService` (`PaneTemplate` + `GridTemplate`) & `MotoCortexCarWidget` (`MotoCortex Telemetry`) cleanly, and installed onto OnePlus (`65cf97f4`).
- [x] **Verified Post-Final Code Edit Checks & Push:**
  - [x] Unit Tests (`./gradlew testDebugUnitTest --rerun-tasks`): **95/95 passing across 23 suites** (`0` failures, `0` skipped).
  - [x] Android Lint (`./gradlew lintDebug`): **0 errors**, 45 warnings (0 in new Auto/Torque/Formatter files).
  - [x] Debug & R8 Release Builds (`./gradlew assembleDebug assembleRelease`): `BUILD SUCCESSFUL` (`app-debug.apk` **17,542,701 bytes**, `app-release-unsigned.apk` **3,542,141 bytes**).
  - [x] Installed `app-debug.apk` onto OnePlus `65cf97f4` (`Success`, verified `MotoCortexCarAppService` + `MotoCortexCarWidgetReceiver` registered; device lockscreen `isKeyguardShowing=true` precluded on-device UI screenshot capture).

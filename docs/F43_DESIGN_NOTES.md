# F-43 Moto OS (`in.nawaz.f43moto`) — Clean-Room Architectural & Visual Design Notes

> **Scope & Provenance:** Clean-room architectural reference derived from static inspection of `in.nawaz.f43moto` v1.4.9 (`versionCode=23`, `minSdk=32`, `targetSdk=36`) via REA (`rea@7.0.0`) + JADX headless (`0.8.0`) + Dart AOT snapshot analysis + extracted Flutter asset bundles (`assets/flutter_assets/`).
> - **Artifacts:** `base.apk` (`35,177,576` B, SHA-256 `c0dd27dbfad64716c652772adf30c0fdff0397509732fd23e476c8532b0f957b`, `2,701` DEX classes) and `split_config.arm64_v8a.apk` (`24,826,221` B, SHA-256 `b0c45da4c98cb0a29533f31f1bfb42d98049e093bd48126b8367b7b22d55a176`, Dart `3.12.1 (stable)`, `libapp.so` `13,042,576` B, snapshot hash `ace654289f5abc240509fc941453ebc5`).
> - **Evidence Boundary:** Android Kotlin/Java classes (`dev.nawaz.f43moto.*`, `m5.*`), `AndroidManifest.xml`, WebView assets (`assets/synoptic3d/*.js`, `style.css`, `index.html`), font manifests, and decompiled `dial_glass.frag` GLSL/SkSL source are **directly observed**. Because Flutter compiles business logic to ARM64 machine code in `_kDartIsolateSnapshotInstructions`, exact Dart function bodies/scalar constants are not source-decompiled; Dart findings below are grounded verbatim in `_kDartIsolateSnapshotData` (`5,111,488` B) string runs, enum prefixes, and extracted assets, with any opaque filter/coefficient math marked explicitly as **not recovered from AOT machine code**.
> - **Clean-Room Rule:** Do **not** copy proprietary assets, audio/images, brand strings, or bike/DTC tables. Adopt only architectural patterns, mathematical models, protocol strategies, and UI craft principles adapted to MotoCortex.

---

## High-Level Native + UI Split

F-43 runs a Flutter UI over lean Android native bridges registered in `dev.nawaz.f43moto.MainActivity.configureFlutterEngine`:
- **Bluetooth Classic (`MainActivity` + `m5.h`):** `MethodChannel` (`bondedDevices`, `connect`, `disconnect`, `isConnected`, `write`) + `EventChannel` byte stream (`m5.h.onListen`). Socket connection (`MainActivity.b`) attempts `createRfcommSocketToServiceRecord(UUID)` and falls back via reflection to `createRfcommSocket(1)` — matching MotoCortex's existing `Elm327Service.kt` invariant.
- **BLE Transport:** Dart `flutter_blue_plus` (`characteristic_uuid`, CCCD `00002902-0000-1000-8000-00805f9b34fb`, notify + `writeWithoutResponse`). Copy explicitly notes BLE reconnects faster and drains less on modern Android while retaining Classic support.
- **Foreground & Wake Discipline (`dev.nawaz.f43moto.TelemetryService`):** `foregroundServiceType="connectedDevice"`, acquires `PowerManager.WakeLock`, starts ongoing notification id `4310` (`startForeground(4310, ...)`). Controlled from Flutter via `"f43/fgs"` (`start`/`stop`).
- **Auto-Launch & Environment Bridges:** `BtConnectReceiver` listens for `android.bluetooth.device.action.ACL_CONNECTED`, matches saved `obdLaunchAddr`, and launches the activity only if `Settings.canDrawOverlays(context)` is granted and app is backgrounded (`importance > 100`). Helper `m5.d` streams device battery/thermal state (`BATTERY_CHANGED` + `PowerManager.getCurrentThermalStatus()`); `m5.f` streams a single-value `SensorEvent` (`values[0]`) throttled to `>= 500 ms`; `m5.l` bridges `MediaNotificationListenerService`; `f43/synoptic3d` (`m5.p`) hosts the Three.js WebView cutaway.

---

## 1. HUD Themes & Visual Craft

### Multi-Axis Styling Architecture
Instead of a single flat theme enum, F-43 separates visual customization across independent enums (observed via Dart AOT prefixes):
- **`DialFace.` / `RpmGaugeStyle.` / `SpeedStyle.` / `JetSkin.` / `RideSkin.`:**
  - Core cockpit looks: `Twin Spool` (*"Twin needle dials · full data block between"*), `Dogfight` (*"Fighter HUD · rolling horizon, speed and rev tapes"*), `Horizon`, `Apex`, `Aero GT`, `Bank Angle` (*"Lean arc · G plot · race-style gear and revs"*), `Stealth` (night minimalist), `Tourer`, `Roadbook`, plus `"PERFORMANCE"`, `"CRUISE"`, `"CYBERPUNK"`, `"CLASSIC"`, `"MONOLITH"`, `"HERITAGE"`.
  - Five jet-inspired RPM gauge geometries: `HUD` (*"Open-ring HUD · precise rev tracking"*), `TURBINE` (*"Turbine iris · split power instrument"*), `VECTOR` (*"Swept-wing RPM · central velocity display"*), `NOZZLE` (*"Angular rev shield · maximum clarity"*), `RADAR`.
  - Digital/analog RPM variants: `"AFTERBURNER, RAPTOR, VIPER, VELOCITY, CLASSIC and CYBER"` plus `Wide rev ribbon · dual digital readouts`.
- **`HyperTheme.` & `AppThemeMode.`:** Six colourways (`hyperTheme` — `arctic`, `desert`, `forest`, `venom`, `viper`, `cadet`, etc.) layered atop a Night/Day luminance pair (`themeMode`).
- **Speed Safety Simplified Mode (`rideModeEnabled` / `"RIDE mode"`):** *"RIDE mode clears the screen at riding speed so only what matters stays in view"* and *"ENGINE is for a glance only. Use a simpler face in traffic and at high speed."* At speed, non-essential tiles hide automatically.

### Color Palette Tokens (Verified in `synoptic3d/style.css` & `charts.js`)
| Token Role | Night Cockpit | Day High-Contrast |
| :--- | :--- | :--- |
| Canvas / Void BG | `#04070b` (radial glow `#18303d -> #060b10`) | `#dce7ed` (radial `#f6fafc -> #c3d5df`) |
| Panel Surface | `linear-gradient(160deg, rgba(19,32,44,.86), rgba(8,14,20,.8))` | `linear-gradient(160deg, rgba(248,252,253,.9), rgba(228,238,243,.86))` |
| Panel Hairline / Edge | `rgba(132,182,206,.16)` / border highlight `rgba(34,211,238,.5)` | `rgba(30,80,100,.18)` / `rgba(0,120,143,.45)` |
| Primary Ink / Muted / Faint | `#e6f0f5` / `#8b9eac` / `#587080` | `#132c3b` / `#466274` / `#6d8796` |
| Primary Accent (`--cyan`) | `#22d3ee` (soft glow `rgba(34,211,238,.14)`) | `#00788f` (soft `rgba(0,120,143,.12)`) |
| Caution / Nominal / Alert | `#ffbd54` / `#34d399` / `#ff3b4a`–`#ff6b77` | `#8d5900` / `#0f8a5f` / `#c0283a` |

### Typography Hierarchy & Non-Jittering Numeric Discipline (`FontManifest.json`)
- **Primary Cockpit Labels & Hero Numerals:** `Rajdhani` (`300`..`700`) — wide letter-spacing (`1.2px–2.4px`) for small uppercase micro-labels (`9–10px`), tight tracking (`-0.5px` to `-2px`) and heavy size hierarchy (`54px` primary vs `34px` secondary vs `22px` aux) for instantaneous glanceability.
- **Custom Tabular Numeral Fonts:** `F43 Tab Michroma`, `F43 Tab Exa`, `F43 Tab Petch`, `F43 Tab Orbit`, plus `F43 Saira Wide`, `Oxanium`, `Tektur`. Enforcing tabular numerals (`fontFeatureSettings = "tnum"`) ensures RPM, speed, and lean values never jitter horizontally at 10–60 Hz.
- **Body / Diagnostics:** `Inter` / `Geist` (`9.5–11px`, `1.5–1.65` line-height) for fault causes and actionable next checks.

### Dial Geometry, Lean Visualizers & GPU Shader Craft (`shaders/dial_glass.frag`)
- Circular analog/HUD gauges render vector `Path.arcTo` / sweep gradients (`Gradient::initSweep`, `Gradient::initRadial`, `GlowState`) and overlay a live **glass crystal lens shader (`dial_glass.frag`)** driven by 5 uniforms: `uSize (vec2)`, `uTilt (vec2)`, `uOpacity (float)`, `uDayness (float)`, `uTint (vec3)`.
- Decompiled SkSL math in `dial_glass.frag`:
  1. Normalize pixel `p = (uv * 2.0) - 1.0`, radius `r = length(p)`, clip circular mask `inside = 1.0 - smoothstep(0.97, 1.0, r)`.
  2. Tilt specular light source with IMU attitude: `light = normalize(vec2(-0.55, -0.62) + uTilt * 0.45)`.
  3. Compute diagonal glass sheen (`sweep = exp(-pow((dot(p, light) - 0.30) * 2.1, 2.0))`), directional bezel rim catchlight (`rim = smoothstep(0.82, 0.99, r) * pow(max(0.0, dot(p/r, light)), 1.6)`), and curved inner vignette (`smoothstep(0.45, 1.0, r) * (1.0 - facing * 0.55)`).
- Screen orientation & wake: `MainActivity` locks `sensorLandscape` + `FLAG_KEEP_SCREEN_ON` (`addFlags(128)`) + `immersiveSticky`.

### MotoCortex Mapping (Phase 1 UI)
- Build MotoCortex's Jetpack Compose theme switcher around clean orthogonal tokens (`HudLayout`: Analog Twin-Ring, Fighter HUD Horizon, Minimalist Ride Mode, Track Dyno; `HudPalette`: Cyan Tactical Night, Amber Sport, Stealth Monochrome, Daylight High-Contrast) instead of hardcoded screen variants.
- Enable `fontFeatureSettings = "tnum"` on every numeric HUD `TextStyle` and port a clean-room Android **AGSL `RuntimeShader`** on API 33+ (with a static radial specular `Brush` fallback on API 26–32) fed by `SensorFusionManager` roll/pitch for gauge bezel sheen.

---

## 2. Engine Warm-Up, Shift Light Overlay, G-Force Friction Circle & Daily Max Lean

### Engine Warm-Up States
- **Coolant Thresholds & Copy:**
  - `< 60°C`: `"ENGINE COLD"` / `"Open loop, warming up"` / *"Watch the temperature: below 60C the engine is still cold"* -> *"Keep riding; it completes when coolant passes 60 C."*
  - Tracks cold-start capture (`sawColdStart`, `coldStartC`, `warmupSec`) to measure **thermostat warm-up rate** across coolant rise band; flags `"Warm-up is on the slow side."` if thermostat hangs open.
  - **Cold-Revving Guard (`coldRevving`):** Alerts rider when revving hard before thermal equilibrium (*"High revs before the engine is warm. Cold oil is thick and slow to reach the bearings..."* + `engine_cold.mp3` -> `engine_warm.mp3` voice transitions).
  - **Thermodynamic Color Ramp (`coolantTint()` in `synoptic3d/app.js` & `charts.js`):**
    - `<= 40°C`: Blue `#2563eb` (Cold) -> `75°C`: Sky `#22a6f2` -> `75..98°C`: Cyan/Emerald `#22d3ee`/`#34d399` (Nominal) -> `99..106°C`: Amber `#ffbd54` / `#ff8a3d` (Fan band: illustrative duty `45%` at `98°C` -> `100%` at `106°C`) -> `>= 112–115°C`: Red `#ff3b4a` (`HOT` glow + overheat alarm).

### Shift Light Overlay & Over-Rev / Lugging Protection
- Driven cleanly by profile constants `shiftRpm` and `redlineRpm` (`shiftLightEnabled`):
  - Multi-stage progressive cue (`"Rising shift lights"`, sound `f43_ab_shift`): builds amber/cyan as RPM approaches `shiftRpm`, flashes shift cue at `shiftRpm`, and enters redline danger band at `redlineRpm`.
  - **Over-Rev vs Downshift Distinction (`OverspeedPhase.`, `overRev`):** Specifically flags closed-throttle over-rev (*"The engine went past its redline with the throttle shut: the rear wheel was driving it, which usually means a downshift made at too high a speed"*).
  - **Lugging Guard (`engine_lugging` / `engineLugging`):** Flags `"LABOURING THE ENGINE"` on high load at low RPM.

### G-Force Friction Circle (Traction Circle)
- Uses Android hardware sensors via `sensors_plus` (`accelerometer`, `user_accel`, `gyroscope`, `magnetometer`, `barometer`) and displays lateral vs longitudinal acceleration (`g_lateral`, `g_longitudinal`, total `g_force`).
- HUD visual: `"Lean arc · G plot"` / `"The traction circle for every ride, and which way you lean less"`.
- Explicit calibration/physics honesty: *"Lean and g are read from the phone, not the bike. Mount it firmly and the numbers track the machine; loose in a tank bag they track the bag."*
- High-G crash detection hook (`CrashSeverity.` + `"Sudden deceleration / high-G event / fall"` -> `"SEVERE IMPACT"` / `"HARD IMPACT"` -> `crash_detected.mp3` / `f43_sos_tick`).

### Daily Max Lean (Left/Right) & Horizon Levelling (`LevelPhase.`)
- **Asymmetrical Storage (`maxLeanStoreProvider`):** Tracks `leanL` and `leanR`, live `lean_deg`, plus separate daily peaks `maxLeanLeft` and `maxLeanRight` (`"MAX LEAN (TODAY)"`, `"DEEPEST LEAN"`) keyed by `dayKey` (`dayEFY`), rolling over automatically on calendar day change and showing `trend_lean` asymmetry.
- **Standstill Horizon Zeroing (`horizonLevel`, `horizonLevelAt`):**
  - Captures mount attitude baseline when stationary and upright (*"Level it once with the bike upright, off the side stand, on flat ground. Or hold the HORIZON face"* -> `"HOLD STEADY · LEVELLING"` -> `"HORIZON LEVEL · REMEMBERED"`).
  - Enforces a standstill speed guard (`"Stop the bike to level the horizon"`, ref `roadNotFlat`) before saving mount roll/pitch offsets.

### MotoCortex Mapping
- Extend `DerivedMetricsEngine.kt` & `BikeProfileEntity` with configurable `coldTempC = 60.0`, `shiftRpm`, `redlineRpm`, plus `WarmupState` (`COLD`, `WARMING`, `OPTIMAL`, `HOT`, `OVERHEAT`) and downshift `overRev` (`rpm > redlineRpm && calibratedThrottle < 5.0`) + lugging detection.
- Upgrade `SensorFusionManager.kt` to expose signed `lateralG`, `longitudinalG` (acceleration/braking), trail ring buffer for a Canvas friction circle composable, and persisted daily-resetting `maxLeanLeftDeg` / `maxLeanRightDeg` (rollover via local `LocalDate` key). Preserve existing standstill/upright calibration behavior.

---

## 3. DTC & OBD-II Decoding

### AT Initialization, Protocol Discovery & Prioritized Polling
- **AT Sequences Observed:**
  - Standard reset/framing: `ATZ` -> `ATE0` -> `ATL0` -> `ATS0` -> `ATH0` -> `ATAT2` (adaptive timing aggressive) -> `ATSP0` (auto-detect) -> `ATDPN` (read active protocol number).
  - Supported protocols surfaced: `ISO 15765-4 CAN (11-bit, 500k)` & `(11-bit, 250k)` & `(29-bit, 500k)`, `ISO 14230-4 KWP (fast)`, `ISO 9141-2 (K-line)`, `SAE J1850 PWM`.
  - Adapter voltage read: `ATRV` (cross-checked against ECU Mode `01 PID 42` control module voltage to diagnose wiring/ground/ignition-switch voltage drops!).
  - Raw CAN / Sniffer mode: `ATCAF0` / `ATCAF1` (CAN auto-formatting off/on), `ATH1` (headers on), `ATD1` (DLC byte count display, handled gracefully if clone omits length: *"adapter accepted AT D1 but prints no length"*), `ATCSM1` (silent CAN monitor), `ATCRA` (CAN filter), `ATMA` (monitor all), `ATSH7DF` (functional broadcast) vs `ATSH7E0` (physical ECU request).
- **Priority Scheduler & Batch-PID Degrade (`PidPriority.`):**
  - Queries `0100` / `0900` bitmasks to discover supported PIDs.
  - Prioritizes high-frequency **RPM (`010C`) & Speed (`010D`)** (~10 Hz loop target: *"Asks for a value, gets a number back... Roughly ten times a second"*), polling slower thermal/trim/load PIDs less often.
  - Attempts multi-PID batch requests and falls back automatically when clone adapters or bike ECUs truncate replies: **`"ECU answers batches short; back to one PID per request"`**.
  - Explicitly recognizes ISO 14229 / 15765 negative response **`0x78` Response Pending** via regex `^7F[0-9A-F]{2}78$` instead of treating `"7F xx 78"` as a fatal error.

### Multi-Frame ISO-TP, Multi-Module Scans, Freeze Frames & Read-Only Modes
- **Diagnostic Modes Supported:**
  - **Mode `01`:** Live PIDs (`0100`, `0104` load, `0105` coolant, `0106`/`0107` STFT/LTFT, `010B` MAP, `010C` RPM, `010D` VSS, `010E` timing adv, `010F` IAT, `0110` MAF, `0111` TPS, `011F` engine run time, `0121` MIL distance, `015E` fuel rate, `PID 62` reference torque %, readiness status).
  - **Mode `02` (`Freeze-frame supported readings`, `020200`):** Captures frozen RPM, speed, coolant, load, and fuel trims at the moment a fault set.
  - **Modes `03`, `07`, `0A` (`Stored`, `Pending`, `Permanent` DTCs):** Explicitly requires both Mode `03` and `07` to complete before reporting zero faults; warns that Mode `0A` permanent codes clear only via drive-cycle self-verification.
  - **Mode `06` & Mode `09` & UDS DIDs:** On-board monitor test results (`Mode 06`), calibration ID / checksum / CVN (`Mode 09`), and UDS DIDs `F180`, `F181`, `F187` (part number), `F18C` (ECU serial), `F190` (VIN), `F194`/`F196` (supplier SW).
  - **Multi-Module 11-bit CAN Discovery (`ATSH7DF` + `ATH1`):** Polls broadcast `7DF` and per-ECU physical headers (`7E0..`) to discover ABS/cluster controllers alongside ECM (*"Module discovery currently supports 11-bit CAN only"*).
  - **ISO-TP Assembly Note:** Exact Dart ISO-TP state-machine code (`0x10` First Frame length, `0x21..0x2F` Consecutive Frame reassembly) lives in compiled ARM64 instructions and is **not recovered**; however, AOT error messages (`Invalid envelope`, `frames`, `buffer too small`, `Arrived incomplete, so it is not decoded`, `The matching reply is missing payload bytes`, plus `ATCAF0`/`ATH1`) confirm multi-frame envelope validation and header-aware assembly.
  - **DTC Regex:** Matches both standard SAE `P/C/B/U` 4-hex codes and UDS 1-byte failure-type subtypes (`-FTB`): `^([PCBU][0-3][0-9A-F]{3})(?:-[0-9A-F]{2})?$`.

### Fault Explanation Schema & Diagnostic Philosophy
- **Rich Offline DTC Knowledge Model (`dtc_codes`):**
  - Stores concise bike-aware records keyed by normalized DTC (`P/C/B/U` + optional `-FTB`), structured into:
    1. `code` & `DtcCategory.` (Powertrain / Chassis-ABS / Body / Network-CAN) & `TelltaleSeverity.` (`CRITICAL`/`STOP NOW`, `WARNING`/`STOP SOON`, `CAUTION`/`ACT SOON`, `INFO`/`CHECK ADVISED`).
    2. **Title / Summary (`WHAT IT MEANS`)**: Plain-language description.
    3. **Pipe-Delimited Probable Causes (`PROBABLE CAUSES`):** Ordered most-likely to rarest (e.g., connector -> wiring -> sensor -> internal ECM).
    4. **Pipe-Delimited Rider Symptoms (`Usually noticed as:`):** Observable riding symptoms.
    5. **Actionable Checks (`CHECKS & NEXT STEPS`):** Safe visual checks or step-by-step multimeter guidance (e.g., negative lead disconnect rule, 10 A fuse check, three-phase stator balance within 10% and zero continuity to ground, earth-strap voltage drop).
- **Read-Only Safety Bias & Honest Unknowns:**
  - Read-only default warning before clearing codes (ABS bleed/calibration hazard + freeze-frame loss). Unknown manufacturer-specific `P1xxx`/`P3xxx`/`C1xxx` codes display raw hex honestly rather than guessing car meanings.
- **9 Passive Health & Wear Rules:** Continuous evaluation during rides across `idle_vacuum`, `idle_steady`, `idle_supply`, `supply_drop` (ECU PID vs `ATRV`), `cranking_dip` (stay `> 9.5–9.6 V`), `charging_weak` (`< 13.5 V` at revs / `> 14.8 V` overcharge), `o2_age` (switching rate), `fuel_trim`, `air_filter` breathing (MAP vs load), and thermostat `warmup` rate.

### MotoCortex Mapping
- **Do NOT alter `commandMutex` or the `ATZ->ATE0->ATL0->ATH0->ATSP6` sequence** in `Elm327Service.kt`. Add `0100`/`0120`/`0140` bitmask parsing cleanly inside existing `initializeElm327()`, multi-frame ISO-TP reassembly + `7F xx 78` pending handling in `ResponseParser.kt`, on-demand Mode `02` (Freeze Frame) + `03` + `07` + `0A` + `0902` scanners gated by `commandMutex`, and `ATRV` cross-check against `0142`.
- Extend MotoCortex's `assets/dtc_codes.json` / `DtcCodeEntity` via an explicit Room `Migration(1, 2)` adding `category`, `severity`, `causes`, `symptoms`, and `recommendedChecks` columns (zero destructive migration).

---

## 4. Power, Torque, G-Force Filtering, Performance Timers & Speed Interpolation

### Power (kW / PS / BHP) & Torque (Nm) Estimation
- **Canonical Internal Units & Conversion Constants (Verbatim from AOT):**
  - Internal engine spec uses kW & Nm: **`"Use kW, not PS/bhp: kW = PS * 0.7355 or bhp * 0.7457"`**.
- **Two Complementary Calculation Paths + Strict Disclosures:**
  1. **Live Load-Based Cockpit Gauge:** Combines OBD-II `PID 62` (Actual Engine - Percent Torque) OR `0104` (Calculated Engine Load) with the rider-configured bike profile (`peakTorqueNm`, `torqueRpm`, `powerKw`, `powerRpm`). Explicitly discloses: *"The cockpit power display is a load-based model using your configured torque... ECU torque percentage is not Nm without a verified reference torque."*
  2. **WOT Road Dyno (`DynoPhase.`, `DynoRejection.`):** Measures road power during full-throttle acceleration pulls using bike + rider mass (`kerbKg`, `riderKg`), GPS/OBD speed derivative, and RPM (`P = F * v = m_eff * a * v + F_aero + F_roll`, `T_nm = (P_W * 60) / (2 * pi * rpm)` — *exact polynomial coefficients in Dart AOT are compiled machine code and not recovered, inferred standard kinematics from observed `kerbKg`/`riderKg`/`gradePercent`/`ROLLING RESISTANCE` tokens*).
  - **Honest Validation Guards:**
    - Rejects noisy/invalid runs (`RUN REJECTED`, `DynoRejection.`, `roadNotFlat`, `wotSamples`, `wotMaxFill`) and explicitly avoids faking drivetrain loss multipliers: **`"No automatic loss percentage for power/torque: drivetrain losses, wind, gradient, mass, tyre/chain drag and GPS sampling affect the road estimate."`**

### Performance Timers (`PerfTest.`, `PerfPhase.`, `PerfKind.`)
- Dedicated stationary-start/stop timing suite tracking `perfRuns` and persisted `perfBests`:
  - `zeroSixty`: `0 -> 60 km/h` acceleration run.
  - `zeroHundred`: `0 -> 100 km/h` acceleration run.
  - `brake60`: *"Reach 60+ km/h, then brake hard to a stop."* (`60 -> 0 km/h` braking distance/time).
  - `quarterMile`: *"Stop, then launch. Measures time + trap speed over 402 m."* (`402 m` elapsed time & trap speed).
  - `topSpeed`: Armed peak-speed hold (`"Make your run, then tap STOP. Records the peak speed"`).
- **Pre-Launch Discipline:** Requires confirmed standstill (`Waiting for fresh ECU speed to confirm the bike is stationary`, `WAITING FOR RELIABLE SPEED`) and `Stopwatch_now` monotonic high-resolution timing.

### Handling Slow ELM327 Polling, Gear Timing & Speed/Sensor Filtering
- **Adaptive ELM327 Scheduling:** High-priority `010C` + `010D` polling (~10 Hz goal) ensures smooth tach/speedometer needles even on slow clones, while explicitly noting in gear & O2 copy: *"Shifts are read from revs against road speed twice a second"* (`~2 Hz` window) and *"Shared ELM327 polling can miss oxygen-sensor swings."*
- **Multi-Source Cross-Check & Sensor Sampling:**
  - Native `m5.f` throttles barometer/ambient `SensorEvent` delivery to `>= 500 ms`; Dart `sensors_plus` configures IMU rates (`setAccelerationSamplingPeriod`, `setGyroscopeSamplingPeriod`) separately for smoother tilt and G-force rendering.
  - Supports GPS speed fallback and speedo trim percentage (`speedoTrimPct`) alongside OBD VSS (`010D`).
  - *(Note: Exact EMA alpha coefficients, interpolation splines, or Kalman gain constants for needle damping / speed interpolation live as numeric constants in `libapp.so` ARM64 instructions and cannot be verified via REA AOT string-pool inspection.)*

### MotoCortex Mapping
- Keep MotoCortex's TPS `12.0..88.0` and `speedKmh / rpm` invariants untouched.
- Add an acceleration/braking **Perf Timer** screen/mode in `domain/trip/` using monotonic `SystemClock.elapsedRealtimeNanos()` + linear threshold crossing interpolation between adjacent VSS/GPS samples (e.g., interpolating exact crossing time of 60 km/h between 56 km/h @ `t0` and 63 km/h @ `t1`) and optional WOT road power (`kW` / `Nm`) strictly labeled as an estimated road figure.

---

## 5. Service Log & Rider Analytics Data Models

### Persistence & Portability Strategy
- F-43 uses local **Hive** boxes (`LazyBox<RIDE REPORT>`, `maxLeanStoreProvider`, `maintenanceStoreProvider`, `rideLogStoreProvider`, `fuelCalibStoreProvider`) with **zero cloud dependency** (*"There is no account-based cloud sync. Export a backup from Settings"*) — matching MotoCortex's 100% offline SQLite + `DataBackupManager` guarantee.

### Core Entities & Fields Observed
1. **Bike Garage Profile (`activeBikeId`):**
   - Identity & specs: `bikeId`, `bikeName`, `bikeStyle`, `bikeYear`, `bikePhotoPath`, `displacementL`, `kerbKg`, `riderKg`, `redlineRpm`, `shiftRpm`, `idleRpm`, `powerKw`, `powerRpm`, `peakTorqueNm`, `torqueRpm`, `tankCapacityL`, `gearCount`, `gearCalibrations`, `speedoTrimPct`, `odometerKm` (reconciles `app_odometer` GPS increments vs optional `bus_odometer`), `obdAdapterId`, `obdIsClassic`.
2. **Maintenance / Service Log (`maintenanceStoreProvider`, `MaintenanceStatus.`):**
   - Tracked consumables: Engine `oil`, `oilFilter`, `airFilter`, `chain` (`chainServicedAtOdoKm`, `chainServiceIntervalKm`), `tyres`, `brakeFluid`, `relays` / spark plug / valve check.
   - Schema fields: `itemType`, `intervalKm`, `intervalDays`, `lastOdoKm`, `lastDate`, `notes`.
   - Reminder triggers: Dual odometer-delta OR calendar-day evaluation producing `MaintenanceStatus` (`ok`, `dueSoon` -> `"DUE IN X KM"`, `overdue` -> `"OVERDUE BY X KM"`), firing HUD badges + audio cues (`service_due.mp3`, `break_due.mp3`) and tinting oil condition in UI/visualizers.
3. **Fuel Log & Range Model (`fuelEntries`, `FuelSource.`):**
   - Schema fields: `odometerKm`, `liters`, `fuelPricePerL`, `totalCost`, `isFullTank`, `wasEmptyBeforeFill`, `tankFilledAtOdoKm`, `fuelEconomyKmPerL`.
   - Computes full-to-full actual mileage vs brochure claim, estimated live burn (`totalEstBurnL`, `fuelRate` `015E`), remaining range, and low-fuel route alerts (`rangeMarginal`, `rangeShortOfRoute`, `BINGO FUEL`).
4. **Ride Summary & Rider Analytics (`rideLogStoreProvider`, `MissionStatus.`, `MissionFlag.`):**
   - Core metrics: `startedAt`, `endedAt`, `durationSec`, `movingSec`, `distanceKm`, `avgSpeedKmh`, `maxSpeedKmh`, `topSpeed`, `maxCoolantC`, `lastCoolantC`, `maxLean`, `maxLeanLeft`, `maxLeanRight`, `fuelUsedL`, `economyKmPerL`, `warmupSec`, `coldStartC`, `sawColdStart`, `gpsTrack` (`.gpx` export).
   - Engine & Rider Behavior Analytics: `aggression` (`AGGRO`), `UPSHIFTS`, `DOWNSHIFTS`, average upshift RPM (`"Average upshift at..."`, `"YOU CHANGE UP EARLY"`, `"Changing up too late"`), `engine_lugging` (`"LABOURING THE ENGINE"`), `overRev`, `coldRevving`, `longIdle`, RPM band distribution histogram, and `fxMoments` (weather/lean/G-force events).
   - **Gamification Done Responsibly (`pilot-rank`):** Progressive aviation ranks (`cadet` -> `pilotOfficer` -> `flyingOfficer` -> `flightLieutenant` -> `squadronLeader` -> `wingCommander` -> `groupCaptain` -> `airCommodore` -> `airMarshal`) based strictly on **cumulative sorties and distance** (*"Speed and lean never count. Ranks reflect saved rides, not riding skill or safety"*).

---

## 6. High-Value Clean-Room Backlog for MotoCortex Revamp

1. **OBD-II & Diagnostics Foundation:** Keep `Elm327Service.kt` `commandMutex` + `ATZ..ATSP6` intact; add `0100`/`0120`/`0140` PID bitmask discovery, batch PID polling with single-PID fallback, `0x78` Response Pending handling, ISO-TP multi-frame assembly + Mode `02`/`03`/`07`/`0A`/`09` scanning, `ATRV` vs `0142` voltage comparison, and expand Room `dtc_codes` (via `Migration(1, 2)`) with structured `category`, `severity`, `causes`, `symptoms`, `recommendedChecks`.
2. **Cockpit Visual Upgrade:** Refactor MotoCortex HUD into switchable faces (`Twin-Ring`, `Fighter Horizon`, `Minimal Ride`) + Day/Night palettes, `tnum` numerals, Compose Canvas friction circle (`lateralG` vs `longitudinalG`), asymmetrical daily `maxLeanLeft`/`maxLeanRight`, progressive shift-light overlay, and API 33+ AGSL `RuntimeShader` bezel glass sheen driven by `SensorFusionManager`.
3. **Domain Engines:** Add `COLD (<60°C)` warm-up state & `coldRevving` / closed-throttle `overRev` / `engineLugging` alerts in `DerivedMetricsEngine.kt` & `AlertEngine.kt`; add stationary-start Performance Timers (`0–60`, `0–100`, `60–0`, `402m`) with cross-sample linear interpolation; add `ServiceIntervalEntity` + `FuelLogEntity` + extended `TripSummaryEntity` shift/lugging/cold-rev stats in Room `Migration(1, 2)` — never incentivizing speed/lean in `RiderScoreCalculator.kt`.

<p align="center">
  <img src="docs/assets/logo.png" alt="MotoCortex Logo" width="120" />
</p>

<h1 align="center">🏍️ MotoCortex</h1>

<p align="center">
  <strong>Next-Gen Offline Motorcycle Telemetry, Android Auto &amp; ISO-TP Diagnostics HUD</strong>
</p>

<p align="center">
  <em>Zero cloud dependencies. Absolute privacy. Real-time engine physics, GPU shaders, and diagnostics directly on your handlebars and dashboard.</em>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-2.1+-7F52FF?logo=kotlin&logoColor=white" />
  <img src="https://img.shields.io/badge/Jetpack_Compose-Material_3-4285F4?logo=jetpackcompose&logoColor=white" />
  <img src="https://img.shields.io/badge/Bluetooth-RFCOMM-0082FC?logo=bluetooth&logoColor=white" />
  <img src="https://img.shields.io/badge/OBD2-ISO--TP_%2F_ELM327-FF4500" />
  <img src="https://img.shields.io/badge/Android_Auto-CarAppService-3DDC84?logo=androidauto&logoColor=white" />
  <img src="https://img.shields.io/badge/Room-v2_Database-34A853?logo=sqlite&logoColor=white" />
  <img src="https://img.shields.io/badge/Unit_Tests-15+_Suites-brightgreen" />
</p>

---

## 🤔 Why MotoCortex Exists

| Existing Solution | The Problem |
|-------------------|-------------|
| Generic OBD2 Apps | Cluttered gauge packs never designed for one-glance readability on a moving motorcycle. |
| Cloud-Tethered Apps | Require internet connectivity, mandatory logins, and harvest trip/GPS telemetry. |
| Budget ELM327 Clones | Fail standard Android Bluetooth SPP UUID handshakes silently without low-level fallback. |
| Single-Screen Trackers | Lack multi-frame ISO-TP DTC decoding, Android Auto projection, calibrated power/torque math, or offline backup/restore. |

**MotoCortex fixes all of this** as a 100% offline, privacy-first telemetry platform spanning Android phone HUD, Android Auto head units, and Glance home-screen widgets.

---

## ⚡ System Architecture

```text
┌──────────────────────────────────────────────────────────────────────────┐
│                           MotoCortex Platform                            │
│                                                                          │
│  [ELM327 Adapter] ──(SPP UUID / RFCOMM Ch.1 Reflection)──> Elm327Service │
│                                                                 │        │
│  [UDP IMU Bridge] ──(Lean Angle / Motion Packets)──────> ExternalImuParser
│                                                                 │        │
│                                                                 ▼        │
│   ┌──────────────────────────────────────────────────────────────────┐   │
│   │  OBD2 & ISO-TP Core (IsoTpDtcParser, ResponseParser, PidRegistry)│   │
│   └─────────────────────────────┬────────────────────────────────────┘   │
│                                 ▼                                        │
│   ┌──────────────────────────────────────────────────────────────────┐   │
│   │  Domain Physics & Diagnostics Engine                             │   │
│   │  • DerivedMetricsEngine • Speed-Density Power & Torque Calc      │   │
│   │  • Gear & Clutch-Slip Detection • Engine Protection & Alerts     │   │
│   └───────┬──────────────────────────┬───────────────────────┬───────┘   │
│           │                          │                       │           │
│           ▼                          ▼                       ▼           │
│   [AGSL OLED Cockpit]      [Android Auto Service]     [Room DB v2 +      │
│   4 Pluggable HUD Themes   + Glance Home Widget       ZIP/GPX/CSV Export]│
└──────────────────────────────────────────────────────────────────────────┘
```

---

## ✨ Key Capabilities

### 🏍️ Immersive AGSL Liquid-Glass Cockpit
- **4 Pluggable Motorsport HUD Themes:** High-contrast OLED layouts with `AGSL` `RuntimeShader` bezels, overlays, and liquid-glass UI chrome designed for quick glances in sunlight or night rides.
- **Dynamic Ignition & Calibrated Throttle:** Infers true engine running vs idle states from RPM, coolant temperature, and engine load while calibrating raw throttle telemetry cleanly (`0%–100%`).
- **Auto-Clearing Stale Telemetry:** Immediately resets readouts to `--` on adapter disconnect so frozen stale values are never trusted.

### 🔌 Bulletproof ELM327 Bluetooth & ISO-TP Diagnostics
- **RFCOMM Reflection Fallback:** Automatically falls back from standard Android SPP UUID sockets to RFCOMM Channel 1 reflection for broad compatibility with budget ELM327 adapters.
- **Multi-Frame ISO-TP DTC Parser:** Decodes multi-frame diagnostic trouble codes (`IsoTpDtcParser`) backed by a bundled offline DTC database (`dtc_codes.json`) and persistent `DtcHistoryDao`.
- **Bulletproof Auto-Pairing:** Foreground-scoped PIN handling (`1234` / `0000`) and nearby Bluetooth discovery without intrusive background prompts.

### 🧠 Derived Physics, Lean Angle & Performance Lab
- **Speed-Density Volumetric Efficiency & Power/Torque Math:** Real-time high-load torque calibration (`PowerTorqueCalculator`), gear ratio detection (`GearDetector`), clutch-slip detection, battery health monitoring, fuel economy, and manual DTE calibration.
- **UDP IMU Telemetry Bridge:** Parses external UDP IMU packets (`ExternalImuPacketParser`) to log peak lean angles alongside GPS route telemetry and zoomable trip map viewers.
- **Service & Performance Tracking:** Tracks `0–60` / acceleration runs (`PerformanceRunDao`), maintenance records (`ServiceRecordDao`), and rider scoring.

### 🚗 Android Auto, Home Widget & 100% Offline Privacy
- **Android Auto Projection & Glance Widget:** `MotoCortexCarAppService` and `MotoCortexCarWidget` surface selectable live telemetry metrics natively on vehicle displays and home screens.
- **Foreground Trip Recording + WakeLocks:** Continuous background logging with screen off via `TripRecordingService` + `PARTIAL_WAKE_LOCK`.
- **Zero Cloud Dependencies:** 100% local Room v2 persistence (`MotoCortexMigrations`) with full ZIP backup/restore plus GPX and CSV exports.

---

## 📂 Project Architecture

```text
MotoCortex/
├── app/src/main/java/com/motocortex/
│   ├── core/bluetooth/    # Elm327Service (SPP + RFCOMM reflection), AutoPairingReceiver
│   ├── core/obd/          # PidRegistry, ResponseParser, IsoTpDtcParser
│   ├── data/local/        # MotoCortexDatabase (Room v2), Migrations, DAOs & Entities
│   ├── data/repository/   # Trip, Diagnostic, BikeProfile, DTE & ZIP/GPX/CSV Export
│   ├── domain/metrics/    # DerivedMetrics, PowerTorque, Gear, ClutchSlip, BatteryHealth
│   ├── domain/alerts/     # AlertEngine + AlertCooldownManager
│   ├── domain/trip/       # TripRecordingService, ExternalImuPacketParser, DailyLeanTracker
│   ├── feature/hud/       # Motorsport OLED HUD themes, AGSL RuntimeShader cockpit
│   ├── feature/auto/      # Android Auto CarAppService & Glance home widget
│   └── feature/settings/  # Grouped 5-category Settings Hub & ZIP backup picker
└── app/src/test/java/com/motocortex/
    └── ...                # 15+ JVM unit test suites (ISO-TP, Room migrations, math, alerts)
```

---

## 🛠️ Tech Stack

| Layer | Technology | Role |
|-------|------------|------|
| **UI & Shaders** | Jetpack Compose + Material 3 + `AGSL` | Motorsport HUD themes, liquid-glass shaders, zoomable route maps |
| **Vehicle Projection** | Android Car App Library + Glance | Android Auto `CarAppService` & home-screen telemetry widgets |
| **Architecture** | MVVM + Hilt + Kotlin Coroutines / `StateFlow` | Deterministic unidirectional telemetry flow |
| **Hardware Comms** | Bluetooth Classic RFCOMM Sockets + UDP | Resilient ELM327 serial link + external IMU telemetry bridge |
| **Diagnostics & Math** | Custom OBD2 / ISO-TP Parsers + Speed-Density | Multi-frame DTC decoding, calibrated power/torque & clutch detection |
| **Local Persistence** | Room Database v2 + SQLite Migrations | Offline-first trip logs, DTC history, fuel logs, maintenance & backups |
| **Verification** | JUnit + JVM Test Suite (`15+` suites) | Covers ISO-TP parsing, Room 1->2 migrations, alert cooldowns & physics math |

---

## 📦 Release & Development History

| Milestone | Highlights |
|-----------|-----------|
| **v2 Revamp** | Room v2 migrations, ISO-TP multi-frame DTCs, speed-density power/torque calibration, 4 AGSL HUD themes, Android Auto `CarAppService`, Glance widget, UDP IMU lean bridge, full ZIP backups & 15+ unit test suites (`revamp/v2-autonomous` -> `main`). |
| **v0.0.1** | Offline Pre-Release — Stripped Firebase/cloud dependencies; introduced RFCOMM Channel 1 reflection fallback, smart ignition inference, calibrated throttle & Foreground Service recording. |

---

## 🚀 Getting Started

### Option 1: Install Pre-Built APK
1. Download the latest APK from [GitHub Releases](https://github.com/sksalapur/MotoCortex/releases).
2. Install on Android (`minSdk 26` / Android 8.0+). If prompted by Play Protect, select **More details → Install anyway**.
3. Pair your **ELM327 Bluetooth OBD2 adapter**, switch motorcycle ignition to **ON**, launch MotoCortex, and connect.

### Option 2: Build & Run Tests from Source

**Prerequisites:** Android Studio Ladybug+ | JDK 17 | Android SDK 35

```bash
git clone https://github.com/sksalapur/MotoCortex.git
cd MotoCortex
./gradlew testDebugUnitTest assembleDebug
```

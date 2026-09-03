<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" alt="MotoCortex Logo" width="120" />
</p>

<h1 align="center">🏍️ MotoCortex</h1>

<p align="center">
  <strong>Next-Gen Motorcycle Telemetry & Diagnostics Dashboard.</strong>
</p>

<p align="center">
  <em>No cloud dependencies. Absolute privacy. Real-time engine metrics directly on your handlebars.</em>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-2.0+-7F52FF?logo=kotlin&logoColor=white" />
  <img src="https://img.shields.io/badge/Jetpack_Compose-Material_3-4285F4?logo=jetpackcompose&logoColor=white" />
  <img src="https://img.shields.io/badge/Bluetooth-RFCOMM-0082FC?logo=bluetooth&logoColor=white" />
  <img src="https://img.shields.io/badge/OBD2-ELM327-FF4500?logo=obd&logoColor=white" />
  <img src="https://img.shields.io/badge/Room-Database-34A853?logo=sqlite&logoColor=white" />
  <img src="https://img.shields.io/badge/Releases-Pre--Release-brightgreen" />
</p>

---

## 🤔 The Problem

Every existing motorcycle OBD telemetry app suffers from at least one of these issues:

| Solution | The Catch |
|----------|-----------|
| Generic OBD Apps (Torque, etc.) | Clunky, outdated UI not designed for quick glances on a moving motorcycle. |
| Cloud-Tethered Dashboards | Require internet connection, mandate account creation, and compromise privacy. |
| Proprietary Scanners | Expensive, hardware-locked, and lack customizable UI elements. |
| Cheap ELM327 Clones | Fail to connect properly on modern Android devices due to standard SPP UUID issues. |

**MotoCortex fixes all of this.** It is an entirely offline, privacy-first, beautifully designed HUD built specifically for motorcycles. No sign-ups, no data harvesting—just pure telemetry.

---

## ⚡ How It Works

```
┌─────────────────────────────────────────────────────────────────┐
│                        MotoCortex App                           │
│                                                                 │
│  Rider connects to ELM327 Bluetooth OBD2 adapter                │
│       │                                                         │
│       ▼                                                         │
│  ┌──────────────────────────────────────────────┐               │
│  │  Bluetooth Connection Engine                 │               │
│  │  → Attempts standard SPP UUID connect        │               │
│  │  → Auto-fallbacks to RFCOMM Channel 1 via    │               │
│  │    reflection for maximum adapter support    │               │
│  └──────────────┬───────────────────────────────┘               │
│                 │ Connection Established                        │
│                 ▼                                               │
│  ┌──────────────────────────────────────────────┐               │
│  │  Telemetry & Metric Processing               │               │
│  │                                              │               │
│  │  Step 1: High-Frequency PID Polling          │               │
│  │  → Requests RPM, Speed, Temp, Throttle       │               │
│  │                                              │               │
│  │  Step 2: Derived Metrics Engine              │               │
│  │  → Infers true Ignition State (Running/Off)  │               │
│  │  → Calibrates raw throttle (12-88 to 0-100)  │               │
│  │                                              │               │
│  │  Step 3: Immersive Heads-Up Display (HUD)    │               │
│  │  → Renders data with zero-distraction UI     │               │
│  │  → Auto-clears stale data on disconnect      │               │
│  │                                              │               │
│  │  Step 4: Background Trip Recording           │               │
│  │  → Android Foreground Service + WakeLock     │               │
│  │  → Records continuously with screen off      │               │
│  └──────────────────────────────────────────────┘               │
│                 │                                               │
│                 ▼                                               │
│        Local Room Database (Trip History)                       │
│   (All data remains strictly on your device)                    │
└─────────────────────────────────────────────────────────────────┘
```

---

## ✨ Features

### 🏍️ Immersive Heads-Up Display (HUD)
- **Zero Distraction UI:** Designed specifically for riders. Large, clear typography and minimalist design ensure you can read metrics with a quick glance.
- **Dynamic Ignition Detection:** Smartly infers if your engine is running or just idling based on RPM, coolant temperature, and engine load.
- **Calibrated Throttle:** Automatically maps raw OBD throttle values into a clean, accurate `0% to 100%` display.

### 🔌 Bulletproof Bluetooth Architecture
- **Reflection Fallback Mechanism:** Cheap ELM327 clones often fail standard Android Bluetooth connection protocols. MotoCortex implements a specialized RFCOMM Channel 1 reflection fallback, ensuring compatibility with almost any adapter.
- **Auto-clearing Telemetry:** If the connection drops, all HUD values immediately revert to `--` so you never rely on stale, frozen data.

### 🔒 100% Offline & Privacy-First
- **No Cloud Dependencies:** Firebase Auth, Firestore, and Cloud Sync have been completely stripped out.
- **Local Storage:** All trip history and telemetry data are saved securely in your device's local Room database. 

### 📱 Background Trip Recording
- **Foreground Service & WakeLocks:** Keep your phone in your pocket. MotoCortex utilizes Android Foreground Services and `PARTIAL_WAKE_LOCK` to ensure your trip continues recording flawlessly even when the screen is locked.
- **Intuitive Management:** Easily manage your ride history with fluid swipe-to-delete gestures.

---

## 🛠️ Tech Stack

| Layer | Technology | Why This Choice |
|-------|------------|-----------------|
| **UI** | Jetpack Compose + Material 3 | Declarative, smooth, and highly customizable UI for the HUD |
| **Architecture** | MVVM + `StateFlow` | Unidirectional data flow, ensuring the UI always reflects the exact OBD state |
| **Connectivity** | Bluetooth RFCOMM Sockets | Direct serial communication with the ELM327 adapter |
| **Local DB** | Room Database | Persistent, offline trip history storage |
| **Background** | Foreground Services + WakeLocks | Guaranteed continuous telemetry logging while the screen is off |
| **Distribution** | GitHub Releases + GitHub Actions | Automated CI/CD pipelines independent of Play Store approval cycles |

---

## 📦 Release History

| Version | Highlight |
|---------|-----------|
| **v0.0.1** | **The Offline Pre-Release** — Complete removal of cloud/Firebase dependencies. Introduced background screen-off recording, bulletproof RFCOMM connection fallback, smart ignition detection, and calibrated throttle metrics. |

---

## 🚀 Getting Started

### 1. Install MotoCortex

1. Head to the [GitHub Releases](https://github.com/sksalapur/MotoCortex/releases) page and download the latest `app-debug.apk`.
2. Open the APK on your Android device to install.

> **Note:** Since MotoCortex is distributed via GitHub Releases (not the Play Store), Android may show a Play Protect warning. Tap **More details → Install anyway** to proceed.

### 2. Connect Your Adapter

1. Plug your **ELM327 OBD2 adapter** into your motorcycle's diagnostic port.
2. Turn your motorcycle's ignition to the **ON** position.
3. Pair the adapter to your Android device via the system Bluetooth settings.
4. Launch MotoCortex, tap the connection button, and select your paired adapter.

### Building from Source

If you want to build MotoCortex yourself instead of installing the APK:

**Prerequisites:**
- Android Studio Ladybug (or newer)
- JDK 17
- Android SDK 35

```bash
# Clone the repository
git clone git@github.com:sksalapur/MotoCortex.git

# Navigate to the project directory
cd MotoCortex

# Build the debug APK
./gradlew assembleDebug
```

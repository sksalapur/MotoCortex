# MotoCortex — `camellia` External Chassis/Handlebar IMU UDP Protocol

This document defines the local-LAN/hotspot UDP telemetry contract used by MotoCortex (`SensorFusionManager.kt`) to receive calibrated lean-angle and longitudinal/lateral G-force packets from a chassis-mounted companion device (e.g., **camellia** phone/SBC running a lightweight UDP broadcaster, or an ESP32/RP2040 + BNO085/ICM-42688 IMU module on the motorcycle).

---

## 1. Transport & Endpoint
- **Protocol:** UDP (connectionless datagrams, zero cloud dependency)
- **Default Listening Port:** `49155` (`CockpitUiConfig.externalImuPort`, parsed in `ExternalImuPacketParser.DEFAULT_PORT`)
- **Activation:** Disabled by default. Enable **Remote Handlebar IMU (`camellia` · UDP :49155)** in **Settings → HUD Layout & Palette**.
- **Target Rate:** `20 Hz – 100 Hz` (`10–50 ms` per packet)
- **Local Fail-Safe Fallback:** If no valid packet arrives within **`500 ms`**, `SensorFusionManager` automatically resumes deriving `leanAngleDeg`, `longitudinalG`, `lateralG`, and `brakingGForce` from the active MotoCortex device's built-in sensors (`TYPE_ROTATION_VECTOR` + `TYPE_LINEAR_ACCELERATION`).

---

## 2. Coordinate & Sign Conventions (Motorcycle Frame)
| Field | Type | Unit | Sign / Range Convention |
| :--- | :--- | :--- | :--- |
| `rollDeg` | float32 | degrees | **+ right bank**, **- left bank** (`-89.9 .. +89.9`) |
| `pitchDeg` | float32 | degrees | **+ wheelie/nose up**, **- nose dive** (`-89.9 .. +89.9`) |
| `longG` | float32 | g (9.80665 m/s²) | **+ forward acceleration**, **- braking deceleration** (`-5.0 .. +5.0`) |
| `latG` | float32 | g (9.80665 m/s²) | **+ rightward centripetal load**, **- leftward** (`-5.0 .. +5.0`) |
| `ts` | int64 | epoch ms | Optional sender timestamp (receiver tracks arrival time for 500 ms watchdog) |

> Note: `brakingGForce` in MotoCortex is automatically computed as `-longG` (positive = braking G).

---

## 3. Supported Wire Formats

### Option A — UTF-8 Compact JSON (Recommended for Android/Linux `camellia` companion)
Single JSON object per UDP datagram (aliases `roll`, `pitch`, `lonG`, `lateralG`, `timestampMs` also accepted):
```json
{
  "rollDeg": 24.6,
  "pitchDeg": -2.1,
  "longG": -0.45,
  "latG": 0.42,
  "ts": 1733510000123
}
```

### Option B — Fixed Big-Endian Binary Packet (`MC` v1, 20 or 28 bytes)
Ideal for ultra-low-latency ESP32 / microcontroller IMU senders:

| Byte Offset | Size | Field | Value / Type |
| :--- | :--- | :--- | :--- |
| `0..1` | 2 B | Magic | ASCII `"MC"` (`0x4D 0x43`) |
| `2` | 1 B | Version | `0x01` |
| `3` | 1 B | Flags | `0x00` (reserved) |
| `4..7` | 4 B | `rollDeg` | IEEE-754 Big-Endian `float32` |
| `8..11` | 4 B | `pitchDeg` | IEEE-754 Big-Endian `float32` |
| `12..15` | 4 B | `longG` | IEEE-754 Big-Endian `float32` |
| `16..19` | 4 B | `latG` | IEEE-754 Big-Endian `float32` |
| `20..27` *(optional)* | 8 B | `timestampMs` | Big-Endian `int64` |

Packets containing `NaN`, `Infinity`, truncated headers, or invalid magic bytes are safely discarded without affecting local telemetry.

---

## 4. Quick LAN Verification Snippet (Python)
Run from any laptop or Termux on `camellia` targeting the MotoCortex phone's hotspot IP:

```python
import json, socket, time

TARGET_IP = "192.168.43.1"  # MotoCortex hotspot / LAN IP
PORT = 49155
sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)

for deg in [12.5, 22.0, 31.4, -18.2]:
    pkt = json.dumps({
        "rollDeg": deg,
        "pitchDeg": -1.5,
        "longG": -0.22,
        "latG": deg / 50.0,
        "ts": int(time.time() * 1000)
    }).encode("utf-8")
    sock.sendto(pkt, (TARGET_IP, PORT))
    time.sleep(0.05)
```

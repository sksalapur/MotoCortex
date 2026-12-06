#!/usr/bin/env bash
set -euo pipefail

if [ $# -lt 2 ]; then
  echo "Usage: $0 <route_name> <output_png_name> [hud_theme]" >&2
  exit 1
fi

ROUTE_NAME="$1"
OUT_NAME="$2"
HUD_THEME="${3:-}"

ADB_BIN="${ADB_BIN:-$(command -v adb || command -v adb.exe || true)}"
if [ -z "$ADB_BIN" ] && [ -n "${ANDROID_HOME:-}" ]; then
  if [ -x "$ANDROID_HOME/platform-tools/adb" ]; then
    ADB_BIN="$ANDROID_HOME/platform-tools/adb"
  elif [ -x "$ANDROID_HOME/platform-tools/adb.exe" ]; then
    ADB_BIN="$ANDROID_HOME/platform-tools/adb.exe"
  fi
fi
if [ -z "$ADB_BIN" ] && [ -n "${LOCALAPPDATA:-}" ] && [ -x "$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" ]; then
  ADB_BIN="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
fi
if [ -z "$ADB_BIN" ]; then
  for candidate in /mnt/c/Users/*/AppData/Local/Android/Sdk/platform-tools/adb.exe /c/Users/*/AppData/Local/Android/Sdk/platform-tools/adb.exe; do
    if [ -x "$candidate" ]; then
      ADB_BIN="$candidate"
      break
    fi
  done
fi
if [ -z "$ADB_BIN" ]; then
  echo "Error: adb executable not found on PATH, ANDROID_HOME, LOCALAPPDATA, or Windows SDK path." >&2
  exit 1
fi

mkdir -p build_artifacts/screenshots
OUT_PNG="build_artifacts/screenshots/${OUT_NAME}.png"
CRASH_LOG="build_artifacts/screenshots/${OUT_NAME}_crash.log"
rm -f "$CRASH_LOG"

# a) Wake the device screen
"$ADB_BIN" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true

# Clear logcat buffer before launch so any captured crash belongs to this run
"$ADB_BIN" logcat -c >/dev/null 2>&1 || true

# b) Force-stop and launch MainActivity with debug extras
"$ADB_BIN" shell am force-stop com.motocortex

AM_ARGS=(
  am start -W -n com.motocortex/.MainActivity
  --ez debug_demo_mode true
  --es debug_start_route "$ROUTE_NAME"
)
if [ -n "$HUD_THEME" ]; then
  AM_ARGS+=(--es debug_hud_theme "$HUD_THEME")
fi
MSYS_NO_PATHCONV=1 "$ADB_BIN" shell "${AM_ARGS[@]}"

# c) Wait for Compose layout and animations to settle
sleep 3

# d) Capture PNG screenshot
"$ADB_BIN" exec-out screencap -p > "$OUT_PNG"
echo "Saved screenshot to $OUT_PNG"

# e) Check if process died or crashed and capture AndroidRuntime:E log
PID="$("$ADB_BIN" shell pidof com.motocortex 2>/dev/null | tr -d '\r\n' || true)"
RUNTIME_ERR="$("$ADB_BIN" logcat -d -s AndroidRuntime:E 2>/dev/null | tr -d '\r' || true)"
if [ -z "$PID" ] || printf '%s\n' "$RUNTIME_ERR" | grep -q "FATAL EXCEPTION"; then
  printf '%s\n' "$RUNTIME_ERR" > "$CRASH_LOG"
  echo "Crash detected (pid='$PID'). Log written to $CRASH_LOG" >&2
  exit 1
fi

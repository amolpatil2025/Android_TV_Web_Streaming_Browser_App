#!/usr/bin/env bash
# Usage: scripts/tv-screenshot.sh <name> [device]   -> docs/screenshots/<name>.png
set -euo pipefail
export MSYS_NO_PATHCONV=1
NAME="${1:?name}"
DEVICE="${2:-${ANDROID_SERIAL:-192.168.1.34:5555}}"
OUT="$(dirname "$0")/../docs/screenshots/${NAME}.png"
mkdir -p "$(dirname "$OUT")"
adb -s "$DEVICE" shell screencap -p /sdcard/tvshot.png >/dev/null
adb -s "$DEVICE" pull /sdcard/tvshot.png "$OUT" >/dev/null
adb -s "$DEVICE" shell rm /sdcard/tvshot.png
echo "$OUT"

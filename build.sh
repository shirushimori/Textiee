#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
OUT_DIR="$HOME/Downloads/Textiee"
APK_SRC="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
APK_DST="$OUT_DIR/Textiee-chat-debug.apk"

mkdir -p "$OUT_DIR"

cd "$ROOT"
./gradlew :app:assembleDebug

cp -f "$APK_SRC" "$APK_DST"
echo
echo "APK: $APK_DST"
ls -lh "$APK_DST"
sha256sum "$APK_DST"

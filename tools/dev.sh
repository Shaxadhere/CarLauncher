#!/bin/bash
# Build, install on the running emulator, launch, screenshot. Usage: tools/dev.sh [out.png] [settle seconds]
set -eo pipefail
cd "$(dirname "$0")/.."; export PATH=$PATH:~/Library/Android/sdk/platform-tools
./gradlew :app:assembleDebug -q 2>&1 | grep -v -E "^$|strip" | head -30 || true
adb -e install -r -g app/build/outputs/apk/debug/app-debug.apk | tail -1
adb -e shell cmd notification allow_listener com.carlauncher.ct200h/com.carlauncher.ct200h.MediaListener
adb -e logcat -c
adb -e shell am start -W -n com.carlauncher.ct200h/.MainActivity | grep -E "Status|TotalTime"
sleep "${2:-6}"
adb -e exec-out screencap -p > "${1:-/tmp/shot.png}"
adb -e logcat -d | grep -E "FATAL|AndroidRuntime" | head -20 || true

#!/usr/bin/env bash
# Copyright (c) 2026 huarangmeng. SPDX-License-Identifier: MIT
set -euo pipefail

# This script must never create an AVD or touch devices on a developer's machine.
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
case "${1:-}" in 23|36) api="$1" ;; *) printf 'Expected Android API 23 or 36\n' >&2; exit 2 ;; esac
repo="$(cd "$(dirname "$0")/.." && pwd)"
sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:?Android SDK is required}}"
sdkmanager="$sdk/cmdline-tools/latest/bin/sdkmanager"
avdmanager="$sdk/cmdline-tools/latest/bin/avdmanager"
image="system-images;android-$api;google_apis;x86_64"
"$sdkmanager" "emulator" "platform-tools" "$image"
export ANDROID_AVD_HOME
ANDROID_AVD_HOME="$(mktemp -d "$RUNNER_TEMP/latex-opentype-avd-XXXXXX")"
export ANDROID_SERIAL=emulator-5554
printf 'no\n' | "$avdmanager" create avd --name latex-opentype-ci --package "$image" --device pixel_2
"$sdk/emulator/emulator" -avd latex-opentype-ci -port 5554 -no-window -no-audio \
    -no-snapshot -no-boot-anim -gpu swiftshader_indirect >"$ANDROID_AVD_HOME/emulator.log" 2>&1 &
emulator_pid=$!
cleanup() {
    "$sdk/platform-tools/adb" -s "$ANDROID_SERIAL" emu kill || true
    wait "$emulator_pid" || true
}
trap cleanup EXIT
"$sdk/platform-tools/adb" -s "$ANDROID_SERIAL" wait-for-device
booted=false
for ((attempt=0; attempt<180; attempt++)); do
    boot_complete="$("$sdk/platform-tools/adb" -s "$ANDROID_SERIAL" shell getprop sys.boot_completed | tr -d '\r')"
    decrypt_state="$("$sdk/platform-tools/adb" -s "$ANDROID_SERIAL" shell getprop vold.decrypt | tr -d '\r')"
    # API 23 may report boot completion in the temporary encryption framework before /data is mounted.
    data_mount="$("$sdk/platform-tools/adb" -s "$ANDROID_SERIAL" shell mount | tr -d '\r')"
    if [[ "$boot_complete" == 1 && ( -z "$decrypt_state" || "$decrypt_state" == trigger_restart_framework ) ]] &&
        ! grep -Eq '^tmpfs /data ' <<<"$data_mount"; then
        booted=true
        break
    fi
    kill -0 "$emulator_pid"
    sleep 2
done
[[ "$booted" == true ]]
"$sdk/platform-tools/adb" -s "$ANDROID_SERIAL" shell input keyevent 82
if [[ "$api" == 23 ]]; then
    "$sdk/platform-tools/adb" -s "$ANDROID_SERIAL" shell pm path android
    "$sdk/platform-tools/adb" -s "$ANDROID_SERIAL" shell df /data
    "$sdk/platform-tools/adb" -s "$ANDROID_SERIAL" shell ps
fi
test_status=0
"$repo/gradlew" -p "$repo" :androidapp:connectedDebugAndroidTest \
    -Pandroid.testInstrumentationRunnerArguments.class=com.hrm.latex.demo.RealOpenTypeInstrumentationTest \
    -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true \
    --max-workers=2 --console=plain --info || test_status=$?
if [[ "$api" == 23 && "$test_status" -ne 0 ]]; then
    "$sdk/platform-tools/adb" -s "$ANDROID_SERIAL" shell df /data || true
    "$sdk/platform-tools/adb" -s "$ANDROID_SERIAL" shell ps || true
    "$sdk/platform-tools/adb" -s "$ANDROID_SERIAL" shell dumpsys package com.hrm.latex.demo || true
fi
mkdir -p "$repo/androidapp/build/reports/androidTests/opentype-images"
"$sdk/platform-tools/adb" -s "$ANDROID_SERIAL" pull \
    /sdcard/Android/data/com.hrm.latex.demo/files/opentype-evidence \
    "$repo/androidapp/build/reports/androidTests/opentype-images" || {
    [[ "$test_status" -ne 0 ]] || exit 1
}
[[ "$test_status" == 0 ]] || exit "$test_status"
python3 -I "$repo/tools/check_opentype_test_results.py" \
    "$repo/androidapp/build/outputs/androidTest-results/connected" \
    --class-name RealOpenTypeInstrumentationTest --minimum 1

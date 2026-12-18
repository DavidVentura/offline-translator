#!/usr/bin/env bash
set -euo pipefail
shopt -s nullglob

out_dir="${1:-fastlane/metadata/android/en-US/images/phoneScreenshots}"
app=(app/build/outputs/apk/hardened/releaseLike/*arm64-v8a*.apk)
tests=(app/build/outputs/apk/androidTest/hardened/releaseLike/*androidTest.apk)
[[ "${#app[@]}" == 1 && "${#tests[@]}" == 1 ]] || {
  echo "Expected exactly one hardened releaseLike arm64 APK and one androidTest APK." >&2
  exit 1
}

export PATH="${ANDROID_HOME:+$ANDROID_HOME/platform-tools:}$PATH"
tmp_root="${RUNNER_TEMP:-$(mktemp -d)}"
emulator_pid=""

cleanup() {
  if [[ -n "$emulator_pid" ]]; then
    kill "$emulator_pid" 2>/dev/null || true
  fi
}
trap cleanup EXIT

if [[ -z "${ANDROID_SERIAL:-}" ]]; then
  command_line="$ANDROID_HOME/cmdline-tools/latest/bin"
  image="system-images;android-35;google_apis;x86_64"
  avd=collieglot-screenshots-api35
  export ANDROID_USER_HOME="$tmp_root/collieglot-android"
  export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
  mkdir -p "$ANDROID_AVD_HOME"
  "$command_line/sdkmanager" --install platform-tools emulator "$image"
  adb version
  printf 'no\n' | "$command_line/avdmanager" create avd --name "$avd" --package "$image" \
    --path "$ANDROID_AVD_HOME/$avd.avd"
  "$ANDROID_HOME/emulator/emulator" -list-avds | grep -Fx "$avd"

  "$ANDROID_HOME/emulator/emulator" -avd "$avd" -no-snapshot -no-audio \
    -no-window -no-boot-anim -gpu swiftshader_indirect > "$tmp_root/emulator.log" 2>&1 &
  emulator_pid=$!
  if ! timeout 180 bash -c '
    while kill -0 "$1" 2>/dev/null; do
      if adb shell getprop sys.boot_completed 2>/dev/null | grep -q "^1"; then exit 0; fi
      sleep 2
    done
    exit 1
  ' _ "$emulator_pid"; then
    cat "$tmp_root/emulator.log" >&2
    exit 1
  fi
fi

adb shell getprop ro.product.cpu.abilist | grep -q arm64-v8a
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell wm size 1080x2400
adb shell wm density 420
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb shell settings put secure show_ime_with_hard_keyboard 0

# Clean status bar via SystemUI Demo Mode.
adb shell settings put global sysui_demo_allowed 1
adb shell am broadcast -a com.android.systemui.demo -e command enter >/dev/null
adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 1200 >/dev/null
adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false >/dev/null
adb shell am broadcast -a com.android.systemui.demo -e command network -e wifi show -e level 4 -e mobile hide -e nosim false >/dev/null
adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false >/dev/null

adb install -r "${app[0]}"
adb install -r "${tests[0]}"

pkg='org.collieglot.translator'
runner='org.collieglot.translator.test/androidx.test.runner.AndroidJUnitRunner'
device_dir="/sdcard/Android/data/$pkg/files/listing-screenshots"
adb shell rm -rf "$device_dir"

run_case() {
  local night="$1"
  local method="$2"
  local log="$tmp_root/screenshots-$method.log"
  adb shell cmd uimode night "$night"
  if ! adb shell am instrument -w -r \
      -e class "dev.davidv.translator.privacy.ListingScreenshotTest#$method" \
      "$runner" | tr -d '\r' | tee "$log" ||
    ! grep -Eq '^OK \(1 test\)$' "$log"; then
    adb logcat -b crash -d >&2
    exit 1
  fi
}

run_case no captureLightListingScreenshots
run_case yes captureDarkListingScreenshots

staging="$tmp_root/pulled-screenshots"
rm -rf "$staging"
mkdir -p "$staging"
adb pull "$device_dir/." "$staging/"

expected=(
  01_translate.png
  02_translate_dark.png
  03_languages.png
  04_model_setup.png
  05_settings.png
)

for name in "${expected[@]}"; do
  file="$staging/$name"
  [[ -s "$file" ]] || { echo "Missing captured screenshot: $name" >&2; exit 1; }
  size=$(wc -c < "$file")
  if (( size < 10000 || size > 2097152 )); then
    echo "Unexpected screenshot size for $name: $size bytes" >&2
    exit 1
  fi
done

mkdir -p "$out_dir"
rm -f "$out_dir"/*.png "$out_dir"/*.jpg "$out_dir"/*.jpeg
for name in "${expected[@]}"; do
  cp "$staging/$name" "$out_dir/$name"
done
ls -lh "$out_dir"

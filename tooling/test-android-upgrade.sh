#!/usr/bin/env bash
# Run only on an ephemeral GitHub-hosted CI machine. No account or real key.
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
SDK="${ANDROID_HOME:?}"
BT="$SDK/build-tools/35.0.0"
PLATFORM="$SDK/platforms/android-35/android.jar"
export PATH="$SDK/cmdline-tools/latest/bin:$SDK/emulator:$SDK/platform-tools:$PATH"
W="$(mktemp -d "$RUNNER_TEMP/upgrade.XXXXXX")"
NEW="$RUNNER_TEMP/trading-build"
IMAGE='system-images;android-35;google_apis;x86_64'
export ANDROID_AVD_HOME="$W/avd"
mkdir -p "$W/classes" "$W/dex" "$ANDROID_AVD_HOME"
# Only the Android test uses the base app and temporary copies of each APK.
CI=false bash upgrade-base/tooling/build-apk.sh "$W/old"
javac --release 8 -encoding UTF-8 -cp "$PLATFORM:$W/old/work/classes.jar" -d "$W/classes" tests/android-upgrade/UpgradeProbe.java
jar cf "$W/test.jar" -C "$W/classes" .
"$BT/d8" --min-api 26 --lib "$PLATFORM" --classpath "$W/old/work/classes.jar" --output "$W/dex" "$W/test.jar"
"$BT/aapt2" link -I "$PLATFORM" --manifest tests/android-upgrade/AndroidManifest.xml -o "$W/test.apk"
(cd "$W/dex" && zip -q -0 "$W/test.apk" classes.dex)
"$BT/zipalign" -f 4 "$W/test.apk" "$W/probe.apk"
export EMULATOR_PASS="$(openssl rand -hex 18)"
keytool -genkeypair -noprompt -alias ephemeral -keystore "$W/ephemeral.p12" -storetype PKCS12 \
  -keyalg RSA -keysize 2048 -validity 2 -dname 'CN=Temporary Emulator' -storepass:env EMULATOR_PASS
sign_test_copy() {
  "$BT/apksigner" sign --ks "$W/ephemeral.p12" --ks-pass env:EMULATOR_PASS --out "$W/$2.apk" "$1"
}
sign_test_copy "$W/old/Trading-Pro-3.0-unsigned.apk" v17
sign_test_copy "$NEW/Trading-Pro-3.0-unsigned.apk" v18
sign_test_copy "$W/probe.apk" test-signed
unset EMULATOR_PASS
if [[ ! -w /dev/kvm ]]; then
  sudo setfacl -m "u:$(id -un):rw" /dev/kvm
fi
sdkmanager --install "emulator" "$IMAGE" > "$W/sdk.log" || { tail -c 1000 "$W/sdk.log"; exit 1; }
avdmanager create avd -n OfflineUpdate -k "$IMAGE" -d pixel_6 <<<no
export ANDROID_SERIAL=emulator-5554
adb start-server
emulator -avd OfflineUpdate -port 5554 -no-window -no-snapshot -no-boot-anim -no-audio -gpu swiftshader_indirect -camera-back none -camera-front none -cores 2 -memory 2048 > "$W/emu.log" 2>&1 &
EMU_PID=$!
trap 'kill "$EMU_PID" 2>/dev/null || true' EXIT
for i in {1..100}; do
  if ! kill -0 "$EMU_PID" 2>/dev/null; then tail -40 "$W/emu.log"; exit 1; fi
  if [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; then break; fi
  sleep 2
done
[[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" == 1 ]] || { tail -40 "$W/emu.log"; exit 1; }
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell svc data disable
adb shell wm dismiss-keyguard
run_probe() {
  adb shell am instrument -w -e expected "$1" nl.bitvavotradingpro.upgradetest/nl.bitvavotradingpro.paper.UpgradeProbe | tee "$W/report"
  grep -Fq "UPGRADE_OK_$1" "$W/report" || { adb logcat -b crash -d | tail -50; exit 1; }
}
adb install "$W/v17.apk"
adb install "$W/test-signed.apk"
run_probe 0.17
adb install -r "$W/v18.apk"
run_probe 0.18
echo 'Android upgrade test passed. Both services stayed off.'

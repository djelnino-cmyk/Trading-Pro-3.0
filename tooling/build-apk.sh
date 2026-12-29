#!/usr/bin/env bash
# Offline Android build with a provided SDK. Signing key stays with its owner; never in a repo.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$SDK" ]]; then echo "Point ANDROID_HOME at the Android SDK."; exit 2; fi
PLATFORM="$SDK/platforms/android-35/android.jar"
BT="$SDK/build-tools/35.0.0"
if [[ ! -f "$PLATFORM" || ! -x "$BT/aapt2" || ! -x "$BT/d8" || ! -x "$BT/zipalign" || ! -x "$BT/apksigner" ]]; then
  echo "Android API 35 platform and Build Tools 35.0.0 required."; exit 2
fi
OUT="${1:-$ROOT/build/manual}"
mkdir -p "$OUT"; OUT="$(cd "$OUT" && pwd)"
mkdir -p "$OUT/work/classes" "$OUT/work/dex" "$OUT/work/gen"
WORK="$OUT/work"
SRC="$ROOT/app/src/main"
# CI verifies the public single-market JSON fixture with an Android-compatible
# org.json implementation on the JVM. The pinned test-only jar is NOT packaged.
if [[ "${CI:-}" == "true" ]]; then
  JSON_JAR="$WORK/android-json.jar"
  curl --fail --location --retry 2 --max-time 60 \
    https://repo.maven.apache.org/maven2/com/vaadin/external/google/android-json/0.0.20131108.vaadin1/android-json-0.0.20131108.vaadin1.jar -o "$JSON_JAR"
  mkdir -p "$WORK/json-tests"
  P="$SRC/java/nl/bitvavotradingpro/paper"
  javac --release 8 -encoding UTF-8 -cp "$JSON_JAR" -d "$WORK/json-tests" \
    "$P"/{Engine,TradingSettings,TradeLearner,AutoLeverage,ScanSession,LiveCore,AltTrial,ProfitPolicy,AdaptiveScanner,TrendAnalysis,PostTradeReview,LiveSignature,EntryGate,LiveFailure,LiveApi,DisplayFormat,Store,LiveStore}.java \
    "$ROOT/tests"/{MarketRuleTest,EngineTest,LearningTest,AutoLeverageTest,LiveCoreTest,LiveBudgetTest,EntryGateTest,LiveStrategyTest,StoreTest,CapitalTest,AdaptiveTest,TrendTest,ProfitReplay,ProfitPaperTest,DepthTest,BtcFilterTest,JournalTest}.java \
    "$ROOT/tests/stubs/android/content"/{Context,SharedPreferences}.java
  for test in MarketRuleTest EngineTest LearningTest AutoLeverageTest LiveCoreTest LiveBudgetTest EntryGateTest LiveStrategyTest StoreTest CapitalTest AdaptiveTest TrendTest ProfitPaperTest DepthTest BtcFilterTest JournalTest; do
    java -cp "$WORK/json-tests:$JSON_JAR" "nl.bitvavotradingpro.paper.$test"
  done
fi
"$BT/aapt2" compile --dir "$SRC/res" -o "$WORK/resources.zip"
"$BT/aapt2" link -I "$PLATFORM" --manifest "$SRC/AndroidManifest.xml" --java "$WORK/gen" \
  -o "$WORK/base.apk" "$WORK/resources.zip"
find "$SRC/java" "$WORK/gen" -name '*.java' -print > "$WORK/sources.txt"
# Some environments provide javac exclusively as a JDK module.
if command -v javac >/dev/null 2>&1; then
  JAVAC=(javac)
else
  JAVAC=(java -m jdk.compiler/com.sun.tools.javac.Main)
fi
"${JAVAC[@]}" -encoding UTF-8 --release 8 -classpath "$PLATFORM" -d "$WORK/classes" @"$WORK/sources.txt"
(cd "$WORK/classes" && zip -q -r "$WORK/classes.jar" .)
"$BT/d8" --min-api 26 --lib "$PLATFORM" --output "$WORK/dex" "$WORK/classes.jar"
cp "$WORK/base.apk" "$WORK/unaligned.apk"
(cd "$WORK/dex" && zip -q -0 "$WORK/unaligned.apk" classes*.dex)
"$BT/zipalign" -f -p 4 "$WORK/unaligned.apk" "$OUT/Trading-Pro-3.0-unsigned.apk"
"$BT/zipalign" -c -p 4 "$OUT/Trading-Pro-3.0-unsigned.apk"
echo "Unsigned APK: $OUT/Trading-Pro-3.0-unsigned.apk"
# Optional local signing: the password is sourced from a private file, and never printed.
if [[ -n "${APK_KEYSTORE:-}" && -n "${APK_KEYSTORE_PASS_FILE:-}" ]]; then
  "$BT/apksigner" sign --ks "$APK_KEYSTORE" --ks-pass "file:$APK_KEYSTORE_PASS_FILE" \
    --out "$OUT/Trading-Pro-3.0.apk" "$OUT/Trading-Pro-3.0-unsigned.apk"
  "$BT/apksigner" verify --verbose --print-certs "$OUT/Trading-Pro-3.0.apk"
  "$BT/zipalign" -c -p 4 "$OUT/Trading-Pro-3.0.apk"
  sha256sum "$OUT/Trading-Pro-3.0.apk"
fi

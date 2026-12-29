#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
P=app/src/main/java/nl/bitvavotradingpro/paper
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
JAVAC=(javac)
if ! command -v javac >/dev/null; then JAVAC=(java -m jdk.compiler/com.sun.tools.javac.Main); fi
"${JAVAC[@]}" -source 8 -target 8 -encoding UTF-8 -cp "${JSON_CP:?Provide org.json jar or class directory}" -d "$OUT" \
 "$P"/{Engine,TradingSettings,TradeLearner,AutoLeverage,ScanSession,LiveCore,AltTrial,ProfitPolicy,AdaptiveScanner,TrendAnalysis,PostTradeReview,LiveSignature,EntryGate,LiveFailure,DisplayFormat,Store,LiveStore}.java \
 tests/{EngineTest,StoreTest,ProfitReplay,LiveStrategyTest,AdaptiveTest,JournalTest}.java tests/stubs/android/content/*.java
for t in StoreTest JournalTest; do java -cp "$OUT:$JSON_CP" "nl.bitvavotradingpro.paper.$t"; done

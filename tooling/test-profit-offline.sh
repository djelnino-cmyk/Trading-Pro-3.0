#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
P="$ROOT/app/src/main/java/nl/bitvavotradingpro/paper"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
JAVAC=(javac); if ! command -v javac >/dev/null; then JAVAC=(java -m jdk.compiler/com.sun.tools.javac.Main); fi
"${JAVAC[@]}" -source 8 -target 8 -encoding UTF-8 -d "$OUT" "$P"/{Engine,TradingSettings,TradeLearner,AutoLeverage,ScanSession,LiveCore,AltTrial,ProfitPolicy,AdaptiveScanner,TrendAnalysis,PostTradeReview,LiveSignature,EntryGate,LiveFailure,DisplayFormat}.java "$ROOT/tests"/{EngineTest,LearningTest,AutoLeverageTest,LiveCoreTest,LiveBudgetTest,EntryGateTest,LiveStrategyTest,CapitalTest,AdaptiveTest,TrendTest,ProfitReplay,ProfitPaperTest,DepthTest,BtcFilterTest}.java
for t in EngineTest LearningTest AutoLeverageTest LiveCoreTest LiveBudgetTest EntryGateTest LiveStrategyTest CapitalTest AdaptiveTest TrendTest ProfitPaperTest DepthTest BtcFilterTest; do
  java -cp "$OUT" "nl.bitvavotradingpro.paper.$t"
done

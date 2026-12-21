#!/usr/bin/env bash
# Runs every configuration in turn; each writes its own output and safepoint log into results/.
cd "$(dirname "$0")"
: "${JAVA_HOME:?set JAVA_HOME to a JDK 25}"
# built first with: ../../../gradlew -p . installDist
BIN=build/install/punkt-groovebox-bench/bin/punkt-groovebox-bench
mkdir -p results
run() {
  local label=$1 buffer=$2 opts=$3
  JAVA_OPTS="$opts -Xlog:safepoint:file=results/$label-safepoint.log" \
    timeout 400 "$BIN" --label "$label" --buffer "$buffer" --reloads 30 --baseline 15 2>&1 \
    | grep '^\[' > "results/$label.txt"
  grep SUMMARY "results/$label.txt"
}
run g1-8      EIGHT_BLOCKS ""
run zgc-8     EIGHT_BLOCKS "-XX:+UseZGC"
run g1-2      TWO_BLOCKS   ""
run zgc-2     TWO_BLOCKS   "-XX:+UseZGC"
run g1-2-512m TWO_BLOCKS   "-Xmx512m"
run zgc-2-512m TWO_BLOCKS  "-XX:+UseZGC -Xmx512m"
echo ALL DONE

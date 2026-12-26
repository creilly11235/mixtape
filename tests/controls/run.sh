#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp=$1
jar=$2
# Compile the activity against Android before substituting host services.
javac -cp "$tmp:$jar" -d "$tmp" src/app/mixtape/y1/*.java
sim=simulator/.build/classes
simulator/twin run </dev/null
javac -cp "$tmp:$sim:$jar" -d "$tmp" tests/audio/android/*/*.java tests/controls/android/*/*.java tests/controls/*.java
java -cp "$tmp:$sim:$jar" app.mixtape.y1.MediaButtonsTest
java -cp "$tmp:$sim:$jar" app.mixtape.y1.BluetoothRoutingTest
python3 -B tests/controls/compare.py "$tmp:$PWD/$sim:$jar" "$tmp"

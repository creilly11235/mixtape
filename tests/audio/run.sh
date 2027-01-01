#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
export PATH="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}/bin:$PATH"
jar="${ANDROID_HOME:-$HOME/Library/Android/sdk}/platforms/android-29/android.jar"
tmp=$(mktemp -d "${TMPDIR:-/tmp}/mixtape-audio.XXXXXXXX")
trap 'if (( $? == 0 )); then rm -rf "$tmp"; else echo "Failed test files retained in $tmp" >&2; fi' EXIT
# Compile production against the platform. Only the test runtime substitutes Android services.
javac -cp "$jar" -d "$tmp" src/app/mixtape/y1/{AudioOutput,AudiobookLibrary,Library,Player,Routes,SettingsMenu,OutputSelector,BluetoothMenu,BatteryAlerts,HeadphoneRoute,MediaRoute,MediaPaths}.java
javac -cp "$tmp:$jar" -d "$tmp" tests/audio/android/*/*.java tests/audio/android/content/res/*.java tests/audio/AudioOutputTest.java
for picker in false true; do
  (cd "$tmp" && java -Dpicker="$picker" -cp "$tmp:$jar" app.mixtape.y1.AudioOutputTest)
done

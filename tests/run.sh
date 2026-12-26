#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}"
if [[ -x "$JAVA_HOME/bin/javac" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
tmp=$(mktemp -d "${TMPDIR:-/tmp}/mixtape-tests.XXXXXXXX")
trap 'if (( $? == 0 )); then rm -rf "$tmp"; else echo "Failed test files retained in $tmp" >&2; fi' EXIT
mkdir -p "$tmp/stub/app/mixtape/y1"
printf '%s\n' 'package app.mixtape.y1; public final class Profile { public static final String NAME="Mixtape"; public static final boolean ALBUM_DETAILS=true, CASSETTE=true; }' > "$tmp/stub/app/mixtape/y1/Profile.java"
javac -d "$tmp" "$tmp/stub/app/mixtape/y1/Profile.java" src/app/mixtape/y1/{Library,AudiobookLibrary,BatteryAlerts,Player,Routes,SettingsMenu,OutputSelector,MediaPaths,BluetoothMenu}.java tests/{OutputSelectorTest,AudiobookLibraryTest,BatteryAlertsTest,BluetoothMenuTest,MediaPathsTest,PlayerTest,RouteSessionTest,ListeningSessionTest,AlbumDetailsTest,ExampleCatalogTest}.java
javac -cp "$tmp" -d "$tmp" src/app/mixtape/y1/SettingsUpdates.java tests/SettingsUpdateTest.java
java -cp "$tmp" SettingsUpdateTest
java -ea -cp "$tmp" OutputSelectorTest
java -cp "$tmp" app.mixtape.y1.AudiobookLibraryTest
for test in BatteryAlertsTest BluetoothMenuTest MediaPathsTest PlayerTest RouteSessionTest ListeningSessionTest AlbumDetailsTest ExampleCatalogTest; do java -cp "$tmp" "$test"; done
javac -d "$tmp" src/app/mixtape/y1/InstallerStage.java tests/InstallerStageTest.java
java -cp "$tmp" app.mixtape.y1.InstallerStageTest
android_jar="${ANDROID_HOME:-$HOME/Library/Android/sdk}/platforms/android-29/android.jar"
if [[ -r "$android_jar" ]]; then
 javac -cp "$tmp:$android_jar" -d "$tmp" src/app/mixtape/y1/{UpdateInstaller,HeadphoneRoute,MediaRoute}.java tests/{UpdateInstallerPolicyTest,HeadphoneRouteTest}.java
 java -cp "$tmp:$android_jar" app.mixtape.y1.UpdateInstallerPolicyTest
 java -cp "$tmp:$android_jar" app.mixtape.y1.HeadphoneRouteTest
 bash tests/audio/run.sh
 bash tests/controls/run.sh "$tmp" "$android_jar"
else
 echo 'Android-dependent policy tests skipped: Android 29 SDK unavailable' >&2
 if [[ "${REQUIRE_ANDROID:-0}" == 1 ]]; then exit 1; fi
fi
python3 -B tests/run_python.py discover -s tests -p 'test_*.py'
if grep -Eir 'android.permission.VIBRATE|performHapticFeedback|playSoundEffect|setHapticFeedbackEnabled\(true\)|setSoundEffectsEnabled\(true\)' AndroidManifest.xml src; then
 echo 'Unexpected haptic or click trigger' >&2
 exit 1
fi

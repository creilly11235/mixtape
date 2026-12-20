#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}"
if [[ -x "$JAVA_HOME/bin/javac" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
tmp=$(mktemp -d "${TMPDIR:-/tmp}/kids-tests.XXXXXXXX")
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp/stub/org/rockbox/kids"
printf '%s\n' 'package org.rockbox.kids; public final class Profile { public static final String NAME="Scout"; public static final boolean ALBUM_DETAILS=true; }' > "$tmp/stub/org/rockbox/kids/Profile.java"
javac -d "$tmp" "$tmp/stub/org/rockbox/kids/Profile.java" src/org/rockbox/kids/{Library,AudiobookLibrary,BatteryAlerts,Player,MediaPaths,BluetoothMenu}.java tests/{AudiobookLibraryTest,BatteryAlertsTest,BluetoothMenuTest,MediaPathsTest,PlayerTest,AlbumDetailsTest,ExampleCatalogTest}.java
java -cp "$tmp" org.rockbox.kids.AudiobookLibraryTest
for test in BatteryAlertsTest BluetoothMenuTest MediaPathsTest PlayerTest AlbumDetailsTest ExampleCatalogTest; do java -cp "$tmp" "$test"; done
android_jar="${ANDROID_HOME:-$HOME/Library/Android/sdk}/platforms/android-29/android.jar"
if [[ -r "$android_jar" ]]; then
 javac -cp "$tmp:$android_jar" -d "$tmp" src/org/rockbox/kids/{UpdateInstaller,HeadphoneRoute}.java tests/{UpdateInstallerPolicyTest,HeadphoneRouteTest}.java
 java -cp "$tmp:$android_jar" org.rockbox.kids.UpdateInstallerPolicyTest
 java -cp "$tmp:$android_jar" org.rockbox.kids.HeadphoneRouteTest
else
 echo 'Android-dependent policy tests skipped: Android 29 SDK unavailable' >&2
fi
PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s tests -p 'test_*.py'
if grep -Eir 'android.permission.VIBRATE|performHapticFeedback|playSoundEffect|setHapticFeedbackEnabled\(true\)|setSoundEffectsEnabled\(true\)' AndroidManifest.xml src; then
 echo 'Unexpected haptic or click trigger' >&2
 exit 1
fi

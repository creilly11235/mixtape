#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
firmware=false; speech=false
for arg in "$@"; do case "$arg" in --firmware) firmware=true;; --speech) speech=true;; *) echo 'Usage: build.sh [--firmware] [--speech]' >&2; exit 2;; esac; done
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
TOOLS="$SDK/build-tools/34.0.0"
ANDROID="$SDK/platforms/android-29/android.jar"
is_jdk17() {
  [[ -x "$1/bin/java" && -x "$1/bin/javac" ]] && "$1/bin/java" -version 2>&1 | head -1 | grep -Eq 'version "17([.+"]|$)'
}
JDK=""
if [[ -n "${ROCK_BOX_JDK:-}" ]]; then
  JDK="$ROCK_BOX_JDK"
elif [[ -n "${JAVA_HOME:-}" ]] && is_jdk17 "$JAVA_HOME"; then
  JDK="$JAVA_HOME"
elif is_jdk17 /opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home; then
  JDK=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
elif [[ -x /usr/libexec/java_home ]]; then
  JDK=$(/usr/libexec/java_home -v 17 2>/dev/null || true)
fi
if ! is_jdk17 "$JDK"; then
  echo 'JDK 17 is required. Install it or set ROCK_BOX_JDK to a JDK 17 home.' >&2
  exit 1
fi
KEYSTORE="$HOME/.android/debug.keystore"
export JAVA_HOME="$JDK" PATH="$JDK/bin:$PATH"
for path in "$JDK/bin/javac" "$JDK/bin/java" "$JDK/bin/jar" "$TOOLS/aapt" "$TOOLS/d8" "$TOOLS/zipalign" "$TOOLS/apksigner"; do [[ -x "$path" ]] || { echo "Missing executable: $path" >&2; exit 1; }; done
[[ -r "$ANDROID" && -r "$KEYSTORE" ]] || { echo 'Missing Android platform or existing debug keystore' >&2; exit 1; }
stage=$(mktemp -d "${TMPDIR:-/tmp}/kids-build.XXXXXXXX")
trap 'rm -rf "$stage"' EXIT
mkdir -p "$stage/classes" "$stage/dex" build
python3 stage_assets.py "$stage" "$@"
"$TOOLS/aapt" package -f -M "$stage/AndroidManifest.xml" -I "$ANDROID" -S "$stage/res" -A "$stage/assets" -F "$stage/base.apk" -0 mp3
sources=(); while IFS= read -r -d '' file; do sources+=("$file"); done < <(find src "$stage/generated" -name '*.java' -print0)
if $firmware; then while IFS= read -r -d '' file; do sources+=("$file"); done < <(find firmware/src -name '*.java' -print0); fi
"$JDK/bin/javac" -source 8 -target 8 -bootclasspath "$ANDROID" -d "$stage/classes" "${sources[@]}"
classes=(); while IFS= read -r -d '' file; do classes+=("$file"); done < <(find "$stage/classes" -name '*.class' -print0)
"$TOOLS/d8" --min-api 17 --lib "$ANDROID" --output "$stage/dex" "${classes[@]}"
cp "$stage/base.apk" "$stage/unsigned.apk"
(cd "$stage/dex" && "$JDK/bin/jar" uf "$stage/unsigned.apk" classes.dex)
"$TOOLS/zipalign" -f 4 "$stage/unsigned.apk" "$stage/aligned.apk"
"$TOOLS/apksigner" sign --ks "$KEYSTORE" --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android --out "$stage/signed.apk" "$stage/aligned.apk"
"$TOOLS/apksigner" verify "$stage/signed.apk"
output=RockBoxKids.apk; $firmware && output=RockBoxKids-Y1.apk
cp "$stage/signed.apk" "build/$output.new"
mv -f "build/$output.new" "build/$output"
